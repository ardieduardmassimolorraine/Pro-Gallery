@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

// ---------------------------------------------------------------- Home

@Composable
fun HomeScreen(vm: GalleryVM) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val sel = remember { Sel() }
    val store = if (tab == 4) 1 else 0

    LaunchedEffect(tab) {
        sel.clear()
        if (tab != 4) vm.vaultUnlocked = false
    }

    val shown = remember(vm.all, vm.vault, tab, query, vm.sortBy, vm.sortDesc) {
        val base = when (tab) {
            0 -> vm.all
            1 -> vm.all.filter { !it.isVideo }
            2 -> vm.all.filter { it.isVideo }
            4 -> vm.vault
            else -> emptyList()
        }
        val q = query.trim()
        vm.sorted(if (q.isEmpty()) base else base.filter { it.name.contains(q, true) || File(it.dir).name.contains(q, true) })
    }

    BackHandler(enabled = searching && !sel.active) { searching = false; query = "" }
    BackHandler(enabled = sel.active) { sel.clear() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (sel.active) SelectionBar(vm, sel, shown, store)
            else HomeTopBar(vm, searching, query, { query = it }, { searching = it; if (!it) query = "" }, tab, shown)
        },
        bottomBar = { NavBar(tab) { tab = it } }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                3 -> AlbumsTab(vm, query) { vm.push(Screen.AlbumView(it.dir)) }
                4 -> {
                    if (vm.pinSet && !vm.vaultUnlocked) PinGate(vm)
                    else if (shown.isEmpty()) EmptyState("Tu bóveda está vacía.\nSelecciona archivos y toca el ojo tachado para ocultarlos.\nSe guardan en una carpeta oculta y nunca se borran solos.", Icons.Default.Lock)
                    else MediaBrowser(vm, shown, 1, sel)
                }
                else -> {
                    if (shown.isEmpty() && !vm.loading) EmptyState("No hay archivos para mostrar", Icons.Default.Image)
                    else MediaBrowser(vm, shown, 0, sel)
                }
            }
            if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun NavBar(tab: Int, onTab: (Int) -> Unit) {
    val tabs = listOf(
        "Todo" to Icons.Default.GridView,
        "Fotos" to Icons.Default.Image,
        "Videos" to Icons.Default.Videocam,
        "Álbumes" to Icons.Default.PhotoAlbum,
        "Bóveda" to Icons.Default.Lock
    )
    NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
        tabs.forEachIndexed { i, (label, icon) ->
            NavigationBarItem(
                selected = tab == i,
                onClick = { onTab(i) },
                icon = { Icon(icon, label) },
                label = { Text(label, fontSize = 11.sp) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedIconColor = Color.White,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@Composable
fun HomeTopBar(
    vm: GalleryVM, searching: Boolean, query: String,
    onQuery: (String) -> Unit, onSearching: (Boolean) -> Unit,
    tab: Int, shown: List<Media>
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(searching) {
        if (searching) try { focus.requestFocus() } catch (e: Exception) { }
    }
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        title = {
            if (searching) {
                TextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    placeholder = { Text("Buscar archivos o carpetas") },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
            } else {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black)) { append("PRO ") }
                        withStyle(SpanStyle(fontWeight = FontWeight.Light)) { append("GALLERY") }
                    },
                    letterSpacing = 2.sp
                )
            }
        },
        actions = {
            IconButton(onClick = { onSearching(!searching) }) {
                Icon(if (searching) Icons.Default.Close else Icons.Default.Search, "Buscar")
            }
            if (tab != 3) SortAction(vm)
            if (tab in 0..2 && !searching && shown.isNotEmpty()) {
                IconButton(onClick = { vm.push(Screen.Swipe(shown)) }) { Icon(Icons.Default.SwapHoriz, "Modo deslizar") }
            }
            if (!searching) IconButton(onClick = { vm.push(Screen.Settings) }) { Icon(Icons.Default.Settings, "Ajustes") }
        }
    )
}

// ---------------------------------------------------------------- Selección

/** store: 0 = galería, 1 = bóveda, 2 = papelera */
@Composable
fun SelectionBar(vm: GalleryVM, sel: Sel, shown: List<Media>, store: Int) {
    val ctx = LocalContext.current
    val chosen = shown.filter { it.path in sel.paths }
    val st = if (store == 2) Trash else Vault
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }

    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        navigationIcon = { IconButton(onClick = { sel.clear() }) { Icon(Icons.Default.Close, "Cancelar") } },
        title = { Text("${sel.paths.size} seleccionado(s)", fontSize = 18.sp) },
        actions = {
            if (store == 0) {
                IconButton(onClick = { shareMedia(ctx, chosen) }) { Icon(Icons.Default.Share, "Compartir") }
                IconButton(onClick = { vm.hide(chosen) { sel.clear() } }) { Icon(Icons.Default.VisibilityOff, "Ocultar") }
                IconButton(onClick = { vm.delete(chosen) { sel.clear() } }) { Icon(Icons.Default.Delete, "A la papelera") }
            } else {
                IconButton(onClick = { vm.restore(chosen, st) { sel.clear() } }) { Icon(Icons.Default.Restore, "Restaurar") }
                IconButton(onClick = { dialog = "delete" }) { Icon(Icons.Default.DeleteForever, "Eliminar definitivamente") }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Más") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Seleccionar todo") }, onClick = {
                        menu = false
                        sel.paths.clear()
                        sel.paths.addAll(shown.map { it.path })
                    })
                    if (store == 0) {
                        DropdownMenuItem(text = { Text("Mover a…") }, onClick = { menu = false; dialog = "move" })
                        DropdownMenuItem(text = { Text("Copiar a…") }, onClick = { menu = false; dialog = "copy" })
                    }
                }
            }
        }
    )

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

// ---------------------------------------------------------------- Cuadrícula

sealed interface Cell {
    data class Header(val text: String, val day: Long) : Cell
    data class Item(val m: Media, val index: Int) : Cell
}

private val dayFmt = SimpleDateFormat("EEEE, d 'de' MMMM yyyy", Locale("es"))

fun buildCells(media: List<Media>, headers: Boolean): List<Cell> {
    val out = ArrayList<Cell>(media.size + 64)
    val tz = TimeZone.getDefault()
    var lastDay = Long.MIN_VALUE
    media.forEachIndexed { i, m ->
        if (headers) {
            val day = (m.date + tz.getOffset(m.date)) / 86_400_000L
            if (day != lastDay) {
                out.add(Cell.Header(dayFmt.format(Date(m.date)).replaceFirstChar { it.uppercase() }, day))
                lastDay = day
            }
        }
        out.add(Cell.Item(m, i))
    }
    return out
}

/** store: 0 = galería, 1 = bóveda, 2 = papelera */
@Composable
fun MediaBrowser(vm: GalleryVM, media: List<Media>, store: Int, sel: Sel, modifier: Modifier = Modifier) {
    MediaGrid(
        media = media,
        columns = vm.columns,
        headers = vm.sortBy == 0,
        selected = sel.paths,
        onClick = { i ->
            val m = media[i]
            if (sel.active) sel.toggle(m.path) else vm.push(Screen.Viewer(media.toMutableStateList(), i, store))
        },
        onLong = { sel.toggle(it.path) },
        onColumns = { vm.updateColumns(it) },
        modifier = modifier
    )
}

@Composable
fun MediaGrid(
    media: List<Media>, columns: Int, headers: Boolean, selected: List<String>,
    onClick: (Int) -> Unit, onLong: (Media) -> Unit, onColumns: (Int) -> Unit, modifier: Modifier = Modifier
) {
    val cells = remember(media, headers) { buildCells(media, headers) }
    val cols by rememberUpdatedState(columns)
    val colsCb by rememberUpdatedState(onColumns)
    val selecting = selected.isNotEmpty()
    val state = rememberLazyGridState()

    Box(modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = state,
            columns = GridCells.Fixed(columns),
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    // pellizcar para cambiar el tamaño de las miniaturas
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var acc = 1f
                        do {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            if (ev.changes.size >= 2) {
                                acc *= ev.calculateZoom()
                                if (acc > 1.3f) { colsCb(cols - 1); acc = 1f }
                                else if (acc < 0.75f) { colsCb(cols + 1); acc = 1f }
                                ev.changes.forEach { it.consume() }
                            }
                        } while (ev.changes.any { it.pressed })
                    }
                },
            contentPadding = PaddingValues(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(
                cells,
                key = { c -> when (c) { is Cell.Header -> "h:" + c.day; is Cell.Item -> c.m.path } },
                span = { c -> if (c is Cell.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { c -> if (c is Cell.Header) 0 else 1 }
            ) { c ->
                when (c) {
                    is Cell.Header -> Text(
                        c.text,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    is Cell.Item -> Thumb(
                        c.m,
                        selected = c.m.path in selected,
                        selecting = selecting,
                        onClick = { onClick(c.index) },
                        onLong = { onLong(c.m) }
                    )
                }
            }
        }
        FastScroller(state, cells.size, Modifier.align(Alignment.CenterEnd))
    }
}

/** Barra de desplazamiento rápido: aparece al hacer scroll y se puede arrastrar. */
@Composable
fun FastScroller(state: LazyGridState, total: Int, modifier: Modifier = Modifier) {
    if (total < 40) return
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var heightPx by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(false) }
    val scrolling = state.isScrollInProgress
    val thumbPx = with(LocalDensity.current) { 52.dp.toPx() }

    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) visible = true else { delay(1300); visible = false }
    }
    val frac = state.firstVisibleItemIndex.toFloat() / (total - 1).coerceAtLeast(1)

    Box(
        modifier
            .fillMaxHeight()
            .width(30.dp)
            .onSizeChanged { heightPx = it.height }
            .then(
                if (visible) Modifier.pointerInput(total) {
                    detectVerticalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false }
                    ) { change, _ ->
                        change.consume()
                        val f = (change.position.y / size.height).coerceIn(0f, 1f)
                        scope.launch { state.scrollToItem((f * (total - 1)).roundToInt()) }
                    }
                } else Modifier
            )
    ) {
        if (visible) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, ((heightPx - thumbPx) * frac).roundToInt().coerceAtLeast(0)) }
                    .padding(end = 3.dp)
                    .width(if (dragging) 10.dp else 6.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
fun Thumb(m: Media, selected: Boolean, selecting: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val sc by animateFloatAsState(if (selected) 0.86f else 1f, label = "sel")
    Box(
        Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
    ) {
        AsyncImage(
            model = m.uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = sc
                scaleY = sc
                shape = RoundedCornerShape(10.dp)
                clip = sc < 1f
            }
        )
        if (m.isVideo) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(4.dp).clip(RoundedCornerShape(50))
                    .background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(14.dp), tint = Color.White)
                if (m.duration > 0) Text(fmtDuration(m.duration), color = Color.White, fontSize = 11.sp)
            }
        }
        if (selecting) {
            Icon(
                if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                null,
                tint = if (selected) primary else Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp)
            )
        }
    }
}

// ---------------------------------------------------------------- Álbumes

@Composable
fun AlbumsTab(vm: GalleryVM, query: String, onOpen: (Album) -> Unit) {
    val albums = remember(vm.all, vm.pinned, query) {
        vm.albums().filter { query.isBlank() || it.name.contains(query.trim(), true) }
    }
    if (albums.isEmpty()) {
        EmptyState("No hay álbumes", Icons.Default.PhotoAlbum)
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(albums, key = { it.dir }) { a ->
            AlbumCard(a, a.dir in vm.pinned, onClick = { onOpen(a) }, onLong = { vm.togglePin(a.dir) })
        }
    }
}

@Composable
fun AlbumCard(a: Album, pinned: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
    ) {
        AsyncImage(a.cover.uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)), startY = 150f)))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(a.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
            Text("${a.items.size} elementos", color = Color(0xFFCCCCCC), fontSize = 12.sp)
        }
        if (pinned) {
            Icon(Icons.Default.PushPin, "Fijado", Modifier.align(Alignment.TopEnd).padding(10.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun AlbumScreen(vm: GalleryVM, dir: String) {
    val sel = remember { Sel() }
    val shown = remember(vm.all, dir, vm.sortBy, vm.sortDesc) { vm.sorted(vm.all.filter { it.dir == dir }) }
    BackHandler(enabled = sel.active) { sel.clear() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (sel.active) SelectionBar(vm, sel, shown, 0)
            else TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = { IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.ArrowBack, "Atrás") } },
                title = { Text(File(dir).name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    SortAction(vm)
                    if (shown.isNotEmpty()) IconButton(onClick = { vm.push(Screen.Swipe(shown)) }) { Icon(Icons.Default.SwapHoriz, "Modo deslizar") }
                }
            )
        }
    ) { pad ->
        if (shown.isEmpty()) Box(Modifier.padding(pad)) { EmptyState("Este álbum está vacío", Icons.Default.PhotoAlbum) }
        else MediaBrowser(vm, shown, 0, sel, Modifier.padding(pad))
    }
}

// ---------------------------------------------------------------- Papelera

@Composable
fun TrashScreen(vm: GalleryVM) {
    val sel = remember { Sel() }
    val shown = remember(vm.trash, vm.sortBy, vm.sortDesc) { vm.sorted(vm.trash) }
    var confirmEmpty by remember { mutableStateOf(false) }
    BackHandler(enabled = sel.active) { sel.clear() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (sel.active) SelectionBar(vm, sel, shown, 2)
            else TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = { IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.ArrowBack, "Atrás") } },
                title = { Text("Papelera") },
                actions = { if (shown.isNotEmpty()) TextButton(onClick = { confirmEmpty = true }) { Text("Vaciar") } }
            )
        }
    ) { pad ->
        if (shown.isEmpty()) Box(Modifier.padding(pad)) { EmptyState("La papelera está vacía.\nLo que elimines se guarda aquí 30 días antes de borrarse.", Icons.Default.Delete) }
        else MediaBrowser(vm, shown, 2, sel, Modifier.padding(pad))
    }
    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text("¿Vaciar la papelera?") },
            text = { Text("Se borrarán para siempre ${shown.size} archivo(s).") },
            confirmButton = { TextButton(onClick = { confirmEmpty = false; vm.emptyTrash() }) { Text("Vaciar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("Cancelar") } }
        )
    }
}

// ---------------------------------------------------------------- Bóveda

@Composable
fun PinGate(vm: GalleryVM) {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Bóveda protegida", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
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
        Spacer(Modifier.height(8.dp))
        Button(onClick = { if (vm.checkPin(pin)) vm.vaultUnlocked = true else err = true }) { Text("Entrar") }
    }
}
