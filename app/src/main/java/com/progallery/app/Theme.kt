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

val AppThemes = listOf(
    AppTheme("Ruby", "Rubí", Color(0xFFFF2D4F), Color(0xFFB0002E), Color(0xFF000000), Color(0xFF17171A)),
    AppTheme("Graphite", "Grafito", Color(0xFF85858F), Color(0xFF45454D), Color(0xFF000000), Color(0xFF17171A)),
    AppTheme("Sapphire", "Zafiro", Color(0xFF4C8DFF), Color(0xFF1B4FD1), Color(0xFF080A10), Color(0xFF141925)),
    AppTheme("Amethyst", "Amatista", Color(0xFFB57BFF), Color(0xFF6A2BD9), Color(0xFF0B0910), Color(0xFF181424)),
    AppTheme("Emerald", "Esmeralda", Color(0xFF24E0A0), Color(0xFF008F68), Color(0xFF07100D), Color(0xFF111C18)),
    AppTheme("Gold", "Oro", Color(0xFFFFB938), Color(0xFFC77700), Color(0xFF0E0B06), Color(0xFF1C1710)),
    AppTheme("Pink", "Rosa", Color(0xFFFF5CA8), Color(0xFFC2186B), Color(0xFF10090D), Color(0xFF1F141B))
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
