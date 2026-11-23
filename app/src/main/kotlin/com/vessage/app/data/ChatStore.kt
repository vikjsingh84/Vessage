package com.vessage.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class StoredMessage(val role: String, val content: String = "", val thinking: String = "", val stats: String = "", val images: List<String> = emptyList())

@Serializable
data class StoredChat(val id: String, val title: String, val updated: Long, val model: String = "", val messages: List<StoredMessage> = emptyList(), val pinned: Boolean = false)

@Serializable
data class ChatSummary(val id: String, val title: String, val updated: Long, val model: String = "", val pinned: Boolean = false)

class ChatStore(context: Context) {
    private val dir = File(context.filesDir, "chats").apply { mkdirs() }
    private val index = File(dir, "index.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun list(): List<ChatSummary> =
        sorted(runCatching { json.decodeFromString<List<ChatSummary>>(index.readText()) }.getOrDefault(emptyList()))

    fun load(id: String): StoredChat? = runCatching { json.decodeFromString<StoredChat>(file(id).readText()) }.getOrNull()

    @Synchronized
    fun save(chat: StoredChat): List<ChatSummary> {
        file(chat.id).writeText(json.encodeToString(chat))
        return write(list().filter { it.id != chat.id } + ChatSummary(chat.id, chat.title, chat.updated, chat.model, chat.pinned))
    }

    @Synchronized
    fun update(id: String, change: (StoredChat) -> StoredChat): List<ChatSummary> {
        val chat = load(id) ?: return list()
        return save(change(chat))
    }

    @Synchronized
    fun delete(id: String): List<ChatSummary> {
        file(id).delete()
        return write(list().filter { it.id != id })
    }

    @Synchronized
    fun deleteAll(): List<ChatSummary> {
        dir.listFiles().orEmpty().forEach { it.delete() }
        return emptyList()
    }

    private fun write(chats: List<ChatSummary>): List<ChatSummary> {
        val sorted = sorted(chats)
        index.writeText(json.encodeToString(sorted))
        return sorted
    }

    private fun sorted(chats: List<ChatSummary>) = chats.sortedWith(compareByDescending<ChatSummary> { it.pinned }.thenByDescending { it.updated })

    private fun file(id: String) = File(dir, "$id.json")
}
