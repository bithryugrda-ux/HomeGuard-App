package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SentinelDarkColorScheme = darkColorScheme(
    primary = SignalEmerald,
    onPrimary = ObsidianBg,
    primaryContainer = SignalEmeraldContainer,
    onPrimaryContainer = SignalEmerald,
    secondary = AmberWatch,
    onSecondary = ObsidianBg,
    secondaryContainer = AmberWatchContainer,
    onSecondaryContainer = AmberWatch,
    error = SentinelRed,
    onError = TextPrimary,
    errorContainer = SentinelRedContainer,
    onErrorContainer = SentinelRed,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    outlineVariant = SlateElevated
)

val HomeGuardShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HomeGuardTheme(
    content: @Composable () -> Unit
) {
    // Intentionally locked to OLED Sentinel Dark for low-power security camera operation
    MaterialTheme(
        colorScheme = SentinelDarkColorScheme,
        typography = HomeGuardTypography,
        shapes = HomeGuardShapes,
        content = content
    )
}
