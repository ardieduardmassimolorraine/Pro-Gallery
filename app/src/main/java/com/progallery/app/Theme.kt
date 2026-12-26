package com.progallery.app

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

class AppTheme(val en: String, val es: String, val accent: Color, val accent2: Color, val bg: Color, val surface: Color) {
    val name: String get() = tr(en, es)
}

// Fondos oscuros y un solo color suave por tema: nada de neón ni rojos chillones.
val AppThemes = listOf(
    AppTheme("Cinema", "Cine", Color(0xFFF4F4F6), Color(0xFFD6D6DC), Color(0xFF000000), Color(0xFF161618)),
    AppTheme("Champagne", "Champaña", Color(0xFFE9CDA0), Color(0xFFCFAE7C), Color(0xFF0B0A08), Color(0xFF1A1814)),
    AppTheme("Glacier", "Glaciar", Color(0xFFA9DCF5), Color(0xFF7FBFE0), Color(0xFF070A0E), Color(0xFF131A22)),
    AppTheme("Lavender", "Lavanda", Color(0xFFCDBEF7), Color(0xFFAC99E6), Color(0xFF0A0910), Color(0xFF181622)),
    AppTheme("Sage", "Salvia", Color(0xFFB4DDC2), Color(0xFF8FC3A2), Color(0xFF080C0A), Color(0xFF141B17)),
    AppTheme("Peach", "Durazno", Color(0xFFF6C3A8), Color(0xFFE39F7E), Color(0xFF0D0908), Color(0xFF1C1614))
)

val Accent: Brush
    @Composable get() = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))

/** Sombra suave y filo casi invisible para los elementos flotantes. */
fun Modifier.soft(shape: Shape, elevation: Dp = 0.dp): Modifier =
    shadow(elevation, shape, clip = false).border(1.dp, Color(0x1AFFFFFF), shape)

@Composable
fun GalleryTheme(index: Int, content: @Composable () -> Unit) {
    val t = AppThemes[index.coerceIn(0, AppThemes.lastIndex)]
    val onAccent = if (t.accent.luminance() > 0.4f) Color.Black else Color.White
    val scheme = darkColorScheme(
        primary = t.accent,
        onPrimary = onAccent,
        primaryContainer = lerp(t.bg, t.accent, 0.28f),
        onPrimaryContainer = Color.White,
        secondary = t.accent2,
        onSecondary = Color.White,
        secondaryContainer = lerp(t.bg, t.accent, 0.30f),
        onSecondaryContainer = Color.White,
        background = t.bg,
        onBackground = Color(0xFFF5F5F7),
        surface = t.bg,
        onSurface = Color(0xFFF5F5F7),
        surfaceVariant = t.surface,
        // sin esto los diálogos se tiñen del color de acento (quedaban rojizos)
        surfaceTint = Color(0xFF8A8A92),
        onSurfaceVariant = Color(0xFFA6A6AD),
        surfaceContainer = t.surface,
        surfaceContainerHigh = lerp(t.surface, Color.White, 0.04f),
        surfaceContainerHighest = lerp(t.surface, Color.White, 0.08f),
        surfaceContainerLow = t.surface,
        outline = lerp(t.surface, Color.White, 0.18f),
        error = Color(0xFFFF6B6B)
    )
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(extraLarge = RoundedCornerShape(28.dp), large = RoundedCornerShape(22.dp), medium = RoundedCornerShape(16.dp)),
        content = content
    )
}
