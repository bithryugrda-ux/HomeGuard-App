package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.VideoClip
import com.example.ui.AppDestination
import com.example.ui.MainViewModel
import com.example.ui.components.ConditionalBannerAd
import com.example.ui.screens.BlackScreenOverlay
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.HomeCameraScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.HomeGuardTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import com.example.util.AdManager

/**
 * Single-activity edge-to-edge host configured strictly for Arabic Right-to-Left (RTL) layout.
 */
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Enforce RTL layout direction at the Android View window level
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                HomeGuardTheme {
                    HomeGuardRoot(
                        activity = this,
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
        viewModel.refreshClipsAndStorage()
    }
}

@Composable
private fun HomeGuardRoot(
    activity: ComponentActivity,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val serviceState by viewModel.serviceState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val clips by viewModel.clips.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val toastMessage by viewModel.statusToast.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    var currentDestination by remember { mutableStateOf(AppDestination.CAMERA) }
    var initializedFromPrefs by remember { mutableStateOf(false) }
    var onboardingRevisit by remember { mutableStateOf(false) }
    var selectedClip by remember { mutableStateOf<VideoClip?>(null) }
    var blackScreenActive by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    val shareChooserTitle = stringResource(R.string.gallery_share_chooser)

    LaunchedEffect(settings.onboardingCompleted) {
        if (!initializedFromPrefs) {
            currentDestination = if (settings.onboardingCompleted) {
                AppDestination.CAMERA
            } else {
                AppDestination.ONBOARDING
            }
            initializedFromPrefs = true
        }
    }

    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    LaunchedEffect(serviceState.errorMessage) {
        serviceState.errorMessage?.let { err ->
            snackbarHostState.showSnackbar(err)
            viewModel.clearServiceError()
        }
    }

    val exitGalleryWithOptionalAd: (AppDestination) -> Unit = { target ->
        if (currentDestination == AppDestination.GALLERY && target == AppDestination.CAMERA) {
            AdManager.showGalleryExitInterstitialIfAllowed(
                activity = activity,
                isOnline = isOnline,
                isMonitoringOrRecording = serviceState.isMonitoringOrRecording,
                onDismissed = { currentDestination = target }
            )
        } else {
            currentDestination = target
        }
    }

    val shareClip: (VideoClip) -> Unit = { clip ->
        runCatching {
            val intent = viewModel.clipRepository.createShareIntent(clip)
            context.startActivity(Intent.createChooser(intent, shareChooserTitle))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (currentDestination) {
            AppDestination.ONBOARDING -> {
                OnboardingScreen(
                    permissions = permissions,
                    isRevisit = onboardingRevisit,
                    onRefreshPermissions = { viewModel.refreshPermissions() },
                    onOpenPrivacyPolicy = { showPrivacyDialog = true },
                    onContinue = {
                        viewModel.completeOnboarding()
                        onboardingRevisit = false
                        currentDestination = AppDestination.CAMERA
                    },
                    onBack = if (onboardingRevisit) {
                        {
                            onboardingRevisit = false
                            currentDestination = AppDestination.CAMERA
                        }
                    } else null
                )
            }

            AppDestination.PLAYER -> {
                val clip = selectedClip
                if (clip != null) {
                    VideoPlayerScreen(
                        clip = clip,
                        onShare = shareClip,
                        onDelete = { toDelete ->
                            viewModel.deleteClip(toDelete) {
                                selectedClip = null
                                currentDestination = AppDestination.GALLERY
                            }
                        },
                        onBack = {
                            selectedClip = null
                            currentDestination = AppDestination.GALLERY
                        }
                    )
                } else {
                    currentDestination = AppDestination.GALLERY
                }
            }

            AppDestination.CAMERA,
            AppDestination.GALLERY,
            AppDestination.SETTINGS -> {
                val showBannerSlot = currentDestination == AppDestination.CAMERA ||
                    currentDestination == AppDestination.GALLERY

                Scaffold(
                    containerColor = ObsidianBg,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        Column {
                            if (showBannerSlot) {
                                ConditionalBannerAd(
                                    isOnline = isOnline,
                                    isMonitoringOrRecording = serviceState.isMonitoringOrRecording
                                )
                            }
                            NavigationBar(
                                containerColor = SlateSurface
                            ) {
                                NavigationBarItem(
                                    selected = currentDestination == AppDestination.CAMERA,
                                    onClick = { exitGalleryWithOptionalAd(AppDestination.CAMERA) },
                                    icon = {
                                        Icon(
                                            imageVector = if (currentDestination == AppDestination.CAMERA) {
                                                Icons.Rounded.Videocam
                                            } else Icons.Outlined.Videocam,
                                            contentDescription = stringResource(R.string.nav_camera)
                                        )
                                    },
                                    label = { Text(stringResource(R.string.nav_camera)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = SignalEmerald,
                                        selectedTextColor = SignalEmerald,
                                        indicatorColor = SignalEmeraldContainer,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    ),
                                    modifier = Modifier.testTag("nav_camera")
                                )
                                NavigationBarItem(
                                    selected = currentDestination == AppDestination.GALLERY,
                                    onClick = {
                                        viewModel.refreshClipsAndStorage()
                                        currentDestination = AppDestination.GALLERY
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (currentDestination == AppDestination.GALLERY) {
                                                Icons.Rounded.VideoLibrary
                                            } else Icons.Outlined.VideoLibrary,
                                            contentDescription = stringResource(R.string.nav_gallery)
                                        )
                                    },
                                    label = { Text(stringResource(R.string.nav_gallery)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = SignalEmerald,
                                        selectedTextColor = SignalEmerald,
                                        indicatorColor = SignalEmeraldContainer,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    ),
                                    modifier = Modifier.testTag("nav_gallery")
                                )
                                NavigationBarItem(
                                    selected = currentDestination == AppDestination.SETTINGS,
                                    onClick = { exitGalleryWithOptionalAd(AppDestination.SETTINGS) },
                                    icon = {
                                        Icon(
                                            imageVector = if (currentDestination == AppDestination.SETTINGS) {
                                                Icons.Rounded.Settings
                                            } else Icons.Outlined.Settings,
                                            contentDescription = stringResource(R.string.nav_settings)
                                        )
                                    },
                                    label = { Text(stringResource(R.string.nav_settings)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = SignalEmerald,
                                        selectedTextColor = SignalEmerald,
                                        indicatorColor = SignalEmeraldContainer,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    ),
                                    modifier = Modifier.testTag("nav_settings")
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (currentDestination) {
                            AppDestination.CAMERA -> HomeCameraScreen(
                                settings = settings,
                                serviceState = serviceState,
                                storageStats = storageStats,
                                permissions = permissions,
                                isOnline = isOnline,
                                onStartMonitoring = { viewModel.startMonitoring(continuousImmediately = false) },
                                onStopMonitoring = { viewModel.stopMonitoring() },
                                onToggleManualRecording = { viewModel.toggleManualRecording() },
                                onToggleMotionTrigger = { viewModel.toggleMotionTrigger(it) },
                                onFlipCamera = { viewModel.flipCamera() },
                                onToggleTorch = { viewModel.toggleTorch() },
                                onEnterBlackScreen = { blackScreenActive = true },
                                onRefreshPermissions = { viewModel.refreshPermissions() },
                                onOpenPermissions = {
                                    onboardingRevisit = true
                                    currentDestination = AppDestination.ONBOARDING
                                }
                            )

                            AppDestination.GALLERY -> GalleryScreen(
                                clips = clips,
                                storageStats = storageStats,
                                onLoadThumbnail = { file -> viewModel.loadThumbnail(file) },
                                onPlayClip = { clip ->
                                    selectedClip = clip
                                    currentDestination = AppDestination.PLAYER
                                },
                                onShareClip = shareClip,
                                onDeleteClip = { viewModel.deleteClip(it) },
                                onRefresh = { viewModel.refreshClipsAndStorage() },
                                onRunLoopCleanup = { viewModel.runLoopCleanupNow() },
                                onExitGallery = { exitGalleryWithOptionalAd(AppDestination.CAMERA) }
                            )

                            AppDestination.SETTINGS -> SettingsScreen(
                                settings = settings,
                                storageStats = storageStats,
                                permissions = permissions,
                                onToggleMotion = { viewModel.toggleMotionTrigger(it) },
                                onSelectSensitivity = { viewModel.setMotionSensitivity(it) },
                                onToggleAudio = { viewModel.setRecordAudioEnabled(it) },
                                onSelectSegmentMinutes = { viewModel.setContinuousSegmentMinutes(it) },
                                onRunLoopCleanup = { viewModel.runLoopCleanupNow() },
                                onOpenPermissions = {
                                    onboardingRevisit = true
                                    currentDestination = AppDestination.ONBOARDING
                                },
                                onOpenPrivacyPolicy = { showPrivacyDialog = true },
                                onBack = { currentDestination = AppDestination.CAMERA }
                            )

                            else -> Unit
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = blackScreenActive,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            BlackScreenOverlay(
                isMonitoring = serviceState.isServiceRunning,
                isRecording = serviceState.isRecording,
                onUnlock = { blackScreenActive = false }
            )
        }
    }

    if (showPrivacyDialog) {
        val privacyUrl = stringResource(R.string.privacy_policy_url)
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = SlateSurface,
            title = {
                Text(
                    text = stringResource(R.string.privacy_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.privacy_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(privacyUrl)))
                        }
                        showPrivacyDialog = false
                    },
                    modifier = Modifier.testTag("open_external_privacy_button")
                ) {
                    Text(stringResource(R.string.privacy_dialog_open_web), color = SignalEmerald)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPrivacyDialog = false }) {
                    Text(stringResource(R.string.privacy_dialog_close), color = TextSecondary)
                }
            }
        )
    }
}
