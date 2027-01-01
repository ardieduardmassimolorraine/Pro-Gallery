package com.progallery.app

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.sin

data class CropRect(val l: Float = 0f, val t: Float = 0f, val r: Float = 1f, val b: Float = 1f)

data class TextItem(
    val id: Long,
    val text: String,
    val x: Float,          // centro, 0..1 de la foto
    val y: Float,
    val size: Float,       // alto de letra como fracción del ancho
    val color: Int,
    val style: Int = 1,    // índice en TEXT_STYLES
    val back: Int = 0,     // 0 sin fondo, 1 etiqueta, 2 sombra, 3 contorno, 4 relieve
    val rot: Float = 0f,
    val spacing: Float = 0f,   // espacio entre letras, en alturas de letra
    val glow: Float = 0f,      // resplandor 0..1
    val glowColor: Int = -1,
    val alpha: Float = 1f,
    val backColor: Int = 0,    // color de la etiqueta; 0 = el de siempre
    val behind: Boolean = false,   // detrás de la persona
    val font: String = ""      // letra propia importada (nombre del archivo)
)

const val INK_PEN = 0
const val INK_MARKER = 1
/** pinta con la propia foto pixelada: para tapar caras, placas o datos */
const val INK_PIXEL = 2
const val INK_ARROW = 3
const val INK_LINE = 4
const val INK_RECT = 5
const val INK_OVAL = 6

/** formas que se definen solo con el punto de inicio y el final */
fun isShape(mode: Int) = mode == INK_ARROW || mode == INK_LINE || mode == INK_RECT || mode == INK_OVAL

/** los puntos por donde pasa el dibujo (para saber si el borrador lo tocó) */
fun outline(s: InkStroke): List<Float> {
    if (!isShape(s.mode) || s.pts.size < 4) return s.pts
    val x0 = s.pts[0]
    val y0 = s.pts[1]
    val x1 = s.pts[s.pts.size - 2]
    val y1 = s.pts[s.pts.size - 1]
    val out = ArrayList<Float>()
    for (i in 0..40) {
        val t = i / 40f
        when (s.mode) {
            INK_RECT -> {
                val x = x0 + (x1 - x0) * t
                val y = y0 + (y1 - y0) * t
                out.addAll(listOf(x, y0, x, y1, x0, y, x1, y))
            }
            INK_OVAL -> {
                val a = t * 2f * Math.PI.toFloat()
                out.add((x0 + x1) / 2f + cos(a) * abs(x1 - x0) / 2f)
                out.add((y0 + y1) / 2f + sin(a) * abs(y1 - y0) / 2f)
            }
            else -> { out.add(x0 + (x1 - x0) * t); out.add(y0 + (y1 - y0) * t) }
        }
    }
    return out
}

const val ERASE_OBJECT = 0
/** rellenar siguiendo el color de alrededor, sin reconstruir formas */
const val ERASE_SMOOTH = 1
/** devolver la foto tal como era */
const val ERASE_RESTORE = 2

/**
 * Un trazo del borrador: el recorrido del dedo (0..1 de la foto original), el radio (fracción del ancho),
 * si es un lazo (contorno que se rellena) y qué hace.
 */
data class Erase(val pts: List<Float>, val r: Float, val lasso: Boolean = false, val kind: Int = ERASE_OBJECT)

const val BACK_CLEAR = 0
const val BACK_COLOR = 1
const val BACK_BLUR = 2
const val BACK_PHOTO = 3

/** Retoque a mano del recorte del fondo: [keep] devuelve esa parte, si no la quita. Coordenadas de la foto original. */
data class Fix(val pts: List<Float>, val r: Float, val keep: Boolean, val lasso: Boolean = false, val tol: Float = 0f)

/** La foto sin su fondo y lo que se pone detrás. Sin [auto] no se busca nada: solo se quita lo que uno marque. */
data class Cutout(
    val back: Int = BACK_CLEAR, val color: Int = -1, val photo: String = "", val fixes: List<Fix> = emptyList(), val auto: Boolean = true
)

const val LOCAL_POINT = 0
const val LOCAL_TOP = 1
const val LOCAL_BOTTOM = 2
/** una zona pintada a mano */
const val LOCAL_PAINT = 3

/** Ajuste de una sola zona: un punto (con su radio) o un degradado desde arriba o abajo. */
data class Local(
    val id: Long, val kind: Int, val x: Float, val y: Float, val size: Float = 0.25f,
    val brightness: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f, val warmth: Float = 0f,
    val tint: Float = 0f, val sharpen: Float = 0f, val blur: Float = 0f,
    /** la zona pintada; los trazos de tipo [ERASE_RESTORE] la recortan */
    val marks: List<Erase> = emptyList()
) {
    val untouched get() = brightness == 0f && contrast == 0f && saturation == 0f && warmth == 0f && tint == 0f && sharpen == 0f && blur == 0f
}

/** grosor real de cada pincel respecto al elegido */
fun inkScale(mode: Int): Float = when (mode) { INK_MARKER -> 2.8f; INK_PIXEL -> 4f; else -> 1f }

/** pts = x0,y0,x1,y1,… normalizados (0..1) sobre la foto; width = fracción del ancho */
data class InkStroke(val color: Int, val width: Float, val pts: List<Float>, val mode: Int = INK_PEN, val style: Int = 0)

/* estilos del pixelado */
const val PIX_SMALL = 0
const val PIX_MEDIUM = 1
const val PIX_LARGE = 2
const val PIX_BLUR = 3
const val PIX_HEX = 4
const val PIX_BLACK = 5

/* estilos de línea del lápiz y las formas */
const val LINE_SOLID = 0
const val LINE_BORDER = 1
const val LINE_DASHED = 2

val FRAMES = listOf(
    "Sin marco", "Desenfoque", "Blanco", "Negro", "Polaroid", "Redondeado", "Línea", "Rollo", "Pantalla de cine",
    "Sombra", "Galería", "Crema", "Degradado", "Color", "Dorado", "Sello", "Fecha"
)
const val FRAME_DATE = 16

class TextStyleDef(val name: String, val face: () -> Typeface)

/** Las letras que vienen dentro de la app (assets/fonts). */
object Fonts {
    private lateinit var app: Context
    private val cache = HashMap<String, Typeface>()
    fun init(ctx: Context) { app = ctx.applicationContext }
    fun asset(file: String): Typeface = cache.getOrPut(file) {
        try { Typeface.createFromAsset(app.assets, "fonts/$file") } catch (e: Exception) { Typeface.DEFAULT_BOLD }
    }

    // ---------------------------------------------------- las letras que añade la persona

    private fun folder() = File(app.filesDir, "letras").apply { mkdirs() }
    private val mine = HashMap<String, Typeface>()

    fun ownList(): List<String> = folder().listFiles()?.map { it.name }?.sorted() ?: emptyList()

    fun own(name: String): Typeface? = mine[name] ?: try {
        File(folder(), name).takeIf { it.exists() }?.let { Typeface.createFromFile(it) }?.also { mine[name] = it }
    } catch (e: Exception) { null }

    /** Copia un archivo de letra (.ttf u .otf) dentro de la app. Devuelve su nombre, o null si no sirve. */
    fun add(uri: android.net.Uri): String? = try {
        var name = "letra.ttf"
        app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0) ?: name
        }
        name = name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").takeLast(60)
        require(name.lowercase().endsWith(".ttf") || name.lowercase().endsWith(".otf"))
        val bytes = app.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        require(bytes.size in 100..20_000_000)
        val head = java.nio.ByteBuffer.wrap(bytes, 0, 4).int
        // los primeros bytes de una letra de verdad
        require(head == 0x00010000 || head == 0x4F54544F || head == 0x74727565)
        File(folder(), name).writeBytes(bytes)
        mine.remove(name)
        name
    } catch (e: Exception) { null }
}

val TEXT_STYLES = listOf(
    TextStyleDef("Simple") { Typeface.create("sans-serif", Typeface.NORMAL) },
    TextStyleDef("Fuerte") { Typeface.create("sans-serif-black", Typeface.NORMAL) },
    TextStyleDef("Elegante") { Typeface.create("serif", Typeface.BOLD_ITALIC) },
    TextStyleDef("A mano") { Typeface.create("cursive", Typeface.BOLD) },
    TextStyleDef("Máquina") { Typeface.create("monospace", Typeface.BOLD) },
    TextStyleDef("Póster") { Typeface.create("sans-serif-condensed", Typeface.BOLD) },
    TextStyleDef("Impacto") { Fonts.asset("anton.ttf") },
    TextStyleDef("Moderna") { Fonts.asset("poppins.ttf") },
    TextStyleDef("Revista") { Fonts.asset("lora.ttf") },
    TextStyleDef("Cómic") { Fonts.asset("comic.ttf") },
    TextStyleDef("Caligrafía") { Fonts.asset("chorus.otf") },
    TextStyleDef("Bloque") { Fonts.asset("archivo.ttf") }
)
/** 0 sin fondo, 1 etiqueta, 2 sombra, 3 contorno, 4 relieve */
const val TEXT_BACKS = 5

data class EditState(
    val rot: Int = 0,
    val flip: Boolean = false,
    val straighten: Float = 0f,
    val crop: CropRect = CropRect(),
    val cropRatio: Int = 0,
    val filter: Int = 0,
    val filterAmt: Float = 1f,
    val exposure: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val fade: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val sharpen: Float = 0f,
    val texts: List<TextItem> = emptyList(),
    val strokes: List<InkStroke> = emptyList(),
    val frame: Int = 0,
    val frameSize: Float = 1f,
    val caption: String = "",
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val vibrance: Float = 0f,
    /** balance de blancos: ganancia de rojo, verde y azul; vacío = como salió */
    val wb: List<Float> = emptyList(),
    val clarity: Float = 0f,
    val structure: Float = 0f,
    val denoise: Float = 0f,
    val persV: Float = 0f,
    val persH: Float = 0f,
    val curveAll: List<Float> = emptyList(),
    val curveR: List<Float> = emptyList(),
    val curveG: List<Float> = emptyList(),
    val curveB: List<Float> = emptyList(),
    /** tono, saturación y luz de cada uno de los 8 colores; vacío = sin cambios */
    val hsl: List<Float> = emptyList(),
    val locals: List<Local> = emptyList(),
    val erases: List<Erase> = emptyList(),
    val cutout: Cutout? = null,
    /** tamaño exacto pedido al recortar; 0 = el que salga */
    val outW: Int = 0,
    val outH: Int = 0,
    /** la fecha que imprimen los filtros de cámara antigua */
    val stampDate: Long = 0L
)

/** Cómo se guarda la copia. maxSide 0 = tamaño original; format 0 JPG, 1 PNG, 2 WebP. */
data class ExportOptions(val maxSide: Int = 0, val format: Int = 0, val quality: Int = 95)

/** Dónde queda la foto dentro del resultado según el marco. */
class FrameBox(val width: Int, val height: Int, val left: Float, val top: Float)

/** Las imágenes ya preparadas con las que se pinta (vista previa y guardado usan las mismas reglas). */
class Layers(
    val photo: Bitmap, val mosaics: Map<Int, Bitmap>, val soft: Bitmap?,
    /** lo que va detrás de una foto sin fondo: una imagen o un color (0 = transparente) */
    val back: Bitmap? = null, val backColor: Int = 0,
    /** la persona sola, para pintar texto por detrás de ella */
    val front: Bitmap? = null,
    val cutOut: Boolean = false,
    /** dónde van los destellos: x, y (0..1) y fuerza */
    val glints: List<FloatArray> = emptyList()
)

object Pipeline {
    fun squareThumb(src: Bitmap, size: Int): Bitmap {
        val s = min(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - s) / 2, (src.height - s) / 2, s, s)
        return Bitmap.createScaledBitmap(sq, size, size, true)
    }

    /** "Auto": mira los tonos de la foto y corrige luz, blancos, negros y la dominante de color. */
    fun auto(src: Bitmap, st: EditState): EditState {
        val small = Bitmap.createScaledBitmap(src, 96, 96, true)
        val px = IntArray(96 * 96)
        small.getPixels(px, 0, 96, 0, 0, 96, 96)
        val hist = IntArray(256)
        var sum = 0L
        var sr = 0f
        var sg = 0f
        var sb = 0f
        for (p in px) {
            val r = (p shr 16) and 255
            val g = (p shr 8) and 255
            val b = p and 255
            val l = (r * 54 + g * 183 + b * 19) shr 8
            hist[l]++
            sum += l
            sr += r; sg += g; sb += b
        }
        fun percentile(q: Float): Int {
            var seen = 0
            val goal = (px.size * q).toInt()
            for (v in 0..255) { seen += hist[v]; if (seen >= goal) return v }
            return 255
        }
        val lo = percentile(0.01f)
        val hi = percentile(0.99f)
        val mean = sum.toFloat() / px.size
        return st.copy(
            exposure = 0f,
            brightness = ((118f - mean) * 0.2f).coerceIn(-10f, 20f).roundToInt().toFloat(),
            contrast = (6f + max(0f, 200f - (hi - lo)) * 0.08f).coerceAtMost(16f).roundToInt().toFloat(),
            whites = if (hi < 235) ((235 - hi) * 0.5f).coerceAtMost(28f).roundToInt().toFloat() else 0f,
            blacks = if (lo > 20) -((lo - 20) * 0.6f).coerceAtMost(26f).roundToInt().toFloat() else 0f,
            shadows = if (mean < 95f) 24f else 8f,
            highlights = if (mean > 170f) -18f else -5f,
            vibrance = 16f,
            saturation = 0f,
            clarity = 14f,
            sharpen = max(st.sharpen, 20f),
            // solo se corrige una parte de la dominante: un atardecer debe seguir siendo cálido
            wb = Engine.neutralize(sr / px.size, sg / px.size, sb / px.size, 0.4f, 0.07f)
        )
    }

    // ---------------------------------------------------------- preparación (pesada, en segundo plano)

    /** Reducir por mitades da un promedio de verdad (no salta puntos). */
    private fun average(b: Bitmap, w: Int, h: Int): Bitmap {
        var s = b
        while (s.width / 2 >= w && s.height / 2 >= h) s = Bitmap.createScaledBitmap(s, s.width / 2, s.height / 2, true)
        return Bitmap.createScaledBitmap(s, w, h, true)
    }

    /** La imagen con la que se tapa, según el estilo de pixelado. */
    fun mosaic(b: Bitmap, style: Int): Bitmap {
        fun grid(cols: Int) = average(b, cols, max(1, (cols.toFloat() * b.height / b.width).roundToInt()))
        return when (style) {
            PIX_SMALL -> grid(72)
            PIX_LARGE -> grid(22)
            PIX_BLUR -> average(grid(28), 112, max(1, 112 * b.height / b.width))
            PIX_HEX -> {
                val cols = 36
                val colors = grid(cols * 2)
                val w = min(900, max(b.width, cols * 8))
                val h = max(1, w * b.height / b.width)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                val r = w / cols / 1.732f
                val dx = r * 1.732f
                val dy = r * 1.5f
                val p = Paint()
                val hex = Path()
                var row = 0
                while ((row - 1) * dy < h) {
                    var x = if (row % 2 == 0) 0f else dx / 2f
                    while (x - dx < w) {
                        val y = row * dy
                        p.color = colors.getPixel(
                            (x / w * colors.width).toInt().coerceIn(0, colors.width - 1),
                            (y / h * colors.height).toInt().coerceIn(0, colors.height - 1)
                        )
                        hex.rewind()
                        for (i in 0..5) {
                            val a = Math.toRadians(60.0 * i - 90.0)
                            val px = x + (r + 0.6f) * cos(a).toFloat()
                            val py = y + (r + 0.6f) * sin(a).toFloat()
                            if (i == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
                        }
                        hex.close()
                        c.drawPath(hex, p)
                        x += dx
                    }
                    row++
                }
                out
            }
            else -> grid(42)
        }
    }

    fun mosaicStyles(st: EditState): Set<Int> =
        st.strokes.filter { it.mode == INK_PIXEL && it.style != PIX_BLACK }.map { it.style }.toSet()

    /** versión muy borrosa de la foto, para el marco "Desenfoque" */
    fun soft(b: Bitmap): Bitmap {
        val w = 24
        val h = max(1, w * b.height / b.width)
        var s = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, w * 4, h * 4, true), w, h, true)
        repeat(3) { s = Bitmap.createScaledBitmap(s, s.width * 2, s.height * 2, true) }
        return s
    }

    // ------------------------------------------------------------- fondo quitado

    /** Plantilla toda opaca, para recortar a mano sin recorte automático. */
    fun opaqueMask(photo: Bitmap): Bitmap {
        val k = min(1f, 1024f / max(photo.width, photo.height))
        return Bitmap.createBitmap(max(1, (photo.width * k).roundToInt()), max(1, (photo.height * k).roundToInt()), Bitmap.Config.ARGB_8888)
            .apply { eraseColor(-0x1000000) }
    }

    /** El recorte automático con los retoques a mano encima (coordenadas de la foto original). */
    fun fixedMask(auto: Bitmap, fixes: List<Fix>, photo: Bitmap): Bitmap {
        if (fixes.isEmpty()) return auto
        val out = auto.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        for (f in fixes) {
            if (f.pts.size < 2) continue
            if (f.tol > 0f) { Wand.apply(out, photo, f); continue }
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = -0x1000000
                if (!f.keep) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            Marks.draw(c, Erase(f.pts, f.r, f.lasso), w, h, p)
        }
        return out
    }

    // ------------------------------------------------------------- zonas pintadas

    /** Qué parte abarca una zona pintada (coordenadas de la foto original, borde suave). */
    fun zoneMask(l: Local, w: Int, h: Int): Bitmap {
        val k = min(1f, 1024f / max(w, h))
        val mw = max(1, (w * k).roundToInt())
        val mh = max(1, (h * k).roundToInt())
        val out = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        for (m in l.marks) {
            val p = Marks.white().apply {
                maskFilter = android.graphics.BlurMaskFilter(max(2f, mw * 0.008f), android.graphics.BlurMaskFilter.Blur.NORMAL)
                if (m.kind == ERASE_RESTORE) xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            }
            Marks.draw(c, m, mw.toFloat(), mh.toFloat(), p)
        }
        return out
    }

    /**
     * La foto ya revelada [photo] con los ajustes de las zonas pintadas. [w] y [h]: la foto antes de girar y
     * recortar. Devuelve [photo] si no hay nada que hacer.
     */
    fun zones(photo: Bitmap, st: EditState, w: Int, h: Int): Bitmap {
        val list = st.locals.filter { it.kind == LOCAL_PAINT && !it.untouched && it.marks.isNotEmpty() }
        if (list.isEmpty()) return photo
        val out = photo.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        for (l in list) {
            var changed = Gpu.develop(
                out, EditState(
                    brightness = l.brightness, contrast = l.contrast, saturation = l.saturation, warmth = l.warmth,
                    tint = l.tint, sharpen = l.sharpen
                )
            )
            if (l.blur > 0f) {
                val soft = blurred(changed)
                val mixed = changed.copy(Bitmap.Config.ARGB_8888, true)
                Canvas(mixed).drawBitmap(soft, null, RectF(0f, 0f, mixed.width.toFloat(), mixed.height.toFloat()),
                    Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (l.blur * 2.55f).roundToInt().coerceIn(0, 255) })
                if (changed !== out) changed.recycle()
                soft.recycle()
                changed = mixed
            }
            if (changed === out) continue
            val mask = shapeMask(zoneMask(l, w, h), w, h, st)
            val part = cut(changed, mask)
            c.drawBitmap(part, 0f, 0f, null)
            part.recycle()
            changed.recycle()
            mask.recycle()
        }
        return out
    }

    // ------------------------------------------------------------- destellos y fecha

    /** Los puntos de luz más fuertes de la foto, separados entre sí: ahí se pintan las estrellas. */
    fun glints(photo: Bitmap): List<FloatArray> {
        val w = 96
        val h = max(1, 96 * photo.height / photo.width)
        val small = average(photo, w, h)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== photo) small.recycle()
        val lum = IntArray(w * h) { (((px[it] shr 16) and 255) * 54 + ((px[it] shr 8) and 255) * 183 + (px[it] and 255) * 19) shr 8 }
        val top = lum.maxOrNull() ?: 0
        val floor = max(150, (top * 0.82f).roundToInt())
        val found = ArrayList<FloatArray>()
        for (i in lum.indices.sortedByDescending { lum[it] }) {
            if (lum[i] < floor || found.size >= 14) break
            val x = (i % w + 0.5f) / w
            val y = (i / w + 0.5f) / h
            if (found.none { hypot((it[0] - x) * w, (it[1] - y) * h) < 11f }) {
                found.add(floatArrayOf(x, y, 0.55f + 0.45f * (lum[i] - floor) / max(1f, (top - floor).toFloat())))
            }
        }
        return found
    }

    private fun drawGlints(c: Canvas, list: List<FloatArray>, w: Float, h: Float, amount: Float) {
        for (g in list) {
            val x = g[0] * w
            val y = g[1] * h
            val r = max(w, h) * 0.038f * g[2] * (0.4f + 0.6f * amount)
            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(x, y, r * 0.55f, intArrayOf(0xF2FFFFFF.toInt(), 0x66FFF2D0, 0x00FFFFFF), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            }
            c.drawCircle(x, y, r * 0.55f, halo)
            val ray = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = -0x1
                alpha = (230 * amount).roundToInt().coerceIn(0, 255)
            }
            val thin = r * 0.075f
            val star = Path().apply {
                moveTo(x - r, y); lineTo(x - thin, y - thin); lineTo(x, y - r); lineTo(x + thin, y - thin)
                lineTo(x + r, y); lineTo(x + thin, y + thin); lineTo(x, y + r); lineTo(x - thin, y + thin); close()
            }
            c.drawPath(star, ray)
        }
    }

    /** La fecha impresa en la foto, como la de las cámaras de antes (1 cámara digital, 2 videocámara). */
    private fun drawStamp(c: Canvas, kind: Int, date: Long, w: Float, h: Float, amount: Float) {
        if (kind == 0 || date <= 0L) return
        val size = max(w, h) * 0.034f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("monospace", Typeface.BOLD)
            textSize = size
            alpha = (255 * amount).roundToInt().coerceIn(0, 255)
        }
        fun say(text: String, x: Float, y: Float, color: Int, align: Paint.Align) {
            p.textAlign = align
            p.color = color
            p.alpha = (255 * amount).roundToInt().coerceIn(0, 255)
            p.setShadowLayer(size * 0.18f, 0f, 0f, if (kind == 1) 0xAAFF5A00.toInt() else 0x99000000.toInt())
            c.drawText(text, x, y, p)
        }
        val at = java.util.Date(date)
        val edge = size * 1.1f
        fun format(f: String) = java.text.SimpleDateFormat(f, java.util.Locale.US).format(at).uppercase(java.util.Locale.US)
        if (kind == 1) say(format("''yy  MM  dd"), w - edge, h - edge, 0xFFFFA42B.toInt(), Paint.Align.RIGHT)
        else {
            say("PLAY \u25B6", edge, edge + size, -0x1, Paint.Align.LEFT)
            say("SP", w - edge, edge + size, -0x1, Paint.Align.RIGHT)
            say(format("hh:mm a"), edge, h - edge - size * 1.25f, -0x1, Paint.Align.LEFT)
            say(format("MMM. dd yyyy"), edge, h - edge, -0x1, Paint.Align.LEFT)
        }
    }

    /** El recorte puesto igual que la foto: mismo giro, recorte y perspectiva. [w] y [h]: la foto original. */
    fun shapeMask(mask: Bitmap, w: Int, h: Int, st: EditState): Bitmap {
        val g = Engine.geometry(w, h, st)
        // no hace falta que mida tanto como la foto: al aplicarla se estira
        val k = min(1f, 1600f / max(g.width, g.height))
        val out = Bitmap.createBitmap(max(1, (g.width * k).roundToInt()), max(1, (g.height * k).roundToInt()), Bitmap.Config.ARGB_8888)
        val m = Matrix(g.matrix).apply { preScale(w / mask.width.toFloat(), h / mask.height.toFloat()) }
        val c = Canvas(out)
        c.scale(out.width / g.width.toFloat(), out.height / g.height.toFloat())
        c.drawBitmap(mask, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** La foto dejando solo lo que marca [mask]. */
    fun cut(photo: Bitmap, mask: Bitmap, into: Bitmap? = null): Bitmap {
        val out = if (into != null && into.width == photo.width && into.height == photo.height) into
        else Bitmap.createBitmap(photo.width, photo.height, Bitmap.Config.ARGB_8888)
        out.eraseColor(0)
        val c = Canvas(out)
        c.drawBitmap(photo, 0f, 0f, null)
        c.drawBitmap(mask, null, RectF(0f, 0f, photo.width.toFloat(), photo.height.toFloat()),
            Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return out
    }

    /** La propia foto muy desenfocada, para dejarla detrás de la persona. */
    fun blurred(b: Bitmap): Bitmap {
        val w = 72
        val h = max(1, w * b.height / b.width)
        var s = average(b, w, h)
        s = Bitmap.createScaledBitmap(s, w * 3, h * 3, true)
        return Bitmap.createScaledBitmap(s, w * 8, h * 8, true)
    }

    fun backPicture(path: String): Bitmap? = if (path.isEmpty()) null else try { Repo.loadBitmap(path, 2048) } catch (e: Throwable) { null }

    fun layers(photo: Bitmap, st: EditState, mask: Bitmap? = null, person: Bitmap? = null): Layers {
        val cutout = st.cutout?.takeIf { mask != null }
        return Layers(
            if (cutout == null) photo else cut(photo, mask!!),
            mosaicStyles(st).associateWith { mosaic(photo, it) },
            if (needsSoft(st.frame)) soft(photo) else null,
            when (cutout?.back) { BACK_BLUR -> blurred(photo); BACK_PHOTO -> backPicture(cutout.photo); else -> null },
            if (cutout?.back == BACK_COLOR) cutout.color else 0,
            if (cutout == null) person?.let { cut(photo, it) } else null,
            cutout != null,
            if (Filters.all.getOrNull(st.filter)?.glint == true) glints(photo) else emptyList()
        )
    }

    /** marcos cuyo fondo sale de los colores de la propia foto */
    fun needsSoft(frame: Int) = frame == 1 || frame == 12 || frame == 13

    // ---------------------------------------------------------- pintado (ligero: en vivo y al guardar)

    fun frameBox(frame: Int, w: Int, h: Int, thick: Float = 1f): FrameBox {
        val edge = (w * 0.045f * thick).coerceAtLeast(2f)
        fun box(l: Float, t: Float, r: Float, b: Float) = FrameBox((w + l + r).roundToInt(), (h + t + b).roundToInt(), l, t)
        fun all(e: Float) = box(e, e, e, e)
        return when (frame) {
            1 -> {
                // lienzo vertical 4:5 (el de las redes) con la foto completa dentro
                val grow = 1f + 0.08f * thick
                val ow = max(w * grow, h * grow * 0.8f)
                val oh = ow * 1.25f
                FrameBox(ow.roundToInt(), oh.roundToInt(), (ow - w) / 2f, (oh - h) / 2f)
            }
            2, 3, 5 -> all(edge)
            4 -> box(edge, edge, edge, max(edge, w * 0.2f))
            6 -> all(w * 0.07f * thick)
            7 -> box(0f, w * 0.11f, 0f, w * 0.11f)
            8 -> box(0f, h * 0.11f * thick, 0f, h * 0.11f * thick)
            9 -> all(w * 0.09f * thick)
            10 -> all(w * 0.13f * thick)
            11 -> all(w * 0.065f * thick)
            12, 13 -> all(w * 0.08f * thick)
            14 -> all(w * 0.07f * thick)
            15 -> all(w * 0.1f * thick.coerceAtLeast(0.7f))
            FRAME_DATE -> box(edge, edge, edge, max(edge, w * 0.13f))
            else -> FrameBox(w, h, 0f, 0f)
        }
    }

    /** Todo lo que va detrás de la foto. */
    private fun drawMat(c: Canvas, st: EditState, frame: Int, box: FrameBox, layers: Layers) {
        val w = layers.photo.width.toFloat()
        val h = layers.photo.height.toFloat()
        val all = RectF(0f, 0f, box.width.toFloat(), box.height.toFloat())
        val photo = RectF(box.left, box.top, box.left + w, box.top + h)
        fun fill(color: Int) = c.drawRect(all, Paint().apply { this.color = color })
        fun line(inset: Float, width: Float, color: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = width; this.color = color }
            c.drawRect(photo.left - inset, photo.top - inset, photo.right + inset, photo.bottom + inset, p)
        }
        fun sample(fx: Float, fy: Float): Int {
            val s = layers.soft ?: return -0x888889
            return s.getPixel((fx * (s.width - 1)).toInt(), (fy * (s.height - 1)).toInt())
        }
        fun shadow(radius: Float, dy: Float, strength: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -0x1; setShadowLayer(radius, 0f, dy, strength shl 24) }
            c.drawRect(photo, p)
        }

        when (frame) {
            1 -> {
                val soft = layers.soft
                if (soft != null) {
                    // la foto borrosa cubre todo el lienzo
                    val s = max(box.width / soft.width.toFloat(), box.height / soft.height.toFloat())
                    val p = Paint(Paint.FILTER_BITMAP_FLAG)
                    val dx = (box.width - soft.width * s) / 2f
                    val dy = (box.height - soft.height * s) / 2f
                    c.save()
                    c.clipRect(all)
                    c.drawBitmap(soft, null, RectF(dx, dy, dx + soft.width * s, dy + soft.height * s), p)
                    c.drawColor(0x33000000)
                    c.restore()
                }
            }
            2, 4, 5 -> fill(-0x1)
            3, 7, 8 -> fill(-0x1000000)
            6 -> {
                fill(-0x1)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w * 0.004f; color = -0xEDEDEA }
                c.drawRect(box.left / 2f, box.top / 2f, box.width - box.left / 2f, box.height - box.top / 2f, p)
            }
            9 -> {
                fill(0xFFF1F1F4.toInt())
                shadow(box.left * 0.55f, box.left * 0.22f, 0x55)
            }
            10 -> {
                fill(0xFFFCFBF8.toInt())
                line(box.left * 0.28f, max(1f, w * 0.0035f), 0xFF2A2A2E.toInt())
                shadow(box.left * 0.08f, box.left * 0.03f, 0x33)
            }
            11 -> {
                fill(0xFFF3E9D2.toInt())
                line(box.left * 0.22f, max(1f, w * 0.006f), 0xFF9C7B52.toInt())
            }
            12 -> {
                val p = Paint(Paint.DITHER_FLAG)
                p.shader = LinearGradient(0f, 0f, all.right, all.bottom, sample(0.15f, 0.15f), sample(0.85f, 0.85f), Shader.TileMode.CLAMP)
                c.drawRect(all, p)
                shadow(box.left * 0.4f, box.left * 0.15f, 0x55)
            }
            13 -> {
                fill(sample(0.5f, 0.5f))
                shadow(box.left * 0.3f, box.left * 0.1f, 0x44)
            }
            14 -> {
                val p = Paint(Paint.DITHER_FLAG)
                p.shader = LinearGradient(
                    0f, 0f, all.right, all.bottom,
                    intArrayOf(0xFF7A5A1E.toInt(), 0xFFF2D582.toInt(), 0xFFA87C2C.toInt(), 0xFFFBE9A6.toInt(), 0xFF6E4F17.toInt()),
                    null, Shader.TileMode.CLAMP
                )
                c.drawRect(all, p)
                line(box.left * 0.36f, box.left * 0.1f, 0xFF5B3F0F.toInt())
                line(box.left * 0.08f, box.left * 0.16f, 0xFF201808.toInt())
            }
            15 -> {
                val back = 0xFF26272D.toInt()
                fill(back)
                val m = box.left * 0.34f
                val stamp = RectF(m, m, all.right - m, all.bottom - m)
                c.drawRect(stamp, Paint().apply { color = -0x1 })
                val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = back }
                val r = box.left * 0.13f
                val nx = max(3, (stamp.width() / (r * 3f)).roundToInt())
                val ny = max(3, (stamp.height() / (r * 3f)).roundToInt())
                for (i in 0..nx) {
                    val x = stamp.left + stamp.width() * i / nx
                    c.drawCircle(x, stamp.top, r, hole)
                    c.drawCircle(x, stamp.bottom, r, hole)
                }
                for (i in 0..ny) {
                    val y = stamp.top + stamp.height() * i / ny
                    c.drawCircle(stamp.left, y, r, hole)
                    c.drawCircle(stamp.right, y, r, hole)
                }
            }
            FRAME_DATE -> {
                fill(-0x1)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF33333A.toInt()
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create("serif", Typeface.ITALIC)
                    textSize = w * 0.047f
                }
                val space = box.height - photo.bottom
                c.drawText(st.caption, box.width / 2f, photo.bottom + space / 2f - (p.ascent() + p.descent()) / 2f, p)
            }
        }
        if (frame == 7) {
            val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -0x1 }
            val size = w * 0.045f
            var x = w * 0.03f
            while (x + size < w) {
                for (y in floatArrayOf(box.top * 0.28f, box.height - box.top * 0.72f)) {
                    c.drawRoundRect(RectF(x, y, x + size, y + size * 0.95f), size * 0.25f, size * 0.25f, hole)
                }
                x += size * 2f
            }
        }
    }

    private fun path(pts: List<Float>, w: Float, h: Float): Path {
        val p = Path()
        p.moveTo(pts[0] * w, pts[1] * h)
        var i = 2
        while (i + 3 < pts.size) {
            // curvas suaves entre los puntos medios
            val x = pts[i] * w
            val y = pts[i + 1] * h
            p.quadTo(x, y, (x + pts[i + 2] * w) / 2f, (y + pts[i + 3] * h) / 2f)
            i += 2
        }
        if (i + 1 < pts.size) p.lineTo(pts[i] * w, pts[i + 1] * h)
        return p
    }

    /** El pixelado: cuadros enteros (como un mosaico de verdad), no una mancha con bordes redondos. */
    private fun drawBlocks(c: Canvas, s: InkStroke, w: Float, h: Float, m: Bitmap, radius: Float) {
        val cw = w / m.width
        val ch = h / m.height
        val cells = HashSet<Int>()
        fun touch(x: Float, y: Float) {
            for (i in max(0, ((x - radius) / cw).toInt())..min(m.width - 1, ((x + radius) / cw).toInt())) {
                for (j in max(0, ((y - radius) / ch).toInt())..min(m.height - 1, ((y + radius) / ch).toInt())) {
                    val dx = x - x.coerceIn(i * cw, (i + 1) * cw)
                    val dy = y - y.coerceIn(j * ch, (j + 1) * ch)
                    if (dx * dx + dy * dy <= radius * radius * 0.7f) cells.add(j * m.width + i)
                }
            }
        }
        touch(s.pts[0] * w, s.pts[1] * h)
        val step = max(1f, min(cw, ch) / 2f)
        var i = 2
        while (i + 1 < s.pts.size) {
            val x0 = s.pts[i - 2] * w
            val y0 = s.pts[i - 1] * h
            val x1 = s.pts[i] * w
            val y1 = s.pts[i + 1] * h
            val n = max(1, (hypot(x1 - x0, y1 - y0) / step).toInt())
            for (k in 1..n) touch(x0 + (x1 - x0) * k / n, y0 + (y1 - y0) * k / n)
            i += 2
        }
        val p = Paint()
        for (cell in cells) {
            val x = cell % m.width
            val y = cell / m.width
            p.color = m.getPixel(x, y) or -0x1000000
            c.drawRect(x * cw, y * ch, (x + 1) * cw + 0.5f, (y + 1) * ch + 0.5f, p)
        }
    }

    fun drawStroke(c: Canvas, s: InkStroke, w: Float, h: Float, mosaics: Map<Int, Bitmap>) {
        if (s.pts.size < 2) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = s.color
        if (s.mode == INK_MARKER) p.color = (s.color and 0x00FFFFFF) or 0x66000000
        val thick = s.width * inkScale(s.mode) * w
        p.strokeWidth = thick
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        if (s.mode == INK_PIXEL) {
            val mosaic = mosaics[s.style]
            p.color = -0x1000000
            if (s.style != PIX_BLACK) {
                if (mosaic == null) p.color = 0xAAB0B0B0.toInt()
                else if (s.style == PIX_SMALL || s.style == PIX_MEDIUM || s.style == PIX_LARGE) {
                    drawBlocks(c, s, w, h, mosaic, thick / 2f)
                    return
                } else p.shader = BitmapShader(mosaic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setScale(w / mosaic.width, h / mosaic.height) })
                }
                p.isFilterBitmap = true
            }
        }
        if (s.pts.size == 2) {
            p.style = Paint.Style.FILL
            c.drawCircle(s.pts[0] * w, s.pts[1] * h, thick / 2f, p)
            return
        }
        p.style = Paint.Style.STROKE

        val x0 = s.pts[0] * w
        val y0 = s.pts[1] * h
        val x1 = s.pts[s.pts.size - 2] * w
        val y1 = s.pts[s.pts.size - 1] * h
        val shape = when (s.mode) {
            INK_LINE -> Path().apply { moveTo(x0, y0); lineTo(x1, y1) }
            INK_RECT -> Path().apply { addRoundRect(RectF(min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1)), thick, thick, Path.Direction.CW) }
            INK_OVAL -> Path().apply { addOval(RectF(min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1)), Path.Direction.CW) }
            INK_ARROW -> Path().apply {
                // una flecha recta desde donde se empezó hasta donde se soltó
                val a = atan2(y1 - y0, x1 - x0)
                val head = min(thick * 4.5f, hypot(x1 - x0, y1 - y0) * 0.6f)
                moveTo(x0, y0); lineTo(x1, y1)
                moveTo(x1 - head * cos(a - 0.5f), y1 - head * sin(a - 0.5f))
                lineTo(x1, y1)
                lineTo(x1 - head * cos(a + 0.5f), y1 - head * sin(a + 0.5f))
            }
            else -> path(s.pts, w, h)
        }
        val inked = s.mode != INK_PIXEL && s.mode != INK_MARKER
        if (inked && s.style == LINE_BORDER) {
            val dark = android.graphics.Color.luminance(s.color) < 0.6f
            val edge = Paint(p).apply {
                color = if (dark) -0x1 else 0xFF15151A.toInt()
                strokeWidth = thick * 1.7f
                setShadowLayer(thick * 0.6f, 0f, thick * 0.2f, 0x66000000)
            }
            c.drawPath(shape, edge)
        }
        if (inked && s.style == LINE_DASHED) p.pathEffect = DashPathEffect(floatArrayOf(thick * 1.8f, thick * 2f), 0f)
        c.drawPath(shape, p)
    }

    private fun textPaint(t: TextItem, photoW: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = t.size * photoW
        textAlign = Paint.Align.CENTER
        typeface = (if (t.font.isNotEmpty()) Fonts.own(t.font) else null) ?: TEXT_STYLES.getOrElse(t.style) { TEXT_STYLES[0] }.face()
        letterSpacing = t.spacing
    }

    /** Ancho y alto que ocupa un texto, en píxeles de la foto. */
    fun textBox(t: TextItem, photoW: Float): Pair<Float, Float> {
        val p = textPaint(t, photoW)
        val lines = t.text.split('\n')
        val w = lines.maxOf { p.measureText(it) } + p.textSize * 0.7f
        return w to p.textSize * (1.2f * lines.size + 0.3f)
    }

    fun drawText(c: Canvas, t: TextItem, w: Float, h: Float) {
        val p = textPaint(t, w)
        val (bw, bh) = textBox(t, w)
        val cx = t.x * w
        val cy = t.y * h
        c.save()
        c.rotate(t.rot, cx, cy)
        if (t.alpha < 1f) c.saveLayerAlpha(
            cx - bw, cy - bh, cx + bw, cy + bh, (t.alpha * 255f).roundToInt().coerceIn(0, 255)
        )
        val dark = android.graphics.Color.luminance(t.color) < 0.45f
        var color = t.color
        if (t.back == 1 || t.back == 2) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG)
            bg.color = if (t.back == 1) t.color else 0x99000000.toInt()
            if (t.back == 1) color = if (dark) -0x1 else -0xEDEDEA
            if (t.backColor != 0) {
                // con color de etiqueta propio, la letra conserva el suyo
                bg.color = if (t.back == 2) (t.backColor and 0x00FFFFFF) or 0xAA000000.toInt() else t.backColor
                color = t.color
            }
            val r = p.textSize * 0.45f
            c.drawRoundRect(RectF(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f), r, r, bg)
        } else if (t.back == 0) {
            p.setShadowLayer(p.textSize * 0.14f, 0f, p.textSize * 0.03f, if (dark) 0x88FFFFFF.toInt() else 0x99000000.toInt())
        }
        p.color = color
        val lines = t.text.split('\n')
        val lh = p.textSize * 1.2f
        val top = cy - lh * (lines.size - 1) / 2f - (p.descent() + p.ascent()) / 2f
        lines.forEachIndexed { i, line ->
            val y = top + i * lh
            if (t.glow > 0f) {
                val light = Paint(p).apply { this.color = t.glowColor; setShadowLayer(p.textSize * (0.12f + 0.5f * t.glow), 0f, 0f, t.glowColor) }
                repeat(1 + (t.glow * 3f).roundToInt()) { c.drawText(line, cx, y, light) }
            }
            if (t.back == 3) {
                val edge = Paint(p).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = p.textSize * 0.16f
                    strokeJoin = Paint.Join.ROUND
                    this.color = if (dark) -0x1 else 0xFF15151A.toInt()
                }
                c.drawText(line, cx, y, edge)
            }
            if (t.back == 4) {
                val side = Paint(p).apply { this.color = if (dark) 0xFFD8D8DE.toInt() else 0xFF232329.toInt() }
                for (k in 10 downTo 1) c.drawText(line, cx + p.textSize * 0.008f * k, y + p.textSize * 0.008f * k, side)
            }
            c.drawText(line, cx, y, p)
        }
        if (t.alpha < 1f) c.restore()
        c.restore()
    }

    /**
     * Pinta el resultado completo (marco, foto con color, viñeta, grano, dibujo y texto)
     * en coordenadas del resultado. La vista previa y el archivo guardado salen de aquí.
     */
    fun draw(c: Canvas, st: EditState, layers: Layers, extra: Boolean = true, empty: Paint? = null) {
        val w = layers.photo.width.toFloat()
        val h = layers.photo.height.toFloat()
        val frame = if (extra) st.frame else 0
        val box = frameBox(frame, layers.photo.width, layers.photo.height, st.frameSize)
        drawMat(c, st, frame, box, layers)

        c.save()
        c.translate(box.left, box.top)
        val photo = RectF(0f, 0f, w, h)
        c.save()
        if (frame == 5) c.clipPath(Path().apply { addRoundRect(photo, w * 0.06f, w * 0.06f, Path.Direction.CW) })
        else c.clipRect(photo)

        val back = layers.back
        if (back != null) {
            // detrás de la persona: la otra imagen cubre todo, sin deformarse
            val k = max(w / back.width, h / back.height)
            val bw = back.width * k
            val bh = back.height * k
            c.drawBitmap(back, null, RectF((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f), Paint(Paint.FILTER_BITMAP_FLAG))
        } else if (layers.backColor != 0) c.drawRect(photo, Paint().apply { color = layers.backColor })
        // en pantalla, lo que quedó transparente se ve como un tablero
        else if (empty != null) c.drawRect(photo, empty)
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        // el texto "detrás" va entre el fondo y la persona
        if (!layers.cutOut) c.drawBitmap(layers.photo, 0f, 0f, smooth)
        if (extra) for (t in st.texts) if (t.behind) drawText(c, t, w, h)
        if (layers.cutOut) c.drawBitmap(layers.photo, 0f, 0f, smooth)
        else layers.front?.let { c.drawBitmap(it, 0f, 0f, smooth) }

        if (extra) {
            val look = Filters.all.getOrNull(st.filter)
            if (look != null && st.filterAmt > 0f) {
                if (look.glint) drawGlints(c, layers.glints, w, h, st.filterAmt)
                drawStamp(c, look.stamp, st.stampDate, w, h, st.filterAmt)
            }
            for (s in st.strokes) drawStroke(c, s, w, h, layers.mosaics)
            for (t in st.texts) if (!t.behind) drawText(c, t, w, h)
        }
        c.restore()
        c.restore()
    }

    fun needsPerson(st: EditState): Boolean = st.cutout?.auto == true || st.texts.any { it.behind }

    /**
     * El resultado como imagen nueva. [retouch] pone lo borrado; [person] es el recorte que ya se calculó
     * en pantalla (así la copia sale igual y no se vuelve a calcular).
     */
    fun render(src: Bitmap, st: EditState, own: Boolean = false, retouch: Retoucher? = null, person: Bitmap? = null): Bitmap {
        // [own]: [src] es solo de este guardado y se puede soltar en cuanto deja de hacer falta
        fun drop(b: Bitmap, keep: Collection<Bitmap?>) { if (own && keep.none { it === b }) b.recycle() }
        var clean = src
        if (st.erases.isNotEmpty() && retouch != null) {
            clean = src.copy(Bitmap.Config.ARGB_8888, true)
            retouch.apply(clean, src, st.erases)
            drop(src, listOf(clean))
        }
        val who = if (needsPerson(st)) person ?: Ai.subject(clean) else null
        val auto = st.cutout?.let { fixedMask(if (it.auto) who!! else opaqueMask(clean), it.fixes, clean) }
        // los modelos ocupan mucha memoria: se sueltan antes de trabajar a tamaño completo
        if (st.erases.isNotEmpty() || who != null) Ai.release()
        val mask = auto?.let { shapeMask(it, clean.width, clean.height, st) }
        val whoShaped = if (who != null && st.cutout == null) shapeMask(who, clean.width, clean.height, st) else null
        val fullW = clean.width
        val fullH = clean.height
        val shaped = Engine.shape(clean, st)
        if (clean !== src) { if (shaped !== clean) clean.recycle() } else drop(src, listOf(shaped))
        val developed = Gpu.develop(shaped, st)
        if (developed !== shaped) drop(shaped, listOf(developed))
        val photo = zones(developed, st, fullW, fullH)
        if (photo !== developed && developed !== src) developed.recycle()
        val layers = layers(photo, st, mask, whoShaped)
        val behind = listOf(layers.soft, layers.back, layers.front) + layers.mosaics.values
        drop(photo, behind + layers.photo)
        val box = frameBox(st.frame, layers.photo.width, layers.photo.height, st.frameSize)
        var out = Bitmap.createBitmap(box.width, box.height, Bitmap.Config.ARGB_8888)
        draw(Canvas(out), st, layers)
        drop(layers.photo, behind + out)
        // tamaño exacto pedido al recortar (con marco, ese tamaño manda en el lado mayor)
        if (st.outW > 0 && st.outH > 0) {
            val exact = st.frame == 0
            val k = max(st.outW, st.outH) / max(out.width, out.height).toFloat()
            val tw = if (exact) st.outW else max(1, (out.width * k).roundToInt())
            val th = if (exact) st.outH else max(1, (out.height * k).roundToInt())
            if (tw != out.width || th != out.height) {
                val sized = average(out, tw, th)
                if (sized !== out) out.recycle()
                out = sized
            }
        }
        return out
    }

    /**
     * Cuánto puede medir el lado mayor sin que el teléfono cierre la app por falta de memoria:
     * al guardar hay hasta unas cinco imágenes completas a la vez y se usa como mucho media memoria libre.
     */
    private fun safeSide(ctx: Context, path: String): Int {
        val info = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        val (w, h) = Repo.imageSize(path)
        if (w <= 0 || h <= 0) return 8192
        // 12 megapíxeles (una foto normal de teléfono) caben siempre; más, según la memoria libre
        val pixels = max(12_600_000L, info.availMem / 2 / 16)
        val k = min(1.0, sqrt(pixels / (w.toDouble() * h)))
        return (max(w, h) * k).toInt()
    }

    private val EXIF_KEPT = listOf(
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_ISO_SPEED_RATINGS, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FLASH,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF
    )

    /** La copia conserva la cámara y el lugar de la original. */
    private fun keepExif(from: String, to: File) {
        try {
            val a = ExifInterface(from)
            val b = ExifInterface(to.path)
            for (tag in EXIF_KEPT) a.getAttribute(tag)?.let { b.setAttribute(tag, it) }
            b.saveAttributes()
        } catch (e: Exception) { android.util.Log.w("ProGallery", "exif", e) }
    }

    /** Guarda SIEMPRE una copia (_edit); el original no se toca. Devuelve el archivo y su tamaño, o null. */
    fun saveEdited(
        ctx: Context, m: Media, st: EditState, options: ExportOptions = ExportOptions(),
        retouch: Retoucher? = null, person: Bitmap? = null
    ): Pair<File, String>? {
        Ai.release()
        val wanted = min(if (options.maxSide > 0) options.maxSide else 8192, safeSide(ctx, m.path))
        // si el teléfono no tiene memoria para tanto, se baja un escalón
        for (side in listOf(wanted, 4096, 3072, 2048, 1600).filter { it <= wanted }.distinct()) {
            try {
                val out = render(Repo.loadBitmap(m.path, side), st, own = true, retouch = retouch, person = person)
                // sin fondo y transparente: el JPG no puede guardar huecos, va como PNG
                val kind = if (st.cutout?.back == BACK_CLEAR && options.format == 0) 1 else options.format
                val f = File(m.path)
                val dir = f.parentFile ?: return null
                val format = when (kind) { 1 -> Bitmap.CompressFormat.PNG; 2 -> Bitmap.CompressFormat.WEBP; else -> Bitmap.CompressFormat.JPEG }
                val ext = when (kind) { 1 -> ".png"; 2 -> ".webp"; else -> ".jpg" }
                dir.mkdirs()
                val target = Repo.uniqueFile(dir, f.nameWithoutExtension.removeSuffix("_edit") + "_edit" + ext)
                target.outputStream().use { out.compress(format, options.quality, it) }
                if (kind == 0) keepExif(m.path, target)
                Repo.scan(ctx, target.path)
                return target to "${out.width} × ${out.height}"
            } catch (e: OutOfMemoryError) {
                android.util.Log.w("ProGallery", "not enough memory at $side", e)
            } catch (e: Throwable) {
                android.util.Log.e("ProGallery", "could not save the edited copy", e)
                return null
            }
        }
        return null
    }
}
