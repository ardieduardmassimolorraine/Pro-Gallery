package com.progallery.app

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

class AppTheme(val en: String, val es: String, val accent: Color, val accent2: Color, val bg: Color, val surface: Color) {
    val name: String get() = tr(en, es)
}

val AppThemes = listOf(
    AppTheme("Neon red", "Rojo neón", Color(0xFFFF1744), Color(0xFFFF4D2E), Color(0xFF07040A), Color(0xFF16101A)),
    AppTheme("Ruby", "Rubí", Color(0xFFFF2D4F), Color(0xFFB0002E), Color(0xFF0C090B), Color(0xFF1B1519)),
    AppTheme("Neon blue", "Azul neón", Color(0xFF00B8FF), Color(0xFF3D5AFE), Color(0xFF04070D), Color(0xFF0E1520)),
    AppTheme("Neon violet", "Violeta neón", Color(0xFFD05CFF), Color(0xFF6A3DFF), Color(0xFF08050D), Color(0xFF161022)),
    AppTheme("Neon green", "Verde neón", Color(0xFF00F5A0), Color(0xFF00B8D4), Color(0xFF03090A), Color(0xFF0C1718)),
    AppTheme("Neon pink", "Rosa neón", Color(0xFFFF3FA4), Color(0xFFB429F9), Color(0xFF0B050A), Color(0xFF1C1019)),
    AppTheme("Gold", "Oro", Color(0xFFFFC23C), Color(0xFFFF7A00), Color(0xFF0A0804), Color(0xFF191409))
)

/** ¿Brillo neón activado? (personalizable en Ajustes) */
val LocalGlow = staticCompositionLocalOf { true }

val Accent: Brush
    @Composable get() = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))

/** Contorno de neón: borde en degradado y halo de color. */
fun Modifier.neon(shape: Shape, width: Dp = 1.5.dp, elevation: Dp = 14.dp): Modifier = composed {
    val c = MaterialTheme.colorScheme.primary
    val c2 = MaterialTheme.colorScheme.secondary
    val glow = LocalGlow.current
    (if (glow) Modifier.shadow(elevation, shape, clip = false, ambientColor = c, spotColor = c) else Modifier)
        .border(width, Brush.linearGradient(listOf(c, c2.copy(alpha = 0.35f), c)), shape)
}

@Composable
fun neonText(): TextStyle {
    val c = MaterialTheme.colorScheme.primary
    return if (LocalGlow.current) TextStyle(shadow = Shadow(color = c, blurRadius = 28f)) else TextStyle()
}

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
        onBackground = Color(0xFFF7F2F4),
        surface = t.bg,
        onSurface = Color(0xFFF7F2F4),
        surfaceVariant = t.surface,
        onSurfaceVariant = Color(0xFFA9A0AC),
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
