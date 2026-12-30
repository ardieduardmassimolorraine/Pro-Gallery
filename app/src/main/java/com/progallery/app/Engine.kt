package com.progallery.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cálculos sobre la foto que no van en la tarjeta gráfica: giro, recorte y perspectiva, curvas y balance de blancos.
 * El orden del revelado es: borrar objetos → geometría → luz, color y detalle (Gpu) → fondo quitado.
 */
object Engine {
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
