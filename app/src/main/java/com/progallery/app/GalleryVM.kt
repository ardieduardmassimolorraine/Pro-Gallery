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

    data object Home : Screen { override val key = "home" }
    data class AlbumView(val dir: String) : Screen { override val key: String get() = "album:$dir" }

    /** store: 0 = galería normal, 1 = bóveda, 2 = papelera */
    data class Viewer(val items: SnapshotStateList<Media>, val index: Int, val store: Int, val uid: Long = System.nanoTime()) : Screen {
        override val key: String get() = "viewer:$uid"
    }

    data class Organize(val items: List<Media>, val uid: Long = System.nanoTime()) : Screen { override val key: String get() = "organize:$uid" }
    data class Search(val uid: Long = System.nanoTime()) : Screen { override val key: String get() = "search:$uid" }
    data class Editor(val media: Media, val uid: Long = System.nanoTime()) : Screen { override val key: String get() = "editor:$uid" }
    data class VaultPick(val uid: Long = System.nanoTime()) : Screen { override val key: String get() = "vaultpick:$uid" }
    data object Storage : Screen { override val key = "storage" }
    data object Trash : Screen { override val key = "trash" }
    data object Settings : Screen { override val key = "settings" }
}

private fun buildAlbums(all: List<Media>, pinned: Set<String>): List<Album> =
    all.groupBy { it.dir }
        .map { (d, l) -> Album(d, File(d).name, l, l.maxByOrNull { it.date } ?: l.first()) }
        .sortedWith(compareByDescending<Album> { it.dir in pinned }.thenByDescending { it.items.size })

class GalleryVM(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication<Application>().applicationContext
    val prefs = Prefs(app)

    init { Lang.es = prefs.spanish }

    var all by mutableStateOf<List<Media>>(emptyList())
        private set
    var albums by mutableStateOf<List<Album>>(emptyList())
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
    var videoColumns by mutableIntStateOf(prefs.videoColumns)
        private set
    var albumColumns by mutableIntStateOf(prefs.albumColumns)
        private set
    var viewMode by mutableIntStateOf(prefs.viewMode)
        private set
    var sortBy by mutableIntStateOf(prefs.sortBy)
        private set
    var sortDesc by mutableStateOf(prefs.sortDesc)
        private set
    var pinned by mutableStateOf(prefs.pinned)
        private set
    var favorites by mutableStateOf(prefs.favorites)
        private set
    var opens by mutableStateOf(prefs.opens)
        private set
    var bgPlay by mutableStateOf(prefs.bgPlay)
        private set
    var corner by mutableIntStateOf(prefs.corner)
        private set
    var gap by mutableIntStateOf(prefs.gap)
        private set
    var animations by mutableStateOf(prefs.animations)
        private set
    var startTab by mutableIntStateOf(prefs.startTab)
        private set
    var topFolders by mutableStateOf(prefs.topFolders)
        private set
    var hero by mutableStateOf(prefs.hero)
        private set
    var pinSet by mutableStateOf(prefs.pinHash != null)
        private set
    var tab by mutableIntStateOf(prefs.startTab)
    var vaultUnlocked by mutableStateOf(false)
    var inPip by mutableStateOf(false)
    var pipEligible by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
    var onBackground: (() -> Unit)? = null

    /** posición de desplazamiento de cada cuadrícula, para volver donde estabas */
    val scroll = HashMap<String, Int>()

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

    fun openAlbum(dir: String) {
        opens = opens + (dir to (opens[dir] ?: 0) + 1)
        prefs.opens = opens
        push(Screen.AlbumView(dir))
    }

    /** Carpetas de acceso rápido: fijadas primero, luego las que más abres. */
    fun frequentAlbums(): List<Album> = foldersByUse().take(10)

    fun foldersByUse(): List<Album> =
        albums.sortedWith(
            compareByDescending<Album> { it.dir in pinned }
                .thenByDescending { opens[it.dir] ?: 0 }
                .thenByDescending { it.items.size }
        )

    // ---- ajustes ----
    fun updateTheme(i: Int) { themeIndex = i; prefs.theme = i }
    fun updateSpanish(v: Boolean) { prefs.spanish = v; Lang.es = v }
    fun updateColumns(n: Int) { columns = n.coerceIn(2, 6); prefs.columns = columns }
    fun updateVideoColumns(n: Int) { videoColumns = n.coerceIn(1, 3); prefs.videoColumns = videoColumns }
    fun updateAlbumColumns(n: Int) { albumColumns = n.coerceIn(2, 5); prefs.albumColumns = albumColumns }
    fun updateViewMode(v: Int) { viewMode = v; prefs.viewMode = v }
    fun updateSort(by: Int, desc: Boolean) { sortBy = by; sortDesc = desc; prefs.sortBy = by; prefs.sortDesc = desc }
    fun updateBgPlay(v: Boolean) { bgPlay = v; prefs.bgPlay = v }
    fun updateCorner(v: Int) { corner = v; prefs.corner = v }
    fun updateGap(v: Int) { gap = v; prefs.gap = v }
    fun updateAnimations(v: Boolean) { animations = v; prefs.animations = v }
    fun updateStartTab(v: Int) { startTab = v; prefs.startTab = v }
    fun updateTopFolders(v: Boolean) { topFolders = v; prefs.topFolders = v }
    fun updateHero(v: Boolean) { hero = v; prefs.hero = v }

    fun togglePin(dir: String) {
        pinned = if (dir in pinned) pinned - dir else pinned + dir
        prefs.pinned = pinned
        albums = buildAlbums(all, pinned)
    }

    fun toggleFavorite(paths: List<String>) {
        favorites = if (favorites.containsAll(paths)) favorites - paths.toSet() else favorites + paths
        prefs.favorites = favorites
    }

    private fun moveFavorite(old: String, new: String) {
        if (old !in favorites) return
        favorites = favorites - old + new
        prefs.favorites = favorites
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
        return list.sortedWith(if (sortDesc) cmp.reversed() else cmp)
    }

    private class Cached(val src: List<Media>, val fav: Set<String>?, val by: Int, val desc: Boolean, val result: List<Media>)
    private val tabCache = HashMap<Int, Cached>()

    /** Lista de cada sección ya ordenada; no se recalcula si nada cambió (volver atrás es instantáneo). */
    fun tabItems(tab: Int): List<Media> {
        val src = if (tab == 4) vault else all
        val fav = if (tab == 3) favorites else null
        val by = sortBy
        val desc = sortDesc
        tabCache[tab]?.let { if (it.src === src && it.fav === fav && it.by == by && it.desc == desc) return it.result }
        val result = if (tab == 2) emptyList() else sorted(
            when (tab) {
                1 -> src.filter { it.isVideo }
                3 -> src.filter { it.path in favorites }
                else -> src
            }
        )
        tabCache[tab] = Cached(src, fav, by, desc, result)
        return result
    }

    fun folderPath(name: String): String =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")).path

    private class Loaded(val all: List<Media>, val vault: List<Media>, val trash: List<Media>, val albums: List<Album>)

    fun refresh() {
        if (!permission) return
        val g = ++gen
        val pins = pinned
        viewModelScope.launch {
            if (all.isEmpty()) loading = true
            val old = all
            val res = withContext(Dispatchers.IO) {
                if (!purged) {
                    purged = true
                    try { Trash.purge(30) } catch (e: Exception) { }
                }
                var a = try { Repo.load(ctx) } catch (e: Exception) { emptyList() }
                // la comparación y el agrupado se hacen aquí para no trabar la pantalla
                val albums = if (a == old) { a = old; null } else buildAlbums(a, pins)
                val v = try { Vault.list() } catch (e: Exception) { emptyList() }
                val t = try { Trash.list() } catch (e: Exception) { emptyList() }
                Loaded(a, v, t, albums ?: emptyList())
            }
            if (g == gen) {
                if (res.all !== old) { all = res.all; albums = res.albums }
                if (res.vault != vault) vault = res.vault
                if (res.trash != trash) trash = res.trash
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
        albums = buildAlbums(all, pinned)
    }

    private fun op(ok: (Int) -> String, drop: List<Media>, work: () -> Int, done: (Int) -> Unit = {}) {
        dropLocal(drop.map { it.path })
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { try { work() } catch (e: Exception) { -1 } }
            toast = if (n < 0) tr("Could not complete the action", "No se pudo completar la acción") else ok(n)
            done(n)
            refresh()
        }
    }

    fun hide(l: List<Media>, done: (Int) -> Unit = {}) = op({ tr("$it moved to the vault", "$it en la bóveda") }, l, { Vault.put(ctx, l) }, done)
    fun delete(l: List<Media>, done: (Int) -> Unit = {}) = op({ tr("$it moved to trash", "$it en la papelera") }, l, { Trash.put(ctx, l) }, done)
    fun restore(l: List<Media>, st: Store, done: (Int) -> Unit = {}) = op({ tr("$it restored", "$it restaurados") }, l, { st.restore(ctx, l) }, done)
    fun deleteForever(l: List<Media>, st: Store, done: (Int) -> Unit = {}) =
        op({ tr("$it deleted forever", "$it eliminados para siempre") }, l, { st.delete(l) }, done)
    fun emptyTrash() = deleteForever(trash, Trash)

    fun move(l: List<Media>, dir: String, done: (Int) -> Unit = {}) = op({ tr("$it moved", "$it movidos") }, l, {
        var n = 0
        for (m in l) {
            if (m.dir == dir) continue
            val np = Repo.moveOne(ctx, m, dir) ?: continue
            viewModelScope.launch { moveFavorite(m.path, np) }
            n++
        }
        n
    }, done)

    fun copy(l: List<Media>, dir: String, done: (Int) -> Unit = {}) = op({ tr("$it copied", "$it copiados") }, emptyList(), { Repo.copyTo(ctx, l, dir) }, done)
    fun saveCopy(m: Media) = op({ tr("Saved to Pictures/ProGallery", "Guardado en Pictures/ProGallery") }, emptyList(), { Repo.copyTo(ctx, listOf(m), folderPath("ProGallery")) })
    fun resize(m: Media, pct: Int) = op({ tr("Copy saved at $pct%", "Copia guardada al $pct%") }, emptyList(), { Repo.resize(ctx, m, pct); 1 })
    fun wallpaper(m: Media, which: Int) = op({ tr("Wallpaper updated", "Fondo de pantalla actualizado") }, emptyList(), { if (Repo.setWallpaper(ctx, m, which)) 1 else -1 })

    fun rename(m: Media, name: String, done: (Media?) -> Unit) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { try { Repo.rename(ctx, m, name) } catch (e: Exception) { null } }
            if (r != null) moveFavorite(m.path, r.path)
            toast = if (r != null) tr("Renamed", "Renombrado") else tr("Could not rename (name already used?)", "No se pudo renombrar (¿ya existe ese nombre?)")
            done(r)
            refresh()
        }
    }
}
