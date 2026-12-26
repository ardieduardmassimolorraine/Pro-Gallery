package com.progallery.app

import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import com.bumptech.glide.Glide
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

const val SERVER_PORT = 8765

/** dirección del teléfono en la red Wi-Fi, o null */
fun wifiAddress(): String? = try {
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback }
        .sortedByDescending { it.name.startsWith("wlan") || it.name.startsWith("ap") }
        .flatMap { it.inetAddresses.asSequence() }
        .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
} catch (e: Exception) { null }

/**
 * Sirve la galería a una computadora de la misma red. Solo corre mientras la pantalla de conexión
 * está abierta, pide el código que muestra el teléfono y nunca entrega la bóveda ni la papelera.
 *
 * API (sirve igual para una app de computadora):
 *   POST /login          cuerpo "code=123456"      -> cookie "pg"
 *   GET  /api/list                                 -> [{id,name,folder,size,date,video}]
 *   GET  /api/thumb?id=  miniatura JPEG
 *   GET  /api/file?id=   archivo original (admite Range; &dl=1 para descargar)
 *   POST /api/upload?name=foto.jpg   cuerpo = bytes del archivo
 */
class LocalServer(
    private val ctx: Context,
    private val items: () -> List<Media>,
    val code: String,
    private val onUploaded: (String) -> Unit
) {
    private var socket: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(6)
    private val sessions = ConcurrentHashMap.newKeySet<String>()
    private var failures = 0
    private var blockedUntil = 0L
    @Volatile private var known: Map<String, Media> = emptyMap()

    fun start(): Boolean = try {
        val s = ServerSocket(SERVER_PORT)
        socket = s
        Thread {
            while (!s.isClosed) {
                try {
                    val client = s.accept()
                    pool.execute { client.use { serve(it) } }
                } catch (e: Exception) { /* al cerrar */ }
            }
        }.start()
        true
    } catch (e: Exception) { false }

    fun stop() {
        try { socket?.close() } catch (e: Exception) { }
        sessions.clear()
        pool.shutdownNow()
    }

    private fun idOf(m: Media) = Integer.toHexString(m.path.hashCode()) + "-" + m.size

    private fun line(input: InputStream): String {
        val b = StringBuilder()
        while (b.length < 8000) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) b.append(c.toChar())
        }
        return b.toString()
    }

    private fun send(out: OutputStream, status: String, type: String, body: ByteArray, extra: String = "") {
        out.write("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\nX-Content-Type-Options: nosniff\r\n$extra\r\n".toByteArray())
        out.write(body)
        out.flush()
    }

    private fun serve(client: Socket) {
        try {
            client.soTimeout = 20_000
            val input = BufferedInputStream(client.getInputStream())
            val out = client.getOutputStream()
            val request = line(input).split(' ')
            if (request.size < 2) return
            val method = request[0]
            val path = request[1].substringBefore('?')
            val query = request[1].substringAfter('?', "").split('&').filter { it.contains('=') }
                .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            val headers = HashMap<String, String>()
            while (headers.size < 60) {
                val h = line(input)
                if (h.isEmpty()) break
                headers[h.substringBefore(':').trim().lowercase()] = h.substringAfter(':').trim()
            }
            val length = headers["content-length"]?.toLongOrNull() ?: 0L
            val token = headers["cookie"]?.split(';')?.map { it.trim() }?.firstOrNull { it.startsWith("pg=") }?.substring(3)
            val logged = token != null && token in sessions

            if (method == "POST" && path == "/login") {
                val body = ByteArray(length.coerceIn(0, 200).toInt())
                var n = 0
                while (n < body.size) { val r = input.read(body, n, body.size - n); if (r < 0) break; n += r }
                login(out, String(body, 0, n).substringAfter("code=").trim())
                return
            }
            if (path == "/") { send(out, "200 OK", "text/html; charset=utf-8", page(logged).toByteArray()); return }
            if (!logged) { send(out, "401 Unauthorized", "text/plain", "code required".toByteArray()); return }
            when {
                path == "/api/list" -> list(out)
                path == "/api/thumb" -> known[query["id"]]?.let { thumb(out, it) } ?: missing(out)
                path == "/api/file" -> known[query["id"]]?.let { file(out, it, headers["range"], query["dl"] == "1") } ?: missing(out)
                path == "/api/upload" && method == "POST" -> upload(input, out, query["name"] ?: "", length)
                else -> missing(out)
            }
        } catch (e: Exception) { /* el navegador cortó la conexión */ }
    }

    private fun missing(out: OutputStream) = send(out, "404 Not Found", "text/plain", "not found".toByteArray())

    @Synchronized
    private fun login(out: OutputStream, given: String) {
        val now = System.currentTimeMillis()
        if (now < blockedUntil) { send(out, "429 Too Many Requests", "text/plain", tr("Wait a minute", "Espera un minuto").toByteArray()); return }
        if (given != code) {
            if (++failures >= 5) { failures = 0; blockedUntil = now + 60_000 }
            send(out, "303 See Other", "text/plain", ByteArray(0), "Location: /?bad=1\r\n")
            return
        }
        failures = 0
        val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        sessions.add(token)
        send(out, "303 See Other", "text/plain", ByteArray(0), "Set-Cookie: pg=$token; HttpOnly; SameSite=Strict; Path=/\r\nLocation: /\r\n")
    }

    private fun list(out: OutputStream) {
        val all = items().sortedByDescending { it.date }
        known = all.associateBy { idOf(it) }
        val json = JSONArray()
        for (m in all) json.put(
            JSONObject().put("id", idOf(m)).put("name", m.name).put("folder", File(m.dir).name)
                .put("size", m.size).put("date", m.date).put("video", m.isVideo)
        )
        send(out, "200 OK", "application/json; charset=utf-8", json.toString().toByteArray())
    }

    private fun thumb(out: OutputStream, m: Media) {
        val target = thumbRequest(Glide.with(ctx.applicationContext), m, THUMB, THUMB).submit()
        try {
            val bmp = (target.get(15, java.util.concurrent.TimeUnit.SECONDS) as android.graphics.drawable.BitmapDrawable).bitmap
            val bytes = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, bytes)
            send(out, "200 OK", "image/jpeg", bytes.toByteArray(), "Cache-Control: private, max-age=600\r\n")
        } finally {
            Glide.with(ctx.applicationContext).clear(target)
        }
    }

    private fun file(out: OutputStream, m: Media, range: String?, download: Boolean) {
        val f = File(m.path)
        val size = f.length()
        var from = 0L
        var to = size - 1
        val asked = range?.removePrefix("bytes=")?.split('-')
        if (asked != null && asked.size == 2) {
            from = asked[0].toLongOrNull() ?: 0L
            to = asked[1].toLongOrNull()?.coerceAtMost(size - 1) ?: (size - 1)
        }
        if (from < 0 || from > to) { missing(out); return }
        val partial = asked != null
        val name = URLEncoder.encode(m.name, "UTF-8").replace("+", "%20")
        out.write(
            ("HTTP/1.1 " + (if (partial) "206 Partial Content" else "200 OK") + "\r\n" +
                "Content-Type: ${m.mime}\r\nContent-Length: ${to - from + 1}\r\nAccept-Ranges: bytes\r\n" +
                (if (partial) "Content-Range: bytes $from-$to/$size\r\n" else "") +
                (if (download) "Content-Disposition: attachment; filename*=UTF-8''$name\r\n" else "") +
                "Connection: close\r\n\r\n").toByteArray()
        )
        RandomAccessFile(f, "r").use { r ->
            r.seek(from)
            var left = to - from + 1
            val buf = ByteArray(65536)
            while (left > 0) {
                val n = r.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                left -= n
            }
        }
        out.flush()
    }

    private fun upload(input: InputStream, out: OutputStream, raw: String, length: Long) {
        val name = File(raw).name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trimStart('.')
        val kind = name.substringAfterLast('.', "").lowercase()
        if (name.isEmpty() || kind !in listOf("jpg", "jpeg", "png", "gif", "webp", "heic", "mp4", "mov", "mkv", "webm", "3gp") || length <= 0) {
            send(out, "400 Bad Request", "text/plain", "only photos and videos".toByteArray()); return
        }
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "ProGallery/PC").apply { mkdirs() }
        if (length >= dir.usableSpace) { send(out, "507 Insufficient Storage", "text/plain", "no space".toByteArray()); return }
        val temp = File(dir, ".$name.part")
        var left = length
        temp.outputStream().use { file ->
            val buf = ByteArray(65536)
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                file.write(buf, 0, n)
                left -= n
            }
        }
        val dest = Repo.uniqueFile(dir, name)
        if (left > 0 || !temp.renameTo(dest)) { temp.delete(); send(out, "400 Bad Request", "text/plain", "incomplete".toByteArray()); return }
        Repo.scan(ctx, dest.path)
        onUploaded(dest.name)
        send(out, "200 OK", "text/plain", "ok".toByteArray())
    }

    private fun page(logged: Boolean): String {
        val es = Lang.es
        val head = """<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Pro Gallery</title>
<style>body{margin:0;background:#000;color:#f4f4f6;font-family:system-ui,sans-serif}header{position:sticky;top:0;display:flex;gap:12px;align-items:center;padding:16px 22px;background:#000d;backdrop-filter:blur(12px);z-index:1}
h1{font-size:18px;letter-spacing:3px;margin:0;flex:1}button,label.b,input{border:0;border-radius:99px;padding:11px 18px;font:inherit;background:#f4f4f6;color:#000;font-weight:700;cursor:pointer}
input{background:#1c1c20;color:#fff;text-align:center;letter-spacing:6px;width:180px}main{display:grid;grid-template-columns:repeat(auto-fill,minmax(170px,1fr));gap:8px;padding:8px 22px 40px}
a{position:relative;aspect-ratio:1;border-radius:16px;overflow:hidden;background:#161618;color:#fff;text-decoration:none}img{width:100%;height:100%;object-fit:cover}span{position:absolute;left:8px;bottom:8px;font-size:12px;background:#000a;padding:3px 9px;border-radius:99px}
form{display:flex;flex-direction:column;gap:14px;align-items:center;margin-top:22vh}#s{font-size:13px;color:#aaa}</style>"""
        if (!logged) return head + """<form method="post" action="/login"><h1>PRO GALLERY</h1><p>${if (es) "Escribe el código que muestra tu teléfono" else "Type the code shown on your phone"}</p>
<input name="code" inputmode="numeric" maxlength="6" autofocus><button>${if (es) "Entrar" else "Enter"}</button></form>"""
        return head + """<header><h1>PRO GALLERY</h1><span id="s" style="position:static"></span><label class="b">${if (es) "Enviar al teléfono" else "Send to phone"}<input type="file" id="u" multiple accept="image/*,video/*" hidden></label></header><main id="g"></main>
<script>
const g=document.getElementById('g'),s=document.getElementById('s');
async function load(){const l=await(await fetch('/api/list')).json();s.textContent=l.length+' ${if (es) "archivos · clic para descargar" else "files · click to download"}';g.textContent='';
for(const m of l){const a=document.createElement('a');a.href='/api/file?dl=1&id='+m.id;a.title=m.folder+' / '+m.name;
const i=document.createElement('img');i.loading='lazy';i.src='/api/thumb?id='+m.id;a.appendChild(i);if(m.video){const t=document.createElement('span');t.textContent='▶ video';a.appendChild(t)}g.appendChild(a)}}
document.getElementById('u').onchange=async e=>{let n=0;const f=[...e.target.files];for(const x of f){s.textContent=(++n)+' / '+f.length;await fetch('/api/upload?name='+encodeURIComponent(x.name),{method:'POST',body:x})}setTimeout(load,1500)};
load();
</script>"""
    }
}
