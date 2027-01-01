package com.progallery.app

import android.content.Context
import android.net.Uri
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Un filtro propio: solo la luz y el color, para ponérselo a cualquier foto. */
data class MyFilter(val name: String, val state: EditState)

/**
 * Lo que el editor recuerda, siempre dentro del teléfono: los filtros propios y los pasos de cada
 * copia guardada, para poder volver a abrirla y seguir desde el original.
 */
object EditStore {
    private val NUMBERS: List<Triple<String, (EditState) -> Float, (EditState, Float) -> EditState>> = listOf(
        Triple("exposure", { s -> s.exposure }, { s, v -> s.copy(exposure = v) }),
        Triple("brightness", { s -> s.brightness }, { s, v -> s.copy(brightness = v) }),
        Triple("contrast", { s -> s.contrast }, { s, v -> s.copy(contrast = v) }),
        Triple("saturation", { s -> s.saturation }, { s, v -> s.copy(saturation = v) }),
        Triple("vibrance", { s -> s.vibrance }, { s, v -> s.copy(vibrance = v) }),
        Triple("warmth", { s -> s.warmth }, { s, v -> s.copy(warmth = v) }),
        Triple("tint", { s -> s.tint }, { s, v -> s.copy(tint = v) }),
        Triple("highlights", { s -> s.highlights }, { s, v -> s.copy(highlights = v) }),
        Triple("shadows", { s -> s.shadows }, { s, v -> s.copy(shadows = v) }),
        Triple("whites", { s -> s.whites }, { s, v -> s.copy(whites = v) }),
        Triple("blacks", { s -> s.blacks }, { s, v -> s.copy(blacks = v) }),
        Triple("fade", { s -> s.fade }, { s, v -> s.copy(fade = v) }),
        Triple("vignette", { s -> s.vignette }, { s, v -> s.copy(vignette = v) }),
        Triple("grain", { s -> s.grain }, { s, v -> s.copy(grain = v) }),
        Triple("sharpen", { s -> s.sharpen }, { s, v -> s.copy(sharpen = v) }),
        Triple("clarity", { s -> s.clarity }, { s, v -> s.copy(clarity = v) }),
        Triple("structure", { s -> s.structure }, { s, v -> s.copy(structure = v) }),
        Triple("denoise", { s -> s.denoise }, { s, v -> s.copy(denoise = v) })
    )

    private fun array(list: List<Float>) = JSONArray().apply { list.forEach { put(it.toDouble()) } }
    private fun floats(a: JSONArray?): List<Float> = if (a == null) emptyList() else List(a.length()) { a.getDouble(it).toFloat() }
    private fun JSONObject.f(name: String, default: Float = 0f) = optDouble(name, default.toDouble()).toFloat()
    private fun <T> JSONObject.items(name: String, make: (JSONObject) -> T): List<T> {
        val a = optJSONArray(name) ?: return emptyList()
        return List(a.length()) { make(a.getJSONObject(it)) }
    }

    /** Solo luz, color, detalle y efectos: lo que tiene sentido en otra foto. */
    fun lookOf(s: EditState): EditState = EditState(
        filter = s.filter, filterAmt = s.filterAmt, wb = s.wb, curveAll = s.curveAll, curveR = s.curveR,
        curveG = s.curveG, curveB = s.curveB, hsl = s.hsl
    ).let { base -> NUMBERS.fold(base) { acc, (_, get, set) -> set(acc, get(s)) } }

    /** Pone el aspecto de [look] sin tocar recorte, textos, dibujos ni correcciones. */
    fun applyLook(on: EditState, look: EditState): EditState = on.copy(
        filter = look.filter, filterAmt = look.filterAmt, wb = look.wb, curveAll = look.curveAll, curveR = look.curveR,
        curveG = look.curveG, curveB = look.curveB, hsl = look.hsl
    ).let { base -> NUMBERS.fold(base) { acc, (_, get, set) -> set(acc, get(look)) } }

    private fun marks(list: List<Erase>) = JSONArray().apply {
        list.forEach { put(JSONObject().put("r", it.r.toDouble()).put("pts", array(it.pts)).put("lasso", it.lasso).put("kind", it.kind)) }
    }

    private fun JSONObject.marks(name: String) =
        items(name) { Erase(floats(it.optJSONArray("pts")), it.f("r"), it.optBoolean("lasso"), it.optInt("kind")) }

    fun toJson(s: EditState): JSONObject {
        val o = JSONObject()
        NUMBERS.forEach { (name, get, _) -> o.put(name, get(s).toDouble()) }
        o.put("filterName", Filters.all.getOrNull(s.filter)?.name ?: "Original")
        o.put("filterAmt", s.filterAmt.toDouble())
        o.put("wb", array(s.wb)).put("curve", array(s.curveAll)).put("curveR", array(s.curveR))
        o.put("curveG", array(s.curveG)).put("curveB", array(s.curveB)).put("hsl", array(s.hsl))
        o.put("rot", s.rot).put("flip", s.flip).put("straighten", s.straighten.toDouble())
        o.put("persV", s.persV.toDouble()).put("persH", s.persH.toDouble())
        o.put("crop", array(listOf(s.crop.l, s.crop.t, s.crop.r, s.crop.b))).put("cropRatio", s.cropRatio)
        o.put("frame", s.frame).put("frameSize", s.frameSize.toDouble()).put("caption", s.caption)
        o.put("texts", JSONArray().apply {
            s.texts.forEach { t ->
                put(
                    JSONObject().put("id", t.id).put("text", t.text).put("x", t.x.toDouble()).put("y", t.y.toDouble())
                        .put("size", t.size.toDouble()).put("color", t.color).put("style", t.style).put("back", t.back).put("rot", t.rot.toDouble())
                        .put("spacing", t.spacing.toDouble()).put("glow", t.glow.toDouble()).put("glowColor", t.glowColor)
                        .put("alpha", t.alpha.toDouble()).put("backColor", t.backColor).put("behind", t.behind).put("font", t.font)
                )
            }
        })
        o.put("strokes", JSONArray().apply {
            s.strokes.forEach { k -> put(JSONObject().put("color", k.color).put("width", k.width.toDouble()).put("mode", k.mode).put("style", k.style).put("pts", array(k.pts))) }
        })
        o.put("locals", JSONArray().apply {
            s.locals.forEach { l ->
                put(
                    JSONObject().put("id", l.id).put("kind", l.kind).put("x", l.x.toDouble()).put("y", l.y.toDouble()).put("size", l.size.toDouble())
                        .put("brightness", l.brightness.toDouble()).put("contrast", l.contrast.toDouble())
                        .put("saturation", l.saturation.toDouble()).put("warmth", l.warmth.toDouble())
                        .put("tint", l.tint.toDouble()).put("sharpen", l.sharpen.toDouble()).put("blur", l.blur.toDouble())
                        .put("marks", marks(l.marks))
                )
            }
        })
        o.put("erases", marks(s.erases))
        o.put("outW", s.outW).put("outH", s.outH).put("stampDate", s.stampDate)
        s.cutout?.let { c ->
            o.put("cutout", JSONObject().put("back", c.back).put("color", c.color).put("photo", c.photo).put("auto", c.auto).put("fixes", JSONArray().apply {
                c.fixes.forEach {
                    put(JSONObject().put("r", it.r.toDouble()).put("keep", it.keep).put("lasso", it.lasso).put("tol", it.tol.toDouble()).put("pts", array(it.pts)))
                }
            }))
        }
        return o
    }

    fun fromJson(o: JSONObject): EditState {
        val crop = floats(o.optJSONArray("crop"))
        val filterName = o.optString("filterName", "Original")
        val base = EditState(
            filter = Filters.indexOf(filterName),
            filterAmt = o.f("filterAmt", 1f),
            wb = floats(o.optJSONArray("wb")), curveAll = floats(o.optJSONArray("curve")), curveR = floats(o.optJSONArray("curveR")),
            curveG = floats(o.optJSONArray("curveG")), curveB = floats(o.optJSONArray("curveB")), hsl = floats(o.optJSONArray("hsl")),
            rot = o.optInt("rot"), flip = o.optBoolean("flip"), straighten = o.f("straighten"),
            persV = o.f("persV"), persH = o.f("persH"),
            crop = if (crop.size == 4) CropRect(crop[0], crop[1], crop[2], crop[3]) else CropRect(),
            cropRatio = o.optInt("cropRatio"), frame = o.optInt("frame"), frameSize = o.f("frameSize", 1f), caption = o.optString("caption"),
            texts = o.items("texts") {
                TextItem(
                    it.optLong("id"), it.optString("text"), it.f("x"), it.f("y"), it.f("size"), it.optInt("color"), it.optInt("style"), it.optInt("back"), it.f("rot"),
                    it.f("spacing"), it.f("glow"), it.optInt("glowColor", -1), it.f("alpha", 1f), it.optInt("backColor"), it.optBoolean("behind"), it.optString("font")
                )
            },
            strokes = o.items("strokes") { InkStroke(it.optInt("color"), it.f("width"), floats(it.optJSONArray("pts")), it.optInt("mode"), it.optInt("style")) },
            locals = o.items("locals") {
                Local(
                    it.optLong("id"), it.optInt("kind"), it.f("x"), it.f("y"), it.f("size"), it.f("brightness"), it.f("contrast"), it.f("saturation"), it.f("warmth"),
                    it.f("tint"), it.f("sharpen"), it.f("blur"), it.marks("marks")
                )
            },
            erases = o.marks("erases"),
            outW = o.optInt("outW"), outH = o.optInt("outH"), stampDate = o.optLong("stampDate"),
            cutout = o.optJSONObject("cutout")?.let { c ->
                Cutout(
                    c.optInt("back"), c.optInt("color", -1), c.optString("photo"),
                    c.items("fixes") { Fix(floats(it.optJSONArray("pts")), it.f("r"), it.optBoolean("keep"), it.optBoolean("lasso"), it.f("tol")) },
                    c.optBoolean("auto", true)
                )
            }
        )
        return NUMBERS.fold(base) { acc, (name, _, set) -> set(acc, o.f(name)) }
    }

    // ------------------------------------------------------------------ filtros propios

    private fun filtersFile(ctx: Context) = File(ctx.filesDir, "my_filters.json")

    fun filters(ctx: Context): List<MyFilter> = try {
        val a = JSONArray(filtersFile(ctx).readText())
        List(a.length()) { val o = a.getJSONObject(it); MyFilter(o.getString("name"), fromJson(o.getJSONObject("state"))) }
    } catch (e: Exception) { emptyList() }

    private fun write(ctx: Context, list: List<MyFilter>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("name", it.name).put("state", toJson(it.state))) }
        filtersFile(ctx).writeText(a.toString())
    }

    fun addFilter(ctx: Context, name: String, state: EditState): List<MyFilter> {
        val list = filters(ctx)
        var unique = name.trim().ifEmpty { tr("My filter", "Mi filtro") }.take(24)
        var i = 2
        while (list.any { it.name == unique }) unique = "${unique.substringBeforeLast(" (")} (${i++})"
        val out = list + MyFilter(unique, lookOf(state))
        write(ctx, out)
        return out
    }

    fun removeFilter(ctx: Context, name: String): List<MyFilter> {
        val out = filters(ctx).filter { it.name != name }
        write(ctx, out)
        return out
    }

    /** Deja el filtro como archivo en Descargas, para guardarlo o pasarlo a otro teléfono. */
    fun exportFilter(ctx: Context, f: MyFilter): File? = try {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "ProGallery")
        dir.mkdirs()
        val file = Repo.uniqueFile(dir, f.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "") + ".pgfilter")
        file.writeText(JSONObject().put("progallery", 1).put("name", f.name).put("state", toJson(f.state)).toString())
        Repo.scan(ctx, file.path)
        file
    } catch (e: Exception) { android.util.Log.e("ProGallery", "export filter", e); null }

    fun importFilter(ctx: Context, uri: Uri): List<MyFilter>? = try {
        val text = ctx.contentResolver.openInputStream(uri)!!.use { input ->
            val bytes = input.readBytes()
            require(bytes.size < 100_000)
            String(bytes)
        }
        val o = JSONObject(text)
        require(o.has("progallery"))
        addFilter(ctx, o.getString("name"), fromJson(o.getJSONObject("state")))
    } catch (e: Exception) { null }

    // ------------------------------------------------------------------ seguir una edición

    private fun record(ctx: Context, path: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(File(ctx.filesDir, "edits").apply { mkdirs() }, "$hash.json")
    }

    fun remember(ctx: Context, saved: File, source: String, state: EditState) {
        try {
            record(ctx, saved.path).writeText(JSONObject().put("source", source).put("size", saved.length()).put("state", toJson(state)).toString())
        } catch (e: Exception) { android.util.Log.w("ProGallery", "edit record", e) }
    }

    /** Si [path] es una copia editada aquí y el original sigue estando: (original, pasos). */
    fun recall(ctx: Context, path: String): Pair<String, EditState>? = try {
        val file = record(ctx, path)
        if (!file.exists()) null else {
            val o = JSONObject(file.readText())
            val source = o.getString("source")
            if (o.optLong("size") == File(path).length() && File(source).exists()) source to fromJson(o.getJSONObject("state")) else null
        }
    } catch (e: Exception) { null }

    // ------------------------------------------------------------------ lo que quedó a medias

    private fun draftFile(ctx: Context, path: String) = File(record(ctx, path).path + ".draft")

    /** Cada paso queda anotado: si la app se cierra o se sale sin querer, se puede recuperar. */
    fun keepDraft(ctx: Context, path: String, source: String, state: EditState) {
        try {
            if (state == EditState()) return
            draftFile(ctx, path).writeText(
                JSONObject().put("source", source).put("size", File(source).length()).put("state", toJson(state)).toString()
            )
        } catch (e: Exception) { android.util.Log.w("ProGallery", "draft", e) }
    }

    /** (archivo del que se partía, pasos) si quedó algo sin guardar. */
    fun draft(ctx: Context, path: String): Pair<String, EditState>? = try {
        val file = draftFile(ctx, path)
        if (!file.exists()) null else {
            val o = JSONObject(file.readText())
            val source = o.getString("source")
            if (o.optLong("size") == File(source).length()) source to fromJson(o.getJSONObject("state")) else null
        }
    } catch (e: Exception) { null }

    fun dropDraft(ctx: Context, path: String) { draftFile(ctx, path).delete() }
}
