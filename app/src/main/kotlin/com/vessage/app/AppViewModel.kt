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
import com.vessage.app.data.ChatStore
import com.vessage.app.data.ChatSummary
import com.vessage.app.data.StoredChat
import com.vessage.app.data.StoredMessage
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
import com.vessage.app.data.RemoteModel
import com.vessage.app.data.apiBase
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
import kotlinx.coroutines.withContext
import java.util.UUID
import java.io.File

enum class Tab { Chat, Chats, Hub, Models, Settings }

class Message(val role: String, content: String = "", thinking: String = "", stats: String = "") {
    var content by mutableStateOf(content)
    var thinking by mutableStateOf(thinking)
    var stats by mutableStateOf(stats)
    val images = mutableStateListOf<String>()
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val settings = AppSettings(app)
    val store = ModelStore(app) { settings.modelsDir }
    val totalRam = Device.totalRam(app)
    val bigCores = Device.bigCores()
    private val noMtp = mutableSetOf<String>()
    val llamaBuild: String = runCatching { app.assets.open("llama-build.txt").bufferedReader().readText() }.getOrDefault("")

    private var tabState = mutableStateOf(Tab.Chat)
    var tab: Tab
        get() = tabState.value
        set(value) { tabState.value = value; notice = ""; editing = null }
    var theme by settings::theme
    var unloadBackground by settings::unloadBackground
    var serverPort by settings::serverPort
    var serverExpose by settings::serverExpose
    var apiKey by settings::apiKey
    val profiles: Map<String, Profile> get() = settings.profiles
    val activeModel: String get() = settings.activeModel
    val unloadIdle: Int get() = settings.unloadIdle
    val modelsDir: String get() = settings.modelsDir
    var models by mutableStateOf(store.list())
        private set
    var importProgress by mutableStateOf<Float?>(null)
        private set
    var notice by mutableStateOf("")
    var editing by mutableStateOf<String?>(null)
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

    private val chatStore = ChatStore(app)
    private val chatIo = Dispatchers.IO.limitedParallelism(1)
    var chats by mutableStateOf<List<ChatSummary>>(emptyList())
        private set
    var chatId by mutableStateOf<String?>(null)
        private set
    var incognito by mutableStateOf(false)
        private set

    init {
        Engine.idleMinutes = unloadIdle
        viewModelScope.launch { chats = withContext(chatIo) { chatStore.list() } }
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
    val remotes: List<RemoteModel> get() = settings.remotes
    val remote: RemoteModel? get() = remotes.find { it.id == settings.activeRemote }

    fun saveRemote(r: RemoteModel) {
        val clean = r.copy(name = r.name.trim(), url = r.url.trim(), key = r.key.trim(), model = r.model.trim())
        settings.remotes = if (remotes.any { it.id == r.id }) remotes.map { if (it.id == r.id) clean else it } else remotes + clean
    }

    fun deleteRemote(r: RemoteModel) {
        if (settings.activeRemote == r.id) stopRemote()
        settings.remotes = remotes.filter { it.id != r.id }
    }

    fun useRemote(r: RemoteModel) {
        stopGenerating()
        if (engineRunning) Engine.stop(getApplication())
        settings.activeRemote = r.id
        tab = Tab.Chat
    }

    fun stopRemote() {
        stopGenerating()
        settings.activeRemote = ""
    }

    fun fetchRemoteModels(url: String, key: String, onResult: (List<String>) -> Unit) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { ChatClient.models(apiBase(url), key.trim()) } }
                .onSuccess { onResult(it); if (it.isEmpty()) notice = "That server listed no models." }
                .onFailure { onResult(emptyList()); notice = "Could not reach the server: ${it.message ?: "unknown error"}" }
        }
    }

    fun updateProfile(p: Profile) {
        if (p.model.isBlank()) return
        settings.profiles = profiles + (p.model to p)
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
        stopRemote()
        settings.activeModel = path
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
        settings.profiles = (profiles - path).mapValues { (_, p) ->
            p.copy(mmproj = p.mmproj.takeIf { it != path }.orEmpty(), draftModel = p.draftModel.takeIf { it != path }.orEmpty())
        }
        if (activeModel == path) settings.activeModel = ""
        refreshModels()
    }

    fun changeUnloadIdle(minutes: Int) {
        settings.unloadIdle = minutes
        Engine.idleMinutes = minutes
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

    fun changeModelsDir(value: String) {
        settings.modelsDir = value.trim()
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
        var run = p
        if (run.specType == "draft-mtp" && run.model in noMtp) run = run.copy(specType = "ngram-mod", draftMax = "", draftMin = "", extraArgs = "${run.extraArgs} --spec-ngram-mod-n-min 64 --spec-ngram-mod-n-max 96 --spec-ngram-mod-n-match 24".trim())
        val threads = (run.threads?.takeIf { it > 0 } ?: budget).coerceAtMost(budget)
        return run.copy(threads = threads, threadsBatch = (run.threadsBatch?.takeIf { it > 0 } ?: threads).coerceAtMost(budget))
    }

    fun load() {
        if (remote != null) stopRemote()
        if (profile.model.isBlank()) {
            notice = "Choose a model on the Models tab first."
            return
        }
        refreshModels()
        matchProjector()
        notice = ""
        val budget = maxOf(1, bigCores * 9 / 10)
        val host = if (serverExpose) "0.0.0.0" else "127.0.0.1"
        Engine.start(getApplication(), runtimeProfile(profile, budget).args(host, serverPort, apiKey), serverPort, apiKey)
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

    fun send() {
        val text = draft
        if ((text.isBlank() && pendingImages.isEmpty()) || generating) return
        val server = remote
        if (server == null && pendingImages.isNotEmpty() && profile.mmproj.isBlank()) {
            notice = "Add a vision projector in the model settings to send images."
            return
        }
        val sent = Message("user", text.trim())
        sent.images.addAll(pendingImages)
        pendingImages.clear()
        draft = ""
        messages += sent
        saveChat()
        val reply = Message("assistant")
        val online = Device.isOnline(getApplication())
        val turns = chatTurns(online)
        messages += reply
        generating = true
        if (server == null) {
            Engine.busy = true
            Engine.touch()
        }
        val events = if (server != null) ChatClient.stream(server.base, server.key, turns, server.effort, online, server.model, local = false)
            else ChatClient.stream("http://127.0.0.1:${Engine.port}/v1", Engine.apiKey, turns, profile.effort, online)
        val current = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                events.collect { e ->
                    when (e) {
                        is ChatEvent.Searching -> reply.thinking += (if (reply.thinking.isNotEmpty() && !reply.thinking.endsWith("\n")) "\n" else "") + e.label + "\n"
                        is ChatEvent.Content -> reply.content += e.text
                        is ChatEvent.Thinking -> reply.thinking += e.text
                        is ChatEvent.Stats -> reply.stats = "%.1f tok/s · %d tokens".format(e.tokensPerSecond, e.tokens)
                    }
                }
            } catch (e: Exception) {
                if (e !is CancellationException && isActive) reply.content = (reply.content + "\n\n" + (e.message ?: "Generation failed")).trim()
            } finally {
                if (job === coroutineContext[Job]) finishGenerating()
            }
        }
        job = current
        current.start()
    }

    fun stopGenerating() {
        job?.cancel()
        finishGenerating()
    }

    private fun finishGenerating() {
        val wasGenerating = generating
        job = null
        generating = false
        Engine.busy = false
        Engine.touch()
        if (wasGenerating) saveChat()
    }

    private fun saveChat() {
        if (incognito || messages.isEmpty()) return
        val id = chatId ?: UUID.randomUUID().toString().also { chatId = it }
        val saved = chats.find { it.id == id }
        val title = saved?.title ?: messages.firstOrNull { it.role == "user" && it.content.isNotBlank() }?.content?.trim()?.lineSequence()?.first()?.take(80)
            ?: "Image chat"
        val chat = StoredChat(
            id, title, System.currentTimeMillis(), remote?.label ?: File(profile.model).name,
            messages.map { StoredMessage(it.role, it.content, it.thinking, it.stats, it.images.toList()) },
            saved?.pinned ?: false,
        )
        viewModelScope.launch {
            runCatching { withContext(chatIo) { chatStore.save(chat) } }
                .onSuccess { chats = it }
                .onFailure { notice = "Could not save this chat." }
        }
    }

    fun newChat(isIncognito: Boolean = false) {
        stopGenerating()
        messages.clear()
        pendingImages.clear()
        draft = ""
        chatId = null
        incognito = isIncognito
        tab = Tab.Chat
    }

    fun openChat(id: String) {
        stopGenerating()
        viewModelScope.launch {
            val chat = withContext(chatIo) { chatStore.load(id) }
            if (chat == null) {
                notice = "Could not open that chat."
                return@launch
            }
            messages.clear()
            chat.messages.forEach { s -> messages += Message(s.role, s.content, s.thinking, s.stats).also { it.images.addAll(s.images) } }
            pendingImages.clear()
            draft = ""
            chatId = chat.id
            incognito = false
            tab = Tab.Chat
        }
    }

    fun renameChat(id: String, title: String) {
        val name = title.trim().take(80)
        if (name.isEmpty()) return
        viewModelScope.launch { chats = withContext(chatIo) { chatStore.update(id) { it.copy(title = name) } } }
    }

    fun togglePin(id: String) {
        viewModelScope.launch { chats = withContext(chatIo) { chatStore.update(id) { it.copy(pinned = !it.pinned) } } }
    }

    fun deleteChat(id: String) {
        if (id == chatId) newChat()
        viewModelScope.launch { chats = withContext(chatIo) { chatStore.delete(id) } }
    }

    fun deleteAllChats() {
        if (chatId != null) newChat()
        viewModelScope.launch { chats = withContext(chatIo) { chatStore.deleteAll() } }
    }
}
