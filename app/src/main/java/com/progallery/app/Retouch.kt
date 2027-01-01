package com.progallery.app

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Trazos sobre la foto: pincel (una línea gruesa) o lazo (un contorno que se rellena). */
object Marks {
    fun path(pts: List<Float>, w: Float, h: Float, closed: Boolean): Path {
        val p = Path()
        if (pts.size < 2) return p
        p.moveTo(pts[0] * w, pts[1] * h)
        var i = 2
        while (i + 1 < pts.size) {
            p.lineTo(pts[i] * w, pts[i + 1] * h)
            i += 2
        }
        if (closed) p.close()
        return p
    }

    /**
     * Pinta [m] en [c]: [w] y [h] son el tamaño de la foto entera en el lienzo; [ox], [oy] la esquina del trozo
     * que se está pintando; [extra] engorda el trazo esa cantidad de píxeles por cada lado.
     */
    fun draw(c: Canvas, m: Erase, w: Float, h: Float, paint: Paint, ox: Float = 0f, oy: Float = 0f, extra: Float = 0f) {
        if (m.pts.size < 2) return
        val p = Paint(paint).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        c.save()
        c.translate(-ox, -oy)
        if (m.lasso) {
            p.style = Paint.Style.FILL_AND_STROKE
            p.strokeWidth = max(1f, extra * 2f)
            c.drawPath(path(m.pts, w, h, true), p)
        } else if (m.pts.size == 2) {
            p.style = Paint.Style.FILL
            c.drawCircle(m.pts[0] * w, m.pts[1] * h, m.r * w + extra, p)
        } else {
            p.style = Paint.Style.STROKE
            p.strokeWidth = m.r * w * 2f + extra * 2f
            c.drawPath(path(m.pts, w, h, false), p)
        }
        c.restore()
    }

    fun white() = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 }

    /** El rectángulo (0..1) que ocupa un trazo, sin contar su grosor. */
    fun bounds(m: Erase): RectF {
        var l = 1f
        var t = 1f
        var r = 0f
        var b = 0f
        var i = 0
        while (i + 1 < m.pts.size) {
            l = min(l, m.pts[i]); r = max(r, m.pts[i])
            t = min(t, m.pts[i + 1]); b = max(b, m.pts[i + 1])
            i += 2
        }
        return RectF(l, t, r, b)
    }
}

/** Un relleno ya calculado: la imagen (transparente fuera de lo marcado) y dónde va (0..1 de la foto). */
class Patch(val bitmap: Bitmap, val box: RectF)

/**
 * El borrador. Cada relleno se calcula UNA sola vez, sobre la foto a tamaño de trabajo, y ese mismo relleno se
 * pega en la vista previa y en la copia guardada: así lo guardado es igual a lo que se vio y guardar no tarda.
 */
class Retoucher(private val path: String) {
    private var source: Bitmap? = null
    private val done = java.util.concurrent.ConcurrentHashMap<List<Erase>, Patch>()
    private var work: Bitmap? = null
    private var workMarks: List<Erase> = emptyList()

    private fun original(): Bitmap = source ?: Repo.loadBitmap(path, WORK).also { source = it }

    /** ¿Están ya calculados todos los rellenos de [marks]? (no espera a que termine lo que esté en marcha) */
    fun ready(marks: List<Erase>): Boolean =
        marks.indices.all { marks[it].kind == ERASE_RESTORE || done.containsKey(marks.subList(0, it + 1)) }

    /** La foto de trabajo con [marks] ya puestos. */
    private fun workAt(marks: List<Erase>): Bitmap {
        var w = work
        if (w == null || workMarks.size > marks.size || marks.subList(0, workMarks.size) != workMarks) {
            w = original().copy(Bitmap.Config.ARGB_8888, true)
            work = w
            workMarks = emptyList()
        }
        while (workMarks.size < marks.size) {
            val next = marks.subList(0, workMarks.size + 1).toList()
            paste(w!!, original(), next)
            workMarks = next
        }
        return w!!
    }

    private fun patch(marks: List<Erase>): Patch? =
        done[marks] ?: Ai.fill(workAt(marks.subList(0, marks.size - 1).toList()), marks.last())?.also { done[marks] = it }

    /**
     * Pone en [target] el último trazo de [marks] (los anteriores ya deben estar puestos).
     * [clean] es la foto intacta, del mismo encuadre: de ahí sale lo que se devuelve.
     */
    @Synchronized
    fun paste(target: Bitmap, clean: Bitmap, marks: List<Erase>) {
        val m = marks.lastOrNull() ?: return
        if (m.kind == ERASE_RESTORE) restore(target, clean, m)
        else patch(marks)?.let { p ->
            val w = target.width.toFloat()
            val h = target.height.toFloat()
            Canvas(target).drawBitmap(
                p.bitmap, null, RectF(p.box.left * w, p.box.top * h, p.box.right * w, p.box.bottom * h), Paint(Paint.FILTER_BITMAP_FLAG)
            )
        }
    }

    /** Todos los trazos, en orden. */
    fun apply(target: Bitmap, clean: Bitmap, marks: List<Erase>) {
        for (i in marks.indices) paste(target, clean, marks.subList(0, i + 1).toList())
    }

    private fun restore(target: Bitmap, clean: Bitmap, m: Erase) {
        val w = target.width
        val h = target.height
        val soft = max(1.5f, w * 0.004f)
        val grow = (if (m.lasso) 0f else m.r * w) + soft * 3f
        val b = Marks.bounds(m)
        val x = (b.left * w - grow).toInt().coerceIn(0, w - 1)
        val y = (b.top * h - grow).toInt().coerceIn(0, h - 1)
        val x1 = (b.right * w + grow).toInt().coerceIn(x + 1, w)
        val y1 = (b.bottom * h + grow).toInt().coerceIn(y + 1, h)
        val part = Bitmap.createBitmap(x1 - x, y1 - y, Bitmap.Config.ARGB_8888)
        Canvas(part).drawBitmap(
            clean,
            Rect(x * clean.width / w, y * clean.height / h, x1 * clean.width / w, y1 * clean.height / h),
            Rect(0, 0, x1 - x, y1 - y), Paint(Paint.FILTER_BITMAP_FLAG)
        )
        val mask = Bitmap.createBitmap(x1 - x, y1 - y, Bitmap.Config.ARGB_8888)
        Marks.draw(
            Canvas(mask), m, w.toFloat(), h.toFloat(), Marks.white().apply { maskFilter = BlurMaskFilter(soft, BlurMaskFilter.Blur.NORMAL) },
            x.toFloat(), y.toFloat()
        )
        Canvas(part).drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        Canvas(target).drawBitmap(part, x.toFloat(), y.toFloat(), null)
        part.recycle()
        mask.recycle()
    }

    companion object {
        /** lado mayor de la foto con la que se calculan los rellenos */
        const val WORK = 2048
    }
}

/** Relleno para fondos lisos o con degradado: continúa el color de alrededor, sin inventar formas. */
object Smooth {
    /**
     * ¿Lo que rodea el hueco es liso (un color o un degradado parejo)? Devuelve cuánto "grano" tiene
     * ese fondo, o -1 si tiene textura o dibujo y hay que reconstruirlo de otra manera.
     */
    fun flatness(px: IntArray, hole: BooleanArray, ring: BooleanArray, w: Int, h: Int): Float {
        var count = 0
        for (i in ring.indices) if (ring[i]) count++
        if (count < 30) return -1f
        val at = IntArray(count)
        var n = 0
        for (i in ring.indices) if (ring[i]) at[n++] = i
        val use = BooleanArray(count) { true }
        val plane = Array(3) { FloatArray(3) }
        var rms = 0f
        var inside = 0
        repeat(3) {
            // mínimos cuadrados: color = a + b·x + c·y
            var s1 = 0.0; var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0; var syy = 0.0
            val v = Array(3) { DoubleArray(3) }
            for (k in 0 until count) if (use[k]) {
                val i = at[k]
                val x = (i % w).toDouble() / w
                val y = (i / w).toDouble() / h
                s1 += 1; sx += x; sy += y; sxx += x * x; sxy += x * y; syy += y * y
                for (c in 0 until 3) {
                    val col = ((px[i] shr (16 - 8 * c)) and 255).toDouble()
                    v[c][0] += col; v[c][1] += col * x; v[c][2] += col * y
                }
            }
            fun det(a: Double, b: Double, c: Double, d: Double, e: Double, f: Double, g: Double, h2: Double, i2: Double) =
                a * (e * i2 - f * h2) - b * (d * i2 - f * g) + c * (d * h2 - e * g)
            val d = det(s1, sx, sy, sx, sxx, sxy, sy, sxy, syy)
            for (c in 0 until 3) {
                if (abs(d) < 1e-9) { plane[c][0] = (v[c][0] / max(1.0, s1)).toFloat(); plane[c][1] = 0f; plane[c][2] = 0f; continue }
                plane[c][0] = (det(v[c][0], sx, sy, v[c][1], sxx, sxy, v[c][2], sxy, syy) / d).toFloat()
                plane[c][1] = (det(s1, v[c][0], sy, sx, v[c][1], sxy, sy, v[c][2], syy) / d).toFloat()
                plane[c][2] = (det(s1, sx, v[c][0], sx, sxx, v[c][1], sy, sxy, v[c][2]) / d).toFloat()
            }
            val error = FloatArray(count) { k ->
                val i = at[k]
                val x = (i % w).toFloat() / w
                val y = (i / w).toFloat() / h
                var worst = 0f
                for (c in 0 until 3) worst = max(worst, abs(((px[i] shr (16 - 8 * c)) and 255) - (plane[c][0] + plane[c][1] * x + plane[c][2] * y)))
                worst
            }
            var sum = 0f
            var m = 0
            for (k in 0 until count) if (use[k]) { sum += error[k] * error[k]; m++ }
            rms = sqrt(sum / max(1, m))
            val limit = max(7f, rms * 2f)
            inside = 0
            for (k in 0 until count) {
                use[k] = error[k] <= limit
                if (use[k]) inside++
            }
        }
        return if (inside >= count * 0.9f && rms <= 6.5f) rms else -1f
    }

    /**
     * Rellena en [px] los puntos de [hole] a partir de los de alrededor (por niveles, de grueso a fino).
     * [grain] devuelve algo de grano para que no quede como plástico.
     */
    fun fill(px: IntArray, hole: BooleanArray, w: Int, h: Int, grain: Float) {
        class Level(val w: Int, val h: Int, val c: Array<FloatArray>, val k: FloatArray)
        val first = Level(w, h, Array(3) { c -> FloatArray(w * h) { ((px[it] shr (16 - 8 * c)) and 255).toFloat() } }, FloatArray(w * h) { if (hole[it]) 0f else 1f })
        val levels = arrayListOf(first)
        while (levels.last().w > 1 || levels.last().h > 1) {
            val a = levels.last()
            val nw = (a.w + 1) / 2
            val nh = (a.h + 1) / 2
            val c = Array(3) { FloatArray(nw * nh) }
            val k = FloatArray(nw * nh)
            for (y in 0 until nh) for (x in 0 until nw) {
                var total = 0f
                var r = 0f; var g = 0f; var b = 0f
                for (dy in 0..1) for (dx in 0..1) {
                    val sx = min(a.w - 1, x * 2 + dx)
                    val sy = min(a.h - 1, y * 2 + dy)
                    val i = sy * a.w + sx
                    val weight = a.k[i]
                    if (weight > 0f) { total += weight; r += a.c[0][i] * weight; g += a.c[1][i] * weight; b += a.c[2][i] * weight }
                }
                if (total > 0f) {
                    val j = y * nw + x
                    c[0][j] = r / total; c[1][j] = g / total; c[2][j] = b / total
                    k[j] = min(1f, total)
                }
            }
            levels.add(Level(nw, nh, c, k))
        }
        for (n in levels.size - 2 downTo 0) {
            val a = levels[n]
            val up = levels[n + 1]
            for (y in 0 until a.h) for (x in 0 until a.w) {
                val i = y * a.w + x
                if (a.k[i] >= 1f) continue
                val fx = ((x + 0.5f) / 2f - 0.5f).coerceIn(0f, up.w - 1f)
                val fy = ((y + 0.5f) / 2f - 0.5f).coerceIn(0f, up.h - 1f)
                val x0 = fx.toInt(); val y0 = fy.toInt()
                val x1 = min(up.w - 1, x0 + 1); val y1 = min(up.h - 1, y0 + 1)
                val tx = fx - x0; val ty = fy - y0
                for (c in 0 until 3) {
                    val s = up.c[c]
                    val v = (s[y0 * up.w + x0] * (1 - tx) + s[y0 * up.w + x1] * tx) * (1 - ty) +
                        (s[y1 * up.w + x0] * (1 - tx) + s[y1 * up.w + x1] * tx) * ty
                    a.c[c][i] = a.c[c][i] * a.k[i] + v * (1f - a.k[i])
                }
            }
        }
        // unas pasadas de suavizado para borrar los escalones
        val todo = (0 until w * h).filter { hole[it] }.toIntArray()
        repeat(12) {
            for (i in todo) {
                val x = i % w
                val y = i / w
                for (c in 0 until 3) {
                    val s = first.c[c]
                    s[i] = (s[if (x > 0) i - 1 else i] + s[if (x < w - 1) i + 1 else i] + s[if (y > 0) i - w else i] + s[if (y < h - 1) i + w else i]) / 4f
                }
            }
        }
        for (i in todo) {
            var seed = i * 374761393 + 668265263
            seed = (seed xor (seed ushr 13)) * 1274126177
            val noise = (((seed ushr 8) and 1023) / 1023f - 0.5f) * grain * 2.4f
            var out = 0xFF shl 24
            for (c in 0 until 3) out = out or ((first.c[c][i] + noise).roundToInt().coerceIn(0, 255) shl (16 - 8 * c))
            px[i] = out
        }
    }
}

/** Varita mágica: desde cada punto tocado se extiende por los colores parecidos que estén unidos. */
object Wand {
    fun region(px: IntArray, w: Int, h: Int, seeds: List<Float>, tolerance: Float): BooleanArray {
        val out = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val reach = 6f + tolerance * 1.5f
        val step = 8f + tolerance * 0.55f
        fun far(a: Int, r: Float, g: Float, b: Float): Float {
            val dr = ((a shr 16) and 255) - r
            val dg = ((a shr 8) and 255) - g
            val db = (a and 255) - b
            return sqrt((2f * dr * dr + 4f * dg * dg + 3f * db * db) / 9f)
        }
        var s = 0
        while (s + 1 < seeds.size) {
            val sx = (seeds[s] * w).toInt().coerceIn(0, w - 1)
            val sy = (seeds[s + 1] * h).toInt().coerceIn(0, h - 1)
            s += 2
            if (out[sy * w + sx]) continue
            var r = 0f; var g = 0f; var b = 0f; var n = 0
            for (y in max(0, sy - 1)..min(h - 1, sy + 1)) for (x in max(0, sx - 1)..min(w - 1, sx + 1)) {
                val p = px[y * w + x]
                r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255; n++
            }
            r /= n; g /= n; b /= n
            var head = 0
            var tail = 0
            queue[tail++] = sy * w + sx
            out[sy * w + sx] = true
            while (head < tail) {
                val i = queue[head++]
                val x = i % w
                val y = i / w
                val here = px[i]
                val hr = ((here shr 16) and 255).toFloat()
                val hg = ((here shr 8) and 255).toFloat()
                val hb = (here and 255).toFloat()
                fun look(j: Int) {
                    if (out[j]) return
                    val p = px[j]
                    if (far(p, r, g, b) <= reach && far(p, hr, hg, hb) <= step) { out[j] = true; queue[tail++] = j }
                }
                if (x > 0) look(i - 1)
                if (x < w - 1) look(i + 1)
                if (y > 0) look(i - w)
                if (y < h - 1) look(i + w)
            }
        }
        return out
    }

    /** Quita ([keep] = false) o devuelve en la plantilla [mask] lo que toque la varita sobre [photo]. */
    fun apply(mask: Bitmap, photo: Bitmap, fix: Fix) {
        val w = mask.width
        val h = mask.height
        val small = if (photo.width == w && photo.height == h) photo else Bitmap.createScaledBitmap(photo, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== photo) small.recycle()
        val found = region(px, w, h, fix.pts, fix.tol)
        val alpha = IntArray(w * h)
        mask.getPixels(alpha, 0, w, 0, 0, w, h)
        val full = if (fix.keep) 255 else 0
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (found[i]) alpha[i] = full shl 24
            else if ((x > 0 && found[i - 1]) || (x < w - 1 && found[i + 1]) || (y > 0 && found[i - w]) || (y < h - 1 && found[i + w])) {
                // una orilla a medias para que no quede dentado
                alpha[i] = (((alpha[i] ushr 24) + full) / 2) shl 24
            }
        }
        mask.setPixels(alpha, 0, w, 0, 0, w, h)
    }
}
