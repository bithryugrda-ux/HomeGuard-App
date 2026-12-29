package com.example.data

import androidx.annotation.StringRes
import com.example.R

/**
 * User-configurable offline preferences stored in Jetpack DataStore.
 */
enum class MotionSensitivity(
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    /** Mean pixel luminance delta threshold (0-255 scale) */
    val pixelDeltaThreshold: Int,
    /** Percentage of sampled pixels that must change to trigger recording */
    val changedRatioThreshold: Float
) {
    LOW(
        labelRes = R.string.sensitivity_low,
        descriptionRes = R.string.sensitivity_low_desc,
        pixelDeltaThreshold = 34,
        changedRatioThreshold = 0.08f
    ),
    MEDIUM(
        labelRes = R.string.sensitivity_medium,
        descriptionRes = R.string.sensitivity_medium_desc,
        pixelDeltaThreshold = 24,
        changedRatioThreshold = 0.045f
    ),
    HIGH(
        labelRes = R.string.sensitivity_high,
        descriptionRes = R.string.sensitivity_high_desc,
        pixelDeltaThreshold = 16,
        changedRatioThreshold = 0.022f
    )
}

data class AppSettings(
    val onboardingCompleted: Boolean = false,
    val motionTriggerEnabled: Boolean = true,
    val motionSensitivity: MotionSensitivity = MotionSensitivity.MEDIUM,
    val recordAudioEnabled: Boolean = false,
    val useFrontCamera: Boolean = false,
    val loopThresholdMb: Int = 500,
    val continuousSegmentMinutes: Int = 3
)
