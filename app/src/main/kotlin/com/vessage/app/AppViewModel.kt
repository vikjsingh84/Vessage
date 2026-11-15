package com.vessage.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vessage.app.data.AppSettings
import com.vessage.app.data.Device
import com.vessage.app.data.Downloads
import com.vessage.app.data.Gguf
import com.vessage.app.data.HubClient
import com.vessage.app.data.HubFile
import com.vessage.app.data.HubModel
import com.vessage.app.data.ImageCodec
import com.vessage.app.data.LocalModel
import com.vessage.app.data.ModelStore
import com.vessage.app.data.Profile
import com.vessage.app.data.profileFromCommand
import com.vessage.app.engine.ChatClient
import com.vessage.app.engine.ChatEvent
import com.vessage.app.engine.ChatTurn
import com.vessage.app.engine.Engine
import com.vessage.app.engine.EngineState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

enum class Tab { Chat, Hub, Models, Settings }

class Message(val role: String, content: String = "", thinking: String = "") {
    var content by mutableStateOf(content)
    var thinking by mutableStateOf(thinking)
    var stats by mutableStateOf("")
    val images = mutableStateListOf<String>()
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val settings = AppSettings(app)
    val store = ModelStore(app) { settings.modelsDir() }
    val totalRam = Device.totalRam(app)
    val bigCores = Device.bigCores()
    private val noMtp = mutableSetOf<String>()
    private val noGpu = mutableSetOf<String>()
    var gpuDevices by mutableStateOf<List<Pair<String, String>>?>(null)
        private set
    val llamaBuild: String = runCatching { app.assets.open("llama-build.txt").bufferedReader().readText() }.getOrDefault("")

    private var tabState = mutableStateOf(Tab.Chat)
    var tab: Tab
        get() = tabState.value
        set(value) { tabState.value = value; notice = ""; editing = null }
    var theme by mutableStateOf(settings.theme())
        private set
    var profiles by mutableStateOf(settings.profiles())
        private set
    var activeModel by mutableStateOf(settings.activeModel())
        private set
    var models by mutableStateOf(store.list())
        private set
    var importProgress by mutableStateOf<Float?>(null)
        private set
    var notice by mutableStateOf("")
    var editing by mutableStateOf<String?>(null)
    var unloadIdle by mutableStateOf(settings.unloadIdle().also { Engine.idleMinutes = it })
        private set
    var unloadBackground by mutableStateOf(settings.unloadBackground())
        private set

    var serverPort by mutableStateOf(settings.serverPort())
        private set
    var serverExpose by mutableStateOf(settings.serverExpose())
        private set
    var apiKey by mutableStateOf(settings.apiKey())
        private set
    var modelsDir by mutableStateOf(settings.modelsDir())
        private set
    val pendingImages = mutableStateListOf<String>()

    var hubQuery by mutableStateOf("")
    var hubResults by mutableStateOf<List<HubModel>>(emptyList())
        private set
    var hubBusy by mutableStateOf(false)
        private set
    var hubModel by mutableStateOf<HubModel?>(null)
        private set
    var hubFiles by mutableStateOf<List<HubFile>>(emptyList())
        private set
    val downloadName: String? get() = Downloads.name
    val downloadDone: Long get() = Downloads.done
    val downloadTotal: Long get() = Downloads.total

    val messages = mutableStateListOf<Message>()
    var systemPrompt by mutableStateOf("")
    var draft by mutableStateOf("")
    var generating by mutableStateOf(false)
        private set
    private var job: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) { gpuDevices = Device.gpuDevices(app) }
        viewModelScope.launch {
            snapshotFlow { Downloads.finished }.drop(1).collect {
                refreshModels()
                if (Downloads.message.isNotBlank()) notice = Downloads.message
            }
        }
        viewModelScope.launch {
            Engine.state.collect { s ->
                val model = profile.model
                if (s is EngineState.Failed && model !in noMtp && Engine.log.value.any { "doesn't contain MTP layers" in it }) {
                    noMtp += model
                    load()
                }
            }
        }
    }

    val profile: Profile get() = profiles[activeModel] ?: Profile(model = activeModel)

    fun changeTheme(value: String) {
        theme = value
        settings.setTheme(value)
    }

    fun updateProfile(p: Profile) {
        if (p.model.isBlank()) return
        profiles = profiles + (p.model to p)
        settings.setProfiles(profiles)
    }

    fun refreshModels() {
        models = store.list()
    }

    private val engineRunning: Boolean
        get() = Engine.state.value.let { it is EngineState.Loading || it is EngineState.Ready }

    private fun reloadIfRunning() {
        if (engineRunning) load()
    }

    fun useModel(m: LocalModel) {
        val path = m.file.absolutePath
        if (m.isProjector) {
            if (activeModel.isBlank()) notice = "Choose a main model first, then add its vision projector."
            else {
                updateProfile(profile.copy(mmproj = path, autoMmproj = true))
                reloadIfRunning()
            }
            return
        }
        activeModel = path
        settings.setActiveModel(path)
        if (path !in profiles) updateProfile(Profile(model = path))
        load()
        tab = Tab.Chat
    }

    fun clearProjector() {
        updateProfile(profile.copy(mmproj = "", autoMmproj = false))
        reloadIfRunning()
    }

    fun deleteModel(m: LocalModel) {
        val path = m.file.absolutePath
        store.delete(m)
        profiles = (profiles - path).mapValues { (_, p) ->
            p.copy(mmproj = p.mmproj.takeIf { it != path }.orEmpty(), draftModel = p.draftModel.takeIf { it != path }.orEmpty())
        }
        settings.setProfiles(profiles)
        if (activeModel == path) {
            activeModel = ""
            settings.setActiveModel("")
        }
        refreshModels()
    }

    fun setThinking(value: String) {
        val wasOff = profile.thinking == "off"
        updateProfile(profile.copy(thinking = value))
        if (wasOff != (value == "off") && Engine.state.value is EngineState.Ready && !generating) load()
    }

    fun changeUnloadIdle(minutes: Int) {
        unloadIdle = minutes
        Engine.idleMinutes = minutes
        settings.setUnloadIdle(minutes)
    }

    fun changeUnloadBackground(value: Boolean) {
        unloadBackground = value
        settings.setUnloadBackground(value)
    }

    var picking = false

    fun leftApp() {
        if (picking) {
            picking = false
            return
        }
        if (unloadBackground && engineRunning) {
            stopGenerating()
            Engine.unload(getApplication(), "Unloaded when you left the app")
        }
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            importProgress = 0f
            runCatching { store.import(uri) { importProgress = it } }
                .onFailure { notice = it.message ?: "Import failed" }
            importProgress = null
            refreshModels()
        }
    }

    fun changeServerPort(value: Int) {
        serverPort = value
        settings.setServerPort(value)
    }

    fun changeServerExpose(value: Boolean) {
        serverExpose = value
        settings.setServerExpose(value)
    }

    fun changeApiKey(value: String) {
        apiKey = value
        settings.setApiKey(value)
    }

    fun changeModelsDir(value: String) {
        modelsDir = value.trim()
        settings.setModelsDir(modelsDir)
        refreshModels()
    }

    fun addImage(uri: Uri) {
        viewModelScope.launch {
            runCatching { ImageCodec.encode(getApplication(), uri) }
                .onSuccess { pendingImages += it }
                .onFailure { notice = "Could not read that image." }
        }
    }

    private fun hubTask(failure: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            hubBusy = true
            notice = ""
            runCatching { block() }.onFailure { notice = it.message ?: failure }
            hubBusy = false
        }
    }

    fun searchHub() {
        if (hubQuery.isBlank()) return
        hubModel = null
        hubTask("Search failed") {
            hubResults = HubClient.search(hubQuery)
            if (hubResults.isEmpty()) notice = "No GGUF models found."
        }
    }

    fun openHubModel(m: HubModel) {
        hubModel = m
        hubFiles = emptyList()
        hubTask("Could not load files") { hubFiles = HubClient.files(m.id) }
    }

    fun closeHubModel() {
        hubModel = null
        notice = ""
    }

    fun download(file: HubFile) {
        val m = hubModel ?: return
        notice = ""
        Downloads.start(getApplication(), m.id, file, store.dir)
    }

    fun cancelDownload() = Downloads.cancel()

    fun applyCommand(text: String): Boolean {
        val parsed = profileFromCommand(text, profile) ?: return false
        updateProfile(parsed)
        return true
    }

    fun projectorFor(model: String): String {
        val size = Gguf.embedding(File(model)) ?: return ""
        val base = File(model).nameWithoutExtension.lowercase()
        return models.filter { it.isProjector && Gguf.embedding(it.file) == size }
            .maxByOrNull { m -> m.name.lowercase().replace("mmproj", "").trim('-', '_', '.').let { n -> n.commonPrefixWith(base).length } }
            ?.file?.absolutePath.orEmpty()
    }

    private fun matchProjector() {
        val current = profile.mmproj
        val fits = current.isNotBlank() && File(current).exists() && Gguf.embedding(File(current)).let { it == null || it == Gguf.embedding(File(profile.model)) }
        if (!fits && (profile.autoMmproj || current.isNotBlank())) {
            val match = projectorFor(profile.model)
            if (match != current) updateProfile(profile.copy(mmproj = match))
        }
    }

    private fun runtimeProfile(p: Profile, budget: Int): Profile {
        val gpus = gpuDevices
        val usable = p.device == "" || p.device == "none" || gpus == null || gpus.any { it.first == p.device }
        var run = if (usable && p.model !in noGpu) p else p.copy(device = "none")
        if (run.specType == "draft-mtp" && run.model in noMtp) run = run.copy(specType = "ngram-mod", draftMax = "", draftMin = "", extraArgs = "${run.extraArgs} --spec-ngram-mod-n-min 64 --spec-ngram-mod-n-max 96 --spec-ngram-mod-n-match 24".trim())
        if (run.device.startsWith("Vulkan")) run = run.copy(cacheK = if (run.cacheK == "q8_0") "f16" else run.cacheK, cacheV = if (run.cacheV == "q8_0") "f16" else run.cacheV)
        val threads = (run.threads?.takeIf { it > 0 } ?: budget).coerceAtMost(budget)
        return run.copy(threads = threads, threadsBatch = (run.threadsBatch?.takeIf { it > 0 } ?: threads).coerceAtMost(budget))
    }

    fun load() {
        if (profile.model.isBlank()) {
            notice = "Choose a model on the Models tab first."
            return
        }
        refreshModels()
        matchProjector()
        notice = ""
        val budget = maxOf(1, bigCores * 9 / 10)
        val host = if (serverExpose) "0.0.0.0" else "127.0.0.1"
        Engine.start(getApplication(), runtimeProfile(profile, budget).args(host, serverPort, apiKey, budget), serverPort, apiKey)
    }

    fun unload() {
        stopGenerating()
        Engine.stop(getApplication())
    }

    private fun chatTurns(online: Boolean): List<ChatTurn> = buildList {
        val guide = if (online) "Use web_search only for current facts. Cite sources as [title](url)." else ""
        val system = listOf(systemPrompt, guide).filter { it.isNotBlank() }.joinToString("\n\n")
        if (system.isNotBlank()) add(ChatTurn("system", system))
        messages.forEach { add(ChatTurn(it.role, it.content, it.images.toList())) }
    }

    private fun isGpuGarbage(reply: Message): Boolean =
        profile.device.startsWith("Vulkan") && profile.model !in noGpu &&
            reply.content.length >= 16 && reply.content.all { it == '0' || it.isWhitespace() }

    fun send() {
        val text = draft
        if ((text.isBlank() && pendingImages.isEmpty()) || generating) return
        if (pendingImages.isNotEmpty() && profile.mmproj.isBlank()) {
            notice = "Add a vision projector in the model settings to send images."
            return
        }
        val sent = Message("user", text.trim())
        sent.images.addAll(pendingImages)
        pendingImages.clear()
        draft = ""
        messages += sent
        val reply = Message("assistant")
        val online = Device.isOnline(getApplication())
        val turns = chatTurns(online)
        messages += reply
        generating = true
        Engine.busy = true
        Engine.touch()
        val current = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                ChatClient.stream(Engine.port, Engine.apiKey, turns, profile.thinking, online).collect { e ->
                    when (e) {
                        is ChatEvent.Searching -> reply.thinking += (if (reply.thinking.isNotEmpty() && !reply.thinking.endsWith("\n")) "\n" else "") + e.label + "\n"
                        is ChatEvent.Content -> {
                            reply.content += e.text
                            if (isGpuGarbage(reply)) {
                                noGpu += profile.model
                                messages.remove(reply)
                                messages.remove(sent)
                                draft = sent.content
                                pendingImages.addAll(sent.images)
                                notice = "The GPU produced invalid output for this model. Reloaded on CPU, send your message again."
                                stopGenerating()
                                load()
                                return@collect
                            }
                        }
                        is ChatEvent.Thinking -> reply.thinking += e.text
                        is ChatEvent.Stats -> reply.stats = "%.1f tok/s · %d tokens".format(e.tokensPerSecond, e.tokens)
                    }
                }
            } catch (e: Exception) {
                if (e !is CancellationException && isActive) reply.content = (reply.content + "\n\n" + (e.message ?: "Generation failed")).trim()
            } finally {
                if (job === coroutineContext[Job]) {
                    job = null
                    generating = false
                    Engine.busy = false
                    Engine.touch()
                }
            }
        }
        job = current
        current.start()
    }

    fun stopGenerating() {
        job?.cancel()
        job = null
        generating = false
        Engine.busy = false
        Engine.touch()
    }

    fun newChat() {
        stopGenerating()
        messages.clear()
    }
}
