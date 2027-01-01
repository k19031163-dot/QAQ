package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val NightColorScheme = darkColorScheme(
    primary = MoonYellow,
    onPrimary = NightOnAccent,
    primaryContainer = MoonYellowContainer,
    onPrimaryContainer = MoonYellow,
    secondary = MoonYellow,
    onSecondary = NightOnAccent,
    secondaryContainer = NightSurfaceElevated,
    onSecondaryContainer = WarmTextPrimary,
    tertiary = WarmTextSecondary,
    onTertiary = NightBackground,
    background = NightBackground,
    onBackground = WarmTextPrimary,
    surface = NightSurface,
    onSurface = WarmTextPrimary,
    surfaceVariant = NightSurfaceElevated,
    onSurfaceVariant = WarmTextSecondary,
    surfaceContainerLowest = NightBackground,
    surfaceContainerLow = NightSurface,
    surfaceContainer = NightSurface,
    surfaceContainerHigh = NightSurfaceElevated,
    surfaceContainerHighest = NightSurfaceHighlight,
    outline = NightBorder,
    outlineVariant = NightBorder,
    error = SoftDanger,
    onError = NightBackground,
    errorContainer = SoftDangerContainer,
    onErrorContainer = SoftDanger
)

/**
 * 固定深色夜间模式主题，禁止跟随系统切换浅色或动态取色，确保全程护眼无刺眼白底。
 */
@Composable
fun NightAudiobookTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = NightColorScheme,
        typography = Typography,
        content = content
    )
}
