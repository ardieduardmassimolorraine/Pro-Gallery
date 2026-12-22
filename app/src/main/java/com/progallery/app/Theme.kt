package com.progallery.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

data class AppTheme(val name: String, val accent: Color, val bg: Color, val surface: Color)

val AppThemes = listOf(
    AppTheme("Carmesí", Color(0xFFE5173F), Color(0xFF000000), Color(0xFF151012)),
    AppTheme("Sangre", Color(0xFFFF1E1E), Color(0xFF0A0000), Color(0xFF1C0B0B)),
    AppTheme("Azul neón", Color(0xFF3D8BFF), Color(0xFF000000), Color(0xFF0E1218)),
    AppTheme("Violeta", Color(0xFFB07CFF), Color(0xFF000000), Color(0xFF130F1A)),
    AppTheme("Esmeralda", Color(0xFF1DE9A0), Color(0xFF000000), Color(0xFF0C1512)),
    AppTheme("Ámbar", Color(0xFFFFB020), Color(0xFF000000), Color(0xFF16120A)),
    AppTheme("Rosa", Color(0xFFFF4D9D), Color(0xFF000000), Color(0xFF1A0E14)),
    AppTheme("Monocromo", Color(0xFFEDEDED), Color(0xFF000000), Color(0xFF151515))
)

@Composable
fun GalleryTheme(index: Int, content: @Composable () -> Unit) {
    val t = AppThemes[index.coerceIn(0, AppThemes.lastIndex)]
    val onAccent = if (t.accent.luminance() > 0.35f) Color.Black else Color.White
    val scheme = darkColorScheme(
        primary = t.accent,
        onPrimary = onAccent,
        primaryContainer = lerp(t.bg, t.accent, 0.28f),
        onPrimaryContainer = Color.White,
        secondary = t.accent,
        onSecondary = onAccent,
        secondaryContainer = lerp(t.bg, t.accent, 0.30f),
        onSecondaryContainer = Color.White,
        background = t.bg,
        onBackground = Color.White,
        surface = t.bg,
        onSurface = Color.White,
        surfaceVariant = t.surface,
        onSurfaceVariant = Color(0xFFBDBDBD),
        outline = Color(0xFF3A3A3A),
        error = Color(0xFFFF5252)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
