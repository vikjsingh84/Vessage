package com.vessage.app.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

sealed interface EngineState {
    data object Stopped : EngineState
    data class Unloaded(val reason: String) : EngineState
    data class Loading(val model: String) : EngineState
    data class Ready(val model: String, val port: Int) : EngineState
    data class Failed(val message: String) : EngineState
}

object Engine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<EngineState>(EngineState.Stopped)
    val state: StateFlow<EngineState> = _state.asStateFlow()
    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private val lock = Any()
    @Volatile private var process: Process? = null
    private var watcher: Job? = null
    private val http = OkHttpClient.Builder().connectTimeout(1, TimeUnit.SECONDS).readTimeout(2, TimeUnit.SECONDS).build()

    var port: Int = 0
        private set
    @Volatile var idleMinutes: Int = 0
    @Volatile var busy: Boolean = false
    @Volatile private var lastUse: Long = 0L

    fun touch() {
        lastUse = System.currentTimeMillis()
    }

    var apiKey: String = ""
        private set

    fun start(context: Context, args: List<String>, port: Int, apiKey: String) {
        val old = halt()
        val app = context.applicationContext
        val libDir = app.applicationInfo.nativeLibraryDir
        val model = args.getOrNull(args.indexOf("-m") + 1)?.let { File(it).name }.orEmpty()
        this.port = port
        this.apiKey = apiKey
        _log.value = emptyList()
        _state.value = EngineState.Loading(model)
        runCatching { ContextCompat.startForegroundService(app, Intent(app, EngineService::class.java)) }
        val job = scope.launch {
            try {
                old?.let { runInterruptible { if (!it.waitFor(3, TimeUnit.SECONDS)) { it.destroyForcibly(); it.waitFor() } } }
                val pb = ProcessBuilder(listOf("$libDir/libllama-server.so") + args)
                    .directory(app.filesDir)
                    .redirectErrorStream(true)
                pb.environment()["LD_LIBRARY_PATH"] = libDir
                pb.environment()["HOME"] = app.filesDir.absolutePath
                val p = pb.start()
                synchronized(lock) {
                    if (!isActive) {
                        p.destroyForcibly()
                        throw CancellationException()
                    }
                    process = p
                }
                val reader = launch { runCatching { p.inputStream.bufferedReader().forEachLine { if (process === p) append(it) } } }
                while (isActive && p.isAlive && process === p && _state.value is EngineState.Loading) {
                    if (healthy()) { touch(); _state.value = EngineState.Ready(model, port) } else delay(500)
                }
                val idleWatch = launch {
                    while (isActive && p.isAlive) {
                        delay(15_000)
                        val idle = idleMinutes
                        if (idle > 0 && !busy && _state.value is EngineState.Ready && System.currentTimeMillis() - lastUse > idle * 60_000L) {
                            unload(app, "Unloaded after $idle min idle to free memory")
                        }
                    }
                }
                val code = runInterruptible { p.waitFor() }
                idleWatch.cancel()
                withTimeoutOrNull(2_000) { reader.join() }
                if (process === p) {
                    process = null
                    val tail = (_log.value.lastOrNull { it.contains("error", ignoreCase = true) } ?: _log.value.lastOrNull().orEmpty())
                        .replace(Regex("""^[0-9.]+ [A-Z] \w+\s+"""), "")
                    _state.value = if (code == 0) EngineState.Stopped else EngineState.Failed("Engine exited ($code). $tail".trim())
                    stopService(app)
                }
            } catch (e: CancellationException) {
                old?.takeIf { it.isAlive }?.destroyForcibly()
                throw e
            } catch (e: Exception) {
                _state.value = EngineState.Failed(e.message ?: e.toString())
                stopService(app)
            }
        }
        synchronized(lock) { watcher = job }
    }

    private fun halt(): Process? {
        val p = synchronized(lock) {
            watcher?.cancel()
            watcher = null
            process.also { process = null }
        }
        p?.destroy()
        _state.value = EngineState.Stopped
        return p
    }

    fun stop(context: Context) {
        val p = halt()
        scope.launch {
            if (p != null && !p.waitFor(3, TimeUnit.SECONDS)) p.destroyForcibly()
        }
        stopService(context.applicationContext)
    }

    fun unload(context: Context, reason: String) {
        stop(context)
        _state.value = EngineState.Unloaded(reason)
    }

    private fun stopService(app: Context) {
        app.stopService(Intent(app, EngineService::class.java))
    }

    private fun healthy(): Boolean = runCatching {
        http.newCall(Request.Builder().url("http://127.0.0.1:$port/health").build()).execute().use { it.isSuccessful }
    }.getOrDefault(false)

    private fun append(line: String) {
        if (_state.value is EngineState.Ready) touch()
        val next = _log.value + line
        _log.value = if (next.size > 500) next.takeLast(500) else next
    }
}
