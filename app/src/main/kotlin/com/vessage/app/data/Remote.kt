package com.vessage.app.data

import kotlinx.serialization.Serializable
import java.net.URI
import java.util.UUID

@Serializable
data class RemoteModel(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val url: String = "",
    val key: String = "",
    val model: String = "",
    val effort: String = "",
) {
    val base: String get() = apiBase(url)
    val label: String get() = name.ifBlank { model.ifBlank { host } }
    val host: String get() = runCatching { URI(base).host }.getOrNull() ?: url
}

fun apiBase(url: String): String {
    var u = url.trim().trimEnd('/')
    if (u.isEmpty()) return u
    if (!u.contains("://")) u = "http://$u"
    u = u.removeSuffix("/chat/completions").removeSuffix("/models").trimEnd('/')
    val path = runCatching { URI(u).path }.getOrNull().orEmpty()
    return if (path.isBlank() || path == "/") "$u/v1" else u
}
