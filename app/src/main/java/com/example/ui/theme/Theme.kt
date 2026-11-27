package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val HaiDarkColorScheme = darkColorScheme(
    primary = PhosphorGreen,
    onPrimary = CrtVoid,
    primaryContainer = PhosphorDeep,
    onPrimaryContainer = PhosphorInk,
    secondary = AmberAlert,
    onSecondary = CrtVoid,
    secondaryContainer = AmberSurface,
    onSecondaryContainer = AmberAlert,
    tertiary = CyanVector,
    onTertiary = CrtVoid,
    background = CrtVoid,
    onBackground = PhosphorInk,
    surface = CrtCharcoal,
    onSurface = PhosphorInk,
    surfaceVariant = CrtPanel,
    onSurfaceVariant = TelemetryMuted,
    surfaceContainerLow = CrtCharcoal,
    surfaceContainer = CrtPanel,
    surfaceContainerHigh = CrtPanelElevated,
    outline = CrtBorder,
    outlineVariant = PhosphorDeep,
    error = TerminalRed,
    onError = CrtVoid,
    errorContainer = TerminalRedSurface,
    onErrorContainer = TerminalRed
)

private val HaiShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

@Composable
fun HaiOsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HaiDarkColorScheme,
        typography = HaiTypography,
        shapes = HaiShapes,
        content = content
    )
}
