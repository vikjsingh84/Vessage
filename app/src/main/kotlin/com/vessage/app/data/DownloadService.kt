package com.vessage.app.data

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import com.vessage.app.ongoingNotification
import com.vessage.app.partialWakeLock
import com.vessage.app.releaseIfHeld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private var ticker: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(2, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (wake == null) wake = partialWakeLock("vessage:download", 6 * 60 * 60 * 1000L)
        if (ticker == null) ticker = scope.launch {
            val nm = getSystemService(NotificationManager::class.java)
            while (isActive) {
                nm.notify(2, build())
                delay(1000)
            }
        }
        return START_NOT_STICKY
    }

    private fun build(): Notification {
        val total = Downloads.total.coerceAtLeast(1)
        val percent = (Downloads.done * 100 / total).toInt().coerceIn(0, 100)
        return ongoingNotification(
            CHANNEL, "Downloads",
            "Downloading ${Downloads.name?.substringAfterLast('/') ?: "model"}",
            "${formatBytes(Downloads.done)} of ${formatBytes(Downloads.total)}",
            percent,
        )
    }

    override fun onDestroy() {
        scope.cancel()
        wake.releaseIfHeld()
        wake = null
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "downloads"
    }
}
