package com.example.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.data.MotionSensitivity
import kotlin.math.abs

/**
 * Lightweight, zero-internet, on-device motion detector for CameraX [ImageAnalysis].
 *
 * Uses downsampled Y-plane (luminance) frame differencing with minimal CPU and heap usage
 * so older low-cost phones stay cool and responsive.
 */
class MotionDetector(
    private val sensitivityProvider: () -> MotionSensitivity,
    private val enabledProvider: () -> Boolean,
    private val onMotionScore: (Float) -> Unit,
    private val onMotionDetected: () -> Unit
) : ImageAnalysis.Analyzer {

    private var previousLuma: ByteArray? = null
    private var lastTriggerTimeMs = 0L
    private var lastScoreEmitMs = 0L
    private var lastAnalyzedMs = 0L
    private var consecutiveHits = 0

    override fun analyze(image: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            // Cap analysis to ~4 FPS to dramatically reduce CPU heat and battery drain
            if (now - lastAnalyzedMs < ANALYSIS_INTERVAL_MS) {
                return
            }
            lastAnalyzedMs = now

            if (!enabledProvider()) {
                previousLuma = null
                consecutiveHits = 0
                if (now - lastScoreEmitMs > SCORE_EMIT_INTERVAL_MS) {
                    lastScoreEmitMs = now
                    onMotionScore(0f)
                }
                return
            }

            val yPlane = image.planes.firstOrNull() ?: return
            val buffer = yPlane.buffer
            val rowStride = yPlane.rowStride
            val pixelStride = yPlane.pixelStride
            val width = image.width
            val height = image.height

            val sampledCols = (width + SAMPLE_STEP - 1) / SAMPLE_STEP
            val sampledRows = (height + SAMPLE_STEP - 1) / SAMPLE_STEP
            val sampleCount = sampledCols * sampledRows

            val prev = previousLuma
            val current = if (prev == null || prev.size != sampleCount) {
                ByteArray(sampleCount)
            } else {
                // Keep a reusable buffer strategy by comparing inline then copying
                null
            }

            val sensitivity = sensitivityProvider()
            var changedPixels = 0
            var idx = 0

            if (prev == null || prev.size != sampleCount) {
                val initial = current ?: ByteArray(sampleCount)
                for (y in 0 until height step SAMPLE_STEP) {
                    val rowOffset = y * rowStride
                    for (x in 0 until width step SAMPLE_STEP) {
                        val pos = rowOffset + x * pixelStride
                        if (pos < buffer.limit()) {
                            initial[idx] = buffer.get(pos)
                        }
                        idx++
                    }
                }
                previousLuma = initial
                return
            }

            for (y in 0 until height step SAMPLE_STEP) {
                val rowOffset = y * rowStride
                for (x in 0 until width step SAMPLE_STEP) {
                    val pos = rowOffset + x * pixelStride
                    if (pos < buffer.limit()) {
                        val luma = buffer.get(pos)
                        val diff = abs((luma.toInt() and 0xFF) - (prev[idx].toInt() and 0xFF))
                        if (diff >= sensitivity.pixelDeltaThreshold) {
                            changedPixels++
                        }
                        // Light temporal smoothing resists sudden exposure flicker on cheap cameras
                        prev[idx] = (((prev[idx].toInt() and 0xFF) * 3 + (luma.toInt() and 0xFF)) / 4).toByte()
                    }
                    idx++
                }
            }

            val changedRatio = if (sampleCount > 0) changedPixels.toFloat() / sampleCount else 0f
            val normalizedScore = (changedRatio / (sensitivity.changedRatioThreshold * 2.5f)).coerceIn(0f, 1f)

            if (now - lastScoreEmitMs >= SCORE_EMIT_INTERVAL_MS) {
                lastScoreEmitMs = now
                onMotionScore(normalizedScore)
            }

            if (changedRatio >= sensitivity.changedRatioThreshold) {
                consecutiveHits++
                if (consecutiveHits >= REQUIRED_CONSECUTIVE_HITS &&
                    now - lastTriggerTimeMs >= TRIGGER_COOLDOWN_MS
                ) {
                    lastTriggerTimeMs = now
                    consecutiveHits = 0
                    onMotionDetected()
                }
            } else {
                consecutiveHits = (consecutiveHits - 1).coerceAtLeast(0)
            }
        } finally {
            image.close()
        }
    }

    fun reset() {
        previousLuma = null
        consecutiveHits = 0
    }

    companion object {
        private const val SAMPLE_STEP = 8
        private const val ANALYSIS_INTERVAL_MS = 250L
        private const val SCORE_EMIT_INTERVAL_MS = 200L
        private const val REQUIRED_CONSECUTIVE_HITS = 2
        private const val TRIGGER_COOLDOWN_MS = 2_500L
    }
}
