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
    "Nitidez" to "Sharpness",
    // filtros
    "Vívido" to "Vivid", "Cristal" to "Crisp", "Retrato" to "Portrait", "Porcelana" to "Porcelain", "Bronce" to "Tan", "Melocotón" to "Peach", "Cine" to "Cinema", "Estreno" to "Blockbuster", "Neón" to "Neon", "Esmeralda" to "Emerald", "Desierto" to "Desert", "Dorado" to "Golden", "Instantánea" to "Instant", "Años 90" to "90s", "Mate" to "Matte", "Atardecer" to "Sunset", "Hora azul" to "Blue hour", "Otoño" to "Autumn", "Invierno" to "Winter", "B&N" to "B&W", "Plata" to "Silver", "Carbón" to "Charcoal",
    "Cámara 2000" to "2000s cam", "Desechable" to "Disposable", "Fuga de luz" to "Light leak", "Años 70" to "70s", "Destellos" to "Sparkle", "Sueño" to "Dreamy",
    // marcos
    "Sin marco" to "No frame", "Desenfoque" to "Blur", "Blanco" to "White", "Negro" to "Black",
    "Sombra" to "Shadow", "Galería" to "Gallery", "Crema" to "Cream", "Degradado" to "Gradient",
    "Sello" to "Stamp", "Fecha" to "Date",
    "Redondeado" to "Rounded", "Línea" to "Line", "Rollo" to "Film strip", "Pantalla de cine" to "Cinema bars",
    // estilos de letra
    "Simple" to "Clean", "Fuerte" to "Strong", "Elegante" to "Elegant", "A mano" to "Script",
    "Máquina" to "Typewriter", "Póster" to "Poster", "Impacto" to "Impact", "Moderna" to "Modern", "Revista" to "Magazine", "Cómic" to "Comic",
    "Caligrafía" to "Calligraphy", "Bloque" to "Block"
)

/** Nombres guardados como datos en el editor (en español): se muestran en el idioma elegido. */
fun label(s: String): String = if (Lang.es) s else DATA_LABELS[s] ?: s
