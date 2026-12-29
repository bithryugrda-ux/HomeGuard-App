package com.example.camera

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.example.HomeGuardApp
import com.example.MainActivity
import com.example.R
import com.example.data.ClipRepository
import com.example.data.ClipTrigger
import com.example.data.StorageStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Legal, transparent Foreground Service for offline-first CameraX monitoring.
 *
 * - Always displays a persistent notification stating "Security monitoring is active"
 *   with a direct Stop button.
 * - Uses foregroundServiceType="camera|microphone" (only enables MICROPHONE at runtime
 *   when RECORD_AUDIO permission is granted and the user opted in).
 * - Implements [LifecycleOwner] so CameraX keeps capturing cleanly when the Activity is
 *   backgrounded or the screen turns off.
 * - Enforces auto loop-recording cleanup (< 500 MB free space).
 */
class SecurityCameraService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var clipRepository: ClipRepository
    private lateinit var analysisExecutor: ExecutorService

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var previewUseCase: Preview? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var motionDetector: MotionDetector? = null

    private var activeRecording: Recording? = null
    private var activeOutputPath: String? = null
    private var activeTrigger: ClipTrigger? = null
    private var isStoppingForRotation = false

    private var timerJob: Job? = null
    private var storageGuardJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var useFrontCamera = false
    private var recordAudio = false
    private var motionMode = true
    private var torchEnabled = false

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        clipRepository = ClipRepository(applicationContext)
        analysisExecutor = Executors.newSingleThreadExecutor()

        SecurityStateHolder.onPreviewProviderChanged = { provider ->
            serviceScope.launch(Dispatchers.Main.immediate) {
                previewUseCase?.setSurfaceProvider(provider)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoringAndSelf()
                return START_NOT_STICKY
            }
            ACTION_FLIP_CAMERA -> {
                useFrontCamera = !useFrontCamera
                torchEnabled = false
                SecurityStateHolder.update { it.copy(useFrontCamera = useFrontCamera, torchEnabled = false) }
                restartCameraPipeline()
                return START_STICKY
            }
            ACTION_TOGGLE_TORCH -> {
                toggleTorch()
                return START_STICKY
            }
            ACTION_START_MANUAL_CLIP -> {
                startClipRecording(ClipTrigger.MANUAL, durationLimitSec = 0)
                return START_STICKY
            }
            ACTION_STOP_ACTIVE_CLIP -> {
                stopActiveRecording(restartLoop = false)
                return START_STICKY
            }
            ACTION_UPDATE_MOTION -> {
                motionMode = intent.getBooleanExtra(EXTRA_MOTION_ENABLED, motionMode)
                SecurityStateHolder.currentMotionEnabled = motionMode
                if (!SecurityStateHolder.state.value.isRecording) {
                    val newMode = if (motionMode) MonitoringMode.ARMED_MOTION else MonitoringMode.IDLE
                    SecurityStateHolder.update {
                        it.copy(
                            mode = newMode,
                            statusMessageRes = if (motionMode) {
                                R.string.service_status_motion_armed
                            } else {
                                R.string.service_status_manual_ready
                            }
                        )
                    }
                    updateNotification(getString(R.string.notification_monitoring_active))
                }
                return START_STICKY
            }
            ACTION_START, null -> {
                useFrontCamera = intent?.getBooleanExtra(EXTRA_USE_FRONT_CAMERA, false) ?: false
                recordAudio = intent?.getBooleanExtra(EXTRA_RECORD_AUDIO, false) ?: false
                motionMode = intent?.getBooleanExtra(EXTRA_MOTION_ENABLED, true) ?: true
                val startContinuousImmediately = intent?.getBooleanExtra(EXTRA_START_CONTINUOUS, false) ?: false

                SecurityStateHolder.currentMotionEnabled = motionMode

                if (!hasCameraPermission()) {
                    SecurityStateHolder.update {
                        it.copy(
                            isServiceRunning = false,
                            errorMessage = getString(R.string.error_camera_permission_required)
                        )
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }

                // Promote to Foreground Service immediately with mandatory visible notification
                startForegroundSafely(includeAudio = recordAudio && hasAudioPermission())
                acquireWakeLock()

                SecurityStateHolder.update {
                    it.copy(
                        isServiceRunning = true,
                        mode = if (motionMode && !startContinuousImmediately) MonitoringMode.ARMED_MOTION else MonitoringMode.IDLE,
                        useFrontCamera = useFrontCamera,
                        audioRecordingActive = recordAudio && hasAudioPermission(),
                        errorMessage = null,
                        statusMessageRes = if (motionMode && !startContinuousImmediately) {
                            R.string.service_status_motion_armed
                        } else {
                            R.string.service_status_live_starting
                        }
                    )
                }

                startStorageGuardLoop()
                bindCameraX(autoStartContinuous = startContinuousImmediately)
                return START_STICKY
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopActiveRecording(restartLoop = false)
        timerJob?.cancel()
        storageGuardJob?.cancel()
        SecurityStateHolder.onPreviewProviderChanged = null
        runCatching { cameraProvider?.unbindAll() }
        releaseWakeLock()
        analysisExecutor.shutdown()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        serviceScope.cancel()
        SecurityStateHolder.update {
            it.copy(
                isServiceRunning = false,
                isRecording = false,
                mode = MonitoringMode.IDLE,
                motionScore = 0f,
                torchEnabled = false,
                recordingElapsedSec = 0,
                statusMessageRes = R.string.service_status_stopped
            )
        }
        super.onDestroy()
    }

    private fun startForegroundSafely(includeAudio: Boolean) {
        val notification = buildNotification(getString(R.string.notification_monitoring_active))
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            if (includeAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            type
        } else {
            0
        }

        try {
            ServiceCompat.startForeground(
                this,
                HomeGuardApp.NOTIFICATION_ID_MONITORING,
                notification,
                fgsType
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unable to start foreground service: ${e.message}", e)
            SecurityStateHolder.update {
                it.copy(
                    errorMessage = getString(
                        R.string.error_camera_service_start,
                        e.localizedMessage ?: getString(R.string.error_camera_generic)
                    )
                )
            }
            stopSelf()
        }
    }

    private fun buildNotification(subtitle: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, SecurityCameraService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, HomeGuardApp.CHANNEL_ID_MONITORING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_monitoring_title))
            .setContentText(subtitle)
            .setSubText(getString(R.string.notification_subtext_offline))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPendingIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.notification_action_stop),
                stopPendingIntent
            )
            .build()
    }

    private fun updateNotification(subtitle: String) {
        val manager = getSystemService(android.app.NotificationManager::class.java)
        manager?.notify(HomeGuardApp.NOTIFICATION_ID_MONITORING, buildNotification(subtitle))
    }

    private fun bindCameraX(autoStartContinuous: Boolean = false) {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                provider.unbindAll()

                val lensFacing = if (useFrontCamera) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                }
                val selector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()

                // Preview attaches cleanly when UI is visible, detaches safely when screen is off
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(SecurityStateHolder.previewSurfaceProvider)
                }
                previewUseCase = preview

                // Lightweight SD/HD video capture keeps old phones cool & maximizes storage efficiency
                val qualitySelector = QualitySelector.fromOrderedList(
                    listOf(Quality.HD, Quality.SD),
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                )
                val recorder = Recorder.Builder()
                    .setQualitySelector(qualitySelector)
                    .build()
                val capture = VideoCapture.withOutput(recorder)
                videoCapture = capture

                // Low-res ImageAnalysis for battery-friendly frame-difference motion detection
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(320, 240),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                val detector = MotionDetector(
                    sensitivityProvider = { SecurityStateHolder.currentSensitivity },
                    enabledProvider = {
                        SecurityStateHolder.currentMotionEnabled && activeRecording == null
                    },
                    onMotionScore = { score ->
                        SecurityStateHolder.update { it.copy(motionScore = score) }
                    },
                    onMotionDetected = {
                        serviceScope.launch(Dispatchers.Main.immediate) {
                            handleMotionTriggered()
                        }
                    }
                )
                analysis.setAnalyzer(analysisExecutor, detector)
                motionDetector = detector
                imageAnalysis = analysis

                val camera = provider.bindToLifecycle(this, selector, preview, capture, analysis)
                boundCamera = camera

                if (autoStartContinuous) {
                    val segmentSec = SecurityStateHolder.currentSegmentMinutes * 60
                    startClipRecording(ClipTrigger.CONTINUOUS, durationLimitSec = segmentSec)
                } else if (!motionMode) {
                    val segmentSec = SecurityStateHolder.currentSegmentMinutes * 60
                    startClipRecording(ClipTrigger.CONTINUOUS, durationLimitSec = segmentSec)
                }
            } catch (e: Exception) {
                Log.e(TAG, "CameraX bind failed: ${e.message}", e)
                SecurityStateHolder.update {
                    it.copy(
                        errorMessage = getString(
                            R.string.error_camera_unavailable,
                            e.localizedMessage ?: getString(R.string.error_camera_generic)
                        )
                    )
                }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun restartCameraPipeline() {
        val wasContinuous = activeTrigger == ClipTrigger.CONTINUOUS
        stopActiveRecording(restartLoop = false)
        motionDetector?.reset()
        bindCameraX(autoStartContinuous = wasContinuous)
    }

    private fun handleMotionTriggered() {
        if (activeRecording != null) return
        val now = System.currentTimeMillis()
        SecurityStateHolder.update {
            it.copy(
                lastMotionTimestampMs = now,
                motionEventsThisSession = it.motionEventsThisSession + 1
            )
        }
        startClipRecording(ClipTrigger.MOTION, durationLimitSec = MOTION_CLIP_DURATION_SEC)
    }

    private fun startClipRecording(trigger: ClipTrigger, durationLimitSec: Int) {
        val capture = videoCapture ?: return
        if (activeRecording != null) return

        serviceScope.launch {
            // Mandatory Auto Loop-Recording check before starting any new clip
            val deleted = clipRepository.enforceLoopStorageLimit(
                minFreeBytes = StorageStats.DEFAULT_LOOP_THRESHOLD_BYTES,
                activeFilePath = null
            )
            if (deleted > 0) {
                SecurityStateHolder.update {
                    it.copy(autoDeletedClipsCount = it.autoDeletedClipsCount + deleted)
                }
            }

            val outputFile = clipRepository.createOutputFile(trigger)
            activeOutputPath = outputFile.absolutePath
            activeTrigger = trigger

            val outputOptions = FileOutputOptions.Builder(outputFile).build()
            var pending = capture.output.prepareRecording(this@SecurityCameraService, outputOptions)

            if (recordAudio && hasAudioPermission()) {
                pending = pending.withAudioEnabled()
            }

            val newMode = when (trigger) {
                ClipTrigger.MOTION -> MonitoringMode.RECORDING_MOTION
                ClipTrigger.CONTINUOUS -> MonitoringMode.RECORDING_CONTINUOUS
                ClipTrigger.MANUAL -> MonitoringMode.RECORDING_MANUAL
            }

            SecurityStateHolder.update {
                it.copy(
                    isRecording = true,
                    mode = newMode,
                    activeTrigger = trigger,
                    recordingElapsedSec = 0,
                    targetClipDurationSec = durationLimitSec,
                    statusMessageRes = when (trigger) {
                        ClipTrigger.MOTION -> R.string.service_status_recording_motion
                        ClipTrigger.CONTINUOUS -> R.string.service_status_recording_loop
                        ClipTrigger.MANUAL -> R.string.service_status_recording_manual
                    }
                )
            }

            updateNotification(
                getString(R.string.notification_monitoring_recording, getString(trigger.labelRes))
            )

            try {
                activeRecording = pending.start(ContextCompat.getMainExecutor(this@SecurityCameraService)) { event ->
                    when (event) {
                        is VideoRecordEvent.Finalize -> {
                            timerJob?.cancel()
                            val savedFilePath = activeOutputPath
                            activeRecording = null
                            activeOutputPath = null
                            val prevTrigger = activeTrigger
                            activeTrigger = null

                            if (event.hasError()) {
                                Log.w(TAG, "Recording finalized with error ${event.error}: ${event.cause?.message}")
                                savedFilePath?.let { path ->
                                    val f = java.io.File(path)
                                    if (f.exists() && f.length() < 1024L) f.delete()
                                }
                            } else {
                                Log.i(TAG, "Saved MP4 clip: $savedFilePath")
                                SecurityStateHolder.update {
                                    it.copy(lastSavedClipTimestampMs = System.currentTimeMillis())
                                }
                            }

                            // Run loop cleanup after finalizing
                            serviceScope.launch {
                                val postDeleted = clipRepository.enforceLoopStorageLimit(
                                    minFreeBytes = StorageStats.DEFAULT_LOOP_THRESHOLD_BYTES,
                                    activeFilePath = null
                                )
                                if (postDeleted > 0) {
                                    SecurityStateHolder.update {
                                        it.copy(autoDeletedClipsCount = it.autoDeletedClipsCount + postDeleted)
                                    }
                                }
                            }

                            val shouldLoopNext = isStoppingForRotation && prevTrigger == ClipTrigger.CONTINUOUS
                            isStoppingForRotation = false

                            if (shouldLoopNext && SecurityStateHolder.state.value.isServiceRunning) {
                                val nextSegmentSec = SecurityStateHolder.currentSegmentMinutes * 60
                                startClipRecording(ClipTrigger.CONTINUOUS, durationLimitSec = nextSegmentSec)
                            } else {
                                val armed = SecurityStateHolder.currentMotionEnabled
                                SecurityStateHolder.update {
                                    it.copy(
                                        isRecording = false,
                                        activeTrigger = null,
                                        recordingElapsedSec = 0,
                                        mode = if (armed) MonitoringMode.ARMED_MOTION else MonitoringMode.IDLE,
                                        statusMessageRes = if (armed) {
                                            R.string.service_status_saved_armed
                                        } else {
                                            R.string.service_status_saved
                                        }
                                    )
                                }
                                if (SecurityStateHolder.state.value.isServiceRunning) {
                                    updateNotification(getString(R.string.notification_monitoring_active))
                                }
                            }
                        }
                    }
                }
                startClipTimer(durationLimitSec, trigger)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start recording: ${e.message}", e)
                activeRecording = null
                activeOutputPath = null
                activeTrigger = null
                SecurityStateHolder.update {
                    it.copy(
                        isRecording = false,
                        errorMessage = getString(
                            R.string.error_recording_start,
                            e.localizedMessage ?: getString(R.string.error_camera_generic)
                        )
                    )
                }
            }
        }
    }

    private fun startClipTimer(limitSec: Int, trigger: ClipTrigger) {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            var elapsed = 0
            while (isActive && activeRecording != null) {
                delay(1000L)
                elapsed++
                SecurityStateHolder.update { it.copy(recordingElapsedSec = elapsed) }
                if (limitSec > 0 && elapsed >= limitSec) {
                    stopActiveRecording(restartLoop = trigger == ClipTrigger.CONTINUOUS)
                    break
                }
            }
        }
    }

    private fun stopActiveRecording(restartLoop: Boolean) {
        timerJob?.cancel()
        isStoppingForRotation = restartLoop
        val rec = activeRecording
        if (rec != null) {
            runCatching { rec.stop() }
        } else {
            isStoppingForRotation = false
        }
    }

    private fun startStorageGuardLoop() {
        storageGuardJob?.cancel()
        storageGuardJob = serviceScope.launch {
            while (isActive) {
                delay(STORAGE_CHECK_INTERVAL_MS)
                val deleted = clipRepository.enforceLoopStorageLimit(
                    minFreeBytes = StorageStats.DEFAULT_LOOP_THRESHOLD_BYTES,
                    activeFilePath = activeOutputPath
                )
                if (deleted > 0) {
                    SecurityStateHolder.update {
                        it.copy(autoDeletedClipsCount = it.autoDeletedClipsCount + deleted)
                    }
                }
            }
        }
    }

    private fun toggleTorch() {
        val cam = boundCamera ?: return
        if (!cam.cameraInfo.hasFlashUnit() || useFrontCamera) return
        torchEnabled = !torchEnabled
        cam.cameraControl.enableTorch(torchEnabled)
        SecurityStateHolder.update { it.copy(torchEnabled = torchEnabled) }
    }

    private fun stopMonitoringAndSelf() {
        stopActiveRecording(restartLoop = false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "HomeGuardCam::MonitoringWakeLock"
        ).apply {
            setReferenceCounted(false)
            // Acquire for up to 12 hours per session; automatically re-acquires on restart
            acquire(12L * 60L * 60L * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val TAG = "SecurityCameraService"
        private const val MOTION_CLIP_DURATION_SEC = 30
        private const val STORAGE_CHECK_INTERVAL_MS = 15_000L

        const val ACTION_START = "com.example.action.START_MONITORING"
        const val ACTION_STOP = "com.example.action.STOP_MONITORING"
        const val ACTION_FLIP_CAMERA = "com.example.action.FLIP_CAMERA"
        const val ACTION_TOGGLE_TORCH = "com.example.action.TOGGLE_TORCH"
        const val ACTION_START_MANUAL_CLIP = "com.example.action.START_MANUAL_CLIP"
        const val ACTION_STOP_ACTIVE_CLIP = "com.example.action.STOP_ACTIVE_CLIP"
        const val ACTION_UPDATE_MOTION = "com.example.action.UPDATE_MOTION"

        const val EXTRA_USE_FRONT_CAMERA = "extra_use_front_camera"
        const val EXTRA_RECORD_AUDIO = "extra_record_audio"
        const val EXTRA_MOTION_ENABLED = "extra_motion_enabled"
        const val EXTRA_START_CONTINUOUS = "extra_start_continuous"

        fun start(
            context: Context,
            useFrontCamera: Boolean,
            recordAudio: Boolean,
            motionEnabled: Boolean,
            startContinuousImmediately: Boolean = false
        ) {
            val intent = Intent(context, SecurityCameraService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_USE_FRONT_CAMERA, useFrontCamera)
                putExtra(EXTRA_RECORD_AUDIO, recordAudio)
                putExtra(EXTRA_MOTION_ENABLED, motionEnabled)
                putExtra(EXTRA_START_CONTINUOUS, startContinuousImmediately)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, SecurityCameraService::class.java).apply {
                this.action = action
            }
            context.startService(intent)
        }

        fun updateMotionMode(context: Context, enabled: Boolean) {
            val intent = Intent(context, SecurityCameraService::class.java).apply {
                action = ACTION_UPDATE_MOTION
                putExtra(EXTRA_MOTION_ENABLED, enabled)
            }
            context.startService(intent)
        }
    }
}
