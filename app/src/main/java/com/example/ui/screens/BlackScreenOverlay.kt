package com.example.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.PureBlack
import com.example.ui.theme.SentinelRed
import com.example.ui.theme.SignalEmerald
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure black OLED battery & burn-in saver overlay in Arabic (RTL).
 *
 * - Dims screen brightness to minimum (0.01f) and restores the previous brightness on exit.
 * - Uses no SYSTEM_ALERT_WINDOW permission (100% Google Play compliant in-app overlay).
 * - Gently shifts the dim clock/indicator every 30 seconds to prevent OLED burn-in.
 * - Requires a deliberate horizontal Slide-to-Unlock gesture (right-to-left in RTL).
 */
@Composable
fun BlackScreenOverlay(
    isMonitoring: Boolean,
    isRecording: Boolean,
    onUnlock: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity

    BackHandler(enabled = true) { /* Deliberate slide-to-unlock prevents accidental waking */ }

    DisposableEffect(activity) {
        val window = activity?.window
        val originalBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE

        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = 0.01f
            window.attributes = lp
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = originalBrightness
                window.attributes = lp
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    var currentTime by remember { mutableStateOf(formatClockNow()) }
    var shiftStep by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (isActive) {
            currentTime = formatClockNow()
            delay(30_000L)
            shiftStep = (shiftStep + 1) % 4
        }
    }

    val driftY = when (shiftStep) {
        0 -> (-24).dp
        1 -> 0.dp
        2 -> 24.dp
        else -> 8.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 36.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = driftY)
                .alpha(0.36f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = currentTime,
                style = MaterialTheme.typography.displaySmall,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isRecording -> SentinelRed
                                isMonitoring -> SignalEmerald
                                else -> Color.Gray
                            }
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        when {
                            isRecording -> R.string.black_screen_recording
                            isMonitoring -> R.string.black_screen_monitoring
                            else -> R.string.black_screen_saver
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }

        SlideToUnlockBar(
            hintText = stringResource(R.string.black_screen_hint),
            onUnlocked = onUnlock,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .testTag("slide_to_unlock_bar")
        )
    }
}

@Composable
private fun SlideToUnlockBar(
    hintText: String,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbSize = 52.dp
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    BoxWithConstraints(
        modifier = modifier
            .height(60.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF0E1115))
            .border(1.dp, Color(0xFF222933), RoundedCornerShape(50))
            .padding(4.dp)
    ) {
        val maxOffsetPx = with(density) { (maxWidth - thumbSize).toPx().coerceAtLeast(1f) }
        var offsetX by remember { mutableFloatStateOf(0f) }

        Text(
            text = hintText,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = (0.48f * (1f - offsetX / maxOffsetPx)).coerceIn(0f, 0.48f)),
            modifier = Modifier.align(Alignment.Center)
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color(0xFF1E2631))
                .border(1.dp, SignalEmerald.copy(alpha = 0.5f), CircleShape)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        // In RTL, IntOffset(+x) moves left from the right start edge; dragging left gives negative delta
                        val directionalDelta = if (isRtl) -delta else delta
                        offsetX = (offsetX + directionalDelta).coerceIn(0f, maxOffsetPx)
                    },
                    onDragStopped = {
                        if (offsetX >= maxOffsetPx * 0.78f) {
                            onUnlocked()
                        } else {
                            offsetX = 0f
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.LockOpen,
                contentDescription = stringResource(R.string.black_screen_unlock_desc),
                tint = SignalEmerald.copy(alpha = 0.85f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

private fun formatClockNow(): String =
    SimpleDateFormat("HH:mm", Locale.US).format(Date())
