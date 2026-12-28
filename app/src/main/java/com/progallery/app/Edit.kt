package com.progallery.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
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

/** grosor real de cada pincel respecto al elegido */
fun inkScale(mode: Int): Float = when (mode) { INK_MARKER -> 2.8f; INK_PIXEL -> 4f; else -> 1f }

/** pts = x0,y0,x1,y1,… normalizados (0..1) sobre la foto; width = fracción del ancho */
data class InkStroke(val color: Int, val width: Float, val pts: List<Float>, val mode: Int = INK_PEN)

val FRAMES = listOf("Sin marco", "Desenfoque", "Blanco", "Negro", "Polaroid", "Redondeado", "Línea", "Rollo", "Pantalla de cine")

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
    val frame: Int = 0
)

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

    /** "Auto": estira los tonos según la foto, aclara si está oscura y aviva un poco los colores. */
    fun auto(src: Bitmap, st: EditState): EditState {
        val small = Bitmap.createScaledBitmap(src, 96, 96, true)
        val px = IntArray(96 * 96)
        small.getPixels(px, 0, 96, 0, 0, 96, 96)
        val hist = IntArray(256)
        var sum = 0L
        for (p in px) {
            val l = (((p shr 16) and 255) * 54 + ((p shr 8) and 255) * 183 + (p and 255) * 19) shr 8
            hist[l]++
            sum += l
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
        val k = (255f / max(1, hi - lo)).coerceIn(1f, 1.3f)
        val move = (128f - (lo + hi) / 2f).coerceIn(-30f, 30f) * 0.6f
        return st.copy(
            exposure = 0f,
            brightness = (move / 1.5f).roundToInt().toFloat(),
            contrast = ((k - 1f) * 100f + 4f).roundToInt().toFloat(),
            shadows = if (mean < 95f) 28f else 8f,
            highlights = if (mean > 170f) -18f else 0f,
            saturation = 12f,
            sharpen = max(st.sharpen, 18f)
        )
    }

    // ---------------------------------------------------------- preparación (pesada, en segundo plano)

    /** Girar, voltear, enderezar y recortar. */
    fun geometry(src: Bitmap, rot: Int, flip: Boolean, straighten: Float, crop: CropRect): Bitmap {
        var b = src
        if (rot != 0 || flip) {
            val mx = Matrix()
            if (flip) mx.postScale(-1f, 1f, src.width / 2f, src.height / 2f)
            if (rot != 0) mx.postRotate(rot * 90f)
            b = Bitmap.createBitmap(src, 0, 0, src.width, src.height, mx, true)
        }
        // enderezar: rota y amplía lo justo para no dejar bordes vacíos
        if (abs(straighten) > 0.05f) {
            val w = b.width
            val h = b.height
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val rad = Math.toRadians(abs(straighten).toDouble())
            val s = (cos(rad) + sin(rad) * max(h.toFloat() / w, w.toFloat() / h)).toFloat()
            c.rotate(straighten, w / 2f, h / 2f)
            c.scale(s, s, w / 2f, h / 2f)
            c.drawBitmap(b, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            b = out
        }
        if (crop.l > 0f || crop.t > 0f || crop.r < 1f || crop.b < 1f) {
            val x = (crop.l * b.width).toInt().coerceIn(0, b.width - 1)
            val y = (crop.t * b.height).toInt().coerceIn(0, b.height - 1)
            val cw = ((crop.r - crop.l) * b.width).toInt().coerceIn(1, b.width - x)
            val ch = ((crop.b - crop.t) * b.height).toInt().coerceIn(1, b.height - y)
            b = Bitmap.createBitmap(b, x, y, cw, ch)
        }
        return b
    }

    /** Luces, sombras y nitidez: cambian píxel por píxel. */
    fun tone(base: Bitmap, highlights: Float, shadows: Float, sharp: Float): Bitmap {
        if (highlights == 0f && shadows == 0f && sharp <= 0f) return base
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        if (highlights != 0f || shadows != 0f) {
            val hi = highlights / 100f
            val sh = shadows / 100f
            val lut = IntArray(256) { x ->
                val v = x / 255f
                val o = v + sh * 0.3f * (1f - v) * (1f - v) + hi * 0.3f * v * v
                (o.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            }
            mapPixels(out, lut, lut, lut)
        }
        if (sharp > 0f) sharpen(out, sharp / 100f)
        return out
    }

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

    private fun sharpen(b: Bitmap, amt: Float) {
        val w = b.width
        val h = b.height
        if (w < 3 || h < 3) return
        val src = IntArray(w * h)
        b.getPixels(src, 0, w, 0, 0, w, h)
        val out = src.copyOf()
        val a = amt * 0.8f
        val c0 = 1f + 4f * a
        for (y in 1 until h - 1) {
            var i = y * w + 1
            for (x in 1 until w - 1) {
                val c = src[i]
                val u = src[i - w]
                val d = src[i + w]
                val l = src[i - 1]
                val r = src[i + 1]
                val rr = ((c shr 16) and 255) * c0 - a * (((u shr 16) and 255) + ((d shr 16) and 255) + ((l shr 16) and 255) + ((r shr 16) and 255))
                val gg = ((c shr 8) and 255) * c0 - a * (((u shr 8) and 255) + ((d shr 8) and 255) + ((l shr 8) and 255) + ((r shr 8) and 255))
                val bb = (c and 255) * c0 - a * ((u and 255) + (d and 255) + (l and 255) + (r and 255))
                out[i] = (c and 0xFF000000.toInt()) or
                    (rr.toInt().coerceIn(0, 255) shl 16) or
                    (gg.toInt().coerceIn(0, 255) shl 8) or
                    bb.toInt().coerceIn(0, 255)
                i++
            }
        }
        b.setPixels(out, 0, w, 0, 0, w, h)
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
        if (st.frame == 1) soft(photo) else null
    )

    // ---------------------------------------------------------- pintado (ligero: en vivo y al guardar)

    fun colorMatrix(st: EditState): ColorMatrix? {
        val cm = ColorMatrix()
        var changed = false
        if (st.filter in 1 until Filters.all.size && st.filterAmt > 0f) {
            val f = Filters.all[st.filter].m
            val id = ColorMatrix().array
            val a = st.filterAmt
            cm.set(FloatArray(20) { id[it] * (1f - a) + f[it] * a })
            changed = true
        }
        if (st.exposure != 0f) {
            val s = 2f.pow(st.exposure / 50f)
            cm.postConcat(Filters.lin(s, s, s, 0f, 0f, 0f)); changed = true
        }
        if (st.brightness != 0f) {
            val o = st.brightness * 1.5f
            cm.postConcat(Filters.lin(1f, 1f, 1f, o, o, o)); changed = true
        }
        if (st.contrast != 0f) {
            cm.postConcat(Filters.contrast((1f + st.contrast / 100f).coerceAtLeast(0f))); changed = true
        }
        if (st.saturation != 0f) {
            cm.postConcat(Filters.sat(1f + st.saturation / 100f)); changed = true
        }
        if (st.warmth != 0f) {
            val w = st.warmth
            cm.postConcat(Filters.lin(1f + w / 400f, 1f, 1f - w / 400f, w * 0.4f, 0f, -w * 0.4f)); changed = true
        }
        if (st.tint != 0f) {
            val t = st.tint
            cm.postConcat(Filters.lin(1f + t / 800f, 1f - t / 400f, 1f + t / 800f, t * 0.15f, -t * 0.4f, t * 0.15f)); changed = true
        }
        if (st.fade != 0f) {
            val f = st.fade
            val k = 1f - f / 400f
            cm.postConcat(Filters.lin(k, k, k, f * 0.5f, f * 0.5f, f * 0.5f)); changed = true
        }
        return if (changed) cm else null
    }

    fun frameBox(frame: Int, w: Int, h: Int): FrameBox {
        val edge = (w * 0.045f).coerceAtLeast(2f)
        fun box(l: Float, t: Float, r: Float, b: Float) = FrameBox((w + l + r).roundToInt(), (h + t + b).roundToInt(), l, t)
        return when (frame) {
            1 -> {
                // lienzo vertical 4:5 (el de las redes) con la foto completa dentro
                val ow = max(w * 1.08f, h * 1.08f * 0.8f)
                val oh = ow * 1.25f
                FrameBox(ow.roundToInt(), oh.roundToInt(), (ow - w) / 2f, (oh - h) / 2f)
            }
            2, 3, 5 -> box(edge, edge, edge, edge)
            4 -> box(edge, edge, edge, w * 0.2f)
            6 -> box(w * 0.07f, w * 0.07f, w * 0.07f, w * 0.07f)
            7 -> box(0f, w * 0.11f, 0f, w * 0.11f)
            8 -> box(0f, h * 0.11f, 0f, h * 0.11f)
            else -> FrameBox(w, h, 0f, 0f)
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
        if (s.mode == INK_ARROW) {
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
        val box = frameBox(frame, layers.photo.width, layers.photo.height)
        val colors = colorMatrix(st)
        val all = RectF(0f, 0f, box.width.toFloat(), box.height.toFloat())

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
            2, 4, 5, 6 -> c.drawRect(all, Paint().apply { color = -0x1 })
            3, 7, 8 -> c.drawRect(all, Paint().apply { color = -0x1000000 })
        }
        if (frame == 6) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w * 0.004f; color = -0xEDEDEA }
            c.drawRect(box.left / 2f, box.top / 2f, box.width - box.left / 2f, box.height - box.top / 2f, p)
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
        val base = geometry(src, st.rot, st.flip, st.straighten, st.crop)
        val photo = tone(base, st.highlights, st.shadows, st.sharpen)
        val layers = layers(photo, st)
        val box = frameBox(st.frame, photo.width, photo.height)
        val out = Bitmap.createBitmap(box.width, box.height, Bitmap.Config.ARGB_8888)
        draw(Canvas(out), st, layers)
        return out
    }

    /** Guarda SIEMPRE una copia (_edit); el original no se toca. */
    fun saveEdited(ctx: Context, m: Media, st: EditState): Boolean = try {
        val src = try { Repo.loadBitmap(m.path, 4096) } catch (e: OutOfMemoryError) { Repo.loadBitmap(m.path, 2560) }
        val out = try {
            render(src, st)
        } catch (e: OutOfMemoryError) {
            render(Repo.loadBitmap(m.path, 2048), st)
        }
        val f = File(m.path)
        val dir = f.parentFile
        if (dir == null) {
            false
        } else {
            Repo.saveBitmap(ctx, out, dir, f.nameWithoutExtension + "_edit", m.mime == "image/png")
            true
        }
    } catch (e: Throwable) {
        android.util.Log.e("ProGallery", "could not save the edited copy", e)
        false
    }
}
