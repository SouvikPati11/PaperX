package com.paperx.pdfeditor.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PaperXLightColorScheme = lightColorScheme(
    primary = PaperXRed,
    onPrimary = PaperXWhite,
    primaryContainer = PaperXRedContainer,
    onPrimaryContainer = PaperXOnRedContainer,
    secondary = PaperXRedDark,
    onSecondary = PaperXWhite,
    secondaryContainer = TileRoseBg,
    onSecondaryContainer = PaperXOnRedContainer,
    tertiary = PaperXGold,
    onTertiary = PaperXInk,
    background = PaperXBackgroundLight,
    onBackground = PaperXInk,
    surface = PaperXWhite,
    onSurface = PaperXInk,
    surfaceVariant = PaperXSurfaceVariantLight,
    onSurfaceVariant = PaperXInkMuted,
    outline = PaperXOutlineLight,
    outlineVariant = PaperXSurfaceVariantLight,
    error = PaperXRedDark,
    onError = PaperXWhite,
)

private val PaperXDarkColorScheme = darkColorScheme(
    primary = PaperXRedBright,
    onPrimary = PaperXWhite,
    primaryContainer = TileRoseBgDark,
    onPrimaryContainer = PaperXRedContainer,
    secondary = PaperXRed,
    onSecondary = PaperXWhite,
    secondaryContainer = PaperXSurfaceVariantDark,
    onSecondaryContainer = PaperXInkDark,
    tertiary = PaperXGold,
    onTertiary = PaperXInk,
    background = PaperXBackgroundDark,
    onBackground = PaperXInkDark,
    surface = PaperXSurfaceDark,
    onSurface = PaperXInkDark,
    surfaceVariant = PaperXSurfaceVariantDark,
    onSurfaceVariant = PaperXInkMutedDark,
    outline = PaperXOutlineDark,
    outlineVariant = PaperXSurfaceVariantDark,
    error = Color(0xFFF87171),
    onError = PaperXInk,
)

private val PaperXShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PaperXTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) PaperXDarkColorScheme else PaperXLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = PaperXTypography,
        shapes = PaperXShapes,
        content = content,
    )
}

private fun Color(hex: Long) = androidx.compose.ui.graphics.Color(hex)
