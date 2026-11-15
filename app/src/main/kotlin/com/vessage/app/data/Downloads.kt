package com.vessage.app.data

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

object Downloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    var name by mutableStateOf<String?>(null)
        private set
    var done by mutableStateOf(0L)
        private set
    var total by mutableStateOf(0L)
        private set
    var message by mutableStateOf("")
        private set
    var finished by mutableStateOf(0)
        private set

    fun start(context: Context, modelId: String, file: HubFile, dir: File) {
        if (name != null) return
        val app = context.applicationContext
        name = file.name
        total = file.size
        done = 0
        message = ""
        ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
        job = scope.launch {
            var before = 0L
            try {
                dir.mkdirs()
                for (part in file.parts) {
                    val target = File(dir, part.path.substringAfterLast('/'))
                    if (target.exists() && target.length() == part.size) { before += part.size; continue }
                    HubClient.download(modelId, part, target) { done = before + it }
                    before += part.size
                }
                message = "Downloaded ${file.name.substringAfterLast('/')}"
            } catch (e: Exception) {
                if (e !is CancellationException) message = e.message ?: "Download failed"
            } finally {
                name = null
                finished++
                app.stopService(Intent(app, DownloadService::class.java))
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}
