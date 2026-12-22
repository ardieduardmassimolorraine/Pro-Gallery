package com.progallery.app

import android.app.Application
import android.content.Context
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Screen {
    val key: String

    data object Home : Screen {
        override val key: String = "home"
    }

    data class AlbumView(val dir: String) : Screen {
        override val key: String get() = "album:$dir"
    }

    /** store: 0 = galería normal, 1 = bóveda, 2 = papelera */
    data class Viewer(val items: SnapshotStateList<Media>, val index: Int, val store: Int, val uid: Long = System.nanoTime()) : Screen {
        override val key: String get() = "viewer:$uid"
    }

    data class Organize(val items: List<Media>, val uid: Long = System.nanoTime()) : Screen {
        override val key: String get() = "organize:$uid"
    }

    data object Search : Screen {
        override val key: String = "search"
    }

    data class Editor(val media: Media, val uid: Long = System.nanoTime()) : Screen {
        override val key: String get() = "editor:$uid"
    }

    data object Trash : Screen {
        override val key: String = "trash"
    }

    data object Settings : Screen {
        override val key: String = "settings"
    }
}

class GalleryVM(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication<Application>().applicationContext
    val prefs = Prefs(app)

    var all by mutableStateOf<List<Media>>(emptyList())
        private set
    var vault by mutableStateOf<List<Media>>(emptyList())
        private set
    var trash by mutableStateOf<List<Media>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set

    var permission by mutableStateOf(false)
    var themeIndex by mutableIntStateOf(prefs.theme)
        private set
    var columns by mutableIntStateOf(prefs.columns)
        private set
    var sortBy by mutableIntStateOf(prefs.sortBy)
        private set
    var sortDesc by mutableStateOf(prefs.sortDesc)
        private set
    var pinned by mutableStateOf(prefs.pinned)
        private set
    var bgPlay by mutableStateOf(prefs.bgPlay)
        private set
    var pinSet by mutableStateOf(prefs.pinHash != null)
        private set
    var vaultUnlocked by mutableStateOf(false)
    var inPip by mutableStateOf(false)
    var pipEligible by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
    var onBackground: (() -> Unit)? = null

    var viewMode by mutableIntStateOf(prefs.viewMode)
        private set
    var favorites by mutableStateOf(prefs.favorites)
        private set
    /** posición de desplazamiento de cada cuadrícula, para volver donde estabas */
    val scroll = HashMap<String, Int>()

    fun updateViewMode(v: Int) { viewMode = v; prefs.viewMode = v }
    fun toggleFavorite(paths: List<String>) {
        favorites = if (favorites.containsAll(paths)) favorites - paths.toSet() else favorites + paths
        prefs.favorites = favorites
    }
    private fun moveFavorite(old: String, new: String) {
        if (old !in favorites) return
        favorites = favorites - old + new
        prefs.favorites = favorites
    }

    var stack by mutableStateOf<List<Screen>>(listOf(Screen.Home))
        private set
    val screen: Screen get() = stack.last()

    private var gen = 0
    private var purged = false

    fun push(s: Screen) { stack = stack + s }
    fun pop(): Boolean {
        if (stack.size > 1) {
            stack = stack.dropLast(1)
            return true
        }
        return false
    }

    // ---- ajustes ----
    fun updateTheme(i: Int) { themeIndex = i; prefs.theme = i }
    fun updateColumns(n: Int) { val v = n.coerceIn(1, 6); columns = v; prefs.columns = v }
    fun updateSort(by: Int, desc: Boolean) { sortBy = by; sortDesc = desc; prefs.sortBy = by; prefs.sortDesc = desc }
    fun updateBgPlay(v: Boolean) { bgPlay = v; prefs.bgPlay = v }
    fun togglePin(dir: String) {
        pinned = if (dir in pinned) pinned - dir else pinned + dir
        prefs.pinned = pinned
    }
    fun setPin(pin: String?) {
        prefs.pinHash = pin?.let { hashPin(it) }
        pinSet = pin != null
        vaultUnlocked = false
    }
    fun checkPin(pin: String): Boolean = prefs.pinHash == hashPin(pin)

    // ---- datos ----
    fun sorted(list: List<Media>): List<Media> {
        val cmp = when (sortBy) {
            1 -> Comparator<Media> { a, b -> a.name.compareTo(b.name, true) }
            2 -> Comparator<Media> { a, b -> a.size.compareTo(b.size) }
            else -> Comparator<Media> { a, b -> a.date.compareTo(b.date) }
        }
        return if (sortDesc) list.sortedWith(cmp.reversed()) else list.sortedWith(cmp)
    }

    fun albums(): List<Album> =
        all.groupBy { it.dir }
            .map { (d, l) -> Album(d, File(d).name, l, l.maxByOrNull { it.date } ?: l.first()) }
            .sortedWith(compareByDescending<Album> { it.dir in pinned }.thenByDescending { it.items.size })

    fun folderPath(name: String): String =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")).path

    fun refresh() {
        if (!permission) return
        val g = ++gen
        viewModelScope.launch {
            if (all.isEmpty()) loading = true
            val res = withContext(Dispatchers.IO) {
                if (!purged) {
                    purged = true
                    try { Trash.purge(30) } catch (e: Exception) { }
                }
                val a = try { Repo.load(ctx) } catch (e: Exception) { emptyList() }
                val v = try { Vault.list() } catch (e: Exception) { emptyList() }
                val t = try { Trash.list() } catch (e: Exception) { emptyList() }
                Triple(a, v, t)
            }
            if (g == gen) {
                if (res.first != all) all = res.first
                if (res.second != vault) vault = res.second
                if (res.third != trash) trash = res.third
            }
            loading = false
        }
    }

    /** Quita de inmediato de la pantalla lo que se está moviendo/borrando (sin esperar al escaneo). */
    private fun dropLocal(paths: Collection<String>) {
        if (paths.isEmpty()) return
        val s = paths.toHashSet()
        all = all.filter { it.path !in s }
        vault = vault.filter { it.path !in s }
        trash = trash.filter { it.path !in s }
    }

    private fun op(ok: String, drop: List<Media>, work: () -> Int, done: (Int) -> Unit = {}) {
        dropLocal(drop.map { it.path })
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { try { work() } catch (e: Exception) { -1 } }
            toast = if (n < 0) "No se pudo completar la acción" else ok.replace("%n", n.toString())
            done(n)
            refresh()
        }
    }

    fun hide(l: List<Media>, done: (Int) -> Unit = {}) = op("%n archivo(s) en la bóveda", l, { Vault.put(ctx, l) }, done)
    fun delete(l: List<Media>, done: (Int) -> Unit = {}) = op("%n enviado(s) a la papelera", l, { Trash.put(ctx, l) }, done)
    fun restore(l: List<Media>, st: Store, done: (Int) -> Unit = {}) = op("%n restaurado(s)", l, { st.restore(ctx, l) }, done)
    fun deleteForever(l: List<Media>, st: Store, done: (Int) -> Unit = {}) = op("%n eliminado(s) definitivamente", l, { st.delete(l) }, done)
    fun emptyTrash() = deleteForever(trash, Trash)
    fun move(l: List<Media>, dir: String, done: (Int) -> Unit = {}) = op("%n movido(s)", l, {
        var n = 0
        for (m in l) {
            if (m.dir == dir) continue
            val np = Repo.moveOne(ctx, m, dir) ?: continue
            viewModelScope.launch { moveFavorite(m.path, np) }
            n++
        }
        n
    }, done)
    fun copy(l: List<Media>, dir: String, done: (Int) -> Unit = {}) = op("%n copiado(s)", emptyList(), { Repo.copyTo(ctx, l, dir) }, done)
    fun saveCopy(m: Media) = op("Guardado en Pictures/ProGallery", emptyList(), { Repo.copyTo(ctx, listOf(m), folderPath("ProGallery")) })
    fun resize(m: Media, pct: Int) = op("Copia guardada al $pct%", emptyList(), { Repo.resize(ctx, m, pct); 1 })
    fun wallpaper(m: Media, which: Int) = op("Fondo de pantalla actualizado", emptyList(), { if (Repo.setWallpaper(ctx, m, which)) 1 else -1 })

    fun rename(m: Media, name: String, done: (Media?) -> Unit) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { try { Repo.rename(ctx, m, name) } catch (e: Exception) { null } }
            if (r != null) moveFavorite(m.path, r.path)
            toast = if (r != null) "Renombrado" else "No se pudo renombrar (¿ya existe ese nombre?)"
            done(r)
            refresh()
        }
    }
}
