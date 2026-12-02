package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val UltronHoloColorScheme = darkColorScheme(
    primary = HoloCyan,
    onPrimary = OnHoloCyan,
    primaryContainer = HoloCyanContainer,
    onPrimaryContainer = OnHoloCyanContainer,
    secondary = ArcBlue,
    onSecondary = OnArcBlue,
    secondaryContainer = ArcBlueContainer,
    onSecondaryContainer = OnArcBlueContainer,
    tertiary = SignalEmerald,
    onTertiary = HoloVoid,
    tertiaryContainer = SignalEmeraldContainer,
    onTertiaryContainer = IceWhite,
    background = HoloVoid,
    onBackground = IceWhite,
    surface = HoloBase,
    onSurface = IceWhite,
    surfaceVariant = HoloSurface,
    onSurfaceVariant = SteelBlue,
    surfaceContainerLowest = HoloVoid,
    surfaceContainerLow = HoloBase,
    surfaceContainer = HoloSurface,
    surfaceContainerHigh = HoloSurfaceHigh,
    surfaceContainerHighest = HoloSurfaceHighest,
    outline = HoloOutline,
    outlineVariant = HoloOutlineSubtle,
    error = SignalCritical,
    onError = IceWhite,
    errorContainer = SignalCriticalContainer,
    onErrorContainer = IceWhite
)

val UltronShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun UltronTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = UltronHoloColorScheme,
        typography = UltronTypography,
        shapes = UltronShapes,
        content = content
    )
}
