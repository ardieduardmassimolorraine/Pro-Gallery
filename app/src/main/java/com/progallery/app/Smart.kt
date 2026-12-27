package com.progallery.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

// ---------------------------------------------------------------- Álbumes inteligentes

class Smart(val id: String, private val en: String, private val es: String, val match: (Media, Set<String>) -> Boolean) {
    val title: String get() = tr(en, es)
}

val SMART = listOf(
    Smart("smart:camera", "Camera roll", "Cámara") { m, _ -> m.path.contains("/DCIM/") || File(m.dir).name.equals("Camera", true) },
    Smart("smart:videos", "All videos", "Todos los videos") { m, _ -> m.isVideo },
    Smart("smart:fav", "Favorites", "Favoritos") { m, fav -> m.path in fav },
    Smart("smart:shots", "Screenshots", "Capturas") { m, _ -> m.dir.contains("screenshot", true) || m.name.startsWith("screenshot", true) },
    Smart("smart:whatsapp", "WhatsApp", "WhatsApp") { m, _ -> m.path.contains("whatsapp", true) },
    Smart("smart:downloads", "Downloads", "Descargas") { m, _ -> m.path.contains("/Download", true) },
    Smart("smart:recent", "Last 30 days", "Últimos 30 días") { m, _ -> m.date > System.currentTimeMillis() - 30L * 86_400_000L }
)

// ---------------------------------------------------------------- Colores y parecidos

/** colores que se pueden buscar */
class Swatch(private val en: String, private val es: String, val argb: Long) {
    val name: String get() = tr(en, es)
}

val SWATCHES = listOf(
    Swatch("Red", "Rojo", 0xFFD9423A), Swatch("Orange", "Naranja", 0xFFF08A24), Swatch("Yellow", "Amarillo", 0xFFF2CF3A),
    Swatch("Green", "Verde", 0xFF4FA64F), Swatch("Teal", "Turquesa", 0xFF2FB4B0), Swatch("Blue", "Azul", 0xFF3D73D9),
    Swatch("Purple", "Morado", 0xFF8656C9), Swatch("Pink", "Rosado", 0xFFE56AA5), Swatch("Brown", "Marrón", 0xFF8A5A36),
    Swatch("White", "Blanco", 0xFFF4F4F4), Swatch("Gray", "Gris", 0xFF8C8C8C), Swatch("Black", "Negro", 0xFF151515)
)

/** colors: porcentaje de cada color de [SWATCHES]; hash: huella de la forma, para hallar parecidas */
class Traits(val colors: IntArray, val hash: Long)

fun bucketOf(pixel: Int): Int {
    val hsv = FloatArray(3)
    Color.colorToHSV(pixel, hsv)
    val (h, s, v) = Triple(hsv[0], hsv[1], hsv[2])
    return when {
        v < 0.18f -> 11
        s < 0.16f -> if (v > 0.78f) 9 else 10
        h < 14f || h >= 345f -> 0
        h < 45f -> if (v < 0.6f) 8 else 1
        h < 68f -> if (v < 0.45f) 8 else 2
        h < 165f -> 3
        h < 196f -> 4
        h < 255f -> 5
        h < 292f -> 6
        else -> 7
    }
}

fun traitsOf(bmp: Bitmap): Traits {
    val small = Bitmap.createScaledBitmap(bmp, 24, 24, true)
    val count = IntArray(SWATCHES.size)
    for (x in 0 until 24) for (y in 0 until 24) count[bucketOf(small.getPixel(x, y))]++
    // huella: brillo promedio de 9 x 8 zonas; las diferencias mínimas (fondos lisos) no cuentan,
    // así una copia achicada o recomprimida da la misma huella
    val w = bmp.width
    val h = bmp.height
    val pixels = IntArray(w * h)
    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
    val sum = LongArray(72)
    val n = IntArray(72)
    for (y in 0 until h) for (x in 0 until w) {
        val p = pixels[y * w + x]
        val cell = (y * 8 / h) * 9 + x * 9 / w
        sum[cell] += (Color.red(p) * 3 + Color.green(p) * 6 + Color.blue(p)).toLong()
        n[cell]++
    }
    fun gray(x: Int, y: Int) = sum[y * 9 + x] / n[y * 9 + x].coerceAtLeast(1)
    var hash = 0L
    for (y in 0 until 8) for (x in 0 until 8) hash = (hash shl 1) or (if (gray(x, y) - gray(x + 1, y) > 20) 1L else 0L)
    return Traits(IntArray(count.size) { count[it] * 100 / (24 * 24) }, hash)
}

/**
 * Repasa las fotos en segundo plano, una a una y con prioridad baja: deja las miniaturas listas
 * (se ven al instante al bajar) y anota sus colores para el buscador y los duplicados.
 */
object ImageIndex {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    val traits = ConcurrentHashMap<String, Traits>()
    /** cuántas van analizadas; cambia mientras avanza */
    var done by mutableIntStateOf(0)
        private set
    private var loaded = false
    @Volatile private var lastTouch = 0L
    /** el usuario está deslizando: el repaso se hace a un lado para que no se trabe */
    fun touched() { lastTouch = android.os.SystemClock.uptimeMillis() }

    fun key(m: Media) = "${m.path}|${m.size}|${m.date}"

    private fun store(ctx: Context) = File(ctx.filesDir, "traits.tsv")

    private fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            store(ctx).takeIf { it.exists() }?.forEachLine { line ->
                val p = line.split('\t')
                if (p.size == 3) traits[p[0]] = Traits(p[1].split(',').map { it.toInt() }.toIntArray(), p[2].toLong())
            }
        } catch (e: Exception) { store(ctx).delete() }
    }

    @Synchronized
    fun run(ctx: Context, all: List<Media>) {
        val app = ctx.applicationContext
        job?.cancel()
        job = scope.launch {
            load(app)
            val pending = all.sortedByDescending { it.date }.filter { !traits.containsKey(key(it)) }
            done = all.size - pending.size
            val buffer = StringBuilder()
            // que primero cargue la pantalla
            kotlinx.coroutines.delay(2500)
            for (m in pending) {
                if (!isActive) break
                while (android.os.SystemClock.uptimeMillis() - lastTouch < 1500) kotlinx.coroutines.delay(300)
                try {
                    val target = thumbRequest(Glide.with(app), m, THUMB, THUMB).priority(Priority.LOW).skipMemoryCache(true).submit()
                    try {
                        val d = target.get(20, java.util.concurrent.TimeUnit.SECONDS)
                        val bmp = (d as android.graphics.drawable.BitmapDrawable).bitmap
                        val t = traitsOf(bmp)
                        traits[key(m)] = t
                        buffer.append(key(m).replace('\t', ' ')).append('\t').append(t.colors.joinToString(",")).append('\t').append(t.hash).append('\n')
                    } finally {
                        Glide.with(app).clear(target)
                    }
                } catch (e: Exception) { /* archivo dañado o borrado: se sigue */ }
                done++
                if (buffer.length > 4000) { store(app).appendText(buffer.toString()); buffer.setLength(0) }
            }
            if (buffer.isNotEmpty()) store(app).appendText(buffer.toString())
        }
    }
}

/** exact = mismo contenido byte a byte; si no, solo se parecen */
class DupGroup(val items: List<Media>, val exact: Boolean)

private fun md5(path: String): String {
    val d = MessageDigest.getInstance("MD5")
    File(path).inputStream().use { input ->
        val buf = ByteArray(65536)
        while (true) { val n = input.read(buf); if (n < 0) break; d.update(buf, 0, n) }
    }
    return d.digest().joinToString("") { "%02x".format(it) }
}

/** Llamar desde un hilo de fondo. La primera de cada grupo es la que conviene conservar. */
fun findDuplicates(all: List<Media>): List<DupGroup> {
    val order = compareByDescending<Media> { it.width.toLong() * it.height }.thenByDescending { it.size }.thenBy { it.date }
    val exact = all.groupBy { it.size }.values.filter { it.size > 1 && it[0].size > 0 }
        .flatMap { same -> same.groupBy { try { md5(it.path) } catch (e: Exception) { it.path } }.values.filter { it.size > 1 } }
        .map { DupGroup(it.sortedWith(order), true) }
    val used = exact.flatMapTo(HashSet()) { g -> g.items.map { it.path } }
    val photos = all.filter { !it.isVideo && it.path !in used }
    val info = photos.mapNotNull { m -> ImageIndex.traits[ImageIndex.key(m)]?.let { m to it } }
    val taken = BooleanArray(info.size)
    val similar = ArrayList<DupGroup>()
    for (i in info.indices) {
        if (taken[i]) continue
        val (a, ta) = info[i]
        // las imágenes casi lisas tienen todas la misma huella: no sirven para comparar
        if (java.lang.Long.bitCount(ta.hash) < 6) continue
        val group = ArrayList<Media>()
        group.add(a)
        for (j in i + 1 until info.size) {
            if (taken[j]) continue
            val (b, tb) = info[j]
            if (java.lang.Long.bitCount(ta.hash xor tb.hash) > 5) continue
            if (ta.colors.indices.sumOf { kotlin.math.abs(ta.colors[it] - tb.colors[it]) } > 36) continue
            group.add(b); taken[j] = true
        }
        if (group.size > 1) similar.add(DupGroup(group.sortedWith(order), false))
    }
    return exact + similar
}
