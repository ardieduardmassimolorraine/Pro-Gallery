package com.progallery.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * El revelado de la foto en la tarjeta gráfica (assets/develop.glsl): cada cambio tarda milisegundos, así que
 * se ve al momento. La vista previa y la copia guardada salen del mismo programa. Todo ocurre en un hilo propio.
 */
object Gpu {
    private const val TILE = 2048
    /** franja extra de cada trozo, para que nitidez y ruido no dejen costuras */
    private const val EDGE = 24

    private lateinit var shader: String
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "revelado-gpu") }

    private var display: EGLDisplay? = null
    private var context: EGLContext? = null
    private var surface: EGLSurface? = null
    private var program = 0
    private var position = 0
    private var maxSize = 2048
    private val uniforms = HashMap<String, Int>()
    private val textures = IntArray(5)
    private var target = 0
    private var targetW = 0
    private var targetH = 0
    private var frame = 0
    private var buffer: ByteBuffer? = null

    // lo que ya está subido, para no repetirlo en cada cambio
    private var sourceKey = ""
    private var blurKey = ""
    private var lutKey: Any? = null
    private var hueKey: Any? = null

    fun init(ctx: Context) {
        if (!::shader.isInitialized) shader = ctx.assets.open("develop.glsl").bufferedReader().use { it.readText() }
    }

    fun <T> onThread(job: () -> T): T = try {
        thread.submit<T> { job() }.get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }

    /** ¿Hace falta pasar la foto por aquí? */
    fun needed(st: EditState): Boolean = st.copy(
        rot = 0, flip = false, straighten = 0f, crop = CropRect(), cropRatio = 0, texts = emptyList(), strokes = emptyList(),
        frame = 0, frameSize = 1f, caption = "", persV = 0f, persH = 0f, erases = emptyList(), cutout = null, filterAmt = 1f,
        outW = 0, outH = 0, stampDate = 0L, locals = st.locals.filter { it.kind != LOCAL_PAINT }
    ) != EditState()

    /**
     * La foto [src] (ya recortada y corregida) con la luz, el color y el filtro de [st].
     * [into] se reutiliza si tiene el tamaño justo (así la vista previa no pide memoria a cada paso).
     */
    fun develop(src: Bitmap, st: EditState, into: Bitmap? = null): Bitmap {
        if (!needed(st)) return src
        return onThread {
            start()
            val w = src.width
            val h = src.height
            val out = if (into != null && into !== src && into.width == w && into.height == h && into.isMutable) into
            else Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            prepare(src, st)
            val limit = min(TILE, maxSize)
            if (w <= limit && h <= limit) {
                upload(0, src, "${System.identityHashCode(src)}:${src.generationId}")
                draw(w, h, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 1f)
                out.copyPixelsFromBuffer(read(w, h))
            } else {
                // fotos grandes: por trozos, para no agotar la memoria de la tarjeta
                // (los efectos que desplazan la imagen necesitan más margen entre trozo y trozo)
                val look = Filters.all.getOrNull(st.filter)
                val reach = if (look == null) 0f else (look.glitch * 0.05f + look.aberr + look.smear * 2f) * st.filterAmt
                val edge = EDGE + (reach * max(w, h)).roundToInt()
                val step = limit - edge * 2
                val canvas = Canvas(out)
                val copy = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
                var y = 0
                while (y < h) {
                    var x = 0
                    val th = min(step, h - y)
                    while (x < w) {
                        val tw = min(step, w - x)
                        val x0 = max(0, x - edge)
                        val y0 = max(0, y - edge)
                        val cw = min(w, x + tw + edge) - x0
                        val ch = min(h, y + th + edge) - y0
                        val part = Bitmap.createBitmap(src, x0, y0, cw, ch)
                        upload(0, part, "tile:$x0:$y0")
                        if (part !== src) part.recycle()
                        draw(tw, th, x / w.toFloat(), y / h.toFloat(), tw / w.toFloat(), th / h.toFloat(),
                            x0 / w.toFloat(), y0 / h.toFloat(), cw / w.toFloat(), ch / h.toFloat())
                        val piece = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                        piece.copyPixelsFromBuffer(read(tw, th))
                        canvas.drawBitmap(piece, x.toFloat(), y.toFloat(), copy)
                        piece.recycle()
                        x += step
                    }
                    y += step
                }
                sourceKey = ""
                buffer = null
            }
            out
        }
    }

    // ---------------------------------------------------------------- preparación

    private fun start() {
        if (program != 0) return
        val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(d, version, 0, version, 1)) { "EGL" }
        val attributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(d, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) { "EGL config" }
        val c = EGL14.eglCreateContext(d, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val s = EGL14.eglCreatePbufferSurface(d, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(d, s, s, c)) { "EGL current" }
        display = d; context = c; surface = s

        fun compile(type: Int, source: String): Int {
            val id = GLES20.glCreateShader(type)
            GLES20.glShaderSource(id, source)
            GLES20.glCompileShader(id)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "shader: " + GLES20.glGetShaderInfoLog(id) }
            return id
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER,
            "attribute vec2 aPos; varying vec2 vUv; uniform vec4 uOut; " +
                "void main() { vUv = uOut.xy + (aPos * 0.5 + 0.5) * uOut.zw; gl_Position = vec4(aPos, 0.0, 1.0); }"))
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, shader))
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "program: " + GLES20.glGetProgramInfoLog(p) }
        program = p
        position = GLES20.glGetAttribLocation(p, "aPos")
        val limits = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, limits, 0)
        maxSize = max(1024, limits[0])
        GLES20.glGenTextures(textures.size, textures, 0)
        val f = IntArray(1)
        GLES20.glGenFramebuffers(1, f, 0)
        frame = f[0]
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
    }

    private fun at(name: String): Int = uniforms.getOrPut(name) { GLES20.glGetUniformLocation(program, name) }

    private fun bind(unit: Int, id: Int, linear: Boolean) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        val filter = if (linear) GLES20.GL_LINEAR else GLES20.GL_NEAREST
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun upload(unit: Int, b: Bitmap, key: String) {
        bind(unit, textures[unit], true)
        if (unit == 0) { if (key == sourceKey) return; sourceKey = key }
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0)
    }

    private fun data(unit: Int, w: Int, h: Int, bytes: ByteArray) {
        bind(unit, textures[unit], false)
        val b = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
        b.position(0)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b)
    }

    /** Copia reducida y suavizada de la foto: dice cuánta luz hay alrededor de cada punto. */
    private fun soften(src: Bitmap, width: Int, passes: Int): Bitmap {
        var small = src
        // reducir por mitades da un promedio de verdad
        while (small.width / 2 > width && small.height > 2) {
            small = Bitmap.createScaledBitmap(small, small.width / 2, max(1, small.height / 2), true)
        }
        val w = min(width, small.width).coerceAtLeast(1)
        val h = max(1, (w.toLong() * src.height / src.width).toInt())
        small = Bitmap.createScaledBitmap(small, w, h, true)
        var px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(passes) {
            val next = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) {
                var r = 0; var g = 0; var b = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val p = px[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                    r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255
                }
                next[y * w + x] = (255 shl 24) or ((r / 9) shl 16) or ((g / 9) shl 8) or (b / 9)
            }
            px = next
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun curve(points: List<Float>): FloatArray? = if (points.isEmpty()) null else Engine.curveTable(points)

    /** Una fila de 256 colores: primero la curva de las tres a la vez y luego la de cada color. */
    private fun row(out: ByteArray, offset: Int, master: FloatArray?, own: List<FloatArray?>) {
        for (v in 0 until 256) {
            for (c in 0 until 3) {
                var x = v / 255f
                if (master != null) x = master[v]
                own[c]?.let { x = it[(x * 255f + 0.5f).toInt().coerceIn(0, 255)] }
                out[(offset + v) * 4 + c] = (x * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
            out[(offset + v) * 4 + 3] = -1
        }
    }

    private fun prepare(src: Bitmap, st: EditState) {
        GLES20.glUseProgram(program)
        val key = "${System.identityHashCode(src)}:${src.generationId}"
        if (key != blurKey) {
            upload(1, soften(src, 48, 4), "")
            upload(2, soften(src, min(512, max(8, src.width / 4)), 2), "")
            blurKey = key
        } else {
            bind(1, textures[1], true)
            bind(2, textures[2], true)
        }

        val look = Filters.all.getOrNull(st.filter)?.takeIf { it.group >= 0 }
        val lutNow = listOf(st.curveAll, st.curveR, st.curveG, st.curveB, look?.name)
        if (lutNow != lutKey) {
            val bytes = ByteArray(256 * 2 * 4)
            row(bytes, 0, curve(st.curveAll), listOf(curve(st.curveR), curve(st.curveG), curve(st.curveB)))
            fun points(p: IntArray?) = if (p == null) null else Engine.curveTable(p.map { it / 255f })
            row(bytes, 256, points(look?.m), listOf(points(look?.r), points(look?.g), points(look?.b)))
            data(3, 256, 2, bytes)
            lutKey = lutNow
        } else bind(3, textures[3], false)

        if (st.hsl != hueKey) {
            data(4, 360, 1, hueTable(st.hsl))
            hueKey = st.hsl
        } else bind(4, textures[4], false)

        listOf("uSrc", "uWide", "uFine", "uLut", "uHue").forEachIndexed { i, n -> GLES20.glUniform1i(at(n), i) }
        GLES20.glUniform2f(at("uSize"), src.width.toFloat(), src.height.toFloat())

        fun set(name: String, v: Float) = GLES20.glUniform1f(at(name), v)
        set("uExposure", st.exposure / 100f)
        set("uBrightness", st.brightness / 100f)
        set("uContrast", st.contrast / 100f)
        set("uHighlights", st.highlights / 100f)
        set("uShadows", st.shadows / 100f)
        set("uWhites", st.whites / 100f)
        set("uBlacks", st.blacks / 100f)
        set("uFade", st.fade / 100f)
        set("uSat", st.saturation / 100f)
        set("uVib", st.vibrance / 100f)
        set("uClarity", st.clarity / 100f)
        set("uStructure", st.structure / 100f)
        set("uSharpen", st.sharpen / 100f)
        set("uDenoise", st.denoise / 100f)
        set("uVignette", st.vignette / 100f)
        set("uGrain", st.grain / 100f)
        set("uMix", if (st.hsl.any { it != 0f }) 1f else 0f)
        set("uHasCurve", if (st.curveAll.isEmpty() && st.curveR.isEmpty() && st.curveG.isEmpty() && st.curveB.isEmpty()) 0f else 1f)

        val t = st.warmth / 100f
        val m = st.tint / 100f
        val wb = if (st.wb.size == 3) st.wb else listOf(1f, 1f, 1f)
        GLES20.glUniform3f(at("uGain"),
            wb[0] * (1f + 0.38f * t) * (1f + 0.14f * m), wb[1] * (1f + 0.04f * t) * (1f - 0.28f * m), wb[2] * (1f - 0.38f * t) * (1f + 0.14f * m))

        set("uLook", if (look == null) 0f else st.filterAmt.coerceIn(0f, 1f))
        set("uLookSat", look?.sat ?: 0f)
        set("uLookVib", look?.vib ?: 0f)
        set("uLookFade", look?.fade ?: 0f)
        set("uLookVignette", look?.vignette ?: 0f)
        set("uLookGrain", look?.grain ?: 0f)
        set("uLookBloom", look?.bloom ?: 0f)
        set("uLookClarity", look?.clarity ?: 0f)
        set("uLookMono", if (look?.mono != null) 1f else 0f)
        val mix = look?.mono ?: floatArrayOf(0.3f, 0.6f, 0.1f)
        GLES20.glUniform3f(at("uMonoMix"), mix[0], mix[1], mix[2])
        val low = look?.shadow ?: floatArrayOf(0f, 0f, 0f, 0f)
        val high = look?.high ?: floatArrayOf(0f, 0f, 0f, 0f)
        GLES20.glUniform4f(at("uShadowTint"), low[0], low[1], low[2], low[3])
        GLES20.glUniform4f(at("uHighTint"), high[0], high[1], high[2], high[3])

        val fx = if (look == null) 0f else st.filterAmt.coerceIn(0f, 1f)
        set("uAberr", (look?.aberr ?: 0f) * fx)
        set("uSmear", (look?.smear ?: 0f) * fx)
        set("uScan", (look?.scan ?: 0f) * fx)
        set("uLeak", (look?.leak ?: 0f) * fx)
        set("uDust", (look?.dust ?: 0f) * fx)
        set("uGlitch", (look?.glitch ?: 0f) * fx)

        val locals = st.locals.filter { it.kind != LOCAL_PAINT }.filter { it.brightness != 0f || it.contrast != 0f || it.saturation != 0f || it.warmth != 0f }.take(8)
        GLES20.glUniform1i(at("uLocals"), locals.size)
        if (locals.isNotEmpty()) {
            val a = FloatArray(32)
            val b = FloatArray(32)
            val ref = FloatArray(24)
            locals.forEachIndexed { i, l ->
                a[i * 4] = l.x; a[i * 4 + 1] = l.y; a[i * 4 + 2] = max(0.02f, l.size); a[i * 4 + 3] = l.kind.toFloat()
                b[i * 4] = l.brightness / 100f; b[i * 4 + 1] = l.contrast / 100f; b[i * 4 + 2] = l.saturation / 100f; b[i * 4 + 3] = l.warmth / 100f
                val p = src.getPixel((l.x * src.width).toInt().coerceIn(0, src.width - 1), (l.y * src.height).toInt().coerceIn(0, src.height - 1))
                ref[i * 3] = ((p shr 16) and 255) / 255f; ref[i * 3 + 1] = ((p shr 8) and 255) / 255f; ref[i * 3 + 2] = (p and 255) / 255f
            }
            GLES20.glUniform4fv(at("uLocA[0]"), 8, a, 0)
            GLES20.glUniform4fv(at("uLocB[0]"), 8, b, 0)
            GLES20.glUniform3fv(at("uLocRef[0]"), 8, ref, 0)
        }
    }

    /** Los ocho colores que se pueden mover por separado, repartidos en los 360 tonos. */
    private fun hueTable(hsl: List<Float>): ByteArray {
        val out = ByteArray(360 * 4)
        val hues = floatArrayOf(0f, 30f, 60f, 120f, 180f, 230f, 275f, 320f)
        for (deg in 0 until 360) {
            var move = floatArrayOf(0f, 0f, 0f)
            if (hsl.size >= 24) {
                var a = 7
                for (i in 0 until 8) if (deg >= hues[i]) a = i
                val b = (a + 1) % 8
                val end = if (b == 0) 360f else hues[b]
                val t = ((deg - hues[a]) / (end - hues[a])).coerceIn(0f, 1f)
                move = FloatArray(3) { (hsl[a * 3 + it] * (1f - t) + hsl[b * 3 + it] * t) / 100f }
                move[0] *= 30f / 45f
            }
            for (i in 0 until 3) out[deg * 4 + i] = ((move[i] * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255).toByte()
            out[deg * 4 + 3] = -1
        }
        return out
    }

    // ---------------------------------------------------------------- pintar y recoger

    private val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0)
    }

    private fun draw(w: Int, h: Int, ox: Float, oy: Float, ow: Float, oh: Float, sx: Float, sy: Float, sw: Float, sh: Float) {
        if (target == 0 || targetW != w || targetH != h) {
            if (target != 0) GLES20.glDeleteTextures(1, intArrayOf(target), 0)
            val t = IntArray(1)
            GLES20.glGenTextures(1, t, 0)
            target = t[0]; targetW = w; targetH = h
            bind(5, target, false)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame)
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, target, 0)
            check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE) { "framebuffer" }
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUniform4f(at("uOut"), ox, oy, ow, oh)
        GLES20.glUniform4f(at("uTile"), sx, sy, sw, sh)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun read(w: Int, h: Int): ByteBuffer {
        val bytes = w * h * 4
        val b = buffer?.takeIf { it.capacity() >= bytes } ?: ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()).also { buffer = it }
        b.position(0)
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b)
        val error = GLES20.glGetError()
        if (error == GLES20.GL_OUT_OF_MEMORY) throw OutOfMemoryError("gpu")
        check(error == GLES20.GL_NO_ERROR) { "gl $error" }
        b.position(0)
        return b
    }
}
