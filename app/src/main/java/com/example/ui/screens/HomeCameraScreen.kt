package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.camera.SecurityServiceState
import com.example.camera.SecurityStateHolder
import com.example.data.AppSettings
import com.example.data.StorageStats
import com.example.data.formatDuration
import com.example.ui.components.InfoChip
import com.example.ui.components.MotionMeter
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWatch
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SentinelRed
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary
import com.example.util.PermissionSnapshot

/**
 * Primary Monitor screen in Arabic (RTL) with live CameraX preview,
 * prominent front/rear camera selector button, motion meter, Start/Stop Monitoring,
 * manual recording, and OLED Black Screen Mode button.
 */
@Composable
fun HomeCameraScreen(
    settings: AppSettings,
    serviceState: SecurityServiceState,
    storageStats: StorageStats,
    permissions: PermissionSnapshot,
    isOnline: Boolean,
    onStartMonitoring: () -> Unit,
    onStopMonitoring: () -> Unit,
    onToggleManualRecording: () -> Unit,
    onToggleMotionTrigger: (Boolean) -> Unit,
    onFlipCamera: () -> Unit,
    onToggleTorch: () -> Unit,
    onEnterBlackScreen: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val isPreview = LocalInspectionMode.current

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        onRefreshPermissions()
        if (granted) onStartMonitoring()
    }

    DisposableEffect(Unit) {
        onDispose {
            SecurityStateHolder.attachPreview(null)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Top bar with brand & offline status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SignalEmerald.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = stringResource(R.string.home_logo_desc),
                            tint = SignalEmerald,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!isOnline) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiOff,
                                    contentDescription = stringResource(R.string.home_offline_desc),
                                    tint = SignalEmerald,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = stringResource(
                                    if (isOnline) R.string.home_storage_online else R.string.home_storage_offline,
                                    storageStats.freeMb
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (storageStats.isBelowThreshold) AmberWatch else TextSecondary
                            )
                        }
                    }
                }

                StatusBadge(
                    mode = serviceState.mode,
                    isServiceRunning = serviceState.isServiceRunning
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Viewfinder card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(330.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black)
                    .border(
                        width = if (serviceState.isRecording) 2.dp else 1.dp,
                        color = when {
                            serviceState.isRecording -> SentinelRed.copy(alpha = 0.85f)
                            serviceState.isServiceRunning -> SignalEmerald.copy(alpha = 0.55f)
                            else -> BorderSubtle
                        },
                        shape = RoundedCornerShape(24.dp)
                    )
            ) {
                if (!isPreview && serviceState.isServiceRunning && permissions.cameraGranted) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                                SecurityStateHolder.attachPreview(surfaceProvider)
                            }
                        },
                        update = { view ->
                            SecurityStateHolder.attachPreview(view.surfaceProvider)
                        }
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(SlateElevated.copy(alpha = 0.7f), Color(0xFF07090C))
                                )
                            )
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(SignalEmerald.copy(alpha = 0.12f))
                                .border(1.dp, SignalEmerald.copy(alpha = 0.35f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (permissions.cameraGranted) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                contentDescription = stringResource(R.string.home_standby_title),
                                tint = if (permissions.cameraGranted) SignalEmerald else AmberWatch,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(
                                if (permissions.cameraGranted) R.string.home_standby_title else R.string.home_no_cam_title
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                if (permissions.cameraGranted) R.string.home_standby_desc else R.string.home_no_cam_desc
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        if (!permissions.cameraGranted) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = onOpenPermissions,
                                modifier = Modifier.testTag("open_permissions_button")
                            ) {
                                Text(stringResource(R.string.home_review_permissions))
                            }
                        }
                    }
                }

                // Top viewfinder overlay controls (Active Lens + Torch + Quick Switch)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (serviceState.isRecording) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = SentinelRed.copy(alpha = 0.92f)
                        ) {
                            Text(
                                text = buildString {
                                    append("● ")
                                    append(formatDuration(serviceState.recordingElapsedSec * 1000L))
                                    if (serviceState.targetClipDurationSec > 0) {
                                        append(" / ")
                                        append(formatDuration(serviceState.targetClipDurationSec * 1000L))
                                    }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    } else {
                        InfoChip(
                            label = stringResource(
                                if (settings.useFrontCamera) R.string.home_lens_front else R.string.home_lens_rear
                            ),
                            accentColor = SignalEmerald
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!settings.useFrontCamera && serviceState.isServiceRunning) {
                            IconButton(
                                onClick = onToggleTorch,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f))
                                    .testTag("toggle_torch_button")
                            ) {
                                Icon(
                                    imageVector = if (serviceState.torchEnabled) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                    contentDescription = stringResource(R.string.home_torch_desc),
                                    tint = if (serviceState.torchEnabled) AmberWatch else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onFlipCamera,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.5f))
                                .testTag("flip_camera_overlay_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = stringResource(R.string.home_flip_camera_desc),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Bottom status strip inside viewfinder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(serviceState.statusMessageRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                    if (serviceState.motionEventsThisSession > 0) {
                        Text(
                            text = stringResource(R.string.home_events_count, serviceState.motionEventsThisSession),
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWatch
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Primary Action Row: Start/Stop Monitoring + Black Screen Mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (serviceState.isServiceRunning) {
                            onStopMonitoring()
                        } else if (permissions.cameraGranted) {
                            onStartMonitoring()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier
                        .weight(1.25f)
                        .height(56.dp)
                        .testTag("start_stop_monitoring_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (serviceState.isServiceRunning) SentinelRed else SignalEmerald,
                        contentColor = if (serviceState.isServiceRunning) Color.White else ObsidianBg
                    )
                ) {
                    Icon(
                        imageVector = if (serviceState.isServiceRunning) Icons.Rounded.Stop else Icons.Rounded.Videocam,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (serviceState.isServiceRunning) R.string.action_stop_monitoring
                            else R.string.action_start_monitoring
                        ),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onEnterBlackScreen,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("black_screen_mode_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DarkMode,
                        contentDescription = null,
                        tint = SignalEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_black_screen),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Secondary Row: Explicit Front/Rear Camera Switcher + Manual Record Clip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onFlipCamera,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("flip_camera_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cameraswitch,
                        contentDescription = stringResource(R.string.home_flip_camera_desc),
                        tint = SignalEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (settings.useFrontCamera) R.string.home_switch_to_rear
                            else R.string.home_switch_to_front
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (permissions.cameraGranted) {
                            onToggleManualRecording()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier
                        .weight(1.1f)
                        .height(48.dp)
                        .testTag("manual_record_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = if (serviceState.isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                        contentDescription = null,
                        tint = SentinelRed,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (serviceState.isRecording) R.string.action_stop_clip else R.string.action_record_now
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Smart Motion Trigger card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp),
                color = SlateSurface
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (settings.motionTriggerEnabled) AmberWatch.copy(alpha = 0.14f)
                                        else SlateElevated
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sensors,
                                    contentDescription = stringResource(R.string.home_motion_title),
                                    tint = if (settings.motionTriggerEnabled) AmberWatch else TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.home_motion_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(
                                        R.string.home_motion_subtitle,
                                        stringResource(settings.motionSensitivity.labelRes)
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                        Switch(
                            checked = settings.motionTriggerEnabled,
                            onCheckedChange = onToggleMotionTrigger,
                            modifier = Modifier.testTag("motion_trigger_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianBg,
                                checkedTrackColor = SignalEmerald
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    MotionMeter(
                        score = serviceState.motionScore,
                        armed = serviceState.isServiceRunning && settings.motionTriggerEnabled
                    )
                }
            }

            AnimatedVisibility(visible = serviceState.autoDeletedClipsCount > 0) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .border(1.dp, AmberWatch.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                    shape = RoundedCornerShape(14.dp),
                    color = AmberWatch.copy(alpha = 0.10f)
                ) {
                    Text(
                        text = stringResource(
                            R.string.home_auto_deleted_notice,
                            serviceState.autoDeletedClipsCount
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AmberWatch,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
