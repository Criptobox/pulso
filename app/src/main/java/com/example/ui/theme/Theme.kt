package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PulsoDarkColorScheme = darkColorScheme(
    primary = BullEmerald,
    onPrimary = ObsidianBg,
    primaryContainer = BullEmeraldDim,
    onPrimaryContainer = BullEmeraldLight,
    secondary = AccentCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = AccentCyanDim,
    onSecondaryContainer = IceText,
    tertiary = AccentAmber,
    onTertiary = ObsidianBg,
    tertiaryContainer = AccentAmberDim,
    onTertiaryContainer = IceText,
    error = BearCrimson,
    onError = IceText,
    errorContainer = BearCrimsonDim,
    onErrorContainer = BearCrimsonLight,
    background = ObsidianBg,
    onBackground = IceText,
    surface = ObsidianSurface,
    onSurface = IceText,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = SlateText,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutline
)

private val PulsoShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun PulsoLabTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PulsoDarkColorScheme,
        typography = PulsoTypography,
        shapes = PulsoShapes,
        content = content
    )
}
