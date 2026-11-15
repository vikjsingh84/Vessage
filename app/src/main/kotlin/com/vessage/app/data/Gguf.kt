package com.vessage.app.data

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File

object Gguf {
    private val cache = mutableMapOf<String, Pair<Long, Long?>>()

    fun embedding(file: File): Long? = synchronized(cache) {
        val key = file.absolutePath
        cache[key]?.takeIf { it.first == file.lastModified() }?.let { return it.second }
        val value = runCatching { read(file) }.getOrNull()
        cache[key] = file.lastModified() to value
        value
    }

    private fun read(file: File): Long? = DataInputStream(BufferedInputStream(file.inputStream(), 1 shl 16)).use { s ->
        if (s.readInt() != 0x47475546) return null
        s.u32()
        s.u64()
        val count = s.u64()
        var arch = ""
        repeat(count.toInt()) {
            val key = s.str()
            val type = s.u32().toInt()
            if (type == 8 && key == "general.architecture") {
                arch = s.str()
                return@repeat
            }
            if (key == "clip.vision.projection_dim" || (arch.isNotEmpty() && key == "$arch.embedding_length")) return s.num(type)
            s.skip(type)
        }
        null
    }

    private fun DataInputStream.u32(): Long = Integer.reverseBytes(readInt()).toLong() and 0xffffffffL
    private fun DataInputStream.u64(): Long = java.lang.Long.reverseBytes(readLong())
    private fun DataInputStream.str(): String = ByteArray(u64().toInt()).also { readFully(it) }.decodeToString()

    private fun DataInputStream.num(type: Int): Long? = when (type) {
        0, 1 -> readUnsignedByte().toLong()
        2, 3 -> (java.lang.Short.reverseBytes(readShort()).toLong() and 0xffff)
        4, 5 -> u32()
        10, 11 -> u64()
        else -> null
    }

    private fun DataInputStream.drop(n: Long) {
        var left = n
        while (left > 0) {
            val k = skip(left)
            if (k <= 0) throw EOFException()
            left -= k
        }
    }

    private fun DataInputStream.skip(type: Int) {
        when (type) {
            0, 1, 7 -> drop(1)
            2, 3 -> drop(2)
            4, 5, 6 -> drop(4)
            10, 11, 12 -> drop(8)
            8 -> drop(u64())
            9 -> {
                val t = u32().toInt()
                val n = u64()
                if (t == 8) for (i in 0 until n) drop(u64())
                else drop(n * when (t) { 0, 1, 7 -> 1; 2, 3 -> 2; 4, 5, 6 -> 4; else -> 8 })
            }
            else -> throw IllegalStateException()
        }
    }
}
