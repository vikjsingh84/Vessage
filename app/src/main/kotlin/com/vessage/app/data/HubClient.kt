package com.vessage.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class HubModel(val id: String, val downloads: Long, val likes: Long)

data class HubPart(val path: String, val size: Long)

data class HubFile(val name: String, val parts: List<HubPart>) {
    val size: Long get() = parts.sumOf { it.size }
    val isProjector: Boolean get() = name.contains("mmproj", ignoreCase = true)
}

object HubClient {
    private const val BASE = "https://huggingface.co"
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val shard = Regex("""^(.*)-(\d{5})-of-(\d{5})\.gguf$""", RegexOption.IGNORE_CASE)

    private fun get(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", "Vessage").build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) error("Hugging Face replied ${r.code}")
            return r.body!!.string()
        }
    }

    suspend fun search(query: String): List<HubModel> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val body = get("$BASE/api/models?search=$q&filter=gguf&sort=downloads&direction=-1&limit=30")
        json.parseToJsonElement(body).jsonArray.map {
            val o = it.jsonObject
            HubModel(
                o["id"]!!.jsonPrimitive.content,
                o["downloads"]?.jsonPrimitive?.longOrNull ?: 0,
                o["likes"]?.jsonPrimitive?.longOrNull ?: 0,
            )
        }
    }

    suspend fun files(id: String): List<HubFile> = withContext(Dispatchers.IO) {
        val body = get("$BASE/api/models/$id/tree/main?recursive=true")
        val parts = json.parseToJsonElement(body).jsonArray.mapNotNull {
            val o = it.jsonObject
            val path = o["path"]?.jsonPrimitive?.content ?: return@mapNotNull null
            if (o["type"]?.jsonPrimitive?.content != "file" || !path.endsWith(".gguf", ignoreCase = true)) return@mapNotNull null
            val size = o["lfs"]?.jsonObject?.get("size")?.jsonPrimitive?.longOrNull ?: o["size"]?.jsonPrimitive?.longOrNull ?: 0
            HubPart(path, size)
        }
        val grouped = linkedMapOf<String, MutableList<HubPart>>()
        parts.forEach { p ->
            val m = shard.matchEntire(p.path)
            val key = if (m != null) m.groupValues[1] + ".gguf" else p.path
            grouped.getOrPut(key) { mutableListOf() } += p
        }
        grouped.map { (name, list) -> HubFile(name, list.sortedBy { it.path }) }.sortedBy { it.size }
    }

    suspend fun download(id: String, part: HubPart, target: File, onBytes: (Long) -> Unit) = withContext(Dispatchers.IO) {
        val partial = File(target.parentFile, target.name + ".part")
        if (part.size > 0 && partial.length() > part.size) partial.delete()
        val have = if (partial.exists()) partial.length() else 0L
        val builder = Request.Builder().url("$BASE/$id/resolve/main/${part.path}").header("User-Agent", "Vessage")
        if (have > 0 && have == part.size) {
            target.delete()
            check(partial.renameTo(target)) { "Could not save ${target.name}" }
            return@withContext
        }
        if (have > 0) builder.header("Range", "bytes=$have-")
        http.newBuilder().readTimeout(30, TimeUnit.SECONDS).build().newCall(builder.build()).execute().use { r ->
            if (!r.isSuccessful) error("Download failed (${r.code})")
            val resumed = r.code == 206
            val start = if (resumed) have else 0L
            RandomAccessFile(partial, "rw").use { out ->
                if (resumed) out.seek(have) else out.setLength(0)
                val input = r.body!!.byteStream()
                val buf = ByteArray(1 shl 20)
                var done = start
                onBytes(done)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    onBytes(done)
                }
            }
        }
        if (part.size > 0 && partial.length() != part.size) error("Download incomplete, try again to resume")
        target.delete()
        check(partial.renameTo(target)) { "Could not save ${target.name}" }
    }
}
