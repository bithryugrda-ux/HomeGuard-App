package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.util.Log
import android.util.LruCache
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Offline-first local MP4 storage manager.
 *
 * Uses app-specific storage (`Movies/clips`) so ZERO broad storage permissions are needed
 * on any Android version while complying with Google Play storage policies.
 * Automatically deletes the oldest finalized clips whenever free storage falls below 500 MB.
 */
class ClipRepository(private val context: Context) {

    private val thumbnailCache = object : LruCache<String, Bitmap>(24) {}

    /** Directory where all MP4 security clips are saved. */
    fun getClipsDir(): File {
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(baseDir, CLIPS_FOLDER_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    /** Create a uniquely named output MP4 file for a new recording. */
    fun createOutputFile(trigger: ClipTrigger): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(getClipsDir(), "${trigger.filePrefix}_$stamp.mp4")
    }

    /** Compute live device storage stats and total clip usage. */
    suspend fun getStorageStats(thresholdBytes: Long = StorageStats.DEFAULT_LOOP_THRESHOLD_BYTES): StorageStats =
        withContext(Dispatchers.IO) {
            val dir = getClipsDir()
            val statFs = runCatching { StatFs(dir.absolutePath) }.getOrNull()
            val total = statFs?.totalBytes ?: 0L
            val free = statFs?.availableBytes ?: 0L
            val files = listFinalizedFiles(dir)
            val used = files.sumOf { it.length() }
            StorageStats(
                totalBytes = total,
                freeBytes = free,
                clipsUsedBytes = used,
                clipCount = files.size,
                thresholdBytes = thresholdBytes
            )
        }

    /**
     * Auto Loop-Recording Cleanup:
     * Deletes the oldest finalized MP4 clip(s) until free device storage is at least
     * [minFreeBytes] (default 500 MB) or no deletable clips remain.
     *
     * @param activeFilePath File currently being written by CameraX (never deleted).
     * @return Number of old clips deleted.
     */
    suspend fun enforceLoopStorageLimit(
        minFreeBytes: Long = StorageStats.DEFAULT_LOOP_THRESHOLD_BYTES,
        activeFilePath: String? = null
    ): Int = withContext(Dispatchers.IO) {
        val dir = getClipsDir()
        var deletedCount = 0
        val sortedOldestFirst = listFinalizedFiles(dir)
            .filter { it.absolutePath != activeFilePath }
            .sortedBy { it.lastModified() }

        for (file in sortedOldestFirst) {
            val freeBytes = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
            if (freeBytes >= minFreeBytes) break

            val key = file.absolutePath
            if (file.delete()) {
                thumbnailCache.remove(key)
                deletedCount++
                Log.i(TAG, "Auto-loop deleted oldest clip: ${file.name}")
            }
        }
        deletedCount
    }

    /** Scan and return all finalized clips, newest first. */
    suspend fun loadClips(): List<VideoClip> = withContext(Dispatchers.IO) {
        val files = listFinalizedFiles(getClipsDir()).sortedByDescending { it.lastModified() }
        files.mapNotNull { file ->
            if (file.length() < MIN_VALID_CLIP_BYTES) return@mapNotNull null
            val durationMs = extractDurationMs(file)
            VideoClip(
                file = file,
                name = file.name,
                trigger = ClipTrigger.fromFileName(file.name),
                durationMs = durationMs,
                sizeBytes = file.length(),
                timestampMs = file.lastModified()
            )
        }
    }

    /** Retrieve a cached or freshly decoded video frame thumbnail. */
    suspend fun loadThumbnail(file: File): Bitmap? = withContext(Dispatchers.IO) {
        val key = file.absolutePath
        thumbnailCache.get(key)?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        val bitmap = try {
            retriever.setDataSource(file.absolutePath)
            retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?.let { raw -> scaleDown(raw, 360) }
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail decode failed for ${file.name}: ${e.message}")
            null
        } finally {
            runCatching { retriever.release() }
        }
        if (bitmap != null) {
            thumbnailCache.put(key, bitmap)
        }
        bitmap
    }

    /** Delete a single clip safely. */
    suspend fun deleteClip(clip: VideoClip): Boolean = withContext(Dispatchers.IO) {
        thumbnailCache.remove(clip.file.absolutePath)
        clip.file.delete()
    }

    /** Build a secure zero-permission share Intent using FileProvider. */
    fun createShareIntent(clip: VideoClip): Intent {
        val authority = "${context.packageName}.fileprovider"
        val uri: Uri = FileProvider.getUriForFile(context, authority, clip.file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${context.getString(com.example.R.string.app_name)} - ${clip.formattedDate}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun listFinalizedFiles(dir: File): List<File> =
        dir.listFiles { f -> f.isFile && f.extension.equals("mp4", ignoreCase = true) }
            ?.toList()
            .orEmpty()

    private fun extractDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaleDown(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val height = (src.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, maxWidth, height, true)
        if (scaled != src) src.recycle()
        return scaled
    }

    companion object {
        private const val TAG = "ClipRepository"
        private const val CLIPS_FOLDER_NAME = "clips"
        private const val MIN_VALID_CLIP_BYTES = 1024L
    }
}
