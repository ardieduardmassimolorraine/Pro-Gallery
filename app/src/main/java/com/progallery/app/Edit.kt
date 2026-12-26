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
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import kotlin.math.abs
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
    val x: Float,          // centro, 0..1 de la imagen final
    val y: Float,
    val size: Float,       // alto de letra como fracción del ancho
    val color: Int,
    val bold: Boolean
)

const val INK_PEN = 0
const val INK_MARKER = 1
/** pinta con la propia foto pixelada: para tapar caras, placas o datos */
const val INK_PIXEL = 2

/** grosor real de cada pincel respecto al elegido */
fun inkScale(mode: Int): Float = when (mode) { INK_MARKER -> 2.8f; INK_PIXEL -> 4f; else -> 1f }

/** pts = x0,y0,x1,y1,… normalizados (0..1) sobre la imagen final; width = fracción del ancho */
data class InkStroke(val color: Int, val width: Float, val pts: List<Float>, val mode: Int = INK_PEN)

/** 0 sin marco, 1 blanco, 2 negro, 3 polaroid, 4 franjas de cine */
val FRAMES = listOf("Sin marco", "Blanco", "Negro", "Polaroid", "Pantalla de cine")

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

class FilterPreset(val name: String, val m: FloatArray)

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

    private val sepia = ColorMatrix(
        floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    ).array.copyOf()

    val all = listOf(
        FilterPreset("Original", ColorMatrix().array.copyOf()),
        FilterPreset("Vívido", chain(sat(1.4f), contrast(1.1f))),
        FilterPreset("Cálido", chain(lin(1.08f, 1f, 0.9f, 10f, 0f, -8f), sat(1.1f))),
        FilterPreset("Frío", chain(lin(0.92f, 1f, 1.1f, -6f, 0f, 10f))),
        FilterPreset("B&N", chain(sat(0f), contrast(1.15f))),
        FilterPreset("Noir", chain(sat(0f), contrast(1.5f, -15f))),
        FilterPreset("Sepia", sepia),
        FilterPreset("Vintage", chain(sat(0.7f), lin(1.05f, 1f, 0.88f, 18f, 10f, 0f), contrast(0.92f, 6f))),
        FilterPreset("Cine", chain(lin(1.1f, 1f, 0.92f, 6f, 0f, 8f), sat(1.15f), contrast(1.15f))),
        FilterPreset("Dramático", chain(sat(0.8f), contrast(1.35f, -10f))),
        FilterPreset("Desvanecido", chain(sat(0.85f), contrast(0.8f, 22f))),
        FilterPreset("Pastel", chain(sat(0.8f), contrast(0.9f, 24f))),
        FilterPreset("Neón", chain(sat(1.9f), contrast(1.2f))),
        FilterPreset("Dorado", chain(lin(1.14f, 1.04f, 0.82f, 8f, 2f, -10f), sat(1.12f), contrast(1.05f))),
        FilterPreset("Turquesa", chain(lin(1.06f, 1f, 1.04f, -4f, 4f, 10f), sat(1.2f), contrast(1.12f, -4f))),
        FilterPreset("Rosado", chain(lin(1.08f, 0.96f, 1.02f, 14f, 0f, 8f), sat(1.05f))),
        FilterPreset("Mate", chain(sat(0.92f), contrast(0.86f, 14f))),
        FilterPreset("Plata", chain(sat(0f), contrast(0.95f, 14f)))
    )
}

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

    private fun framed(b: Bitmap, frame: Int): Bitmap {
        val edge = (b.width * 0.045f).toInt().coerceAtLeast(2)
        val side = if (frame == 4) 0 else edge
        val top = if (frame == 4) (b.height * 0.11f).toInt() else edge
        val bottom = when (frame) { 3 -> (b.width * 0.2f).toInt(); 4 -> top; else -> edge }
        val out = Bitmap.createBitmap(b.width + side * 2, b.height + top + bottom, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(if (frame == 1 || frame == 3) -0x1 else -0x1000000)
        c.drawBitmap(b, side.toFloat(), top.toFloat(), null)
        return out
    }

    /** la foto convertida en cuadros grandes (mismo tamaño en la vista previa y al guardar) */
    private fun pixelated(b: Bitmap): Bitmap {
        val cols = 40
        val rows = max(1, cols * b.height / b.width)
        val small = Bitmap.createScaledBitmap(b, cols, rows, true)
        return Bitmap.createScaledBitmap(small, b.width, b.height, false)
    }

    private fun colorMatrix(st: EditState): ColorMatrix? {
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

    private fun applyLut(b: Bitmap, hi: Float, sh: Float) {
        val lut = IntArray(256) { x ->
            val v = x / 255f
            val o = v + sh * 0.3f * (1f - v) * (1f - v) + hi * 0.3f * v * v
            (o.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        }
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val p = px[i]
            px[i] = (p and 0xFF000000.toInt()) or
                (lut[(p shr 16) and 255] shl 16) or
                (lut[(p shr 8) and 255] shl 8) or
                lut[p and 255]
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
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

    /** Geometría (girar/voltear/enderezar) + recorte + color + efectos + texto/dibujo. */
    fun render(src: Bitmap, st: EditState, forCrop: Boolean = false): Bitmap {
        // 1) girar / voltear
        var b = src
        if (st.rot != 0 || st.flip) {
            val mx = Matrix()
            if (st.flip) mx.postScale(-1f, 1f, src.width / 2f, src.height / 2f)
            if (st.rot != 0) mx.postRotate(st.rot * 90f)
            b = Bitmap.createBitmap(src, 0, 0, src.width, src.height, mx, true)
        }
        // 2) enderezar (rota y amplía lo justo para no dejar bordes vacíos)
        if (abs(st.straighten) > 0.05f) {
            val w = b.width
            val h = b.height
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val rad = Math.toRadians(abs(st.straighten).toDouble())
            val s = (cos(rad) + sin(rad) * max(h.toFloat() / w, w.toFloat() / h)).toFloat()
            c.rotate(st.straighten, w / 2f, h / 2f)
            c.scale(s, s, w / 2f, h / 2f)
            c.drawBitmap(b, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            b = out
        }
        // 3) recorte
        if (!forCrop && (st.crop.l > 0f || st.crop.t > 0f || st.crop.r < 1f || st.crop.b < 1f)) {
            val x = (st.crop.l * b.width).toInt().coerceIn(0, b.width - 1)
            val y = (st.crop.t * b.height).toInt().coerceIn(0, b.height - 1)
            val cw = ((st.crop.r - st.crop.l) * b.width).toInt().coerceIn(1, b.width - x)
            val ch = ((st.crop.b - st.crop.t) * b.height).toInt().coerceIn(1, b.height - y)
            b = Bitmap.createBitmap(b, x, y, cw, ch)
        }
        // 4) color (siempre sobre una copia editable)
        val w = b.width
        val h = b.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        colorMatrix(st)?.let { paint.colorFilter = ColorMatrixColorFilter(it) }
        canvas.drawBitmap(b, 0f, 0f, paint)

        if (st.highlights != 0f || st.shadows != 0f) applyLut(out, st.highlights / 100f, st.shadows / 100f)
        if (st.sharpen > 0f) sharpen(out, st.sharpen / 100f)

        if (st.vignette > 0f) {
            val a = (st.vignette / 100f * 0.9f * 255f).toInt().coerceIn(0, 255)
            val p = Paint()
            p.shader = RadialGradient(
                w / 2f, h / 2f, hypot(w / 2f, h / 2f),
                intArrayOf(0x00000000, 0x00000000, a shl 24), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        }
        if (st.grain > 0f) {
            val p = Paint()
            val sh = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            val sc = max(1f, w / 1200f)
            sh.setLocalMatrix(Matrix().apply { setScale(sc, sc) })
            p.shader = sh
            p.alpha = (st.grain / 100f * 0.45f * 255f).toInt().coerceIn(0, 255)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        }

        // 5) dibujo y texto (coordenadas normalizadas sobre la imagen final)
        if (!forCrop) {
            var pixels: Bitmap? = null
            for (s in st.strokes) {
                if (s.pts.size < 2) continue
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.color = s.color
                if (s.mode == INK_MARKER) p.color = (s.color and 0x00FFFFFF) or 0x66000000
                if (s.mode == INK_PIXEL) {
                    val source = pixels ?: pixelated(out).also { pixels = it }
                    p.color = -0x1000000
                    p.shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                }
                val thick = s.width * inkScale(s.mode) * w
                p.strokeWidth = thick
                p.strokeCap = Paint.Cap.ROUND
                p.strokeJoin = Paint.Join.ROUND
                if (s.pts.size == 2) {
                    p.style = Paint.Style.FILL
                    canvas.drawCircle(s.pts[0] * w, s.pts[1] * h, thick / 2f, p)
                } else {
                    p.style = Paint.Style.STROKE
                    val path = Path()
                    path.moveTo(s.pts[0] * w, s.pts[1] * h)
                    var i = 2
                    while (i + 1 < s.pts.size) {
                        path.lineTo(s.pts[i] * w, s.pts[i + 1] * h)
                        i += 2
                    }
                    canvas.drawPath(path, p)
                }
            }
            for (t in st.texts) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.color = t.color
                p.textSize = t.size * w
                p.textAlign = Paint.Align.CENTER
                p.typeface = if (t.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                p.setShadowLayer(t.size * w * 0.12f, 0f, 0f, 0xAA000000.toInt())
                val lines = t.text.split('\n')
                val lh = p.textSize * 1.15f
                val top = t.y * h - lh * (lines.size - 1) / 2f - (p.descent() + p.ascent()) / 2f
                lines.forEachIndexed { i, line -> canvas.drawText(line, t.x * w, top + i * lh, p) }
            }
        }
        if (!forCrop && st.frame != 0) return framed(out, st.frame)
        return out
    }

    /** Guarda SIEMPRE una copia (_edit); el original no se toca. */
    fun saveEdited(ctx: Context, m: Media, st: EditState): Boolean = try {
        val src = Repo.loadBitmap(m.path, 4096)
        val out = render(src, st)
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
