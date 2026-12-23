package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.data.ThemeMode

private val IndustrialDarkColorScheme = darkColorScheme(
    primary = Amber500,
    onPrimary = Slate950,
    primaryContainer = Amber950,
    onPrimaryContainer = Amber300,
    secondary = Emerald500,
    onSecondary = Slate950,
    secondaryContainer = Emerald950,
    onSecondaryContainer = Emerald300,
    tertiary = Sky400,
    onTertiary = Slate950,
    tertiaryContainer = Sky950,
    onTertiaryContainer = Sky100,
    background = Slate950,
    onBackground = Slate50,
    surface = Slate900,
    onSurface = Slate50,
    surfaceVariant = Slate800,
    onSurfaceVariant = Slate300,
    surfaceContainerLowest = Slate950,
    surfaceContainerLow = Slate900,
    surfaceContainer = Slate850,
    surfaceContainerHigh = Slate800,
    surfaceContainerHighest = Slate700,
    outline = Slate600,
    outlineVariant = Slate700,
    error = Crimson400,
    onError = Slate950,
    errorContainer = Crimson950,
    onErrorContainer = Crimson100
)

private val IndustrialLightColorScheme = lightColorScheme(
    primary = Amber700,
    onPrimary = PureWhite,
    primaryContainer = Amber100,
    onPrimaryContainer = Amber900,
    secondary = Emerald700,
    onSecondary = PureWhite,
    secondaryContainer = Emerald100,
    onSecondaryContainer = Emerald950,
    tertiary = Sky700,
    onTertiary = PureWhite,
    tertiaryContainer = Sky100,
    onTertiaryContainer = Sky950,
    background = Slate100,
    onBackground = Slate900,
    surface = PureWhite,
    onSurface = Slate900,
    surfaceVariant = Slate200,
    onSurfaceVariant = Slate700,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = Slate50,
    surfaceContainer = Slate100,
    surfaceContainerHigh = Slate200,
    surfaceContainerHighest = Slate300,
    outline = Slate400,
    outlineVariant = Slate200,
    error = Crimson700,
    onError = PureWhite,
    errorContainer = Crimson100,
    onErrorContainer = Crimson950
)

val PalletLogShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun PalletLogTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (isDark) IndustrialDarkColorScheme else IndustrialLightColorScheme,
        typography = PalletLogTypography,
        shapes = PalletLogShapes,
        content = content
    )
}
