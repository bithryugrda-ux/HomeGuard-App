package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.camera.MonitoringMode
import com.example.data.StorageStats
import com.example.data.formatBytesLocalized
import com.example.ui.theme.AmberWatch
import com.example.ui.theme.AmberWatchContainer
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.SentinelRed
import com.example.ui.theme.SentinelRedContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary

/**
 * High-contrast live monitoring status pill with pulsing dot when active.
 */
@Composable
fun StatusBadge(
    mode: MonitoringMode,
    isServiceRunning: Boolean,
    modifier: Modifier = Modifier
) {
    val labelRes = when {
        mode == MonitoringMode.RECORDING_MOTION -> R.string.status_rec_motion
        mode == MonitoringMode.RECORDING_CONTINUOUS -> R.string.status_rec_loop
        mode == MonitoringMode.RECORDING_MANUAL -> R.string.status_rec_manual
        isServiceRunning && mode == MonitoringMode.ARMED_MOTION -> R.string.status_armed
        isServiceRunning -> R.string.status_live
        else -> R.string.status_idle
    }

    val (dotColor, containerColor) = when {
        mode == MonitoringMode.RECORDING_MOTION ||
            mode == MonitoringMode.RECORDING_CONTINUOUS ||
            mode == MonitoringMode.RECORDING_MANUAL -> SentinelRed to SentinelRedContainer
        isServiceRunning && mode == MonitoringMode.ARMED_MOTION -> AmberWatch to AmberWatchContainer
        isServiceRunning -> SignalEmerald to SignalEmeraldContainer
        else -> TextSecondary to SlateElevated
    }

    val animatedBg by animateColorAsState(targetValue = containerColor, label = "badge_bg")
    val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Surface(
        modifier = modifier
            .border(1.dp, dotColor.copy(alpha = 0.45f), RoundedCornerShape(50)),
        shape = RoundedCornerShape(50),
        color = animatedBg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(if (isServiceRunning) pulseAlpha else 1f)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelMedium,
                color = dotColor
            )
        }
    }
}

/**
 * Compact horizontal bar displaying live on-device ImageAnalysis motion score.
 */
@Composable
fun MotionMeter(
    score: Float,
    armed: Boolean,
    modifier: Modifier = Modifier
) {
    val barColor = when {
        !armed -> TextSecondary.copy(alpha = 0.4f)
        score >= 0.40f -> SentinelRed
        score >= 0.18f -> AmberWatch
        else -> SignalEmerald
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    if (armed) R.string.home_motion_activity else R.string.home_motion_paused
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Text(
                text = if (armed) "${(score * 100).toInt()}%" else stringResource(R.string.home_motion_off),
                style = MaterialTheme.typography.labelMedium,
                color = barColor
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { if (armed) score.coerceIn(0f, 1f) else 0f },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = barColor,
            trackColor = SlateElevated,
            strokeCap = StrokeCap.Round
        )
    }
}

/**
 * Card summarizing local app storage and the 500 MB Auto Loop-Recording safety floor.
 */
@Composable
fun StorageHealthCard(
    stats: StorageStats,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val barColor = if (stats.isBelowThreshold) AmberWatch else SignalEmerald

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = SlateSurface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(barColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SdStorage,
                            contentDescription = stringResource(R.string.storage_icon_desc),
                            tint = barColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.storage_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(
                                R.string.storage_used_summary,
                                stats.clipCount,
                                formatBytesLocalized(context, stats.clipsUsedBytes)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                trailingAction?.invoke()
            }

            Spacer(modifier = Modifier.height(14.dp))

            LinearProgressIndicator(
                progress = { stats.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = barColor,
                trackColor = SlateElevated,
                strokeCap = StrokeCap.Round
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(
                        R.string.storage_free_value,
                        formatBytesLocalized(context, stats.freeBytes)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (stats.isBelowThreshold) AmberWatch else SignalEmerald
                )
                Text(
                    text = stringResource(R.string.storage_floor_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
fun InfoChip(
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(accentColor.copy(alpha = 0.14f))
            .border(0.75.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor
        )
    }
}
