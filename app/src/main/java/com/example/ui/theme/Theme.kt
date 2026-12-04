package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SuaraStikerDarkColorScheme = darkColorScheme(
    primary = NeonLime,
    onPrimary = OnNeonLime,
    primaryContainer = NeonLimeContainer,
    onPrimaryContainer = NeonLime,
    secondary = ElectricCoral,
    onSecondary = OnElectricCoral,
    secondaryContainer = ElectricCoralContainer,
    onSecondaryContainer = ElectricCoral,
    tertiary = CyberCyan,
    onTertiary = OnCyberCyan,
    tertiaryContainer = CyberCyanContainer,
    onTertiaryContainer = CyberCyan,
    background = StudioObsidian,
    onBackground = StudioTextPrimary,
    surface = StudioSurface,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = StudioTextMuted,
    surfaceContainerHigh = StudioSurfaceElevated,
    surfaceContainerHighest = StudioSurfaceHighlight,
    outline = StudioOutline,
)

@Composable
fun SuaraStikerTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SuaraStikerDarkColorScheme,
        typography = SuaraStikerTypography,
        content = content,
    )
}
