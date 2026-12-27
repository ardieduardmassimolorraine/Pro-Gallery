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

// primero los claros: el de fábrica es "Nieve"
val AppThemes = listOf(
    AppTheme("Snow", "Nieve", false, Color(0xFFFFFFFF), Color(0xFFF2F2F5), Color(0xFF17171C), Color(0xFF121216), Color(0xFF6E6E78)),
    AppTheme("Cream", "Crema", false, Color(0xFFFBF6EE), Color(0xFFF1E7D8), Color(0xFF8C5530), Color(0xFF2B2219), Color(0xFF7D6E5F)),
    AppTheme("Rose", "Rosa", false, Color(0xFFFFF6F8), Color(0xFFFBE7EC), Color(0xFFB8335F), Color(0xFF2C1A20), Color(0xFF85646E)),
    AppTheme("Lilac", "Lila", false, Color(0xFFF9F7FF), Color(0xFFEDE8FD), Color(0xFF5E40C8), Color(0xFF1F1A33), Color(0xFF6D6788)),
    AppTheme("Sage", "Salvia", false, Color(0xFFF4FAF6), Color(0xFFE3F0E8), Color(0xFF1C7350), Color(0xFF12231A), Color(0xFF5C7266)),
    AppTheme("Graphite", "Grafito", true, Color(0xFF1A1B20), Color(0xFF282A31), Color(0xFFEDEEF2), Color(0xFFF3F4F6), Color(0xFFA4A6B0)),
    AppTheme("Midnight", "Medianoche", true, Color(0xFF111A2E), Color(0xFF1F2A45), Color(0xFFA9C6FF), Color(0xFFEEF2FF), Color(0xFF9DA9C6)),
    AppTheme("Cocoa", "Cacao", true, Color(0xFF201917), Color(0xFF30261F), Color(0xFFEDBB93), Color(0xFFF8EFE9), Color(0xFFB7A69D)),
    AppTheme("Black", "Negro", true, Color(0xFF000000), Color(0xFF161618), Color(0xFFF4F4F6), Color(0xFFF5F5F7), Color(0xFFA6A6AD))
)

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
