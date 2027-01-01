package com.progallery.app

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lo que necesita "entender" la foto: borrar objetos (MI-GAN) y separar el fondo (U²-Net).
 * Los dos modelos vienen dentro de la app y trabajan en el teléfono, sin internet.
 */
object Ai {
    private lateinit var app: Context
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private val sessions = HashMap<String, OrtSession>()

    fun init(ctx: Context) { app = ctx.applicationContext }

    private fun session(name: String): OrtSession = sessions.getOrPut(name) {
        // el modelo se copia una vez a la carpeta de la app y se abre desde ahí
        val version = app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
        val dir = File(app.noBackupFilesDir, "modelos").apply { mkdirs() }
        val file = File(dir, "$version-$name")
        if (!file.exists()) {
            dir.listFiles()?.filter { it.name.endsWith(name) }?.forEach { it.delete() }
            val part = File(dir, "$name.part")
            app.assets.open(name).use { input -> part.outputStream().use { input.copyTo(it) } }
            check(part.renameTo(file)) { "modelo" }
        }
        val options = OrtSession.SessionOptions()
        options.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        // sin reservas de memoria guardadas entre usos: si no, los modelos retienen cientos de megas
        options.setCPUArenaAllocator(false)
        options.setMemoryPatternOptimization(false)
        env.createSession(file.path, options)
    }

    /** Suelta la memoria de los modelos al salir del editor. */
    @Synchronized
    fun release() {
        sessions.values.forEach { it.close() }
        sessions.clear()
    }

    // ------------------------------------------------------------------ borrar objetos

    /**
     * Calcula con qué rellenar lo marcado en [m] sobre [photo] (que no se toca). En fondos lisos se continúa
     * el color; en lo demás, el modelo reconstruye lo que habría detrás.
     */
    @Synchronized
    fun fill(photo: Bitmap, m: Erase): Patch? {
        if (m.pts.size < 2) return null
        val w = photo.width
        val h = photo.height
        val box = Marks.bounds(m)
        val thick = if (m.lasso) 0f else m.r * w

        // se trabaja sobre un trozo alrededor de lo marcado: así el relleno tiene más detalle
        val side = max(512f, (max(box.width() * w, box.height() * h) + thick * 2f) * 1.9f)
        val cw = min(w, side.roundToInt())
        val ch = min(h, side.roundToInt())
        val x = (box.centerX() * w - cw / 2f).roundToInt().coerceIn(0, w - cw)
        val y = (box.centerY() * h - ch / 2f).roundToInt().coerceIn(0, h - ch)
        val k = min(1f, 1024f / max(cw, ch))
        val sw = max(8, (cw * k).roundToInt())
        val sh = max(8, (ch * k).roundToInt())

        val part = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        Canvas(part).drawBitmap(photo, Rect(x, y, x + cw, y + ch), Rect(0, 0, sw, sh), Paint(Paint.FILTER_BITMAP_FLAG))
        fun marked(extra: Float): BooleanArray {
            val b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            Marks.draw(Canvas(b), m, w * k, h * k, Marks.white(), x * k, y * k, extra)
            val a = IntArray(sw * sh)
            b.getPixels(a, 0, sw, 0, 0, sw, sh)
            b.recycle()
            return BooleanArray(sw * sh) { (a[it] ushr 24) > 90 }
        }
        val hole = marked(4f)
        val wide = marked(18f)

        val px = IntArray(sw * sh)
        part.getPixels(px, 0, sw, 0, 0, sw, sh)
        val flat = Smooth.flatness(px, hole, BooleanArray(sw * sh) { wide[it] && !hole[it] }, sw, sh)
        if (m.kind == ERASE_SMOOTH || flat >= 0f) Smooth.fill(px, hole, sw, sh, if (flat >= 0f) flat else 1.5f)
        else model(px, hole, sw, sh)
        part.setPixels(px, 0, sw, 0, 0, sw, sh)

        // solo se pega lo marcado, con el borde difuminado para que no se note la unión
        val soft = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        Marks.draw(Canvas(soft), m, w * k, h * k, Marks.white().apply { maskFilter = BlurMaskFilter(3f, BlurMaskFilter.Blur.NORMAL) }, x * k, y * k, 6f)
        Canvas(part).drawBitmap(soft, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        soft.recycle()
        return Patch(part, RectF(x / w.toFloat(), y / h.toFloat(), (x + cw) / w.toFloat(), (y + ch) / h.toFloat()))
    }

    private fun model(px: IntArray, hole: BooleanArray, sw: Int, sh: Int) {
        val image = ByteBuffer.allocateDirect(sw * sh * 3).order(ByteOrder.nativeOrder())
        val keep = ByteBuffer.allocateDirect(sw * sh).order(ByteOrder.nativeOrder())
        for (i in 0 until sw * sh) {
            image.put(i, (px[i] shr 16).toByte())
            image.put(sw * sh + i, (px[i] shr 8).toByte())
            image.put(sw * sh * 2 + i, px[i].toByte())
            keep.put(i, if (hole[i]) 0 else -1)
        }
        val out = OnnxTensor.createTensor(env, image, longArrayOf(1, 3, sh.toLong(), sw.toLong()), OnnxJavaType.UINT8).use { a ->
            OnnxTensor.createTensor(env, keep, longArrayOf(1, 1, sh.toLong(), sw.toLong()), OnnxJavaType.UINT8).use { mask ->
                session("migan.onnx").run(mapOf("image" to a, "mask" to mask)).use { (it.get(0) as OnnxTensor).byteBuffer }
            }
        }
        for (i in 0 until sw * sh) {
            px[i] = (0xFF shl 24) or ((out.get(i).toInt() and 255) shl 16) or
                ((out.get(sw * sh + i).toInt() and 255) shl 8) or (out.get(sw * sh * 2 + i).toInt() and 255)
        }
    }

    // ------------------------------------------------------------------ separar el fondo

    /** Qué es persona u objeto principal (opaco) y qué es fondo (transparente). Mismo encuadre que la foto. */
    @Synchronized
    fun subject(photo: Bitmap): Bitmap = try {
        subject(photo, 1024)
    } catch (e: OutOfMemoryError) {
        // en un teléfono con poca memoria, el borde se calcula a menor tamaño
        subject(photo, 512)
    }

    private fun subject(photo: Bitmap, detail: Int): Bitmap {
        val n = 320
        val small = Bitmap.createScaledBitmap(photo, n, n, true)
        val px = IntArray(n * n)
        small.getPixels(px, 0, n, 0, 0, n, n)
        var top = 1
        for (p in px) top = max(top, max((p shr 16) and 255, max((p shr 8) and 255, p and 255)))
        val input = FloatArray(3 * n * n)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val dev = floatArrayOf(0.229f, 0.224f, 0.225f)
        for (i in 0 until n * n) for (c in 0 until 3) {
            input[c * n * n + i] = (((px[i] shr (16 - 8 * c)) and 255) / top.toFloat() - mean[c]) / dev[c]
        }
        val model = session("u2netp.onnx")
        val raw = FloatArray(n * n)
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, n.toLong(), n.toLong())).use { a ->
            model.run(mapOf(model.inputNames.first() to a)).use { (it.get(0) as OnnxTensor).floatBuffer.get(raw) }
        }
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (v in raw) { lo = min(lo, v); hi = max(hi, v) }
        val range = max(1e-6f, hi - lo)

        // se lleva a un tamaño mayor y se ajusta a los bordes reales de la foto (filtro guiado)
        val k = min(1f, detail / max(photo.width, photo.height).toFloat())
        val w = max(1, (photo.width * k).roundToInt())
        val h = max(1, (photo.height * k).roundToInt())
        val guide = Bitmap.createScaledBitmap(photo, w, h, true)
        val gp = IntArray(w * h)
        guide.getPixels(gp, 0, w, 0, 0, w, h)
        val lum = FloatArray(w * h) { (((gp[it] shr 16) and 255) * 0.299f + ((gp[it] shr 8) and 255) * 0.587f + (gp[it] and 255) * 0.114f) / 255f }
        val up = FloatArray(w * h)
        for (y in 0 until h) {
            val fy = ((y + 0.5f) * n / h - 0.5f).coerceIn(0f, n - 1f)
            val y0 = fy.toInt()
            val y1 = min(n - 1, y0 + 1)
            for (x in 0 until w) {
                val fx = ((x + 0.5f) * n / w - 0.5f).coerceIn(0f, n - 1f)
                val x0 = fx.toInt()
                val x1 = min(n - 1, x0 + 1)
                val a = raw[y0 * n + x0] + (raw[y0 * n + x1] - raw[y0 * n + x0]) * (fx - x0)
                val b = raw[y1 * n + x0] + (raw[y1 * n + x1] - raw[y1 * n + x0]) * (fx - x0)
                up[y * w + x] = (a + (b - a) * (fy - y0) - lo) / range
            }
        }
        val fine = guided(lum, up, w, h, max(4, max(w, h) / 80), 1e-4f)
        val out = IntArray(w * h) { ((((fine[it] - 0.5f) * 1.5f + 0.5f).coerceIn(0f, 1f) * 255f).roundToInt() shl 24) }
        // (ARGB y no ALPHA_8: con ALPHA_8 Android la usaría como plantilla de pintura y no recortaría nada)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(out, 0, w, 0, 0, w, h) }
    }

    private fun box(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val mid = FloatArray(w * h)
        val out = FloatArray(w * h)
        val n = (2 * r + 1).toFloat()
        for (y in 0 until h) {
            var sum = 0f
            for (i in -r..r) sum += src[y * w + i.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                mid[y * w + x] = sum / n
                sum += src[y * w + min(w - 1, x + r + 1)] - src[y * w + max(0, x - r)]
            }
        }
        for (x in 0 until w) {
            var sum = 0f
            for (i in -r..r) sum += mid[i.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = sum / n
                sum += mid[min(h - 1, y + r + 1) * w + x] - mid[max(0, y - r) * w + x]
            }
        }
        return out
    }

    private fun guided(guide: FloatArray, p: FloatArray, w: Int, h: Int, r: Int, eps: Float): FloatArray {
        val n = w * h
        val mi = box(guide, w, h, r)
        val mp = box(p, w, h, r)
        val ip = box(FloatArray(n) { guide[it] * p[it] }, w, h, r)
        val ii = box(FloatArray(n) { guide[it] * guide[it] }, w, h, r)
        val a = FloatArray(n) { (ip[it] - mi[it] * mp[it]) / (ii[it] - mi[it] * mi[it] + eps) }
        val b = FloatArray(n) { mp[it] - a[it] * mi[it] }
        val ma = box(a, w, h, r)
        val mb = box(b, w, h, r)
        return FloatArray(n) { (ma[it] * guide[it] + mb[it]).coerceIn(0f, 1f) }
    }
}
