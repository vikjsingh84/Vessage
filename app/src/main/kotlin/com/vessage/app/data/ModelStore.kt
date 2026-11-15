package com.vessage.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class LocalModel(val file: File, val parts: List<File> = listOf(file)) {
    val name: String get() = file.name
    val size: Long get() = parts.sumOf { it.length() }
    val isProjector: Boolean get() = name.contains("mmproj", ignoreCase = true)
}

class ModelStore(private val context: Context, private val custom: () -> String = { "" }) {
    private val shard = Regex("""-\d{5}-of-\d{5}\.gguf$""", RegexOption.IGNORE_CASE)

    val appDir: File get() = (context.getExternalFilesDir("models") ?: File(context.filesDir, "models")).apply { mkdirs() }

    val dir: File get() {
        val c = custom().trim()
        if (c.isEmpty()) return appDir
        val f = File(c)
        return if (f.isDirectory || f.mkdirs()) f else appDir
    }

    fun list(): List<LocalModel> {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".gguf", ignoreCase = true) }.orEmpty()
        val (split, single) = files.partition { shard.containsMatchIn(it.name) }
        val grouped = split.groupBy { shard.replace(it.name, "") }.values.map { g -> g.sortedBy { it.name }.let { LocalModel(it.first(), it) } }
        return (single.map { LocalModel(it) } + grouped).sortedBy { it.name.lowercase() }
    }

    suspend fun import(uri: Uri, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = "model.gguf"
        var total = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0)?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: name
                total = c.getLong(1)
            }
        }
        require(name.endsWith(".gguf", ignoreCase = true)) { "Only .gguf files can be imported" }
        val target = File(dir, name)
        val part = File(dir, "$name.part")
        try {
            requireNotNull(resolver.openInputStream(uri)) { "Could not open that file" }.use { input ->
                part.outputStream().use { output ->
                    val buf = ByteArray(1 shl 20)
                    var copied = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        copied += n
                        if (total > 0) onProgress(copied / total.toFloat())
                    }
                }
            }
        } catch (e: Exception) {
            part.delete()
            throw e
        }
        target.delete()
        check(part.renameTo(target)) { "Could not save $name" }
        target
    }

    fun delete(model: LocalModel) = model.parts.forEach { it.delete() }
}
