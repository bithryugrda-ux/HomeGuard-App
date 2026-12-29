package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

/**
 * Application entry point for HomeGuard Cam.
 * Creates the mandatory visible foreground service notification channel.
 * Google Mobile Ads is initialized lazily only when online and not recording.
 */
class HomeGuardApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createMonitoringNotificationChannel()
    }

    private fun createMonitoringNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID_MONITORING,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_description)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID_MONITORING = "homeguard_monitoring_channel"
        const val NOTIFICATION_ID_MONITORING = 1001
    }
}
