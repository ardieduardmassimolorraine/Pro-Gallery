package com.progallery.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * El "revelado" de la foto. Todo se calcula en el teléfono, repartido entre sus núcleos, en este orden:
 * corrector → geometría → detalle → luz y color. La vista previa y el archivo guardado usan lo mismo.
 */
object Engine {
    private val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
    private val pool = Executors.newFixedThreadPool(cores) { r -> Thread(r, "revelado").apply { isDaemon = true } }

    /** Reparte las filas 0 until [h] entre los núcleos. */
    private fun bands(h: Int, job: (Int, Int) -> Unit) {
        val tasks = (0 until cores).map { i -> Callable { job(h * i / cores, h * (i + 1) / cores) } }
        try {
            pool.invokeAll(tasks).forEach { it.get() }
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    private fun pixels(b: Bitmap): IntArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px
    }

    private fun bitmap(px: IntArray, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun luma(p: Int): Int = (((p shr 16) and 255) * 54 + ((p shr 8) and 255) * 183 + (p and 255) * 19) shr 8

    // ------------------------------------------------------------------ geometría

    /** La transformación completa de la foto original al resultado recortado. */
    class Geometry(val matrix: Matrix, val width: Int, val height: Int)

    fun geometry(w: Int, h: Int, st: EditState): Geometry {
        val m = Matrix()
        if (st.flip) m.postScale(-1f, 1f, w / 2f, h / 2f)
        var ow = w.toFloat()
        var oh = h.toFloat()
        if (st.rot % 4 != 0) {
            m.postTranslate(-w / 2f, -h / 2f)
            m.postRotate(st.rot % 4 * 90f)
            if (st.rot % 2 != 0) { ow = h.toFloat(); oh = w.toFloat() }
            m.postTranslate(ow / 2f, oh / 2f)
        }
        // enderezar: gira y amplía lo justo para no dejar bordes vacíos
        if (abs(st.straighten) > 0.05f) {
            val rad = Math.toRadians(abs(st.straighten).toDouble())
            val s = (cos(rad) + sin(rad) * max(oh / ow, ow / oh)).toFloat()
            m.postRotate(st.straighten, ow / 2f, oh / 2f)
            m.postScale(s, s, ow / 2f, oh / 2f)
        }
        // perspectiva: las esquinas solo se abren hacia fuera, así nunca quedan huecos
        if (st.persV != 0f || st.persH != 0f) {
            val v = st.persV / 100f * 0.22f
            val hz = st.persH / 100f * 0.22f
            val from = floatArrayOf(0f, 0f, ow, 0f, ow, oh, 0f, oh)
            val to = from.copyOf()
            if (v > 0f) { to[0] -= v * ow; to[2] += v * ow } else { to[6] += v * ow; to[4] -= v * ow }
            if (hz > 0f) { to[1] -= hz * oh; to[7] += hz * oh } else { to[3] += hz * oh; to[5] -= hz * oh }
            val p = Matrix()
            p.setPolyToPoly(from, 0, to, 0, 4)
            m.postConcat(p)
        }
        val c = st.crop
        val x = (c.l * ow).toInt().coerceIn(0, ow.toInt() - 1)
        val y = (c.t * oh).toInt().coerceIn(0, oh.toInt() - 1)
        val cw = ((c.r - c.l) * ow).toInt().coerceIn(1, ow.toInt() - x)
        val ch = ((c.b - c.t) * oh).toInt().coerceIn(1, oh.toInt() - y)
        m.postTranslate(-x.toFloat(), -y.toFloat())
        return Geometry(m, cw, ch)
    }

    fun movesPixels(st: EditState): Boolean = st.rot % 4 != 0 || st.flip || abs(st.straighten) > 0.05f ||
        st.persV != 0f || st.persH != 0f || st.crop != CropRect()

    fun shape(src: Bitmap, st: EditState): Bitmap {
        if (!movesPixels(st)) return src
        val g = geometry(src.width, src.height, st)
        val out = Bitmap.createBitmap(g.width, g.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, g.matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    // ------------------------------------------------------------------ corrector

    /**
     * Quita manchas y cosas pequeñas: cada toque se tapa con el trozo vecino que mejor calza
     * y se iguala el tono con el borde para que no se note la unión.
     */
    fun heal(src: Bitmap, spots: List<Spot>): Bitmap {
        if (spots.isEmpty()) return src
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        for (s in spots) healOne(out, s)
        return out
    }

    private fun healOne(b: Bitmap, s: Spot) {
        val w = b.width
        val h = b.height
        val r = max(3f, s.r * w)
        val cx = s.x * w
        val cy = s.y * h
        val reach = (r * 5.6f).roundToInt()
        val x0 = max(0, cx.toInt() - reach)
        val y0 = max(0, cy.toInt() - reach)
        val rw = min(w, cx.toInt() + reach + 1) - x0
        val rh = min(h, cy.toInt() + reach + 1) - y0
        if (rw < 3 || rh < 3) return
        val px = IntArray(rw * rh)
        b.getPixels(px, 0, rw, x0, y0, rw, rh)
        val lx = cx - x0
        val ly = cy - y0

        fun at(x: Float, y: Float): Int = px[y.roundToInt().coerceIn(0, rh - 1) * rw + x.roundToInt().coerceIn(0, rw - 1)]

        // puntos del borde: con ellos se elige de dónde copiar y se iguala el color
        val n = 48
        val bx = FloatArray(n) { lx + cos(it * 2.0 * Math.PI / n).toFloat() * r * 1.18f }
        val by = FloatArray(n) { ly + sin(it * 2.0 * Math.PI / n).toFloat() * r * 1.18f }

        var best = Float.MAX_VALUE
        var ox = 0f
        var oy = 0f
        for (far in floatArrayOf(2.3f, 3.1f, 4.2f)) for (k in 0 until 16) {
            val dx = cos(k * Math.PI / 8).toFloat() * r * far
            val dy = sin(k * Math.PI / 8).toFloat() * r * far
            // el parche tiene que caber dentro de la foto
            if (cx + dx - r * 1.2f < 0 || cx + dx + r * 1.2f >= w || cy + dy - r * 1.2f < 0 || cy + dy + r * 1.2f >= h) continue
            var mr = 0f
            var mg = 0f
            var mb = 0f
            for (i in 0 until n) {
                val a = at(bx[i], by[i])
                val c = at(bx[i] + dx, by[i] + dy)
                mr += ((a shr 16) and 255) - ((c shr 16) and 255)
                mg += ((a shr 8) and 255) - ((c shr 8) and 255)
                mb += (a and 255) - (c and 255)
            }
            mr /= n; mg /= n; mb /= n
            var err = 0f
            for (i in 0 until n) {
                val a = at(bx[i], by[i])
                val c = at(bx[i] + dx, by[i] + dy)
                err += abs(((a shr 16) and 255) - ((c shr 16) and 255) - mr) +
                    abs(((a shr 8) and 255) - ((c shr 8) and 255) - mg) + abs((a and 255) - (c and 255) - mb)
            }
            err += (abs(mr) + abs(mg) + abs(mb)) * n * 0.4f + far * n * 0.5f
            if (err < best) { best = err; ox = dx; oy = dy }
        }
        if (best == Float.MAX_VALUE) return

        val dr = FloatArray(n)
        val dg = FloatArray(n)
        val db = FloatArray(n)
        for (i in 0 until n) {
            val a = at(bx[i], by[i])
            val c = at(bx[i] + ox, by[i] + oy)
            dr[i] = (((a shr 16) and 255) - ((c shr 16) and 255)).toFloat()
            dg[i] = (((a shr 8) and 255) - ((c shr 8) and 255)).toFloat()
            db[i] = ((a and 255) - (c and 255)).toFloat()
        }
        val source = px.copyOf()
        val edge = r * 1.18f
        for (y in max(0, (ly - edge).toInt())..min(rh - 1, (ly + edge).toInt() + 1)) {
            for (x in max(0, (lx - edge).toInt())..min(rw - 1, (lx + edge).toInt() + 1)) {
                val d = sqrt((x - lx) * (x - lx) + (y - ly) * (y - ly))
                if (d > edge) continue
                // corrección de color: media de las diferencias del borde, pesando más lo cercano
                var sum = 0f
                var cr = 0f
                var cg = 0f
                var cb = 0f
                for (i in 0 until n) {
                    val q = (x - bx[i]) * (x - bx[i]) + (y - by[i]) * (y - by[i])
                    val k = 1f / (q * q + 1f)
                    sum += k; cr += dr[i] * k; cg += dg[i] * k; cb += db[i] * k
                }
                val from = source[(y + oy).roundToInt().coerceIn(0, rh - 1) * rw + (x + ox).roundToInt().coerceIn(0, rw - 1)]
                val nr = ((from shr 16) and 255) + cr / sum
                val ng = ((from shr 8) and 255) + cg / sum
                val nb = (from and 255) + cb / sum
                val alpha = ((edge - d) / (edge - r * 0.85f)).coerceIn(0f, 1f)
                val old = source[y * rw + x]
                val fr = (((old shr 16) and 255) * (1 - alpha) + nr * alpha).roundToInt().coerceIn(0, 255)
                val fg = (((old shr 8) and 255) * (1 - alpha) + ng * alpha).roundToInt().coerceIn(0, 255)
                val fb = ((old and 255) * (1 - alpha) + nb * alpha).roundToInt().coerceIn(0, 255)
                px[y * rw + x] = (old and 0xFF000000.toInt()) or (fr shl 16) or (fg shl 8) or fb
            }
        }
        b.setPixels(px, 0, rw, x0, y0, rw, rh)
    }

    // ------------------------------------------------------------------ detalle

    /** Media de cada punto y sus vecinos (dos pasadas: casi un desenfoque gaussiano). */
    private fun blur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val r = radius.coerceAtLeast(1)
        var a = src.copyOf()
        val t = IntArray(src.size)
        repeat(2) {
            val input = a
            bands(h) { from, to ->
                for (y in from until to) {
                    val row = y * w
                    var sum = 0
                    for (i in -r..r) sum += input[row + i.coerceIn(0, w - 1)]
                    for (x in 0 until w) {
                        t[row + x] = sum / (2 * r + 1)
                        sum += input[row + min(w - 1, x + r + 1)] - input[row + max(0, x - r)]
                    }
                }
            }
            val out = IntArray(src.size)
            bands(w) { from, to ->
                for (x in from until to) {
                    var sum = 0
                    for (i in -r..r) sum += t[i.coerceIn(0, h - 1) * w + x]
                    for (y in 0 until h) {
                        out[y * w + x] = sum / (2 * r + 1)
                        sum += t[min(h - 1, y + r + 1) * w + x] - t[max(0, y - r) * w + x]
                    }
                }
            }
            a = out
        }
        return a
    }

    private fun shift(p: Int, d: Int): Int {
        val r = (((p shr 16) and 255) + d).coerceIn(0, 255)
        val g = (((p shr 8) and 255) + d).coerceIn(0, 255)
        val b = ((p and 255) + d).coerceIn(0, 255)
        return (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
    }

    /** Quitar ruido: promedia solo con vecinos parecidos, para no borrar los bordes. */
    private fun denoise(px: IntArray, w: Int, h: Int, amt: Float): IntArray {
        val sigma = 8f + 34f * amt
        val near = FloatArray(256) { exp(-(it * it) / (2f * sigma * sigma)) }
        var input = px
        val passes = if (amt > 0.5f) 2 else 1
        repeat(passes) {
            val src = input
            val out = IntArray(src.size)
            bands(h) { from, to ->
                for (y in from until to) for (x in 0 until w) {
                    val i = y * w + x
                    val c = src[i]
                    val cl = luma(c)
                    var sum = 0f
                    var sr = 0f
                    var sg = 0f
                    var sb = 0f
                    for (dy in -2..2 step 1) {
                        val yy = (y + dy).coerceIn(0, h - 1) * w
                        for (dx in -2..2 step 1) {
                            if ((dx + dy) and 1 != 0 && (abs(dx) == 2 || abs(dy) == 2)) continue
                            val q = src[yy + (x + dx).coerceIn(0, w - 1)]
                            val k = near[abs(luma(q) - cl)]
                            sum += k
                            sr += ((q shr 16) and 255) * k
                            sg += ((q shr 8) and 255) * k
                            sb += (q and 255) * k
                        }
                    }
                    val mix = min(1f, amt * 1.5f)
                    val r = ((c shr 16) and 255) * (1 - mix) + sr / sum * mix
                    val g = ((c shr 8) and 255) * (1 - mix) + sg / sum * mix
                    val b = (c and 255) * (1 - mix) + sb / sum * mix
                    out[i] = (c and 0xFF000000.toInt()) or ((r + 0.5f).toInt() shl 16) or ((g + 0.5f).toInt() shl 8) or (b + 0.5f).toInt()
                }
            }
            input = out
        }
        return input
    }

    fun hasDetail(st: EditState) = st.denoise > 0f || st.clarity != 0f || st.structure != 0f || st.sharpen > 0f

    fun detail(src: Bitmap, st: EditState): Bitmap {
        if (!hasDetail(st)) return src
        val w = src.width
        val h = src.height
        var px = pixels(src)
        if (st.denoise > 0f) px = denoise(px, w, h, st.denoise / 100f)

        if (st.clarity != 0f || st.structure != 0f) {
            val light = IntArray(px.size) { luma(px[it]) }
            val wide = if (st.clarity != 0f) blur(light, w, h, max(w, h) / 36) else null
            val fine = if (st.structure != 0f) blur(light, w, h, max(w, h) / 180) else null
            val c = st.clarity / 100f * 0.75f
            val s = st.structure / 100f * 1.3f
            val input = px
            val out = IntArray(px.size)
            bands(h) { from, to ->
                for (i in from * w until to * w) {
                    val y = light[i]
                    var d = 0f
                    if (wide != null) {
                        val t = y / 127.5f - 1f
                        // sobre todo en los tonos medios, así no salen halos en blancos y negros
                        d += (y - wide[i]) * c * (1f - t * t * t * t)
                    }
                    if (fine != null) d += ((y - fine[i]) * s).coerceIn(-40f, 40f)
                    out[i] = shift(input[i], d.roundToInt())
                }
            }
            px = out
        }

        if (st.sharpen > 0f && w > 2 && h > 2) {
            val a = st.sharpen / 100f * 0.8f
            val input = px
            val out = input.copyOf()
            bands(h) { from, to ->
                for (y in max(1, from) until min(h - 1, to)) for (x in 1 until w - 1) {
                    val i = y * w + x
                    val d = a * (4 * luma(input[i]) - luma(input[i - w]) - luma(input[i + w]) - luma(input[i - 1]) - luma(input[i + 1]))
                    out[i] = shift(input[i], d.roundToInt())
                }
            }
            px = out
        }
        return bitmap(px, w, h)
    }

    // ------------------------------------------------------------------ curvas

    /**
     * Tabla de 256 valores de una curva que pasa por los puntos (x0,y0,x1,y1…) entre 0 y 1.
     * Nunca se "pasa de largo": entre dos puntos no baja si ambos suben.
     */
    fun curveTable(points: List<Float>): FloatArray {
        val n = points.size / 2
        if (n < 2) return FloatArray(256) { it / 255f }
        val xs = FloatArray(n) { points[it * 2] }
        val ys = FloatArray(n) { points[it * 2 + 1] }
        val d = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / max(0.001f, xs[it + 1] - xs[it]) }
        val m = FloatArray(n)
        m[0] = d[0]
        m[n - 1] = d[n - 2]
        for (i in 1 until n - 1) m[i] = if (d[i - 1] * d[i] <= 0f) 0f else (d[i - 1] + d[i]) / 2f
        for (i in 0 until n - 1) {
            if (d[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }
            val a = m[i] / d[i]
            val b = m[i + 1] / d[i]
            val q = a * a + b * b
            if (q > 9f) { val t = 3f / sqrt(q); m[i] = t * a * d[i]; m[i + 1] = t * b * d[i] }
        }
        return FloatArray(256) { k ->
            val x = k / 255f
            when {
                x <= xs[0] -> ys[0]
                x >= xs[n - 1] -> ys[n - 1]
                else -> {
                    var i = 0
                    while (i < n - 2 && x > xs[i + 1]) i++
                    val h = max(0.001f, xs[i + 1] - xs[i])
                    val t = (x - xs[i]) / h
                    val t2 = t * t
                    val t3 = t2 * t
                    ((2 * t3 - 3 * t2 + 1) * ys[i] + (t3 - 2 * t2 + t) * h * m[i] +
                        (-2 * t3 + 3 * t2) * ys[i + 1] + (t3 - t2) * h * m[i + 1]).coerceIn(0f, 1f)
                }
            }
        }
    }

    // ------------------------------------------------------------------ luz y color

    fun hasTone(st: EditState) = st.exposure != 0f || st.brightness != 0f || st.contrast != 0f || st.highlights != 0f ||
        st.shadows != 0f || st.whites != 0f || st.blacks != 0f || st.fade != 0f || st.warmth != 0f || st.tint != 0f ||
        st.wb.size == 3 || st.curveAll.isNotEmpty() || st.curveR.isNotEmpty() || st.curveG.isNotEmpty() || st.curveB.isNotEmpty()

    fun hasColor(st: EditState) = hasTone(st) || st.saturation != 0f || st.vibrance != 0f || st.hsl.any { it != 0f } || st.locals.isNotEmpty()

    /** Las tres tablas (rojo, verde, azul) con toda la luz y las curvas. */
    fun tables(st: EditState): Array<IntArray> {
        val master = if (st.curveAll.isEmpty()) null else curveTable(st.curveAll)
        val own = listOf(st.curveR, st.curveG, st.curveB).map { if (it.isEmpty()) null else curveTable(it) }
        val warm = st.warmth / 100f
        val tint = st.tint / 100f
        val wb = if (st.wb.size == 3) st.wb else listOf(1f, 1f, 1f)
        val gain = floatArrayOf(
            wb[0] * (1f + warm * 0.22f) * (1f + tint * 0.07f),
            wb[1] * (1f - tint * 0.16f),
            wb[2] * (1f - warm * 0.22f) * (1f + tint * 0.07f)
        )
        val expo = 2f.pow(st.exposure / 80f)
        val gamma = 2f.pow(-st.brightness / 110f)
        val k = 2f.pow(st.contrast / 100f * 1.1f)
        val sh = st.shadows / 100f
        val hi = st.highlights / 100f
        val wh = st.whites / 100f
        val bl = st.blacks / 100f
        val fade = st.fade
        return Array(3) { c ->
            IntArray(256) { v ->
                var x = v / 255f * gain[c] * expo
                // al subir la exposición los blancos se comprimen suave en vez de quemarse de golpe
                if (st.exposure > 0f && x > 0.85f) x = 0.85f + 0.15f * (1f - exp(-(x - 0.85f) / 0.15f))
                x = x.coerceIn(0f, 1f)
                if (gamma != 1f) x = x.pow(gamma)
                if (k != 1f) x = if (x < 0.5f) 0.5f * (2f * x).pow(k) else 1f - 0.5f * (2f * (1f - x)).pow(k)
                if (sh != 0f) x += sh * (if (sh > 0f) 1.5f else 1f) * x * (1f - x) * (1f - x)
                if (hi != 0f) x += hi * (if (hi > 0f) 1f else 1.5f) * x * x * (1f - x)
                if (wh != 0f) x += wh * 0.22f * x * x * x
                if (bl != 0f) x += bl * 0.18f * (1f - x) * (1f - x) * (1f - x)
                x = x.coerceIn(0f, 1f)
                if (fade > 0f) x = x * (1f - fade / 400f) + fade * 0.5f / 255f
                if (master != null) x = master[(x * 255f + 0.5f).toInt().coerceIn(0, 255)]
                own[c]?.let { x = it[(x * 255f + 0.5f).toInt().coerceIn(0, 255)] }
                (x * 255f + 0.5f).toInt().coerceIn(0, 255)
            }
        }
    }

    /** Los ocho colores que se pueden mover por separado (tono en grados). */
    val HSL_HUES = floatArrayOf(0f, 30f, 60f, 120f, 180f, 230f, 275f, 320f)

    private class Mix(val hue: FloatArray, val sat: FloatArray, val light: FloatArray)

    private fun mixTable(hsl: List<Float>): Mix? {
        if (hsl.size < 24 || hsl.all { it == 0f }) return null
        val out = Mix(FloatArray(361), FloatArray(361), FloatArray(361))
        for (deg in 0..360) {
            var a = 7
            for (i in 0 until 8) if (deg >= HSL_HUES[i]) a = i
            val b = (a + 1) % 8
            val start = HSL_HUES[a]
            val end = if (b == 0) 360f else HSL_HUES[b]
            val t = ((deg - start) / (end - start)).coerceIn(0f, 1f)
            fun at(part: Int) = (hsl[a * 3 + part] * (1f - t) + hsl[b * 3 + part] * t) / 100f
            out.hue[deg] = at(0) * 30f
            out.sat[deg] = at(1)
            out.light[deg] = at(2)
        }
        return out
    }

    fun color(src: Bitmap, st: EditState): Bitmap {
        if (!hasColor(st)) return src
        val w = src.width
        val h = src.height
        val px = pixels(src)
        val lut = if (hasTone(st)) tables(st) else null
        val sat = 1f + st.saturation / 100f
        val vib = st.vibrance / 100f
        val mix = mixTable(st.hsl)
        val locals = st.locals.filter { it.brightness != 0f || it.contrast != 0f || it.saturation != 0f || it.warmth != 0f }
            .map { LocalMap(it, px, w, h) }

        bands(h) { from, to ->
            val hsv = FloatArray(3)
            for (y in from until to) for (x in 0 until w) {
                val i = y * w + x
                val p = px[i]
                var r = (p shr 16) and 255
                var g = (p shr 8) and 255
                var b = p and 255
                if (lut != null) { r = lut[0][r]; g = lut[1][g]; b = lut[2][b] }
                if (sat != 1f || vib != 0f) {
                    val l = (r * 54 + g * 183 + b * 19) shr 8
                    var s = sat
                    // la intensidad sube más los colores apagados y cuida los que ya son fuertes
                    if (vib != 0f) s *= 1f + vib * (1f - (maxOf(r, g, b) - minOf(r, g, b)) / 255f)
                    r = (l + (r - l) * s).toInt().coerceIn(0, 255)
                    g = (l + (g - l) * s).toInt().coerceIn(0, 255)
                    b = (l + (b - l) * s).toInt().coerceIn(0, 255)
                }
                if (mix != null) {
                    val hi = maxOf(r, g, b)
                    val lo = minOf(r, g, b)
                    if (hi - lo > 2) {
                        android.graphics.Color.RGBToHSV(r, g, b, hsv)
                        val deg = hsv[0].toInt().coerceIn(0, 360)
                        val strength = min(1f, (hi - lo) / 60f)
                        hsv[0] = (hsv[0] + mix.hue[deg] + 360f) % 360f
                        hsv[1] = (hsv[1] * (1f + mix.sat[deg])).coerceIn(0f, 1f)
                        hsv[2] = (hsv[2] * (1f + mix.light[deg] * 0.5f * strength)).coerceIn(0f, 1f)
                        val c = android.graphics.Color.HSVToColor(hsv)
                        r = (c shr 16) and 255
                        g = (c shr 8) and 255
                        b = c and 255
                    }
                }
                for (local in locals) {
                    val k = local.weight(x, y, r, g, b)
                    if (k <= 0.003f) continue
                    var nr = local.lut[r]
                    var ng = local.lut[g]
                    var nb = local.lut[b]
                    if (local.sat != 1f) {
                        val l = (nr * 54 + ng * 183 + nb * 19) shr 8
                        nr = (l + (nr - l) * local.sat).toInt().coerceIn(0, 255)
                        ng = (l + (ng - l) * local.sat).toInt().coerceIn(0, 255)
                        nb = (l + (nb - l) * local.sat).toInt().coerceIn(0, 255)
                    }
                    nr = (nr + local.warm).coerceIn(0, 255)
                    nb = (nb - local.warm).coerceIn(0, 255)
                    r = (r + (nr - r) * k).toInt()
                    g = (g + (ng - g) * k).toInt()
                    b = (b + (nb - b) * k).toInt()
                }
                px[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        return bitmap(px, w, h)
    }

    /** Dónde y cuánto actúa un ajuste por zona. */
    private class LocalMap(private val a: Local, px: IntArray, private val w: Int, private val h: Int) {
        private val cx = a.x * w
        private val cy = a.y * h
        private val radius = max(2f, a.size * max(w, h))
        private val ref: Int = px[cy.toInt().coerceIn(0, h - 1) * w + cx.toInt().coerceIn(0, w - 1)]
        val sat = 1f + a.saturation / 100f
        val warm = (a.warmth * 0.35f).roundToInt()
        val lut = IntArray(256) { v ->
            var x = v / 255f
            if (a.brightness != 0f) x = x.pow(2f.pow(-a.brightness / 100f))
            if (a.contrast != 0f) {
                val k = 2f.pow(a.contrast / 100f)
                x = if (x < 0.5f) 0.5f * (2f * x).pow(k) else 1f - 0.5f * (2f * (1f - x)).pow(k)
            }
            (x * 255f + 0.5f).toInt().coerceIn(0, 255)
        }

        fun weight(x: Int, y: Int, r: Int, g: Int, b: Int): Float {
            if (a.kind != LOCAL_POINT) {
                // degradado: completo en un extremo, se desvanece alrededor de la línea
                val d = (if (a.kind == LOCAL_TOP) cy - y else y - cy) / radius
                val t = (d + 0.5f).coerceIn(0f, 1f)
                return t * t * (3f - 2f * t)
            }
            val dx = (x - cx) / radius
            val dy = (y - cy) / radius
            val d = dx * dx + dy * dy
            if (d >= 1f) return 0f
            // punto de control: pesa más en los colores parecidos al que se tocó
            val er = r - ((ref shr 16) and 255)
            val eg = g - ((ref shr 8) and 255)
            val eb = b - (ref and 255)
            val likeness = 1f / (1f + (er * er + eg * eg + eb * eb) / 5200f)
            return (1f - d) * (1f - d) * (0.25f + 0.75f * likeness)
        }
    }

    // ------------------------------------------------------------------ balance de blancos

    /** Ganancias para que el color dado quede gris. */
    fun neutralize(r: Float, g: Float, b: Float, strength: Float = 1f, limit: Float = 0.45f): List<Float> {
        val grey = (r + g + b) / 3f
        fun gain(v: Float) = (1f + (grey / max(1f, v) - 1f) * strength).coerceIn(1f - limit, 1f + limit)
        return listOf(gain(r), gain(g), gain(b))
    }

    /** Media del color alrededor de un punto (0..1). */
    fun sample(b: Bitmap, x: Float, y: Float): FloatArray {
        val r = max(2, b.width / 120)
        val cx = (x * b.width).toInt().coerceIn(0, b.width - 1)
        val cy = (y * b.height).toInt().coerceIn(0, b.height - 1)
        var sr = 0f
        var sg = 0f
        var sb = 0f
        var n = 0
        for (yy in max(0, cy - r)..min(b.height - 1, cy + r)) for (xx in max(0, cx - r)..min(b.width - 1, cx + r)) {
            val p = b.getPixel(xx, yy)
            sr += (p shr 16) and 255
            sg += (p shr 8) and 255
            sb += p and 255
            n++
        }
        return floatArrayOf(sr / n, sg / n, sb / n)
    }
}
