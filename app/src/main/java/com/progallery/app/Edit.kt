package com.progallery.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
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
    val back: Int = 0,     // 0 sin fondo, 1 etiqueta de color, 2 sombra oscura
    val rot: Float = 0f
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

/** Un toque del corrector: centro (0..1 de la foto original) y radio (fracción del ancho). */
data class Spot(val x: Float, val y: Float, val r: Float)

const val LOCAL_POINT = 0
const val LOCAL_TOP = 1
const val LOCAL_BOTTOM = 2

/** Ajuste de una sola zona: un punto (con su radio) o un degradado desde arriba o abajo. */
data class Local(
    val id: Long, val kind: Int, val x: Float, val y: Float, val size: Float = 0.25f,
    val brightness: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f, val warmth: Float = 0f
)

/** grosor real de cada pincel respecto al elegido */
fun inkScale(mode: Int): Float = when (mode) { INK_MARKER -> 2.8f; INK_PIXEL -> 4f; else -> 1f }

/** pts = x0,y0,x1,y1,… normalizados (0..1) sobre la foto; width = fracción del ancho */
data class InkStroke(val color: Int, val width: Float, val pts: List<Float>, val mode: Int = INK_PEN)

val FRAMES = listOf(
    "Sin marco", "Desenfoque", "Blanco", "Negro", "Polaroid", "Redondeado", "Línea", "Rollo", "Pantalla de cine",
    "Sombra", "Galería", "Crema", "Degradado", "Color", "Dorado", "Sello", "Fecha"
)
const val FRAME_DATE = 16

class TextStyleDef(val name: String, val face: () -> Typeface)

val TEXT_STYLES = listOf(
    TextStyleDef("Simple") { Typeface.create("sans-serif", Typeface.NORMAL) },
    TextStyleDef("Fuerte") { Typeface.create("sans-serif-black", Typeface.NORMAL) },
    TextStyleDef("Elegante") { Typeface.create("serif", Typeface.BOLD_ITALIC) },
    TextStyleDef("A mano") { Typeface.create("cursive", Typeface.BOLD) },
    TextStyleDef("Máquina") { Typeface.create("monospace", Typeface.BOLD) },
    TextStyleDef("Póster") { Typeface.create("sans-serif-condensed", Typeface.BOLD) }
)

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
    val spots: List<Spot> = emptyList()
)

/** Cómo se guarda la copia. maxSide 0 = tamaño original; format 0 JPG, 1 PNG, 2 WebP. */
data class ExportOptions(val maxSide: Int = 0, val format: Int = 0, val quality: Int = 95)

/** [curves]: puntos (entrada, salida) para rojo, verde y azul; null = sin curva. */
class FilterPreset(val name: String, val m: FloatArray, val curves: Array<IntArray>? = null)

object Filters {
    fun lin(sr: Float, sg: Float, sb: Float, oR: Float, og: Float, ob: Float) = ColorMatrix(
        floatArrayOf(
            sr, 0f, 0f, 0f, oR,
            0f, sg, 0f, 0f, og,
            0f, 0f, sb, 0f, ob,
            0f, 0f, 0f, 1f, 0f
        )
    )

    fun sat(s: Float) = ColorMatrix().apply { setSaturation(s.coerceAtLeast(0f)) }

    fun contrast(c: Float, b: Float = 0f): ColorMatrix {
        val t = (1f - c) * 128f + b
        return lin(c, c, c, t, t, t)
    }

    private fun chain(vararg ms: ColorMatrix): FloatArray {
        val r = ColorMatrix()
        for (m in ms) r.postConcat(m)
        return r.array.copyOf()
    }

    /** Curva suave que pasa por los puntos (x0,y0, x1,y1, …). */
    private fun curve(vararg p: Int): IntArray {
        val n = p.size / 2
        val xs = FloatArray(n) { p[it * 2].toFloat() }
        val ys = FloatArray(n) { p[it * 2 + 1].toFloat() }
        val slope = FloatArray(n) { i ->
            val a = max(0, i - 1)
            val b = min(n - 1, i + 1)
            if (xs[b] == xs[a]) 0f else (ys[b] - ys[a]) / (xs[b] - xs[a])
        }
        return IntArray(256) { x ->
            var i = 0
            while (i < n - 2 && x > xs[i + 1]) i++
            val h = (xs[i + 1] - xs[i]).coerceAtLeast(1f)
            val t = ((x - xs[i]) / h).coerceIn(0f, 1f)
            val t2 = t * t
            val t3 = t2 * t
            val y = (2 * t3 - 3 * t2 + 1) * ys[i] + (t3 - 2 * t2 + t) * h * slope[i] +
                (-2 * t3 + 3 * t2) * ys[i + 1] + (t3 - t2) * h * slope[i + 1]
            y.roundToInt().coerceIn(0, 255)
        }
    }

    private fun rgb(r: IntArray, g: IntArray, b: IntArray) = arrayOf(r, g, b)
    private fun same(c: IntArray) = arrayOf(c, c, c)
    private val none get() = ColorMatrix().array.copyOf()
    private val line get() = curve(0, 0, 255, 255)

    private val sepia = ColorMatrix(
        floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    )

    val all: List<FilterPreset> by lazy {
        listOf(
            FilterPreset("Original", none),
            FilterPreset("Vívido", chain(sat(1.28f)), same(curve(0, 0, 64, 52, 128, 134, 192, 210, 255, 255))),
            FilterPreset("Retrato", chain(sat(1.04f)), rgb(curve(0, 6, 128, 140, 255, 255), curve(0, 4, 128, 132, 255, 252), curve(0, 8, 128, 126, 255, 244))),
            FilterPreset("Dorado", chain(sat(1.08f)), rgb(curve(0, 8, 96, 112, 192, 214, 255, 255), curve(0, 2, 128, 133, 255, 248), curve(0, 0, 96, 78, 192, 168, 255, 224))),
            FilterPreset("Cine", chain(sat(1.06f)), rgb(curve(0, 0, 64, 48, 160, 184, 255, 255), curve(0, 6, 64, 62, 160, 164, 255, 248), curve(0, 30, 64, 82, 160, 150, 255, 222))),
            FilterPreset("Película", chain(sat(0.9f)), rgb(curve(0, 22, 64, 66, 192, 202, 255, 244), curve(0, 18, 64, 66, 192, 198, 255, 242), curve(0, 26, 64, 70, 192, 188, 255, 232))),
            FilterPreset("Mate", chain(sat(0.9f)), same(curve(0, 40, 64, 76, 128, 132, 192, 194, 255, 238))),
            FilterPreset("Atardecer", chain(sat(1.15f)), rgb(curve(0, 14, 128, 158, 255, 255), curve(0, 0, 128, 118, 255, 238), curve(0, 22, 128, 112, 255, 214))),
            FilterPreset("Bosque", chain(sat(0.96f)), rgb(curve(0, 0, 128, 114, 255, 244), curve(0, 6, 128, 136, 255, 250), curve(0, 8, 128, 112, 255, 232))),
            FilterPreset("Frío", none, rgb(curve(0, 0, 128, 116, 255, 244), curve(0, 2, 128, 130, 255, 252), curve(0, 14, 128, 148, 255, 255))),
            FilterPreset("Noche", chain(sat(0.85f)), rgb(curve(0, 0, 64, 40, 192, 176, 255, 236), curve(0, 2, 64, 48, 192, 186, 255, 244), curve(0, 18, 64, 74, 192, 208, 255, 255))),
            FilterPreset("Pastel", chain(sat(0.82f)), rgb(curve(0, 46, 128, 164, 255, 255), curve(0, 40, 128, 156, 255, 250), curve(0, 52, 128, 164, 255, 252))),
            FilterPreset("Retro", chain(sat(0.72f)), rgb(curve(0, 30, 128, 146, 255, 248), curve(0, 16, 128, 130, 255, 232), curve(0, 34, 128, 108, 255, 196))),
            FilterPreset("B&N", chain(sat(0f)), same(curve(0, 0, 64, 54, 192, 204, 255, 255))),
            FilterPreset("Noir", chain(sat(0f)), same(curve(0, 0, 64, 26, 128, 118, 192, 214, 255, 255))),
            FilterPreset("Plata", chain(sat(0f)), same(curve(0, 34, 128, 144, 255, 248))),
            FilterPreset("Sepia", chain(sepia), same(line))
        )
    }
}

/** Dónde queda la foto dentro del resultado según el marco. */
class FrameBox(val width: Int, val height: Int, val left: Float, val top: Float)

/** Las imágenes ya preparadas con las que se pinta (vista previa y guardado usan las mismas reglas). */
class Layers(val photo: Bitmap, val look: Bitmap?, val mosaic: Bitmap?, val soft: Bitmap?)

object Pipeline {
    private val grainTile: Bitmap by lazy {
        val n = 256
        val px = IntArray(n * n)
        val r = java.util.Random(7)
        for (i in px.indices) {
            val g = 128 + (r.nextGaussian() * 45).toInt().coerceIn(-128, 127)
            px[i] = (255 shl 24) or (g shl 16) or (g shl 8) or g
        }
        Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }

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
            brightness = ((118f - mean) * 0.35f).coerceIn(-18f, 30f).roundToInt().toFloat(),
            contrast = (6f + max(0f, 200f - (hi - lo)) * 0.12f).coerceAtMost(22f).roundToInt().toFloat(),
            whites = if (hi < 235) ((235 - hi) * 0.7f).coerceAtMost(40f).roundToInt().toFloat() else 0f,
            blacks = if (lo > 20) -((lo - 20) * 0.8f).coerceAtMost(40f).roundToInt().toFloat() else 0f,
            shadows = if (mean < 95f) 30f else 10f,
            highlights = if (mean > 170f) -25f else -8f,
            vibrance = 18f,
            saturation = 4f,
            clarity = 10f,
            sharpen = max(st.sharpen, 20f),
            // solo se corrige una parte de la dominante: un atardecer debe seguir siendo cálido
            wb = Engine.neutralize(sr / px.size, sg / px.size, sb / px.size, 0.4f, 0.07f)
        )
    }

    // ---------------------------------------------------------- preparación (pesada, en segundo plano)

    /** La foto pasada por las curvas del filtro (null si el filtro no tiene). */
    fun look(photo: Bitmap, filter: Int): Bitmap? {
        val c = Filters.all.getOrNull(filter)?.curves ?: return null
        val out = photo.copy(Bitmap.Config.ARGB_8888, true)
        mapPixels(out, c[0], c[1], c[2])
        return out
    }

    private fun mapPixels(b: Bitmap, r: IntArray, g: IntArray, bl: IntArray) {
        val w = b.width
        val row = IntArray(w * 64)
        var y = 0
        while (y < b.height) {
            val n = min(64, b.height - y)
            b.getPixels(row, 0, w, 0, y, w, n)
            for (i in 0 until w * n) {
                val p = row[i]
                row[i] = (p and 0xFF000000.toInt()) or (r[(p shr 16) and 255] shl 16) or (g[(p shr 8) and 255] shl 8) or bl[p and 255]
            }
            b.setPixels(row, 0, w, 0, y, w, n)
            y += n
        }
    }

    /** la foto convertida en cuadros grandes, para tapar con el pincel */
    fun mosaic(b: Bitmap): Bitmap {
        val cols = 40
        val rows = max(1, cols * b.height / b.width)
        return Bitmap.createScaledBitmap(b, cols, rows, true)
    }

    /** versión muy borrosa de la foto, para el marco "Desenfoque" */
    fun soft(b: Bitmap): Bitmap {
        val w = 24
        val h = max(1, w * b.height / b.width)
        var s = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, w * 4, h * 4, true), w, h, true)
        repeat(3) { s = Bitmap.createScaledBitmap(s, s.width * 2, s.height * 2, true) }
        return s
    }

    fun layers(photo: Bitmap, st: EditState): Layers = Layers(
        photo, look(photo, st.filter),
        if (st.strokes.any { it.mode == INK_PIXEL }) mosaic(photo) else null,
        if (needsSoft(st.frame)) soft(photo) else null
    )

    /** marcos cuyo fondo sale de los colores de la propia foto */
    fun needsSoft(frame: Int) = frame == 1 || frame == 12 || frame == 13

    // ---------------------------------------------------------- pintado (ligero: en vivo y al guardar)

    /** El color del filtro elegido; los ajustes ya van horneados en la foto. */
    fun colorMatrix(st: EditState): ColorMatrix? {
        if (st.filter !in 1 until Filters.all.size || st.filterAmt <= 0f) return null
        val f = Filters.all[st.filter].m
        val id = ColorMatrix().array
        val a = st.filterAmt
        return ColorMatrix(FloatArray(20) { id[it] * (1f - a) + f[it] * a })
    }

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
    private fun drawMat(c: Canvas, st: EditState, frame: Int, box: FrameBox, layers: Layers, colors: ColorMatrix?) {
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
            val pixel = s.getPixel((fx * (s.width - 1)).toInt(), (fy * (s.height - 1)).toInt())
            val m = colors ?: return pixel
            val a = m.array
            val r = (pixel shr 16) and 255
            val g = (pixel shr 8) and 255
            val b = pixel and 255
            fun row(i: Int) = (a[i] * r + a[i + 1] * g + a[i + 2] * b + a[i + 4]).roundToInt().coerceIn(0, 255)
            return (255 shl 24) or (row(0) shl 16) or (row(5) shl 8) or row(10)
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
                    colors?.let { p.colorFilter = ColorMatrixColorFilter(it) }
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

    fun drawStroke(c: Canvas, s: InkStroke, w: Float, h: Float, mosaic: Bitmap?, colors: ColorMatrix?) {
        if (s.pts.size < 2) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = s.color
        if (s.mode == INK_MARKER) p.color = (s.color and 0x00FFFFFF) or 0x66000000
        if (s.mode == INK_PIXEL) {
            p.color = -0x1000000
            if (mosaic != null) {
                p.shader = BitmapShader(mosaic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setScale(w / mosaic.width, h / mosaic.height) })
                }
                p.isFilterBitmap = false
                if (colors != null) p.colorFilter = ColorMatrixColorFilter(colors)
            } else p.color = 0xAAB0B0B0.toInt()
        }
        val thick = s.width * inkScale(s.mode) * w
        p.strokeWidth = thick
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        if (s.pts.size == 2) {
            p.style = Paint.Style.FILL
            c.drawCircle(s.pts[0] * w, s.pts[1] * h, thick / 2f, p)
            return
        }
        p.style = Paint.Style.STROKE
        if (s.mode == INK_LINE || s.mode == INK_RECT || s.mode == INK_OVAL) {
            val x0 = s.pts[0] * w
            val y0 = s.pts[1] * h
            val x1 = s.pts[s.pts.size - 2] * w
            val y1 = s.pts[s.pts.size - 1] * h
            val box = RectF(min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1))
            when (s.mode) {
                INK_LINE -> c.drawLine(x0, y0, x1, y1, p)
                INK_RECT -> c.drawRoundRect(box, thick, thick, p)
                else -> c.drawOval(box, p)
            }
        } else if (s.mode == INK_ARROW) {
            // una flecha recta desde donde se empezó hasta donde se soltó
            val x0 = s.pts[0] * w
            val y0 = s.pts[1] * h
            val x1 = s.pts[s.pts.size - 2] * w
            val y1 = s.pts[s.pts.size - 1] * h
            val a = atan2(y1 - y0, x1 - x0)
            val head = min(thick * 4.5f, hypot(x1 - x0, y1 - y0) * 0.6f)
            c.drawLine(x0, y0, x1, y1, p)
            c.drawLine(x1, y1, x1 - head * cos(a - 0.5f), y1 - head * sin(a - 0.5f), p)
            c.drawLine(x1, y1, x1 - head * cos(a + 0.5f), y1 - head * sin(a + 0.5f), p)
        } else c.drawPath(path(s.pts, w, h), p)
    }

    private fun textPaint(t: TextItem, photoW: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = t.size * photoW
        textAlign = Paint.Align.CENTER
        typeface = TEXT_STYLES.getOrElse(t.style) { TEXT_STYLES[0] }.face()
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
        val dark = android.graphics.Color.luminance(t.color) < 0.45f
        var color = t.color
        if (t.back != 0) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG)
            bg.color = if (t.back == 1) t.color else 0x99000000.toInt()
            if (t.back == 1) color = if (dark) -0x1 else -0xEDEDEA
            val r = p.textSize * 0.45f
            c.drawRoundRect(RectF(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f), r, r, bg)
        } else {
            p.setShadowLayer(p.textSize * 0.14f, 0f, p.textSize * 0.03f, if (dark) 0x88FFFFFF.toInt() else 0x99000000.toInt())
        }
        p.color = color
        val lines = t.text.split('\n')
        val lh = p.textSize * 1.2f
        val top = cy - lh * (lines.size - 1) / 2f - (p.descent() + p.ascent()) / 2f
        lines.forEachIndexed { i, line -> c.drawText(line, cx, top + i * lh, p) }
        c.restore()
    }

    /**
     * Pinta el resultado completo (marco, foto con color, viñeta, grano, dibujo y texto)
     * en coordenadas del resultado. La vista previa y el archivo guardado salen de aquí.
     */
    fun draw(c: Canvas, st: EditState, layers: Layers, extra: Boolean = true) {
        val w = layers.photo.width.toFloat()
        val h = layers.photo.height.toFloat()
        val frame = if (extra) st.frame else 0
        val box = frameBox(frame, layers.photo.width, layers.photo.height, st.frameSize)
        val colors = colorMatrix(st)
        drawMat(c, st, frame, box, layers, colors)

        c.save()
        c.translate(box.left, box.top)
        val photo = RectF(0f, 0f, w, h)
        c.save()
        if (frame == 5) c.clipPath(Path().apply { addRoundRect(photo, w * 0.06f, w * 0.06f, Path.Direction.CW) })
        else c.clipRect(photo)

        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        colors?.let { paint.colorFilter = ColorMatrixColorFilter(it) }
        c.drawBitmap(layers.photo, 0f, 0f, paint)
        layers.look?.let {
            paint.alpha = (st.filterAmt.coerceIn(0f, 1f) * 255f).roundToInt()
            c.drawBitmap(it, 0f, 0f, paint)
        }

        if (st.vignette > 0f) {
            val a = (st.vignette / 100f * 0.9f * 255f).toInt().coerceIn(0, 255)
            val p = Paint()
            p.shader = RadialGradient(
                w / 2f, h / 2f, hypot(w / 2f, h / 2f),
                intArrayOf(0x00000000, 0x00000000, a shl 24), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            c.drawRect(photo, p)
        }
        if (st.grain > 0f) {
            val p = Paint()
            val sh = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            val sc = max(0.5f, w / 1200f)
            sh.setLocalMatrix(Matrix().apply { setScale(sc, sc) })
            p.shader = sh
            p.alpha = (st.grain / 100f * 0.45f * 255f).toInt().coerceIn(0, 255)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
            c.drawRect(photo, p)
        }
        if (extra) {
            for (s in st.strokes) drawStroke(c, s, w, h, layers.mosaic, colors)
            for (t in st.texts) drawText(c, t, w, h)
        }
        c.restore()
        c.restore()
    }

    /** El resultado como imagen nueva. */
    fun render(src: Bitmap, st: EditState): Bitmap {
        val healed = Engine.heal(src, st.spots)
        val shaped = Engine.shape(healed, st)
        val photo = Engine.color(Engine.detail(shaped, st), st)
        val layers = layers(photo, st)
        val box = frameBox(st.frame, photo.width, photo.height, st.frameSize)
        val out = Bitmap.createBitmap(box.width, box.height, Bitmap.Config.ARGB_8888)
        draw(Canvas(out), st, layers)
        return out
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

    /** Guarda SIEMPRE una copia (_edit); el original no se toca. Devuelve el archivo nuevo o null. */
    fun saveEdited(ctx: Context, m: Media, st: EditState, options: ExportOptions = ExportOptions()): File? {
        val wanted = if (options.maxSide > 0) options.maxSide else 8192
        // si el teléfono no tiene memoria para tanto, se baja un escalón
        for (side in listOf(wanted, 4096, 3072, 2048).filter { it <= wanted }.distinct()) {
            try {
                val out = render(Repo.loadBitmap(m.path, side), st)
                val f = File(m.path)
                val dir = f.parentFile ?: return null
                val format = when (options.format) { 1 -> Bitmap.CompressFormat.PNG; 2 -> Bitmap.CompressFormat.WEBP; else -> Bitmap.CompressFormat.JPEG }
                val ext = when (options.format) { 1 -> ".png"; 2 -> ".webp"; else -> ".jpg" }
                dir.mkdirs()
                val target = Repo.uniqueFile(dir, f.nameWithoutExtension.removeSuffix("_edit") + "_edit" + ext)
                target.outputStream().use { out.compress(format, options.quality, it) }
                if (options.format == 0) keepExif(m.path, target)
                Repo.scan(ctx, target.path)
                return target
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
