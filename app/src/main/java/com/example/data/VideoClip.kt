package com.example.data

import android.content.Context
import androidx.annotation.StringRes
import com.example.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ClipTrigger(
    @StringRes val labelRes: Int,
    val filePrefix: String
) {
    MOTION(R.string.trigger_motion, "MOTION"),
    MANUAL(R.string.trigger_manual, "MANUAL"),
    CONTINUOUS(R.string.trigger_continuous, "LOOP");

    companion object {
        fun fromFileName(name: String): ClipTrigger = when {
            name.startsWith("MOTION_") -> MOTION
            name.startsWith("MANUAL_") -> MANUAL
            else -> CONTINUOUS
        }
    }
}

/**
 * Represents a single locally stored MP4 recording.
 */
data class VideoClip(
    val file: File,
    val name: String,
    val trigger: ClipTrigger,
    val durationMs: Long,
    val sizeBytes: Long,
    val timestampMs: Long
) {
    val formattedDuration: String get() = formatDuration(durationMs)
    val formattedDate: String
        get() = SimpleDateFormat("d MMM، HH:mm:ss", Locale("ar")).format(Date(timestampMs))

    fun formattedSize(context: Context): String = formatBytesLocalized(context, sizeBytes)
}

data class StorageStats(
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val clipsUsedBytes: Long = 0L,
    val clipCount: Int = 0,
    val thresholdBytes: Long = DEFAULT_LOOP_THRESHOLD_BYTES
) {
    val isBelowThreshold: Boolean get() = freeBytes in 1 until thresholdBytes
    val freeMb: Long get() = freeBytes / (1024L * 1024L)
    val usedMb: Long get() = clipsUsedBytes / (1024L * 1024L)
    val usedFraction: Float
        get() = if (totalBytes > 0L) ((totalBytes - freeBytes).toFloat() / totalBytes).coerceIn(0f, 1f) else 0f

    companion object {
        const val DEFAULT_LOOP_THRESHOLD_BYTES = 500L * 1024L * 1024L // 500 MB auto-loop trigger
    }
}

fun formatBytesLocalized(context: Context, bytes: Long): String {
    if (bytes < 1024L) return context.getString(R.string.storage_unit_bytes, bytes)
    val kb = bytes / 1024.0
    if (kb < 1024.0) return context.getString(R.string.storage_unit_kb, kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return context.getString(R.string.storage_unit_mb, mb)
    return context.getString(R.string.storage_unit_gb, mb / 1024.0)
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
