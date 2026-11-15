package com.vessage.app.data

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.File

object Device {
    fun bigCores(): Int {
        val freqs = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull {
            runCatching { File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull()
        }
        if (freqs.isEmpty()) return (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(2)
        val low = freqs.min()
        val big = freqs.count { it > low }
        return (if (big == 0) freqs.size else big).coerceAtLeast(2)
    }

    fun totalRam(context: Context): Long {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return info.totalMem
    }

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun localAddress(): String? = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }?.hostAddress
    }.getOrNull()

    fun gpuDevices(context: Context): List<Pair<String, String>> = runCatching {
        val libDir = context.applicationInfo.nativeLibraryDir
        val pb = ProcessBuilder("$libDir/libllama-server.so", "--list-devices").redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] = libDir
        val p = pb.start()
        val lines = p.inputStream.bufferedReader().readLines()
        p.waitFor()
        lines.mapNotNull { deviceLine.find(it) }.map { it.groupValues[1] to it.groupValues[2] }
    }.getOrDefault(emptyList())

    private val deviceLine = Regex("""^\s+(\w+): (.+?)(?: \(.*)?$""")
}

enum class Fit { Fits, Tight, WontFit }

fun fitFor(modelBytes: Long, extraBytes: Long, ctx: Int, totalRam: Long): Fit {
    val kv = ctx.toLong() * 64 * 1024
    val need = modelBytes + extraBytes + kv + 600L * 1024 * 1024
    return when {
        need < totalRam * 0.6 -> Fit.Fits
        need < totalRam * 0.85 -> Fit.Tight
        else -> Fit.WontFit
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    else -> "${bytes / 1024} KB"
}
