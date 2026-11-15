package com.vessage.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.PowerManager

fun Service.ongoingNotification(channel: String, channelName: String, title: String, text: String, progress: Int? = null): Notification {
    getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_LOW))
    val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    return Notification.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle(title)
        .setContentText(text)
        .setContentIntent(open)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .apply { if (progress != null) setProgress(100, progress, false) }
        .build()
}

fun Service.partialWakeLock(tag: String, timeoutMs: Long? = null): PowerManager.WakeLock =
    getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag)
        .apply { if (timeoutMs != null) acquire(timeoutMs) else acquire() }

fun PowerManager.WakeLock?.releaseIfHeld() {
    if (this?.isHeld == true) release()
}
