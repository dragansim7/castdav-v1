package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CastDavDarkColorScheme = darkColorScheme(
    primary = CyanPulse,
    onPrimary = CyanInk,
    primaryContainer = CyanDeep,
    onPrimaryContainer = CyanBright,
    secondary = IndigoSignal,
    onSecondary = MidnightVoid,
    secondaryContainer = IndigoDeep,
    onSecondaryContainer = IndigoSoft,
    tertiary = EmeraldLive,
    onTertiary = MidnightVoid,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldOnContainer,
    background = MidnightVoid,
    onBackground = SlateTextPrimary,
    surface = MidnightSurface,
    onSurface = SlateTextPrimary,
    surfaceVariant = MidnightCardElevated,
    onSurfaceVariant = SlateTextSecondary,
    surfaceContainerLowest = MidnightVoid,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightCard,
    surfaceContainerHigh = MidnightCardElevated,
    surfaceContainerHighest = MidnightCardHigh,
    outline = MidnightOutline,
    outlineVariant = MidnightOutlineVariant,
    error = CoralError,
    onError = MidnightVoid,
    errorContainer = CoralContainer,
    onErrorContainer = CoralOnContainer,
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun CastDavTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = CastDavDarkColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
