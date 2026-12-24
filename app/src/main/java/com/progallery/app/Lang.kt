package com.progallery.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Inglés por defecto; español desde Ajustes. */
object Lang {
    var es by mutableStateOf(false)
    val locale: Locale get() = if (es) Locale("es") else Locale.ENGLISH
}

fun tr(en: String, es: String): String = if (Lang.es) es else en

private val DATA_LABELS = mapOf(
    "Libre" to "Free", "Exposición" to "Exposure", "Brillo" to "Brightness", "Contraste" to "Contrast",
    "Saturación" to "Saturation", "Calidez" to "Warmth", "Tinte" to "Tint", "Luces" to "Highlights",
    "Sombras" to "Shadows", "Desvanecer" to "Fade", "Viñeta" to "Vignette", "Grano" to "Grain",
    "Nitidez" to "Sharpness", "Vívido" to "Vivid", "Cálido" to "Warm", "Frío" to "Cool", "B&N" to "B&W",
    "Cine" to "Cinema", "Dramático" to "Dramatic", "Desvanecido" to "Faded", "Neón" to "Neon"
)

/** Nombres guardados como datos en el editor (en español): se muestran en el idioma elegido. */
fun label(s: String): String = if (Lang.es) s else DATA_LABELS[s] ?: s
