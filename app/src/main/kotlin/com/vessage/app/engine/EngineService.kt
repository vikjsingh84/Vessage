package com.vessage.app.engine

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.vessage.app.ongoingNotification
import com.vessage.app.partialWakeLock
import com.vessage.app.releaseIfHeld

class EngineService : Service() {
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = ongoingNotification(CHANNEL, "Model engine", "Vessage", "Model engine is running")
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, notification)
        if (wake == null) wake = partialWakeLock("vessage:engine")
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        wake.releaseIfHeld()
        wake = null
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "engine"
    }
}
