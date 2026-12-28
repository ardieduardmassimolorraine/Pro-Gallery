package com.progallery.app

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Un tema pinta TODA la app: fondo, tarjetas, barras, letras y el color que marca lo elegido. */
class AppTheme(
    val en: String, val es: String, val dark: Boolean,
    val bg: Color, val surface: Color, val accent: Color, val ink: Color, val muted: Color
) {
    val name: String get() = tr(en, es)
}

// solo dos: claro y oscuro (un gris suave, nunca negro puro)
val AppThemes = listOf(
    AppTheme("Light", "Claro", false, Color(0xFFFFFFFF), Color(0xFFF1F3F7), Color(0xFF2563D9), Color(0xFF15161A), Color(0xFF626773)),
    AppTheme("Dark", "Oscuro", true, Color(0xFF1C1E23), Color(0xFF2A2D35), Color(0xFF8FB6FF), Color(0xFFF2F4F8), Color(0xFFABB0BC))
)
const val THEME_DARK = 1

fun themeAt(index: Int): AppTheme = AppThemes[index.coerceIn(0, AppThemes.lastIndex)]

/** Los mismos colores para las vistas nativas (cuadrículas). */
class Palette(val bg: Int, val card: Int, val ink: Int, val muted: Int, val accent: Int, val dark: Boolean)

fun paletteOf(index: Int): Palette {
    val t = themeAt(index)
    return Palette(t.bg.toArgb(), t.surface.toArgb(), t.ink.toArgb(), t.muted.toArgb(), t.accent.toArgb(), t.dark)
}

val Accent: Brush
    @Composable get() = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))

/** Sombra suave y filo casi invisible para los elementos flotantes (sirve sobre claro y oscuro). */
fun Modifier.soft(shape: Shape, elevation: Dp = 0.dp): Modifier =
    shadow(elevation, shape, clip = false).border(1.dp, Color(0x1F808088), shape)

@Composable
fun GalleryTheme(index: Int, content: @Composable () -> Unit) {
    val t = themeAt(index)
    val onAccent = if (t.accent.luminance() > 0.4f) Color.Black else Color.White
    val soft = lerp(t.bg, t.accent, if (t.dark) 0.26f else 0.13f)
    val scheme = if (t.dark) darkColorScheme(
        primary = t.accent,
        onPrimary = onAccent,
        primaryContainer = soft,
        onPrimaryContainer = t.ink,
        secondary = t.accent,
        onSecondary = onAccent,
        secondaryContainer = soft,
        onSecondaryContainer = t.ink,
        background = t.bg,
        onBackground = t.ink,
        surface = t.bg,
        onSurface = t.ink,
        surfaceVariant = t.surface,
        // sin esto los diálogos se tiñen del color de acento (quedaban rojizos)
        surfaceTint = Color(0xFF8A8A92),
        onSurfaceVariant = t.muted,
        surfaceContainer = t.surface,
        surfaceContainerHigh = lerp(t.surface, Color.White, 0.04f),
        surfaceContainerHighest = lerp(t.surface, Color.White, 0.09f),
        surfaceContainerLow = t.surface,
        outline = lerp(t.surface, t.ink, 0.25f),
        outlineVariant = lerp(t.surface, t.ink, 0.12f),
        error = Color(0xFFFF6B6B)
    ) else lightColorScheme(
        primary = t.accent,
        onPrimary = onAccent,
        primaryContainer = soft,
        onPrimaryContainer = t.ink,
        secondary = t.accent,
        onSecondary = onAccent,
        secondaryContainer = soft,
        onSecondaryContainer = t.ink,
        background = t.bg,
        onBackground = t.ink,
        surface = t.bg,
        onSurface = t.ink,
        surfaceVariant = t.surface,
        surfaceTint = Color(0xFF8A8A92),
        onSurfaceVariant = t.muted,
        surfaceContainer = t.surface,
        surfaceContainerHigh = lerp(t.bg, t.surface, 0.55f),
        surfaceContainerHighest = lerp(t.surface, t.ink, 0.05f),
        surfaceContainerLow = lerp(t.bg, t.surface, 0.4f),
        outline = lerp(t.surface, t.ink, 0.25f),
        outlineVariant = lerp(t.surface, t.ink, 0.1f),
        error = Color(0xFFC62828)
    )
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(extraLarge = RoundedCornerShape(28.dp), large = RoundedCornerShape(22.dp), medium = RoundedCornerShape(16.dp)),
        content = content
    )
}
