package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Snapshot of all runtime permissions relevant to legal security monitoring.
 */
data class PermissionSnapshot(
    val cameraGranted: Boolean = false,
    val microphoneGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val batteryUnrestricted: Boolean = false
) {
    val canStartMonitoring: Boolean get() = cameraGranted && notificationsGranted
}

object PermissionHelper {

    fun snapshot(context: Context): PermissionSnapshot {
        val camera = isGranted(context, Manifest.permission.CAMERA)
        val mic = isGranted(context, Manifest.permission.RECORD_AUDIO)
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val powerManager = context.getSystemService(PowerManager::class.java)
        val batteryFree = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false

        return PermissionSnapshot(
            cameraGranted = camera,
            microphoneGranted = mic,
            notificationsGranted = notifications,
            batteryUnrestricted = batteryFree
        )
    }

    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /**
     * Launch the standard Android system dialog asking the user to exempt
     * HomeGuard Cam from battery optimizations so monitoring stays alive reliably.
     * Falls back safely to the Battery Optimization list screen if blocked by OEM.
     */
    @SuppressLint("BatteryLife")
    fun createBatteryOptimizationIntent(context: Context): Intent {
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        return if (directIntent.resolveActivity(context.packageManager) != null) {
            directIntent
        } else {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
    }

    /** Open app details settings when user permanently denied a permission. */
    fun createAppSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
}
