@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Calendar

private fun buildMemories(all: List<Media>, favorites: Set<String>): List<Memory> {
    val out = ArrayList<Memory>()
    val now = Calendar.getInstance()
    val cal = Calendar.getInstance()
    val past = all.filter {
        cal.timeInMillis = it.date
        cal.get(Calendar.MONTH) == now.get(Calendar.MONTH) && cal.get(Calendar.YEAR) < now.get(Calendar.YEAR)
    }
    past.groupBy { cal.timeInMillis = it.date; cal.get(Calendar.YEAR) }.toSortedMap(reverseOrder()).forEach { (y, l) ->
        val n = now.get(Calendar.YEAR) - y
        out.add(Memory(if (n == 1) "Hace 1 año" else "Hace $n años", l))
    }
    val week = all.filter { it.date > now.timeInMillis - 7 * 86_400_000L }
    if (week.isNotEmpty()) out.add(Memory("Esta semana", week.sortedByDescending { it.date }))
    val fav = all.filter { it.path in favorites }
    if (fav.isNotEmpty()) out.add(Memory("Tus favoritas", fav))
    val vids = all.filter { it.isVideo }
    if (vids.isNotEmpty()) out.add(Memory("Tus videos", vids.sortedByDescending { it.date }))
    all.groupBy { it.dir }.values.sortedByDescending { it.size }.take(4).forEach {
        out.add(Memory(File(it.first().dir).name, it.sortedByDescending { m -> m.date }))
    }
    return out
}

private val TABS = listOf(
    "Galería" to Icons.Default.PhotoLibrary,
    "Videos" to Icons.Default.PlayCircle,
    "Álbumes" to Icons.Default.Folder,
    "Favoritos" to Icons.Default.Favorite,
    "Bóveda" to Icons.Default.Lock
)

@Composable
fun HomeScreen(vm: GalleryVM) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val sel = remember { Sel() }
    var options by remember { mutableStateOf(false) }

    LaunchedEffect(tab) {
        sel.clear()
        if (tab != 4) vm.vaultUnlocked = false
    }

    val shown = remember(vm.all, vm.vault, vm.favorites, tab, vm.sortBy, vm.sortDesc) {
        vm.sorted(
            when (tab) {
                0 -> vm.all
                1 -> vm.all.filter { it.isVideo }
                3 -> vm.all.filter { it.path in vm.favorites }
                4 -> vm.vault
                else -> emptyList()
            }
        )
    }
    val memories = remember(vm.all, vm.favorites) { buildMemories(vm.all, vm.favorites) }

    BackHandler(enabled = tab != 0 && !sel.active) { tab = 0 }
    BackHandler(enabled = sel.active) { sel.clear() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (sel.active) SelectionHeader(sel, shown)
            else {
                val videos = shown.count { it.isVideo }
                val subtitle = when (tab) {
                    2 -> "${vm.albums().size} carpetas"
                    4 -> "Privado y oculto"
                    else -> if (videos == shown.size) "$videos videos" else "${shown.size - videos} fotos · $videos videos"
                }
                Header(TABS[tab].first, subtitle) {
                    CircleBtn(Icons.Default.Search, "Buscar") { vm.push(Screen.Search) }
                    if (tab != 2) CircleBtn(Icons.Default.DashboardCustomize, "Vista") { options = true }
                    if (tab < 2 && shown.isNotEmpty()) CircleBtn(Icons.Default.AutoAwesomeMotion, "Organizar") { vm.push(Screen.Organize(shown)) }
                    CircleBtn(Icons.Default.Settings, "Ajustes") { vm.push(Screen.Settings) }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    tab == 2 -> AlbumsTab(vm) { vm.push(Screen.AlbumView(it.dir)) }
                    tab == 4 && vm.pinSet && !vm.vaultUnlocked -> PinGate(vm)
                    shown.isEmpty() && !vm.loading -> EmptyState(
                        when (tab) {
                            3 -> "Aún no tienes favoritos.\nToca el corazón en una foto."
                            4 -> "Tu bóveda está vacía.\nLo que ocultes se guarda aquí."
                            else -> "No hay archivos para mostrar"
                        },
                        TABS[tab].second
                    )
                    else -> key(tab) {
                        MediaBrowser(
                            vm, "home$tab", shown, if (tab == 4) 1 else 0, sel,
                            Modifier.fillMaxSize().padding(horizontal = 4.dp),
                            memories = if (tab == 0 && vm.sortBy == 0 && vm.sortDesc) memories else emptyList(),
                            bottom = 110.dp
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
            if (sel.active) SelectionActions(vm, sel, shown, if (tab == 4) 1 else 0) else NavPill(tab) { tab = it }
        }
    }
    if (options) ViewSheet(vm) { options = false }
}

@Composable
fun Header(title: String, subtitle: String, back: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) {
            IconButton(onClick = back, modifier = Modifier.padding(end = 4.dp).size(36.dp)) { Icon(Icons.Default.ArrowBack, "Atrás") }
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = (-0.5).sp)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        actions()
    }
}

@Composable
private fun NavPill(tab: Int, onTab: (Int) -> Unit) {
    Row(
        Modifier.shadow(18.dp, CircleShape).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, Color(0x1AFFFFFF), CircleShape).padding(6.dp).animateContentSize(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TABS.forEachIndexed { i, (label, icon) ->
            val on = tab == i
            Row(
                Modifier.height(46.dp).clip(CircleShape)
                    .then(if (on) Modifier.background(Accent) else Modifier)
                    .clickable { onTab(i) }
                    .padding(horizontal = if (on) 16.dp else 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, label, Modifier.size(23.dp), tint = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                if (on) Text(label, Modifier.padding(start = 7.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
fun ViewSheet(vm: GalleryVM, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 36.dp)) {
            Text("Vista", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Cuadrícula" to Icons.Default.GridView, "Mosaico" to Icons.Default.Dashboard, "Lista" to Icons.Default.ViewList)
                    .forEachIndexed { i, (label, icon) -> Option(label, icon, vm.viewMode == i, Modifier.weight(1f)) { vm.updateViewMode(i) } }
            }
            if (vm.viewMode != MODE_LIST) {
                Text("Columnas", Modifier.padding(top = 18.dp, bottom = 8.dp), fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (2..6).forEach { n -> FilterChip(selected = vm.columns == n, onClick = { vm.updateColumns(n) }, label = { Text("$n") }) }
                }
            }
            Text("Ordenar por", Modifier.padding(top = 14.dp, bottom = 8.dp), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Fecha", "Nombre", "Tamaño").forEachIndexed { i, l ->
                    FilterChip(selected = vm.sortBy == i, onClick = { vm.updateSort(i, vm.sortDesc) }, label = { Text(l) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = vm.sortDesc, onClick = { vm.updateSort(vm.sortBy, true) }, label = { Text("Nuevo / grande / Z-A") })
                FilterChip(selected = !vm.sortDesc, onClick = { vm.updateSort(vm.sortBy, false) }, label = { Text("Al revés") })
            }
        }
    }
}

@Composable
private fun Option(label: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp))
            .then(if (on) Modifier.background(Accent) else Modifier.background(Color(0x14FFFFFF)))
            .clickable { onClick() }.padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = Color.White)
        Text(label, Modifier.padding(top = 6.dp), fontSize = 12.sp, color = Color.White)
    }
}

// ---------------------------------------------------------------- Selección

@Composable
fun SelectionHeader(sel: Sel, shown: List<Media>) {
    val size = shown.filter { it.path in sel.paths }.sumOf { it.size }
    Header("${sel.paths.size} elegidas", fmtSize(size) + " · desliza para elegir más") {
        CircleBtn(Icons.Default.SelectAll, "Seleccionar todo") { sel.paths.clear(); sel.paths.addAll(shown.map { it.path }) }
        CircleBtn(Icons.Default.Close, "Cancelar") { sel.clear() }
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
        Modifier.fillMaxWidth().shadow(18.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        if (store == 0) {
            Action(Icons.Default.Share, "Enviar") { shareMedia(ctx, chosen) }
            Action(Icons.Default.Favorite, "Favorito") { vm.toggleFavorite(chosen.map { it.path }); sel.clear() }
            Action(Icons.Default.DriveFileMove, "Mover") { dialog = "move" }
            Action(Icons.Default.ContentCopy, "Copiar") { dialog = "copy" }
            Action(Icons.Default.VisibilityOff, "Ocultar") { vm.hide(chosen) { sel.clear() } }
            Action(Icons.Default.Delete, "Eliminar") { vm.delete(chosen) { sel.clear() } }
        } else {
            Action(Icons.Default.Restore, "Restaurar") { vm.restore(chosen, st) { sel.clear() } }
            Action(Icons.Default.DeleteForever, "Borrar ya") { dialog = "delete" }
        }
    }
    when (dialog) {
        "delete" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("¿Eliminar ${chosen.size} archivo(s) para siempre?") },
            text = { Text("Esta acción no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = { dialog = ""; vm.deleteForever(chosen, st) { sel.clear() } }) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Cancelar") } }
        )
        "move" -> AlbumPickerDialog(vm, "Mover a…", { dialog = "" }) { dir -> dialog = ""; vm.move(chosen, dir) { sel.clear() } }
        "copy" -> AlbumPickerDialog(vm, "Copiar a…", { dialog = "" }) { dir -> dialog = ""; vm.copy(chosen, dir) { sel.clear() } }
    }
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
fun AlbumsTab(vm: GalleryVM, onOpen: (Album) -> Unit) {
    val albums = remember(vm.all, vm.pinned) { vm.albums() }
    if (albums.isEmpty()) {
        EmptyState("No hay álbumes", Icons.Default.Folder)
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 110.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(albums, key = { it.dir }) { a ->
            Column(Modifier.combinedClickable(onClick = { onOpen(a) }, onLongClick = { vm.togglePin(a.dir) })) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(26.dp))) {
                    Photo(a.cover, Modifier.fillMaxSize())
                    if (a.dir in vm.pinned) {
                        Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(30.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.PushPin, "Fijado", Modifier.size(16.dp), tint = Color.White)
                        }
                    }
                }
                Text(a.name, Modifier.padding(top = 8.dp, start = 4.dp), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${a.items.size} elementos", Modifier.padding(start = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ListScreen(vm: GalleryVM, title: String, id: String, shown: List<Media>, store: Int, empty: String, extra: @Composable RowScope.() -> Unit) {
    val sel = remember { Sel() }
    BackHandler(enabled = sel.active) { sel.clear() }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (sel.active) SelectionHeader(sel, shown)
            else Header(title, "${shown.size} elementos", back = { vm.pop() }, actions = extra)
            if (shown.isEmpty()) EmptyState(empty, Icons.Default.PhotoLibrary)
            else MediaBrowser(vm, id, shown, store, sel, Modifier.fillMaxSize().padding(horizontal = 4.dp), bottom = 110.dp)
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
    ListScreen(vm, File(dir).name, "album:$dir", shown, 0, "Este álbum está vacío") {
        CircleBtn(Icons.Default.PushPin, "Fijar álbum", if (dir in vm.pinned) MaterialTheme.colorScheme.primary else Color.Unspecified) { vm.togglePin(dir) }
        CircleBtn(Icons.Default.DashboardCustomize, "Vista") { options = true }
        if (shown.isNotEmpty()) CircleBtn(Icons.Default.AutoAwesomeMotion, "Organizar") { vm.push(Screen.Organize(shown)) }
    }
    if (options) ViewSheet(vm) { options = false }
}

@Composable
fun TrashScreen(vm: GalleryVM) {
    val shown = remember(vm.trash, vm.sortBy, vm.sortDesc) { vm.sorted(vm.trash) }
    var confirm by remember { mutableStateOf(false) }
    ListScreen(vm, "Papelera", "trash", shown, 2, "La papelera está vacía.\nLo que elimines se guarda 30 días.") {
        if (shown.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("Vaciar") }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("¿Vaciar la papelera?") },
            text = { Text("Se borrarán para siempre ${shown.size} archivo(s).") },
            confirmButton = { TextButton(onClick = { confirm = false; vm.emptyTrash() }) { Text("Vaciar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
fun PinGate(vm: GalleryVM) {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Bóveda protegida", Modifier.padding(16.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = pin,
            onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8); err = false },
            label = { Text("PIN") },
            singleLine = true,
            isError = err,
            supportingText = { if (err) Text("PIN incorrecto") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        )
        Button(onClick = { if (vm.checkPin(pin)) vm.vaultUnlocked = true else err = true }) { Text("Entrar") }
    }
}
