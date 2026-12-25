@file:OptIn(ExperimentalMaterial3Api::class)

package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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
const val TAB_COUNT = 5

fun countLabel(n: Int): String = "$n " + if (n == 1) tr("item", "elemento") else tr("items", "elementos")

private fun GalleryVM.swipeTab(direction: Int) { tab = (tab + direction).coerceIn(0, TAB_COUNT - 1) }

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
        if (tab != 4) vm.vaultUnlocked = false
    }

    val shown = vm.tabItems(tab)
    val folders = if (tab == 0 && vm.topFolders) remember(vm.albums, vm.opens) { vm.frequentAlbums() } else emptyList()
    val locked = tab == 4 && vm.pinSet && !vm.vaultUnlocked

    BackHandler(enabled = tab != 0 && !sel.active) { vm.tab = 0 }
    BackHandler(enabled = sel.active) { sel.clear() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (sel.active) SelectionHeader(sel, shown)
            else {
                val videos = remember(shown) { shown.count { it.isVideo } }
                val info = when (tab) {
                    2 -> "${vm.albums.size} " + tr("folders", "carpetas")
                    4 -> tr("Private and hidden", "Privado y oculto")
                    else -> if (videos == shown.size) "$videos videos" else "${shown.size - videos} " + tr("photos", "fotos") + " · $videos videos"
                }
                Header("Pro Gallery", tabName(tab) + " · " + info, brand = true) {
                    CircleBtn(Icons.Default.Search, tr("Search", "Buscar")) { vm.push(Screen.Search()) }
                    if (tab == 4) {
                        if (!locked) CircleBtn(Icons.Default.Add, tr("Add to vault", "Agregar a la bóveda")) { vm.push(Screen.VaultPick()) }
                    } else {
                        CircleBtn(Icons.Default.DashboardCustomize, tr("View", "Vista")) { options = true }
                    }
                    if (tab < 2 && shown.isNotEmpty()) CircleBtn(Icons.Default.AutoAwesomeMotion, tr("Organize", "Organizar")) { vm.push(Screen.Organize(shown)) }
                    CircleBtn(Icons.Default.Settings, tr("Settings", "Ajustes")) { vm.push(Screen.Settings) }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    tab == 2 -> AlbumsTab(vm)
                    locked -> Box(Modifier.fillMaxSize().swipeTabs(vm)) { PinGate(vm) }
                    shown.isEmpty() && !vm.loading -> Box(Modifier.fillMaxSize().swipeTabs(vm)) {
                        when (tab) {
                            3 -> EmptyState(tr("No favorites yet.\nTap the heart on a photo or video.", "Aún no tienes favoritos.\nToca el corazón en una foto o video."), TABS[tab].icon)
                            4 -> EmptyState(
                                tr("Your vault is empty.\nHidden photos and videos disappear from the gallery and live here.", "Tu bóveda está vacía.\nLo que ocultes sale de la galería y se guarda aquí."),
                                TABS[tab].icon, tr("Add photos and videos", "Agregar fotos y videos")
                            ) { vm.push(Screen.VaultPick()) }
                            else -> EmptyState(tr("Nothing to show yet", "No hay archivos para mostrar"), TABS[tab].icon)
                        }
                    }
                    else -> key(tab) {
                        MediaBrowser(
                            vm, "home$tab", shown, if (tab == 4) 1 else 0, sel,
                            Modifier.fillMaxSize().padding(horizontal = 4.dp),
                            folders = folders,
                            bottom = 110.dp,
                            mode = if (tab == 1) MODE_BIG else vm.viewMode,
                            onSwipe = { vm.swipeTab(it) }
                        )
                    }
                }
                if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background)))
        )
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) {
            if (sel.active) SelectionActions(vm, sel, shown, if (tab == 4) 1 else 0) else NavPill(tab) { vm.tab = it }
        }
    }
    if (options) ViewSheet(vm, tab) { options = false }
}

@Composable
fun Header(title: String, subtitle: String, back: (() -> Unit)? = null, brand: Boolean = false, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) {
            IconButton(onClick = back, modifier = Modifier.padding(end = 4.dp).size(36.dp)) { Icon(Icons.Default.ArrowBack, tr("Back", "Atrás")) }
        }
        Column(Modifier.weight(1f)) {
            Text(
                title, fontSize = if (brand) 23.sp else 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, letterSpacing = (-0.5).sp, style = if (brand) neonText() else LocalTextStyle.current
            )
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

@Composable
private fun NavPill(tab: Int, onTab: (Int) -> Unit) {
    Row(
        Modifier.neon(CircleShape, 1.2.dp, 18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(6.dp).animateContentSize(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TABS.forEachIndexed { i, t ->
            val on = tab == i
            Row(
                Modifier.height(46.dp).clip(CircleShape)
                    .then(if (on) Modifier.background(Accent) else Modifier)
                    .clickable { onTab(i) }
                    .padding(horizontal = if (on) 16.dp else 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(t.icon, t.title, Modifier.size(23.dp), tint = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                if (on) Text(t.title, Modifier.padding(start = 7.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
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
                    SheetLabel(tr("Videos per row", "Videos por fila"))
                    NumberChips(1..3, vm.videoColumns) { vm.updateVideoColumns(it) }
                    Hint(tr("You can also pinch with two fingers.", "También puedes pellizcar con dos dedos."))
                }
                2 -> {
                    SheetLabel(tr("Albums per row", "Álbumes por fila"))
                    NumberChips(2..5, vm.albumColumns) { vm.updateAlbumColumns(it) }
                    Hint(tr("You can also pinch with two fingers.", "También puedes pellizcar con dos dedos."))
                }
                else -> {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Option(tr("Grid", "Cuadrícula"), tr("Equal squares", "Cuadros iguales"), Icons.Default.GridView, vm.viewMode == MODE_GRID, Modifier.weight(1f)) { vm.updateViewMode(MODE_GRID) }
                        Option(tr("Mosaic", "Mosaico"), tr("Keeps photo shape", "Respeta la forma"), Icons.Default.Dashboard, vm.viewMode == MODE_MOSAIC, Modifier.weight(1f)) { vm.updateViewMode(MODE_MOSAIC) }
                        Option(tr("List", "Lista"), tr("Name and size", "Nombre y peso"), Icons.Default.ViewList, vm.viewMode == MODE_LIST, Modifier.weight(1f)) { vm.updateViewMode(MODE_LIST) }
                    }
                    if (vm.viewMode != MODE_LIST) {
                        SheetLabel(tr("Columns", "Columnas"))
                        NumberChips(2..6, vm.columns) { vm.updateColumns(it) }
                    }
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

@Composable
private fun Option(label: String, detail: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp))
            .then(if (on) Modifier.background(Accent) else Modifier.background(Color(0x14FFFFFF)))
            .clickable { onClick() }.padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = Color.White)
        Text(label, Modifier.padding(top = 6.dp), fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(detail, fontSize = 10.sp, color = Color(0xCCFFFFFF), maxLines = 1)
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
    Row(
        Modifier.fillMaxWidth().neon(RoundedCornerShape(26.dp), 1.2.dp, 18.dp).clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        if (store == 0) {
            Action(Icons.Default.Share, tr("Share", "Enviar")) { shareMedia(ctx, chosen) }
            Action(Icons.Default.Favorite, tr("Favorite", "Favorito")) { vm.toggleFavorite(chosen.map { it.path }); sel.clear() }
            Action(Icons.Default.DriveFileMove, tr("Move", "Mover")) { dialog = "move" }
            Action(Icons.Default.ContentCopy, tr("Copy", "Copiar")) { dialog = "copy" }
            Action(Icons.Default.VisibilityOff, tr("Hide", "Ocultar")) { vm.hide(chosen) { sel.clear() } }
            Action(Icons.Default.Delete, tr("Delete", "Eliminar")) { vm.delete(chosen) { sel.clear() } }
        } else {
            Action(Icons.Default.Restore, tr("Restore", "Restaurar")) { vm.restore(chosen, st) { sel.clear() } }
            Action(Icons.Default.DeleteForever, tr("Delete forever", "Borrar ya")) { dialog = "delete" }
        }
    }
    when (dialog) {
        "delete" -> ConfirmDialog(
            tr("Delete ${chosen.size} file(s) forever?", "¿Eliminar ${chosen.size} archivo(s) para siempre?"),
            tr("This cannot be undone.", "Esta acción no se puede deshacer."),
            tr("Delete", "Eliminar"), { dialog = "" }
        ) { vm.deleteForever(chosen, st) { sel.clear() } }
        "move" -> AlbumPickerDialog(vm, tr("Move to…", "Mover a…"), { dialog = "" }) { dir -> dialog = ""; vm.move(chosen, dir) { sel.clear() } }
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

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { onClick() }.padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, Modifier.size(23.dp))
        Text(label, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp), maxLines = 1)
    }
}

// ---------------------------------------------------------------- Álbumes

@Composable
fun AlbumsTab(vm: GalleryVM) {
    var menu by remember { mutableStateOf<Album?>(null) }
    if (vm.albums.isEmpty()) {
        Box(Modifier.fillMaxSize().swipeTabs(vm)) { EmptyState(tr("No albums yet", "No hay álbumes"), Icons.Default.Folder) }
        return
    }
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val albums = vm.albums
    val pinned = vm.pinned
    val columns = vm.albumColumns
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { AlbumGrid(it) },
        update = { g ->
            g.onOpen = { vm.openAlbum(it.dir) }
            g.onLong = { menu = it }
            g.onColumns = { vm.updateAlbumColumns(it) }
            g.onSwipe = { vm.swipeTab(it) }
            val first = g.tag == null
            g.show(albums, pinned, columns, accent)
            if (first) { g.tag = "shown"; g.restore(vm.scroll["albums"] ?: 0) }
        },
        onRelease = { vm.scroll["albums"] = it.firstVisible() }
    )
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
                MenuRow(Icons.Default.PushPin, if (pinned) tr("Unpin", "Quitar de fijados") else tr("Pin to the top", "Fijar arriba")) { vm.togglePin(album.dir); onDismiss() }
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
                .neon(CircleShape, 1.5.dp, 20.dp)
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
    mode: Int = vm.viewMode, extra: @Composable RowScope.() -> Unit
) {
    val sel = remember { Sel() }
    BackHandler(enabled = sel.active) { sel.clear() }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (sel.active) SelectionHeader(sel, shown)
            else Header(title, countLabel(shown.size), back = { vm.pop() }, actions = extra)
            if (shown.isEmpty()) EmptyState(empty, Icons.Default.PhotoLibrary)
            else MediaBrowser(vm, id, shown, store, sel, Modifier.fillMaxSize().padding(horizontal = 4.dp), bottom = 110.dp, mode = mode)
        }
        if (sel.active) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) {
            SelectionActions(vm, sel, shown, store)
        }
    }
}

@Composable
fun AlbumScreen(vm: GalleryVM, dir: String) {
    val shown = remember(vm.all, dir, vm.sortBy, vm.sortDesc) { vm.sorted(vm.all.filter { it.dir == dir }) }
    var options by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val videosOnly = remember(shown) { shown.isNotEmpty() && shown.all { it.isVideo } }
    ListScreen(
        vm, File(dir).name, "album:$dir", shown, 0, tr("This album is empty", "Este álbum está vacío"),
        mode = if (videosOnly && vm.viewMode != MODE_LIST) MODE_BIG else vm.viewMode
    ) {
        CircleBtn(Icons.Default.DashboardCustomize, tr("View", "Vista")) { options = true }
        if (shown.isNotEmpty()) CircleBtn(Icons.Default.AutoAwesomeMotion, tr("Organize", "Organizar")) { vm.push(Screen.Organize(shown)) }
        CircleBtn(Icons.Default.MoreVert, tr("Folder options", "Opciones de la carpeta")) { menu = true }
    }
    if (options) ViewSheet(vm, if (videosOnly && vm.viewMode != MODE_LIST) 1 else -1) { options = false }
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

@Composable
fun PinGate(vm: GalleryVM) {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(tr("Protected vault", "Bóveda protegida"), Modifier.padding(16.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = pin,
            onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8); err = false },
            label = { Text("PIN") },
            singleLine = true,
            isError = err,
            supportingText = { if (err) Text(tr("Wrong PIN", "PIN incorrecto")) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        )
        Button(onClick = { if (vm.checkPin(pin)) vm.vaultUnlocked = true else err = true }) { Text(tr("Unlock", "Entrar")) }
    }
}
