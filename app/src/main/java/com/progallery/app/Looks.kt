package com.progallery.app

// Archivo generado por tools/looks/build.py: los filtros se editan en tools/looks/looks.py

/**
 * Un filtro. [name] es su nombre en español (así se guarda), [group] su familia (-1 el original);
 * m, r, g, b son puntos de curva (entrada, salida) de 0 a 255.
 */
class FilterPreset(
    val name: String, val group: Int,
    val m: IntArray? = null, val r: IntArray? = null, val g: IntArray? = null, val b: IntArray? = null,
    val sat: Float = 0f, val vib: Float = 0f, val clarity: Float = 0f, val bloom: Float = 0f, val fade: Float = 0f,
    val vignette: Float = 0f, val grain: Float = 0f, val mono: FloatArray? = null,
    val shadow: FloatArray? = null, val high: FloatArray? = null,
    /* efectos de cámara antigua: colores separados, color corrido, líneas, fuga de luz, motas, franjas */
    val aberr: Float = 0f, val smear: Float = 0f, val scan: Float = 0f, val leak: Float = 0f, val dust: Float = 0f, val glitch: Float = 0f,
    /** fecha impresa: 1 como cámara digital, 2 como videocámara */
    val stamp: Int = 0,
    /** estrellas en los puntos de luz */
    val glint: Boolean = false
)

object Filters {
    /** las familias de filtros, en inglés y en español */
    val groups = listOf("Vivid" to "Vivos", "Portrait" to "Retrato", "Cinema" to "Cine", "Film" to "Película", "Mood" to "Clima", "B&W" to "B y N", "Retro" to "Retro")

    val all: List<FilterPreset> = listOf(
        FilterPreset("Original", -1),
        FilterPreset("Vívido", 0, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), sat = 0.26f, vib = 0.35f, clarity = 0.2f),
        FilterPreset("HDR", 0, m = intArrayOf(0, 4, 40, 70, 128, 140, 210, 205, 255, 250), sat = 0.18f, vib = 0.3f, clarity = 0.95f),
        FilterPreset("Cristal", 0, m = intArrayOf(0, 0, 56, 54, 128, 150, 196, 222, 255, 255), b = intArrayOf(0, 6, 128, 136, 255, 255), sat = 0.1f, vib = 0.3f, clarity = 0.45f),
        FilterPreset("Tropical", 0, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), r = intArrayOf(0, 0, 128, 134, 255, 255), b = intArrayOf(0, 30, 128, 128, 255, 235), sat = 0.45f, vib = 0.25f),
        FilterPreset("Drama", 0, m = intArrayOf(0, 0, 64, 36, 128, 130, 192, 224, 255, 255), sat = -0.22f, clarity = 0.8f, vignette = 0.35f),
        FilterPreset("Retrato", 1, m = intArrayOf(0, 10, 64, 80, 128, 150, 192, 212, 255, 252), r = intArrayOf(0, 0, 128, 136, 255, 255), b = intArrayOf(0, 0, 128, 120, 255, 248), clarity = -0.12f, bloom = 0.18f),
        FilterPreset("Porcelana", 1, m = intArrayOf(0, 30, 64, 104, 128, 170, 192, 222, 255, 253), sat = -0.14f, clarity = -0.25f, bloom = 0.45f, high = floatArrayOf(1.0f, 0.72f, 0.74f, 0.1f)),
        FilterPreset("Bronce", 1, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), r = intArrayOf(0, 0, 128, 150, 255, 255), g = intArrayOf(0, 0, 128, 126, 255, 250), b = intArrayOf(0, 0, 128, 104, 255, 232), sat = 0.06f, vignette = 0.2f),
        FilterPreset("Melocotón", 1, m = intArrayOf(0, 22, 128, 150, 255, 250), r = intArrayOf(0, 14, 128, 146, 255, 255), b = intArrayOf(0, 18, 128, 128, 255, 230), bloom = 0.2f, shadow = floatArrayOf(0.55f, 0.3f, 0.55f, 0.1f), high = floatArrayOf(1.0f, 0.7f, 0.5f, 0.2f)),
        FilterPreset("Cine", 2, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), sat = 0.05f, vignette = 0.22f, shadow = floatArrayOf(0.0f, 0.62f, 0.72f, 0.34f), high = floatArrayOf(1.0f, 0.58f, 0.22f, 0.24f)),
        FilterPreset("Estreno", 2, m = intArrayOf(0, 0, 64, 36, 128, 130, 192, 224, 255, 255), clarity = 0.4f, vignette = 0.3f, shadow = floatArrayOf(0.0f, 0.5f, 0.8f, 0.48f), high = floatArrayOf(1.0f, 0.52f, 0.1f, 0.36f)),
        FilterPreset("Neón", 2, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), sat = 0.4f, vib = 0.2f, bloom = 0.4f, shadow = floatArrayOf(0.45f, 0.05f, 0.9f, 0.42f), high = floatArrayOf(0.1f, 0.85f, 1.0f, 0.22f)),
        FilterPreset("Esmeralda", 2, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), r = intArrayOf(0, 0, 128, 112, 255, 245), b = intArrayOf(0, 6, 128, 120, 255, 232), sat = -0.12f, vignette = 0.3f, shadow = floatArrayOf(0.05f, 0.55f, 0.35f, 0.28f), high = floatArrayOf(0.9f, 1.0f, 0.6f, 0.12f)),
        FilterPreset("Desierto", 2, m = intArrayOf(0, 12, 64, 60, 192, 206, 255, 250), sat = -0.2f, clarity = 0.3f, shadow = floatArrayOf(0.25f, 0.42f, 0.45f, 0.22f), high = floatArrayOf(1.0f, 0.68f, 0.3f, 0.34f)),
        FilterPreset("Dorado", 3, m = intArrayOf(0, 16, 64, 68, 128, 140, 192, 210, 255, 248), r = intArrayOf(0, 6, 128, 142, 255, 255), b = intArrayOf(0, 0, 128, 100, 255, 218), sat = 0.1f, grain = 0.22f),
        FilterPreset("Fuji", 3, m = intArrayOf(0, 14, 64, 62, 192, 200, 255, 246), g = intArrayOf(0, 4, 128, 134, 255, 252), sat = -0.06f, grain = 0.2f, shadow = floatArrayOf(0.0f, 0.55f, 0.45f, 0.2f), high = floatArrayOf(1.0f, 0.78f, 0.72f, 0.1f)),
        FilterPreset("Instantánea", 3, m = intArrayOf(0, 44, 64, 82, 128, 140, 192, 196, 255, 235), r = intArrayOf(0, 0, 128, 134, 255, 252), b = intArrayOf(0, 28, 128, 130, 255, 222), sat = -0.14f, vignette = 0.34f, grain = 0.25f, shadow = floatArrayOf(0.1f, 0.5f, 0.6f, 0.18f)),
        FilterPreset("Mate", 3, m = intArrayOf(0, 58, 64, 84, 128, 132, 192, 188, 255, 228), sat = -0.18f),
        FilterPreset("Atardecer", 4, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), r = intArrayOf(0, 8, 128, 160, 255, 255), g = intArrayOf(0, 0, 128, 122, 255, 244), b = intArrayOf(0, 16, 128, 100, 255, 205), sat = 0.15f, vignette = 0.2f, shadow = floatArrayOf(0.5f, 0.15f, 0.55f, 0.18f), high = floatArrayOf(1.0f, 0.45f, 0.25f, 0.22f)),
        FilterPreset("Hora azul", 4, m = intArrayOf(0, 0, 128, 116, 255, 246), r = intArrayOf(0, 0, 128, 104, 255, 240), b = intArrayOf(0, 22, 128, 158, 255, 255), sat = 0.08f, shadow = floatArrayOf(0.1f, 0.25f, 0.9f, 0.3f)),
        FilterPreset("Otoño", 4, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), r = intArrayOf(0, 0, 128, 152, 255, 255), g = intArrayOf(0, 0, 128, 120, 255, 246), b = intArrayOf(0, 0, 128, 90, 255, 215), sat = 0.12f, vib = -0.1f, vignette = 0.25f),
        FilterPreset("Invierno", 4, m = intArrayOf(0, 14, 64, 82, 128, 152, 192, 216, 255, 255), r = intArrayOf(0, 0, 128, 112, 255, 248), b = intArrayOf(0, 14, 128, 148, 255, 255), sat = -0.22f, clarity = 0.2f),
        FilterPreset("Pastel", 4, m = intArrayOf(0, 60, 64, 116, 128, 168, 192, 214, 255, 248), b = intArrayOf(0, 8, 128, 136, 255, 252), sat = -0.05f, vib = 0.2f, bloom = 0.2f, high = floatArrayOf(1.0f, 0.65f, 0.8f, 0.14f)),
        FilterPreset("B&N", 5, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), mono = floatArrayOf(0.3f, 0.6f, 0.1f)),
        FilterPreset("Noir", 5, m = intArrayOf(0, 0, 72, 26, 128, 112, 190, 224, 255, 255), clarity = 0.5f, vignette = 0.55f, grain = 0.2f, mono = floatArrayOf(0.45f, 0.5f, 0.05f)),
        FilterPreset("Plata", 5, m = intArrayOf(0, 26, 64, 96, 128, 160, 192, 218, 255, 252), bloom = 0.3f, mono = floatArrayOf(0.25f, 0.65f, 0.1f)),
        FilterPreset("Carbón", 5, m = intArrayOf(0, 0, 80, 30, 140, 130, 200, 220, 255, 248), clarity = 1.0f, grain = 0.55f, mono = floatArrayOf(0.6f, 0.35f, 0.05f)),
        FilterPreset("Sepia", 5, r = intArrayOf(0, 24, 128, 158, 255, 255), g = intArrayOf(0, 14, 128, 128, 255, 236), b = intArrayOf(0, 6, 128, 94, 255, 200), vignette = 0.3f, grain = 0.15f, mono = floatArrayOf(0.3f, 0.59f, 0.11f)),
        FilterPreset("VHS", 6, m = intArrayOf(0, 36, 64, 78, 128, 136, 192, 196, 255, 238), r = intArrayOf(0, 8, 128, 132, 255, 248), b = intArrayOf(0, 26, 128, 134, 255, 238), sat = 0.14f, grain = 0.42f, shadow = floatArrayOf(0.25f, 0.2f, 0.75f, 0.26f), high = floatArrayOf(1.0f, 0.72f, 0.8f, 0.14f), aberr = 0.0055f, smear = 0.0045f, scan = 0.55f, stamp = 2),
        FilterPreset("Cámara 2000", 6, m = intArrayOf(0, 6, 48, 38, 128, 142, 200, 224, 255, 252), sat = 0.14f, vib = 0.22f, clarity = 0.3f, vignette = 0.22f, grain = 0.16f, shadow = floatArrayOf(0.1f, 0.45f, 0.5f, 0.2f), high = floatArrayOf(0.86f, 0.96f, 1.0f, 0.14f), aberr = 0.0014f, stamp = 1),
        FilterPreset("Desechable", 6, m = intArrayOf(0, 26, 64, 72, 128, 144, 192, 208, 255, 244), r = intArrayOf(0, 0, 128, 140, 255, 255), b = intArrayOf(0, 18, 128, 120, 255, 232), sat = 0.08f, bloom = 0.22f, vignette = 0.55f, grain = 0.45f, shadow = floatArrayOf(0.1f, 0.42f, 0.32f, 0.2f), aberr = 0.0018f, leak = 0.34f),
        FilterPreset("Super 8", 6, m = intArrayOf(0, 40, 64, 76, 128, 138, 192, 200, 255, 236), r = intArrayOf(0, 14, 128, 148, 255, 255), g = intArrayOf(0, 6, 128, 128, 255, 242), b = intArrayOf(0, 0, 128, 104, 255, 214), sat = 0.1f, bloom = 0.2f, vignette = 0.62f, grain = 0.6f, aberr = 0.002f, dust = 1.0f),
        FilterPreset("Polaroid", 6, m = intArrayOf(0, 46, 64, 86, 128, 144, 192, 200, 255, 240), b = intArrayOf(0, 20, 128, 130, 255, 230), sat = -0.1f, clarity = -0.1f, bloom = 0.2f, vignette = 0.2f, grain = 0.14f, shadow = floatArrayOf(0.0f, 0.55f, 0.62f, 0.28f), high = floatArrayOf(1.0f, 0.88f, 0.62f, 0.24f)),
        FilterPreset("Fuga de luz", 6, m = intArrayOf(0, 18, 64, 76, 128, 142, 192, 208, 255, 250), sat = 0.08f, bloom = 0.3f, grain = 0.18f, high = floatArrayOf(1.0f, 0.6f, 0.3f, 0.24f), leak = 1.0f),
        FilterPreset("Años 90", 6, m = intArrayOf(0, 34, 96, 100, 192, 200, 255, 240), sat = -0.08f, bloom = 0.2f, grain = 0.5f, shadow = floatArrayOf(0.6f, 0.15f, 0.6f, 0.3f), high = floatArrayOf(1.0f, 0.9f, 0.35f, 0.24f)),
        FilterPreset("Años 70", 6, m = intArrayOf(0, 32, 64, 72, 128, 134, 192, 198, 255, 236), r = intArrayOf(0, 10, 128, 146, 255, 255), b = intArrayOf(0, 0, 128, 100, 255, 208), sat = -0.06f, vignette = 0.34f, grain = 0.36f, shadow = floatArrayOf(0.25f, 0.42f, 0.2f, 0.3f), high = floatArrayOf(1.0f, 0.7f, 0.3f, 0.28f)),
        FilterPreset("Destellos", 6, m = intArrayOf(0, 14, 64, 72, 128, 146, 192, 214, 255, 255), sat = 0.12f, vib = 0.3f, bloom = 0.55f, shadow = floatArrayOf(0.3f, 0.25f, 0.75f, 0.16f), high = floatArrayOf(1.0f, 0.72f, 0.9f, 0.2f), glint = true),
        FilterPreset("Sueño", 6, m = intArrayOf(0, 40, 64, 100, 128, 164, 192, 218, 255, 252), sat = -0.04f, vib = 0.2f, clarity = -0.4f, bloom = 0.85f, shadow = floatArrayOf(0.45f, 0.35f, 0.95f, 0.22f), high = floatArrayOf(1.0f, 0.68f, 0.78f, 0.2f)),
        FilterPreset("Glitch", 6, m = intArrayOf(0, 0, 64, 48, 128, 132, 192, 214, 255, 255), sat = 0.26f, shadow = floatArrayOf(0.35f, 0.1f, 0.85f, 0.24f), high = floatArrayOf(0.2f, 0.95f, 1.0f, 0.16f), aberr = 0.011f, scan = 0.28f, glitch = 1.0f)
    )

    /** el filtro que tiene ese nombre; los de versiones anteriores van al más parecido */
    fun indexOf(name: String): Int {
        val wanted = when (name) { "Película" -> "Fuji"; "Retro" -> "Años 90"; "Bosque" -> "Esmeralda"; "Frío" -> "Invierno"; "Noche" -> "Hora azul"; else -> name }
        return all.indexOfFirst { it.name == wanted }.coerceAtLeast(0)
    }
}
