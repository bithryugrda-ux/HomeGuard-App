package com.example.camera

import androidx.annotation.StringRes
import androidx.camera.core.Preview
import com.example.R
import com.example.data.ClipTrigger
import com.example.data.MotionSensitivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class MonitoringMode {
    IDLE,
    ARMED_MOTION,
    RECORDING_MOTION,
    RECORDING_CONTINUOUS,
    RECORDING_MANUAL
}

data class SecurityServiceState(
    val isServiceRunning: Boolean = false,
    val mode: MonitoringMode = MonitoringMode.IDLE,
    val isRecording: Boolean = false,
    val activeTrigger: ClipTrigger? = null,
    val recordingElapsedSec: Int = 0,
    val targetClipDurationSec: Int = 30,
    val motionScore: Float = 0f,
    val lastMotionTimestampMs: Long = 0L,
    val motionEventsThisSession: Int = 0,
    val autoDeletedClipsCount: Int = 0,
    val useFrontCamera: Boolean = false,
    val torchEnabled: Boolean = false,
    val audioRecordingActive: Boolean = false,
    @StringRes val statusMessageRes: Int = R.string.service_status_ready,
    val errorMessage: String? = null,
    val lastSavedClipTimestampMs: Long = 0L
) {
    val isMonitoringOrRecording: Boolean
        get() = isServiceRunning || isRecording
}

/**
 * In-process reactive state bridge between [SecurityCameraService] and Jetpack Compose UI.
 * Avoids complex IPC binding while remaining 100% lifecycle-safe.
 */
object SecurityStateHolder {
    private val _state = MutableStateFlow(SecurityServiceState())
    val state: StateFlow<SecurityServiceState> = _state.asStateFlow()

    @Volatile
    var previewSurfaceProvider: Preview.SurfaceProvider? = null

    @Volatile
    var onPreviewProviderChanged: ((Preview.SurfaceProvider?) -> Unit)? = null

    // Live configuration read directly by the running service without restarting it
    @Volatile
    var currentMotionEnabled: Boolean = true

    @Volatile
    var currentSensitivity: MotionSensitivity = MotionSensitivity.MEDIUM

    @Volatile
    var currentSegmentMinutes: Int = 3

    fun attachPreview(provider: Preview.SurfaceProvider?) {
        previewSurfaceProvider = provider
        onPreviewProviderChanged?.invoke(provider)
    }

    fun update(transform: (SecurityServiceState) -> SecurityServiceState) {
        _state.update(transform)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun reset() {
        _state.value = SecurityServiceState()
    }
}
