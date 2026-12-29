@file:OptIn(ExperimentalMaterial3Api::class)

package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.view.View
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.runtime.toMutableStateList
import java.io.File
import kotlin.math.abs

private class TabInfo(private val en: String, private val es: String, val icon: ImageVector) {
    val title: String get() = tr(en, es)
}

private val TABS = listOf(
    TabInfo("Gallery", "Galería", Icons.Default.PhotoLibrary),
    TabInfo("Videos", "Videos", Icons.Default.PlayCircle),
    TabInfo("Albums", "Álbumes", Icons.Default.Folder),
    TabInfo("Favorites", "Favoritos", Icons.Default.Favorite),
    TabInfo("Vault", "Bóveda", Icons.Default.Lock)
)

fun tabName(i: Int): String = TABS[i.coerceIn(0, TABS.lastIndex)].title
/** secciones que se ven en la barra de abajo; la bóveda va aparte y escondida */
const val TAB_COUNT = 4
const val VAULT_TAB = 4

/** espacio libre bajo la última fila para que el panel de selección no la tape */
val SELECTION_SPACE = 230.dp

fun countLabel(n: Int): String = "$n " + if (n == 1) tr("item", "elemento") else tr("items", "elementos")

private fun GalleryVM.swipeTab(direction: Int) { if (tab != VAULT_TAB) tab = (tab + direction).coerceIn(0, TAB_COUNT - 1) }

/** Deslizar en horizontal también cambia de sección en las pantallas vacías. */
private fun Modifier.swipeTabs(vm: GalleryVM): Modifier = pointerInput(vm) {
    var total = 0f
    detectHorizontalDragGestures(
        onDragStart = { total = 0f },
        onDragEnd = { if (abs(total) > 72.dp.toPx()) vm.swipeTab(if (total < 0) 1 else -1) }
    ) { _, d -> total += d }
}

@Composable
fun HomeScreen(vm: GalleryVM) {
    val tab = vm.tab
    val sel = remember { Sel() }
    var options by remember { mutableStateOf(false) }

    LaunchedEffect(tab) {
        sel.clear()
        if (tab != VAULT_TAB) vm.vaultUnlocked = false
    }

    val shown = vm.tabItems(tab)
    // la bóveda siempre pide PIN (o crearlo): sin PIN no sería privada
    val locked = tab == VAULT_TAB && !vm.vaultUnlocked

    BackHandler(enabled = tab != 0 && !sel.active) { vm.tab = 0 }
    BackHandler(enabled = sel.active) { sel.clear() }

    // Las secciones ya abiertas quedan armadas (fuera de la vista): cambiar entre ellas es al instante.
    val alive = remember { mutableStateListOf<Int>() }
    val pages = if (tab == VAULT_TAB || tab in alive) alive.toList() else alive + tab
    LaunchedEffect(tab) { if (tab != VAULT_TAB && tab !in alive) alive.add(tab) }
    // las demás se preparan solas, de a una, cuando la pantalla ya está quieta
    LaunchedEffect(vm.loading) {
        if (vm.loading) return@LaunchedEffect
        for (i in 0 until TAB_COUNT) {
            delay(600)
            if (i !in alive) alive.add(i)
        }
    }
    val idle = remember { Sel() }
    if (tab == VAULT_TAB) SecureWindow()

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (sel.active) SelectionHeader(sel, shown)
            else {
                val videos = remember(shown) { shown.count { it.isVideo } }
                val info = when (tab) {
                    2 -> "${vm.albums.size} " + tr("folders", "carpetas")
                    VAULT_TAB -> tr("Private and hidden", "Privado y oculto")
                    else -> if (shown.isEmpty()) countLabel(0) else if (videos == shown.size) "$videos videos" else "${shown.size - videos} " + tr("photos", "fotos") + " · $videos videos"
                }
                Header(
                    if (tab == 0) "Pro Gallery" else tabName(tab), info, brand = tab == 0,
                    back = if (tab == VAULT_TAB) ({ vm.tab = 0 }) else null,
                    onLongTitle = if (tab == 0) ({ vm.openVault() }) else null
                ) {
                    if (tab != VAULT_TAB) CircleBtn(Icons.Default.Search, tr("Search", "Buscar")) { vm.push(Screen.Search()) }
                    if (tab < 2 && shown.isNotEmpty()) CircleBtn(Icons.Default.AutoAwesomeMotion, tr("Organize", "Organizar")) { vm.push(Screen.Organize(shown)) }
                    if (tab == VAULT_TAB) {
                        if (!locked) CircleBtn(Icons.Default.Add, tr("Add to vault", "Agregar a la bóveda")) { vm.push(Screen.VaultPick()) }
                    } else {
                        CircleBtn(Icons.Default.Tune, tr("View", "Vista")) { options = true }
                        CircleBtn(Icons.Default.Settings, tr("Settings", "Ajustes")) { vm.push(Screen.Settings) }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                pages.forEach { page ->
                    key(page) {
                        val active = page == tab
                        Box(
                            Modifier.fillMaxSize()
                                .layout { measurable, constraints ->
                                    val p = measurable.measure(constraints)
                                    layout(p.width, p.height) { p.place(if (active) 0 else p.width * 2, 0) }
                                }
                                .then(if (active) Modifier else Modifier.clearAndSetSemantics {})
                        ) { Section(vm, page, active, if (active) sel else idle) }
                    }
                }
                if (tab == VAULT_TAB) { if (locked) PinGate(vm) else Section(vm, VAULT_TAB, true, sel) }
                if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background)))
        )
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) {
            if (sel.active) SelectionActions(vm, sel, shown, if (tab == VAULT_TAB) 1 else 0)
            else if (tab != VAULT_TAB) NavPill(tab) { vm.tab = it }
        }
    }
    if (options) ViewSheet(vm, tab) { options = false }
}

/** El contenido de una sección; [active] es la que se está viendo. */
@Composable
private fun Section(vm: GalleryVM, tab: Int, active: Boolean, sel: Sel) {
    if (tab == 2) { AlbumsTab(vm, active); return }
    val shown = vm.tabItems(tab)
    val mode = when (tab) {
        1 -> videoGridMode(vm.videoMode)
        3 -> vm.favMode
        else -> vm.viewMode
    }
    val columns = if (tab == 1 && mode == MODE_BIG) vm.videoColumns.coerceIn(2, 3) else 0
    // portada: lo más reciente a lo grande (solo en Galería, ordenada por fecha)
    val hero = tab == 0 && vm.hero && vm.sortBy == 0 && vm.viewMode != MODE_LIST && shown.isNotEmpty()
    val topBar: (@Composable () -> Unit)? = if (!vm.barOn(tab)) null else when (tab) {
        0 -> ({ LayoutBar(vm, PHOTO_LAYOUTS, vm.viewMode) { vm.updateViewMode(it) } })
        1 -> ({ LayoutBar(vm, VIDEO_LAYOUTS, vm.videoMode) { vm.updateVideoMode(it) } })
        3 -> ({ LayoutBar(vm, PHOTO_LAYOUTS, vm.favMode) { vm.updateFavMode(it) } })
        else -> null
    }
    when {
        shown.isEmpty() && !vm.loading -> Box(Modifier.fillMaxSize().swipeTabs(vm)) {
            when (tab) {
                3 -> EmptyState(tr("No favorites yet.\nTap the heart on a photo or video.", "Aún no tienes favoritos.\nToca el corazón en una foto o video."), TABS[tab].icon)
                VAULT_TAB -> EmptyState(
                    tr("Your vault is empty.\nHidden photos and videos disappear from the gallery and live here.", "Tu bóveda está vacía.\nLo que ocultes sale de la galería y se guarda aquí."),
                    TABS[tab].icon, tr("Add photos and videos", "Agregar fotos y videos")
                ) { vm.push(Screen.VaultPick()) }
                else -> EmptyState(tr("Nothing to show yet", "No hay archivos para mostrar"), TABS[tab].icon)
            }
        }
        tab == 1 && vm.videoMode == VIDEO_STAGE -> Box(Modifier.fillMaxSize().swipeTabs(vm)) {
            VideoStage(vm, shown, sel, topBar, bottom = if (sel.active) SELECTION_SPACE else 110.dp, active = active)
        }
        else -> MediaBrowser(
            vm, "home$tab", shown, if (tab == VAULT_TAB) 1 else 0, sel,
            Modifier.fillMaxSize().padding(horizontal = 4.dp),
            bottom = if (sel.active) SELECTION_SPACE else 110.dp,
            mode = mode, columnsOverride = columns, topBar = topBar,
            onSwipe = { vm.swipeTab(it) }, hero = hero, visible = active
        )
    }
}

/** cómo se ve la cuadrícula de videos (Estreno tiene su propia pantalla) */
fun videoGridMode(videoMode: Int): Int = when (videoMode) {
    VIDEO_LIST -> MODE_LIST
    VIDEO_CINE -> MODE_CINE
    else -> MODE_BIG
}

@Composable
fun Header(
    title: String, subtitle: String, back: (() -> Unit)? = null, brand: Boolean = false,
    onLongTitle: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) {
            IconButton(onClick = back, modifier = Modifier.padding(end = 4.dp).size(36.dp)) { Icon(Icons.Default.ArrowBack, tr("Back", "Atrás")) }
        }
        Column(
            Modifier.weight(1f).then(
                // la entrada a la bóveda, a la vista de nadie
                if (onLongTitle != null) Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { onLongTitle() }) } else Modifier
            )
        ) {
            Text(
                title, fontSize = if (brand) 27.sp else 30.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, letterSpacing = (-0.5).sp
            )
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

@Composable
private fun NavPill(tab: Int, onTab: (Int) -> Unit) {
    Row(
        Modifier.soft(CircleShape, 14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TABS.take(TAB_COUNT).forEachIndexed { i, t ->
            val on = tab == i
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onTab(i) },
                contentAlignment = Alignment.Center
            ) { Icon(t.icon, t.title, Modifier.size(23.dp), tint = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** tab: sección desde la que se abre (1 = videos, 2 = álbumes); -1 = una carpeta. */
@Composable
fun ViewSheet(vm: GalleryVM, tab: Int, onDismiss: () -> Unit) {
    BottomSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Text(tr("View", "Vista"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            when (tab) {
                1 -> {
                    Segments(VIDEO_LAYOUTS, vm.videoMode, { vm.updateVideoMode(it) }, Modifier.padding(top = 12.dp))
                    if (vm.videoMode == VIDEO_POSTERS) {
                        SheetLabel(tr("Posters per row", "Pósters por fila"))
                        NumberChips(2..3, vm.videoColumns.coerceIn(2, 3)) { vm.updateVideoColumns(it) }
                    }
                }
                2 -> {
                    Segments(ALBUM_LAYOUTS, vm.albumMode, { vm.updateAlbumMode(it) }, Modifier.padding(top = 12.dp))
                    if (vm.albumMode == ALBUM_COVERS) {
                        SheetLabel(tr("Albums per row", "Álbumes por fila"))
                        NumberChips(2..5, vm.albumColumns) { vm.updateAlbumColumns(it) }
                        Hint(tr("You can also pinch with two fingers.", "También puedes pellizcar con dos dedos."))
                    }
                }
                else -> {
                    val current = if (tab == 3) vm.favMode else vm.viewMode
                    Segments(PHOTO_LAYOUTS, current, { if (tab == 3) vm.updateFavMode(it) else vm.updateViewMode(it) }, Modifier.padding(top = 12.dp))
                    if (current != MODE_LIST) {
                        SheetLabel(tr("Columns", "Columnas"))
                        NumberChips(2..6, vm.columns) { vm.updateColumns(it) }
                        Hint(tr("You can also pinch with two fingers.", "También puedes pellizcar con dos dedos."))
                    }
                    if (tab == 0 && current != MODE_LIST) {
                        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("Big photo on top", "Foto grande arriba"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Switch(vm.hero, { vm.updateHero(it) })
                        }
                    }
                }
            }
            if (tab in 0 until TAB_COUNT) {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Layout buttons", "Botones de diseño"), fontWeight = FontWeight.Bold)
                        Text(
                            tr("The row at the top of ${tabName(tab)}", "La fila de arriba en ${tabName(tab)}"),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(vm.barOn(tab), { vm.updateBar(tab, it) })
                }
            }
            if (tab != 2) {
                SheetLabel(tr("Sort by", "Ordenar por"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(tr("Date", "Fecha"), tr("Name", "Nombre"), tr("Size", "Tamaño")).forEachIndexed { i, l ->
                        FilterChip(selected = vm.sortBy == i, onClick = { vm.updateSort(i, i != 1) }, label = { Text(l) })
                    }
                }
                val (down, up) = when (vm.sortBy) {
                    1 -> "Z → A" to "A → Z"
                    2 -> tr("Largest first", "Más pesados primero") to tr("Smallest first", "Más livianos primero")
                    else -> tr("Newest first", "Más nuevos primero") to tr("Oldest first", "Más antiguos primero")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = vm.sortDesc, onClick = { vm.updateSort(vm.sortBy, true) }, label = { Text(down) })
                    FilterChip(selected = !vm.sortDesc, onClick = { vm.updateSort(vm.sortBy, false) }, label = { Text(up) })
                }
            }
        }
    }
}

@Composable
private fun SheetLabel(t: String) = Text(t, Modifier.padding(top = 18.dp, bottom = 8.dp), fontWeight = FontWeight.Bold)

@Composable
private fun Hint(t: String) = Text(t, Modifier.padding(top = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun NumberChips(range: IntRange, value: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        range.forEach { n -> FilterChip(selected = value == n, onClick = { onPick(n) }, label = { Text("$n") }) }
    }
}

// ---------------------------------------------------------------- Selección

@Composable
fun SelectionHeader(sel: Sel, shown: List<Media>) {
    val size = shown.filter { it.path in sel.paths }.sumOf { it.size }
    Header("${sel.paths.size} " + tr("selected", "elegidas"), fmtSize(size) + " · " + tr("drag to select more", "desliza para elegir más")) {
        CircleBtn(Icons.Default.SelectAll, tr("Select all", "Seleccionar todo")) { sel.paths = shown.mapTo(HashSet()) { it.path } }
        CircleBtn(Icons.Default.Close, tr("Cancel", "Cancelar")) { sel.clear() }
    }
}

/** store: 0 = galería, 1 = bóveda, 2 = papelera */
@Composable
fun SelectionActions(vm: GalleryVM, sel: Sel, shown: List<Media>, store: Int) {
    val ctx = LocalContext.current
    val chosen = shown.filter { it.path in sel.paths }
    val st = if (store == 2) Trash else Vault
    var dialog by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<Album?>(null) }
    val onlyVideos = chosen.isNotEmpty() && chosen.all { it.isVideo }
    val canJoin = chosen.size in 2..COLLAGE_MAX && chosen.none { it.isVideo }
    Column(
        Modifier.fillMaxWidth().soft(RoundedCornerShape(28.dp), 14.dp).clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(vertical = 10.dp)
    ) {
        // panel de carpetas: un toque y lo elegido se mueve ahí
        if (store == 0) MoveStrip(vm, chosen, onNew = { dialog = "new" }) { target = it }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            if (store == 0) {
                Action(Icons.Default.Share, tr("Share", "Enviar")) { shareMedia(ctx, chosen) }
                Action(Icons.Default.Favorite, tr("Favorite", "Favorito")) { vm.toggleFavorite(chosen.map { it.path }); sel.clear() }
                if (onlyVideos) Action(Icons.Default.PushPin, tr("Pin", "Fijar")) { vm.pinVideos(chosen.map { it.path }); sel.clear() }
                if (canJoin) Action(Icons.Default.AutoAwesomeMosaic, tr("Collage", "Unir")) { vm.push(Screen.Collage(chosen)); sel.clear() }
                Action(Icons.Default.ContentCopy, tr("Copy", "Copiar")) { dialog = "copy" }
                Action(Icons.Default.DriveFileRenameOutline, tr("Rename", "Nombre")) { dialog = "rename" }
                Action(Icons.Default.VisibilityOff, tr("Hide", "Ocultar")) { vm.hide(chosen) { sel.clear() } }
                Action(Icons.Default.Delete, tr("Delete", "Eliminar")) { vm.delete(chosen) { sel.clear() } }
            } else {
                Action(Icons.Default.Restore, tr("Restore", "Restaurar")) { vm.restore(chosen, st) { sel.clear() } }
                Action(Icons.Default.DeleteForever, tr("Delete forever", "Borrar ya")) { dialog = "delete" }
            }
        }
    }
    target?.let { a ->
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text(tr("Move to “${a.name}”?", "¿Mover a «${a.name}»?")) },
            text = { Text(countLabel(chosen.size)) },
            confirmButton = { TextButton(onClick = { target = null; vm.move(chosen, a.dir) { sel.clear() } }) { Text(tr("Move", "Mover")) } },
            dismissButton = { TextButton(onClick = { target = null }) { Text(tr("Cancel", "Cancelar")) } }
        )
    }
    when (dialog) {
        "new" -> TextInputDialog(tr("New folder", "Nueva carpeta"), "", tr("Move here", "Mover aquí"), { dialog = "" }) { name ->
            dialog = ""; vm.move(chosen, vm.folderPath(name)) { sel.clear() }
        }
        "rename" -> TextInputDialog(tr("Rename ${chosen.size} files as…", "Renombrar ${chosen.size} como…"), "", tr("Rename", "Renombrar"), { dialog = "" }) { base ->
            dialog = ""; vm.renameMany(chosen, base) { sel.clear() }
        }
        "delete" -> ConfirmDialog(
            tr("Delete ${chosen.size} file(s) forever?", "¿Eliminar ${chosen.size} archivo(s) para siempre?"),
            tr("This cannot be undone.", "Esta acción no se puede deshacer."),
            tr("Delete", "Eliminar"), { dialog = "" }
        ) { vm.deleteForever(chosen, st) { sel.clear() } }
        "copy" -> AlbumPickerDialog(vm, tr("Copy to…", "Copiar a…"), { dialog = "" }) { dir -> dialog = ""; vm.copy(chosen, dir) { sel.clear() } }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, ok: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onOk() }) { Text(ok, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Cancelar")) } }
    )
}

/** Carpetas a un toque mientras hay fotos elegidas: fijadas primero, luego las que más usas. */
@Composable
private fun MoveStrip(vm: GalleryVM, chosen: List<Media>, onNew: () -> Unit, onPick: (Album) -> Unit) {
    val only = chosen.map { it.dir }.distinct().singleOrNull()
    val folders = remember(vm.albums, vm.pinned, vm.opens) { vm.foldersByUse() }.filter { it.dir != only }
    Text(tr("Move to", "Mover a"), Modifier.padding(start = 18.dp, top = 2.dp, bottom = 8.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        item {
            Column(Modifier.width(66.dp).clickable { onNew() }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Add, null)
                }
                Text(tr("New", "Nueva"), fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 5.dp))
            }
        }
        items(folders, key = { it.dir }) { a ->
            Column(
                Modifier.width(66.dp).clickable { onPick(a) }.semantics { contentDescription = "move to " + a.name },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Photo(a.cover, Modifier.size(56.dp).clip(CircleShape))
                Text(a.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
            }
        }
    }
}

@Composable
private fun RowScope.Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { onClick() }.padding(horizontal = 1.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, Modifier.size(23.dp))
        Text(label, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp), maxLines = 1)
    }
}

// ---------------------------------------------------------------- Álbumes

@Composable
fun AlbumsTab(vm: GalleryVM, active: Boolean = true) {
    var menu by remember { mutableStateOf<Album?>(null) }
    if (vm.albums.isEmpty()) {
        Box(Modifier.fillMaxSize().swipeTabs(vm)) { EmptyState(tr("No albums yet", "No hay álbumes"), Icons.Default.Folder) }
        return
    }
    val albums = vm.albums
    val pinned = vm.pinned
    val style = vm.albumMode
    val columns = when (style) { ALBUM_CINE -> 2; ALBUM_LIST -> 1; else -> vm.albumColumns }
    val theme = vm.themeIndex
    val bar = vm.barOn(2)
    key(theme) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                AlbumGrid(it).apply {
                    palette = paletteOf(theme)
                    setTop { LayoutBar(vm, ALBUM_LAYOUTS, vm.albumMode) { mode -> vm.updateAlbumMode(mode) } }
                }
            },
            update = { g ->
                g.visibility = if (active) View.VISIBLE else View.INVISIBLE
                g.showTop(bar)
                g.onOpen = { vm.openAlbum(it.dir) }
                g.onLong = { menu = it }
                g.onColumns = { if (style == ALBUM_COVERS) vm.updateAlbumColumns(it) }
                g.onSwipe = { vm.swipeTab(it) }
                val first = g.tag == null
                g.show(albums, pinned, columns, style)
                if (first) { g.tag = "shown"; g.restore(vm.scroll["albums"] ?: 0) }
            },
            onRelease = { vm.scroll["albums"] = it.firstVisible() }
        )
    }
    menu?.let { a -> AlbumMenu(vm, a, open = true) { menu = null } }
}

/** Todo lo que se puede hacer con una carpeta completa. */
@Composable
fun AlbumMenu(vm: GalleryVM, album: Album, open: Boolean, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var step by remember { mutableStateOf("") }
    val pinned = album.dir in vm.pinned
    val size = remember(album) { album.items.sumOf { it.size } }
    when (step) {
        "" -> BottomSheet(onDismiss) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Photo(album.cover, Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)))
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(album.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(countLabel(album.items.size) + " · " + fmtSize(size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (open) MenuRow(Icons.Default.FolderOpen, tr("Open", "Abrir")) { onDismiss(); vm.openAlbum(album.dir) }
                if (album.items.any { !it.isVideo }) MenuRow(Icons.Default.Slideshow, tr("Slideshow", "Presentación")) {
                    onDismiss()
                    vm.push(Screen.Viewer(vm.sorted(album.items.filter { !it.isVideo }).toMutableStateList(), 0, 0, slideshow = true))
                }
                MenuRow(Icons.Default.PushPin, if (pinned) tr("Unpin", "Quitar de fijados") else tr("Pin to the top", "Fijar arriba")) { vm.togglePin(album.dir); onDismiss() }
                if (album.dir in vm.covers) MenuRow(Icons.Default.HideImage, tr("Remove chosen cover (automatic)", "Quitar portada elegida (automática)")) { vm.removeCover(album.dir); onDismiss() }
                MenuRow(Icons.Default.VisibilityOff, tr("Hide folder in the vault", "Ocultar carpeta en la bóveda")) { step = "hide" }
                MenuRow(Icons.Default.Share, tr("Share", "Enviar")) {
                    if (album.items.size > 100) vm.toast = tr("Sharing the first 100 files", "Se envían los primeros 100 archivos")
                    shareMedia(ctx, album.items.take(100)); onDismiss()
                }
                MenuRow(Icons.Default.DriveFileMove, tr("Move everything to…", "Mover todo a…")) { step = "move" }
                MenuRow(Icons.Default.Delete, tr("Delete everything", "Eliminar todo")) { step = "delete" }
            }
        }
        "hide" -> ConfirmDialog(
            tr("Hide “${album.name}”?", "¿Ocultar «${album.name}»?"),
            tr("Its ${album.items.size} files move to the vault. You can restore them any time.", "Sus ${album.items.size} archivos pasan a la bóveda. Puedes restaurarlos cuando quieras."),
            tr("Hide", "Ocultar"), onDismiss
        ) { vm.hide(album.items) }
        "delete" -> ConfirmDialog(
            tr("Delete “${album.name}”?", "¿Eliminar «${album.name}»?"),
            tr("Its ${album.items.size} files go to the trash for 30 days.", "Sus ${album.items.size} archivos van a la papelera durante 30 días."),
            tr("Delete", "Eliminar"), onDismiss
        ) { vm.delete(album.items) }
        "move" -> AlbumPickerDialog(vm, tr("Move everything to…", "Mover todo a…"), onDismiss) { dir -> onDismiss(); vm.move(album.items, dir) }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(text, Modifier.padding(start = 18.dp), fontSize = 15.sp)
    }
}

// ---------------------------------------------------------------- Elegir qué ocultar

@Composable
fun VaultPickScreen(vm: GalleryVM) {
    val sel = remember { Sel() }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = remember(vm.all, folder, vm.sortBy, vm.sortDesc) {
        vm.sorted(if (folder == null) vm.all else vm.all.filter { it.dir == folder })
    }
    SecureWindow()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Header(tr("Add to vault", "Agregar a la bóveda"), "${sel.paths.size} " + tr("selected", "elegidas"), back = { vm.pop() }) {
                CircleBtn(Icons.Default.SelectAll, tr("Select all", "Seleccionar todo")) { sel.paths = sel.paths + shown.map { it.path } }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(selected = folder == null, onClick = { folder = null }, label = { Text(tr("All", "Todo")) }) }
                items(vm.albums, key = { it.dir }) { a ->
                    FilterChip(selected = folder == a.dir, onClick = { folder = a.dir }, label = { Text(a.name) })
                }
            }
            MediaBrowser(
                vm, "pick:$folder", shown, 0, sel, Modifier.fillMaxSize().padding(horizontal = 4.dp),
                bottom = 110.dp, mode = MODE_GRID, picking = true
            )
        }
        if (sel.active) Button(
            onClick = {
                val paths = sel.paths
                vm.hide(vm.all.filter { it.path in paths })
                vm.pop()
            },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).fillMaxWidth().height(54.dp)
                .soft(CircleShape, 14.dp)
        ) {
            Icon(Icons.Default.Lock, null)
            Text(tr("Hide ${sel.paths.size}", "Ocultar ${sel.paths.size}"), Modifier.padding(start = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------------------------------------------------------------- Carpeta y papelera

@Composable
private fun ListScreen(
    vm: GalleryVM, title: String, id: String, shown: List<Media>, store: Int, empty: String,
    mode: Int = vm.viewMode, columns: Int = 0, extra: @Composable RowScope.() -> Unit
) {
    val sel = remember { Sel() }
    BackHandler(enabled = sel.active) { sel.clear() }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (sel.active) SelectionHeader(sel, shown)
            else Header(title, countLabel(shown.size), back = { vm.pop() }, actions = extra)
            if (shown.isEmpty()) EmptyState(empty, Icons.Default.PhotoLibrary)
            else MediaBrowser(vm, id, shown, store, sel, Modifier.fillMaxSize().padding(horizontal = 4.dp), bottom = if (sel.active) SELECTION_SPACE else 110.dp, mode = mode, columnsOverride = columns)
        }
        if (sel.active) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) {
            SelectionActions(vm, sel, shown, store)
        }
    }
}

@Composable
fun AlbumScreen(vm: GalleryVM, dir: String) {
    val shown = remember(vm.all, dir, vm.sortBy, vm.sortDesc, vm.favorites) { vm.sorted(vm.albumItems(dir)) }
    var options by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val videosOnly = remember(shown) { shown.isNotEmpty() && shown.all { it.isVideo } }
    // en una carpeta de videos, "Estreno" se ve como pósters
    val mode = if (!videosOnly) vm.viewMode else videoGridMode(vm.videoMode)
    ListScreen(
        vm, vm.albumName(dir), "album:$dir", shown, 0, tr("This album is empty", "Este álbum está vacío"),
        mode = mode, columns = if (videosOnly && mode == MODE_BIG) vm.videoColumns.coerceIn(2, 3) else 0
    ) {
        CircleBtn(Icons.Default.Tune, tr("View", "Vista")) { options = true }
        if (shown.isNotEmpty()) CircleBtn(Icons.Default.AutoAwesomeMotion, tr("Organize", "Organizar")) { vm.push(Screen.Organize(shown)) }
        if (!dir.startsWith("smart:")) CircleBtn(Icons.Default.MoreVert, tr("Folder options", "Opciones de la carpeta")) { menu = true }
    }
    if (options) ViewSheet(vm, if (videosOnly) 1 else -1) { options = false }
    if (menu) vm.albums.firstOrNull { it.dir == dir }?.let { a -> AlbumMenu(vm, a, open = false) { menu = false } }
}

@Composable
fun TrashScreen(vm: GalleryVM) {
    val shown = remember(vm.trash, vm.sortBy, vm.sortDesc) { vm.sorted(vm.trash) }
    var confirm by remember { mutableStateOf(false) }
    ListScreen(vm, tr("Trash", "Papelera"), "trash", shown, 2, tr("The trash is empty.\nDeleted files stay here for 30 days.", "La papelera está vacía.\nLo que elimines se guarda 30 días.")) {
        if (shown.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text(tr("Empty", "Vaciar")) }
    }
    if (confirm) ConfirmDialog(
        tr("Empty the trash?", "¿Vaciar la papelera?"),
        tr("${shown.size} file(s) will be deleted forever.", "Se borrarán para siempre ${shown.size} archivo(s)."),
        tr("Empty", "Vaciar"), { confirm = false }
    ) { vm.emptyTrash() }
}

