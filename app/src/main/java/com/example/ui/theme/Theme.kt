package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MorBilDarkColorScheme = darkColorScheme(
    primary = MorBilBlue,
    onPrimary = MorBilTextPrimary,
    primaryContainer = MorBilBlueTint,
    onPrimaryContainer = MorBilSky,
    secondary = MorBilSky,
    onSecondary = MorBilBgPrimary,
    secondaryContainer = MorBilSurfaceElevated,
    onSecondaryContainer = MorBilTextPrimary,
    tertiary = MorBilSky,
    onTertiary = MorBilBgPrimary,
    tertiaryContainer = MorBilBgSecondary,
    onTertiaryContainer = MorBilTextPrimary,
    background = MorBilBgPrimary,
    onBackground = MorBilTextPrimary,
    surface = MorBilCardBg,
    onSurface = MorBilTextPrimary,
    surfaceVariant = MorBilSurfaceElevated,
    onSurfaceVariant = MorBilTextSecondary,
    surfaceContainerLowest = MorBilBgPrimary,
    surfaceContainerLow = MorBilBgSecondary,
    surfaceContainer = MorBilCardBg,
    surfaceContainerHigh = MorBilSurfaceElevated,
    outline = MorBilBorder,
    outlineVariant = MorBilBorderSubtle,
    error = MorBilError,
    onError = MorBilBgPrimary,
    errorContainer = MorBilErrorContainer,
    onErrorContainer = MorBilOnErrorContainer,
)

val MorBilShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MorBilTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = MorBilDarkColorScheme,
        typography = MorBilTypography,
        shapes = MorBilShapes,
        content = content,
    )
}
