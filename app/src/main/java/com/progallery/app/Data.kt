package com.progallery.app

import android.app.WallpaperManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Immutable
import java.io.File
import java.security.MessageDigest

@Immutable
data class Media(
    val id: Long,
    val uri: Uri,
    val path: String,
    val name: String,
    val mime: String,
    val isVideo: Boolean,
    val size: Long,
    val date: Long,
    val duration: Long,
    val width: Int = 0,
    val height: Int = 0
) {
    val dir: String get() = File(path).parent ?: ""
}

@Immutable
data class Album(val dir: String, val name: String, val items: List<Media>, val cover: Media)

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("progallery", Context.MODE_PRIVATE)

    private fun int(k: String, d: Int) = sp.getInt(k, d)
    private fun put(k: String, v: Int) = sp.edit().putInt(k, v).apply()
    private fun bool(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun put(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    private fun set(k: String) = sp.getStringSet(k, emptySet())?.toSet() ?: emptySet()
    private fun put(k: String, v: Set<String>) = sp.edit().putStringSet(k, v.toSet()).apply()

    init {
        // versión 6: todos estrenan el diseño "Cine" (después se puede cambiar en Vista)
        if (int("design", 0) < 6) sp.edit().putInt("design", 6).putInt("viewMode", MODE_CINE).putInt("columns", 3).apply()
        // versión 8: temas nuevos (se empieza en claro) y álbumes nuevos
        if (int("design", 0) < 8) sp.edit().putInt("design", 8).putInt("theme", 0).putInt("albumMode", 0).apply()
        // versión 10: vuelven los temas de antes; quien quedó en oscuro pasa al gris
        if (int("design", 0) == 9) sp.edit().putInt("design", 10).putInt("theme", if (int("theme", 0) == 1) 5 else 0).apply()
        // versión 13: la foto grande del inicio vuelve a estar a la vista
        if (int("design", 0) < 13) sp.edit().putInt("design", 13).putBoolean("hero", true).apply()
    }

    var hero: Boolean get() = bool("hero", true); set(v) = put("hero", v)
    var theme: Int get() = int("theme", 0); set(v) = put("theme", v)
    var spanish: Boolean get() = bool("spanish", false); set(v) = put("spanish", v)
    var columns: Int get() = int("columns", 3); set(v) = put("columns", v)
    var videoColumns: Int get() = int("videoColumns", 2); set(v) = put("videoColumns", v)
    var videoMode: Int get() = int("videoMode", 0); set(v) = put("videoMode", v)
    var albumMode: Int get() = int("albumMode", 0); set(v) = put("albumMode", v)
    var favMode: Int get() = int("favMode", MODE_GRID); set(v) = put("favMode", v)
    var slideSeconds: Int get() = int("slideSeconds", 3); set(v) = put("slideSeconds", v)
    /** la tira de miniaturas al ver una foto: apagada de fábrica */
    var filmstrip: Boolean get() = bool("filmstrip", false); set(v) = put("filmstrip", v)

    /** pista de audio elegida a mano para un video (película doblada): dirección y nombre */
    fun videoAudio(path: String): Pair<String, String>? = sp.getString("audio:$path", null)?.split('\n', limit = 2)?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
    fun setVideoAudio(path: String, uri: String, name: String) = sp.edit().putString("audio:$path", "$uri\n$name").apply()
    var fingerprint: Boolean get() = bool("fingerprint", false); set(v) = put("fingerprint", v)
    var albumColumns: Int get() = int("albumColumns", 2); set(v) = put("albumColumns", v)
    var viewMode: Int get() = int("viewMode", MODE_CINE); set(v) = put("viewMode", v)
    var sortBy: Int get() = int("sortBy", 0); set(v) = put("sortBy", v)
    var sortDesc: Boolean get() = bool("sortDesc", true); set(v) = put("sortDesc", v)
    var bgPlay: Boolean get() = bool("bgPlay", true); set(v) = put("bgPlay", v)
    var corner: Int get() = int("corner", 1); set(v) = put("corner", v)
    var gap: Int get() = int("gap", 1); set(v) = put("gap", v)
    var animations: Boolean get() = bool("animations", true); set(v) = put("animations", v)
    var startTab: Int get() = int("startTab", 0); set(v) = put("startTab", v)
    /** selector Cine / Cuadros / Mosaico / Lista arriba de las fotos */
    /** secciones (número de pestaña) sin los botones de diseño arriba */
    var hiddenBars: Set<String>
        get() = if (sp.contains("hiddenBars")) set("hiddenBars") else if (bool("showBar", true)) emptySet() else setOf("0")
        set(v) = put("hiddenBars", v)
    /** ya vio la guía de inicio */
    var toured: Boolean get() = bool("toured", false); set(v) = put("toured", v)
    /** videos fijados (la carpeta fijada va aparte, en [pinned]) */
    var pinnedVideos: Set<String> get() = set("pinnedVideos"); set(v) = put("pinnedVideos", v)
    /** tamaño de los subtítulos: 0 pequeño, 1 normal, 2 grande */
    var subtitleSize: Int get() = int("subtitleSize", 1); set(v) = put("subtitleSize", v)
    /** dónde se quedó cada video largo (para seguir viendo) */
    fun resumeAt(path: String): Long = sp.getLong("resume:$path", 0L)
    fun setResume(path: String, ms: Long) {
        sp.edit().apply { if (ms > 0) putLong("resume:$path", ms) else remove("resume:$path") }.apply()
    }
    /** El PIN también se anota dentro de la carpeta de la bóveda: borrar los datos de la app no la abre. */
    var pinHash: String?
        get() = try { File(Vault.root(), ".pin").takeIf { it.exists() }?.readText()?.trim()?.ifEmpty { null } } catch (e: Exception) { null }
            ?: sp.getString("pinHash", null)
        set(v) {
            sp.edit().putString("pinHash", v).apply()
            try {
                val dir = Vault.root().apply { mkdirs() }
                if (v == null) File(dir, ".pin").delete() else File(dir, ".pin").writeText(v)
            } catch (e: Exception) { }
        }

    /** portada elegida a mano para una carpeta: carpeta -> archivo */
    var covers: Map<String, String>
        get() = set("covers").mapNotNull { val i = it.indexOf('\t'); if (i < 0) null else it.substring(0, i) to it.substring(i + 1) }.toMap()
        set(v) = put("covers", v.map { it.key + "\t" + it.value }.toSet())
    var favorites: Set<String> get() = set("favorites"); set(v) = put("favorites", v)
    var pinned: Set<String> get() = set("pinned"); set(v) = put("pinned", v)

    /** cuántas veces se abrió cada carpeta */
    var opens: Map<String, Int>
        get() = set("opens").mapNotNull {
            val i = it.lastIndexOf('\t')
            if (i < 0) null else it.substring(0, i) to (it.substring(i + 1).toIntOrNull() ?: 0)
        }.toMap()
        set(v) = put("opens", v.map { it.key + "\t" + it.value }.toSet())
}

fun hashPin(pin: String): String =
    MessageDigest.getInstance("SHA-256").digest(("progallery:" + pin).toByteArray())
        .joinToString("") { "%02x".format(it) }

object Repo {
    private val IMG: Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private val VID: Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    fun load(ctx: Context): List<Media> {
        val out = ArrayList<Media>()
        query(ctx, IMG, false, out)
        query(ctx, VID, true, out)
        val hidden = listOf(Vault.root().absolutePath, Trash.root().absolutePath)
        return out.filter { m -> hidden.none { m.path.startsWith(it) } }
    }

    private fun query(ctx: Context, base: Uri, video: Boolean, out: MutableList<Media>) {
        val cols = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_MODIFIED,
            "width",
            "height"
        )
        if (video) cols.add(MediaStore.Video.VideoColumns.DURATION)
        ctx.contentResolver.query(base, cols.toTypedArray(), null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iData = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iMod = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val iDur = if (video) c.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1
            while (c.moveToNext()) {
                val path = c.getString(iData) ?: continue
                val id = c.getLong(iId)
                val taken = c.getLong(iTaken)
                val date = if (taken > 0) taken else c.getLong(iMod) * 1000L
                out.add(
                    Media(
                        id = id,
                        uri = ContentUris.withAppendedId(base, id),
                        path = path,
                        name = c.getString(iName) ?: File(path).name,
                        mime = c.getString(iMime) ?: (if (video) "video/*" else "image/*"),
                        isVideo = video,
                        size = c.getLong(iSize),
                        date = date,
                        duration = if (iDur >= 0) c.getLong(iDur) else 0L,
                        width = c.getInt(c.getColumnIndexOrThrow("width")),
                        height = c.getInt(c.getColumnIndexOrThrow("height"))
                    )
                )
            }
        }
    }

    /** Solo llamar desde hilos de fondo: espera (máx. 4 s) a que MediaStore quede actualizado. */
    fun scan(ctx: Context, vararg paths: String) {
        if (paths.isEmpty()) return
        val latch = java.util.concurrent.CountDownLatch(paths.size)
        MediaScannerConnection.scanFile(ctx, paths, null) { _, _ -> latch.countDown() }
        try { latch.await(4, java.util.concurrent.TimeUnit.SECONDS) } catch (e: InterruptedException) { }
    }

    fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (f.exists()) {
            f = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            i++
        }
        return f
    }

    /** Mueve un archivo. Si no puede renombrar, copia, verifica el tamaño y solo entonces borra el original. */
    fun moveFile(src: File, dest: File): Boolean {
        dest.parentFile?.mkdirs()
        if (src.renameTo(dest)) return true
        return try {
            src.copyTo(dest, overwrite = false)
            if (dest.length() == src.length()) {
                src.delete()
                true
            } else {
                dest.delete()
                false
            }
        } catch (e: Exception) {
            dest.delete()
            false
        }
    }

    fun delete(ctx: Context, items: List<Media>): Int {
        var n = 0
        for (m in items) {
            val f = File(m.path)
            var ok = !f.exists() || f.delete()
            if (!ok && m.uri.scheme == "content") {
                ok = try { ctx.contentResolver.delete(m.uri, null, null) > 0 } catch (e: Exception) { false }
            }
            if (ok) n++
        }
        scan(ctx, *items.map { it.path }.toTypedArray())
        return n
    }

    fun moveOne(ctx: Context, m: Media, dir: String): String? {
        val src = File(m.path)
        val dest = uniqueFile(File(dir), src.name)
        return if (moveFile(src, dest)) {
            scan(ctx, src.path, dest.path)
            dest.path
        } else null
    }

    fun moveBack(ctx: Context, currentPath: String, original: Media): Boolean {
        val src = File(currentPath)
        val dest = uniqueFile(File(original.dir), original.name)
        val ok = moveFile(src, dest)
        if (ok) scan(ctx, src.path, dest.path)
        return ok
    }

    fun moveTo(ctx: Context, items: List<Media>, dir: String): Int {
        var n = 0
        for (m in items) {
            if (m.dir == dir) continue
            if (moveOne(ctx, m, dir) != null) n++
        }
        return n
    }

    fun copyTo(ctx: Context, items: List<Media>, dir: String): Int {
        var n = 0
        val paths = ArrayList<String>()
        File(dir).mkdirs()
        for (m in items) {
            try {
                val dest = uniqueFile(File(dir), File(m.path).name)
                File(m.path).copyTo(dest, overwrite = false)
                paths.add(dest.path)
                n++
            } catch (e: Exception) { /* sigue con el siguiente */ }
        }
        scan(ctx, *paths.toTypedArray())
        return n
    }

    fun rename(ctx: Context, m: Media, newBase: String): Media? {
        val ext = m.name.substringAfterLast('.', "")
        val clean = newBase.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (clean.isEmpty()) return null
        val newName = if (ext.isEmpty()) clean else "$clean.$ext"
        val src = File(m.path)
        val dest = File(src.parentFile, newName)
        if (dest.exists() || newName == m.name) return null
        var ok = false
        if (m.uri.scheme == "content") {
            try {
                val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newName) }
                ok = ctx.contentResolver.update(m.uri, v, null, null) > 0 && dest.exists()
            } catch (e: Exception) {
                ok = false
            }
        }
        if (!ok) {
            ok = src.renameTo(dest)
            if (ok) scan(ctx, src.path, dest.path)
        }
        return if (ok) m.copy(name = newName, path = dest.path) else null
    }

    fun loadBitmap(path: String, maxDim: Int = Int.MAX_VALUE, scale: Float = 1f): Bitmap {
        val src = ImageDecoder.createSource(File(path))
        return ImageDecoder.decodeBitmap(src) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            // todo en el mismo espacio de color: la copia editada sale con los colores que se vieron
            dec.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB))
            var w = info.size.width * scale
            var h = info.size.height * scale
            val big = maxOf(w, h)
            if (big > maxDim) {
                val s = maxDim / big
                w *= s
                h *= s
            }
            if (w.toInt() != info.size.width || h.toInt() != info.size.height) {
                dec.setTargetSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
            }
        }
    }

    fun saveBitmap(ctx: Context, bmp: Bitmap, dir: File, baseName: String, png: Boolean): File {
        dir.mkdirs()
        val f = uniqueFile(dir, baseName + if (png) ".png" else ".jpg")
        f.outputStream().use {
            bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it)
        }
        scan(ctx, f.path)
        return f
    }

    /** Ancho y alto tal como se ve la foto (ya girada según sus datos). */
    fun imageSize(path: String): Pair<Int, Int> {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(path, o)
        val turned = try {
            val r = android.media.ExifInterface(path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
            r in 5..8
        } catch (e: Exception) { false }
        return if (turned) o.outHeight to o.outWidth else o.outWidth to o.outHeight
    }

    fun resize(ctx: Context, m: Media, width: Int, height: Int): File {
        val src = ImageDecoder.createSource(File(m.path))
        val bmp = ImageDecoder.decodeBitmap(src) { dec, _, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            dec.setTargetSize(width.coerceIn(1, 10000), height.coerceIn(1, 10000))
        }
        val f = File(m.path)
        return saveBitmap(ctx, bmp, f.parentFile ?: f, f.nameWithoutExtension + "_" + width + "x" + height, m.mime == "image/png")
    }

    fun setWallpaper(ctx: Context, bmp: Bitmap, which: Int): Boolean = try {
        val wm = WallpaperManager.getInstance(ctx)
        // "Ambas" se pone en dos pasos: hay teléfonos (Huawei entre ellos) que con las dos
        // señales juntas solo cambian el fondo de inicio y dejan igual la pantalla de bloqueo
        var ok = true
        for (flag in intArrayOf(WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK)) {
            if (which and flag != 0) ok = wm.setBitmap(bmp, null, true, flag) != 0 && ok
        }
        ok
    } catch (e: Exception) {
        android.util.Log.e("ProGallery", "wallpaper", e)
        false
    }

    /** Guarda como foto el instante [ms] de un video. */
    fun grabFrame(ctx: Context, m: Media, ms: Long): File? {
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(m.path)
            // algunos videos no entregan el cuadro exacto: se toma el más cercano que sí se pueda
            val bmp = r.getFrameAtTime(ms * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST)
                ?: r.getFrameAtTime(ms * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "ProGallery")
            saveBitmap(ctx, bmp, dir, File(m.path).nameWithoutExtension + "_" + (ms / 1000) + "s", false)
        } catch (e: Exception) {
            android.util.Log.e("ProGallery", "frame", e)
            null
        } finally {
            r.release()
        }
    }
}

/** Carpeta oculta (.nomedia) con índice de origen. Se usa para la bóveda y para la papelera. */
class Store(private val folder: String) {
    fun root(): File = File(Environment.getExternalStorageDirectory(), folder)

    private fun ensure(): File {
        val d = root()
        d.mkdirs()
        val n = File(d, ".nomedia")
        if (!n.exists()) try { n.createNewFile() } catch (e: Exception) { }
        return d
    }

    private fun idx() = File(root(), "index.tsv")

    private fun readIndex(): MutableMap<String, String> {
        val map = LinkedHashMap<String, String>()
        val f = idx()
        if (f.exists()) f.forEachLine { l ->
            val p = l.split('\t')
            if (p.size >= 2) map[p[0]] = p[1]
        }
        return map
    }

    private fun writeIndex(map: Map<String, String>) {
        idx().writeText(map.entries.joinToString("") { it.key + "\t" + it.value + "\n" })
    }

    private fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /** Mueve los archivos a una carpeta oculta (.nomedia) del almacenamiento. Anota el origen ANTES de mover. */
    fun put(ctx: Context, items: List<Media>): Int {
        val d = ensure()
        val index = readIndex()
        var n = 0
        var failed = false
        val scanPaths = ArrayList<String>()
        for (m in items) {
            val vname = (System.currentTimeMillis().toString() + "_" + n + "_" + m.name).replace('\t', ' ').replace('\n', ' ')
            val dest = File(d, vname)
            val origin = m.path.replace('\t', ' ').replace('\n', ' ')
            index[vname] = origin
            idx().appendText(vname + "\t" + origin + "\n")
            if (Repo.moveFile(File(m.path), dest)) {
                n++
                scanPaths.add(m.path)
                scanPaths.add(dest.path)
            } else {
                index.remove(vname)
                failed = true
            }
        }
        if (failed) writeIndex(index)
        Repo.scan(ctx, *scanPaths.toTypedArray())
        return n
    }

    fun list(): List<Media> {
        val d = root()
        if (!d.exists()) return emptyList()
        val files = d.listFiles() ?: return emptyList()
        val out = ArrayList<Media>()
        for (f in files) {
            if (!f.isFile || f.name == ".nomedia" || f.name == ".pin" || f.name == "index.tsv") continue
            val mime = mimeOf(f.name)
            val video = mime.startsWith("video")
            if (!video && !mime.startsWith("image")) continue
            out.add(
                Media(
                    id = f.absolutePath.hashCode().toLong(),
                    uri = Uri.fromFile(f),
                    path = f.absolutePath,
                    name = f.name.substringAfter('_').substringAfter('_'),
                    mime = mime,
                    isVideo = video,
                    size = f.length(),
                    date = f.lastModified(),
                    duration = 0L
                )
            )
        }
        return out
    }

    fun restore(ctx: Context, items: List<Media>): Int {
        val index = readIndex()
        var n = 0
        val paths = ArrayList<String>()
        for (m in items) {
            val vname = File(m.path).name
            val orig = index[vname]
            val fallback = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Restaurados")
            val destDir: File = (if (orig != null) File(orig).parentFile else null) ?: fallback
            val destName = if (orig != null) File(orig).name else m.name
            val target = Repo.uniqueFile(destDir, destName)
            if (Repo.moveFile(File(m.path), target)) {
                n++
                index.remove(vname)
                paths.add(target.path)
                paths.add(m.path)
            }
        }
        writeIndex(index)
        Repo.scan(ctx, *paths.toTypedArray())
        return n
    }

    fun delete(items: List<Media>): Int {
        val index = readIndex()
        var n = 0
        for (m in items) {
            val f = File(m.path)
            if (f.delete()) {
                n++
                index.remove(f.name)
            }
        }
        writeIndex(index)
        return n
    }

    /** Borra definitivamente lo que lleva más de [maxAgeDays] días (se usa en la papelera). */
    fun purge(maxAgeDays: Long): Int {
        val d = root()
        if (!d.exists()) return 0
        val files = d.listFiles() ?: return 0
        val index = readIndex()
        val limit = System.currentTimeMillis() - maxAgeDays * 86_400_000L
        var n = 0
        for (f in files) {
            if (!f.isFile || f.name == ".nomedia" || f.name == ".pin" || f.name == "index.tsv") continue
            val ts = f.name.substringBefore('_').toLongOrNull() ?: continue
            if (ts < limit && f.delete()) {
                index.remove(f.name)
                n++
            }
        }
        if (n > 0) writeIndex(index)
        return n
    }
}

val Vault = Store(".ProGalleryVault")
val Trash = Store(".ProGalleryTrash")
