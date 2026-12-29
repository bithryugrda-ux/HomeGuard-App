package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.camera.SecurityCameraService
import com.example.camera.SecurityServiceState
import com.example.camera.SecurityStateHolder
import com.example.data.AppSettings
import com.example.data.ClipRepository
import com.example.data.MotionSensitivity
import com.example.data.SettingsRepository
import com.example.data.StorageStats
import com.example.data.VideoClip
import com.example.util.AdManager
import com.example.util.NetworkMonitor
import com.example.util.PermissionHelper
import com.example.util.PermissionSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/**
 * Navigation destinations for the app's single-activity Compose shell.
 */
enum class AppDestination {
    ONBOARDING,
    CAMERA,
    GALLERY,
    SETTINGS,
    PLAYER
}

/**
 * Central MVVM ViewModel coordinating offline preferences, local MP4 clips,
 * foreground service state, connectivity status, and permission snapshots.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)
    val clipRepository = ClipRepository(application)
    private val networkMonitor = NetworkMonitor(application)

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AppSettings()
        )

    val serviceState: StateFlow<SecurityServiceState> = SecurityStateHolder.state

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = false
        )

    private val _permissions = MutableStateFlow(PermissionHelper.snapshot(application))
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    private val _clips = MutableStateFlow<List<VideoClip>>(emptyList())
    val clips: StateFlow<List<VideoClip>> = _clips.asStateFlow()

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _isLoadingClips = MutableStateFlow(false)
    val isLoadingClips: StateFlow<Boolean> = _isLoadingClips.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    init {
        refreshClipsAndStorage()

        // Keep SecurityStateHolder live config synced with DataStore preferences
        viewModelScope.launch {
            settings.collect { prefs ->
                SecurityStateHolder.currentMotionEnabled = prefs.motionTriggerEnabled
                SecurityStateHolder.currentSensitivity = prefs.motionSensitivity
                SecurityStateHolder.currentSegmentMinutes = prefs.continuousSegmentMinutes
            }
        }

        // Refresh gallery automatically whenever the foreground service saves a new clip
        viewModelScope.launch {
            var lastSeen = 0L
            serviceState.collect { state ->
                if (state.lastSavedClipTimestampMs > lastSeen) {
                    lastSeen = state.lastSavedClipTimestampMs
                    refreshClipsAndStorage()
                }
            }
        }

        // Preload optional interstitial ONLY after onboarding when online and NOT monitoring/recording
        viewModelScope.launch {
            isOnline.collect { online ->
                if (online &&
                    settings.value.onboardingCompleted &&
                    !serviceState.value.isMonitoringOrRecording
                ) {
                    AdManager.preloadInterstitial(
                        context = getApplication(),
                        isOnline = true,
                        isMonitoringOrRecording = false
                    )
                }
            }
        }
    }

    fun refreshPermissions() {
        _permissions.value = PermissionHelper.snapshot(getApplication())
    }

    fun refreshClipsAndStorage() {
        viewModelScope.launch {
            _isLoadingClips.value = true
            _clips.value = clipRepository.loadClips()
            _storageStats.value = clipRepository.getStorageStats()
            _isLoadingClips.value = false
        }
    }

    suspend fun loadThumbnail(file: File): Bitmap? = clipRepository.loadThumbnail(file)

    fun completeOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingCompleted(true)
        }
    }

    fun toggleMotionTrigger(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setMotionTriggerEnabled(enabled)
            SecurityStateHolder.currentMotionEnabled = enabled
            if (serviceState.value.isServiceRunning) {
                SecurityCameraService.updateMotionMode(getApplication(), enabled)
            }
        }
    }

    fun setMotionSensitivity(sensitivity: MotionSensitivity) {
        viewModelScope.launch {
            settingsRepository.setMotionSensitivity(sensitivity)
            SecurityStateHolder.currentSensitivity = sensitivity
        }
    }

    fun setRecordAudioEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setRecordAudioEnabled(enabled)
        }
    }

    fun setContinuousSegmentMinutes(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.setContinuousSegmentMinutes(minutes)
            SecurityStateHolder.currentSegmentMinutes = minutes
        }
    }

    fun startMonitoring(continuousImmediately: Boolean = false) {
        refreshPermissions()
        val snap = _permissions.value
        if (!snap.cameraGranted) {
            _statusToast.value = getApplication<Application>().getString(R.string.error_camera_permission_required)
            return
        }
        val prefs = settings.value
        val allowAudio = prefs.recordAudioEnabled && snap.microphoneGranted
        SecurityCameraService.start(
            context = getApplication(),
            useFrontCamera = prefs.useFrontCamera,
            recordAudio = allowAudio,
            motionEnabled = if (continuousImmediately) false else prefs.motionTriggerEnabled,
            startContinuousImmediately = continuousImmediately
        )
    }

    fun stopMonitoring() {
        SecurityCameraService.sendAction(getApplication(), SecurityCameraService.ACTION_STOP)
    }

    fun flipCamera() {
        val nextFront = !settings.value.useFrontCamera
        viewModelScope.launch {
            settingsRepository.setUseFrontCamera(nextFront)
        }
        if (serviceState.value.isServiceRunning) {
            SecurityCameraService.sendAction(getApplication(), SecurityCameraService.ACTION_FLIP_CAMERA)
        }
    }

    fun toggleTorch() {
        if (serviceState.value.isServiceRunning) {
            SecurityCameraService.sendAction(getApplication(), SecurityCameraService.ACTION_TOGGLE_TORCH)
        }
    }

    fun toggleManualRecording() {
        val state = serviceState.value
        if (!state.isServiceRunning) {
            startMonitoring(continuousImmediately = true)
        } else if (state.isRecording) {
            SecurityCameraService.sendAction(getApplication(), SecurityCameraService.ACTION_STOP_ACTIVE_CLIP)
        } else {
            SecurityCameraService.sendAction(getApplication(), SecurityCameraService.ACTION_START_MANUAL_CLIP)
        }
    }

    fun deleteClip(clip: VideoClip, onDeleted: (() -> Unit)? = null) {
        viewModelScope.launch {
            val ok = clipRepository.deleteClip(clip)
            if (ok) {
                refreshClipsAndStorage()
                _statusToast.value = getApplication<Application>().getString(R.string.toast_clip_deleted)
                onDeleted?.invoke()
            } else {
                _statusToast.value = getApplication<Application>().getString(R.string.error_delete_clip)
            }
        }
    }

    fun runLoopCleanupNow() {
        viewModelScope.launch {
            val deleted = clipRepository.enforceLoopStorageLimit(StorageStats.DEFAULT_LOOP_THRESHOLD_BYTES)
            refreshClipsAndStorage()
            _statusToast.value = if (deleted > 0) {
                getApplication<Application>().getString(R.string.toast_cleanup_freed, deleted)
            } else {
                getApplication<Application>().getString(R.string.toast_storage_healthy)
            }
        }
    }

    fun clearToast() {
        _statusToast.value = null
    }

    fun clearServiceError() {
        SecurityStateHolder.clearError()
    }
}
