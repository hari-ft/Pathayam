package com.ftapps.pathayam.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Emerald40,
    onPrimary = Paper100,
    primaryContainer = Emerald90,
    onPrimaryContainer = Emerald10,
    secondary = Saffron40,
    onSecondary = Paper100,
    secondaryContainer = Saffron90,
    onSecondaryContainer = Saffron10,
    tertiary = Coral40,
    onTertiary = Paper100,
    tertiaryContainer = Coral90,
    onTertiaryContainer = Coral10,
    background = Paper98,
    onBackground = Ink10,
    surface = Paper98,
    onSurface = Ink10,
    surfaceVariant = Mist90,
    onSurfaceVariant = Mist30,
    surfaceContainerLowest = Paper100,
    surfaceContainerLow = Paper96,
    surfaceContainer = Paper94,
    surfaceContainerHigh = Paper92,
    surfaceContainerHighest = Mist90,
    outline = Mist50,
    outlineVariant = Mist80,
    error = ErrorLight,
)

private val DarkColors = darkColorScheme(
    primary = Emerald80,
    onPrimary = Emerald20,
    primaryContainer = Emerald30,
    onPrimaryContainer = Emerald90,
    secondary = Saffron80,
    onSecondary = Saffron20,
    secondaryContainer = Saffron30,
    onSecondaryContainer = Saffron90,
    tertiary = Coral80,
    onTertiary = Coral20,
    tertiaryContainer = Coral30,
    onTertiaryContainer = Coral90,
    background = Ink6,
    onBackground = Ink90,
    surface = Ink6,
    onSurface = Ink90,
    surfaceVariant = Mist30,
    onSurfaceVariant = Mist80,
    surfaceContainerLowest = Ink6,
    surfaceContainerLow = Ink10,
    surfaceContainer = Ink12,
    surfaceContainerHigh = Ink17,
    surfaceContainerHighest = Ink22,
    outline = Mist50,
    outlineVariant = Mist30,
    error = ErrorDark,
)

private val base = Typography()

private val AppTypography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun PathayamTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
