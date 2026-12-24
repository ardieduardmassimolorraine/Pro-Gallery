@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.progallery.app

import android.app.WallpaperManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.ui.platform.LocalConfiguration
import android.content.ComponentName
import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

@Composable
fun ViewerScreen(vm: GalleryVM, list: SnapshotStateList<Media>, startIndex: Int, store: Int) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    val view = LocalView.current

    if (list.isEmpty()) {
        LaunchedEffect(Unit) { vm.pop() }
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }

    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, list.size - 1)) { list.size }
    var photoChrome by remember { mutableStateOf(true) }
    var videoChrome by remember { mutableStateOf(false) }
    var interaction by remember { mutableStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var fill by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    var controller by remember { mutableStateOf<Player?>(null) }
    val m = list.getOrNull(pager.currentPage) ?: list.last()
    val chrome = if (m.isVideo) videoChrome else photoChrome
    val playback = rememberPlayback(controller)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    // el video usa toda la pantalla, también el hueco de la cámara al girar
    DisposableEffect(Unit) {
        val w = activity?.window
        val before = w?.attributes?.layoutInDisplayCutoutMode ?: 0
        w?.let { val lp = it.attributes; lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES; it.attributes = lp }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            w?.let { val lp = it.attributes; lp.layoutInDisplayCutoutMode = before; it.attributes = lp }
        }
    }
    // los controles del video se esconden solos mientras se reproduce
    LaunchedEffect(videoChrome, playback.playing, playback.dragging, interaction) {
        if (videoChrome && playback.playing && !playback.dragging) {
            kotlinx.coroutines.delay(3500)
            videoChrome = false
        }
    }
    LaunchedEffect(pager.currentPage) { videoChrome = false; locked = false; fill = false }
    LaunchedEffect(m.isVideo) { if (!m.isVideo) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }

    // ---- reproductor en servicio (sigue con la pantalla apagada) ----
    DisposableEffect(Unit) {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            try { controller = future.get() } catch (e: Exception) { }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            controller?.let { it.stop(); it.clearMediaItems() }
            controller = null
            MediaController.releaseFuture(future)
            vm.pipEligible = false
            activity?.window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
                WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    DisposableEffect(controller) {
        val c = controller
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { vm.pipEligible = isPlaying }
        }
        c?.addListener(l)
        onDispose { c?.removeListener(l) }
    }

    LaunchedEffect(pager.currentPage, controller, list.size) {
        zoomed = false
        val c = controller ?: return@LaunchedEffect
        if (m.isVideo) {
            val id = m.uri.toString()
            if (c.currentMediaItem?.mediaId != id) {
                c.setMediaItem(
                    MediaItem.Builder().setMediaId(id).setUri(m.uri)
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(m.name).build()).build()
                )
                c.prepare()
                c.playWhenReady = true
            }
        } else if (c.mediaItemCount > 0) {
            c.stop()
            c.clearMediaItems()
        }
    }

    DisposableEffect(controller) {
        vm.onBackground = { controller?.pause() }
        onDispose { vm.onBackground = null }
    }

    var slideshow by remember { mutableStateOf(false) }
    LaunchedEffect(slideshow, pager.currentPage) {
        if (slideshow) {
            kotlinx.coroutines.delay(3000)
            if (pager.currentPage < list.size - 1) pager.animateScrollToPage(pager.currentPage + 1) else slideshow = false
        }
    }

    LaunchedEffect(chrome, m.isVideo, landscape) {
        val w = activity?.window ?: return@LaunchedEffect
        val c = WindowCompat.getInsetsController(w, view)
        if (chrome) {
            c.show(WindowInsetsCompat.Type.systemBars())
        } else {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    BackHandler { if (locked) locked = false else if (panel) panel = false else vm.pop() }

    val st = if (store == 2) Trash else Vault
    var more by remember { mutableStateOf(false) }
    val fav = m.path in vm.favorites
    val actions: List<Act> = if (store != 0) {
        listOf(
            Act(Icons.Default.Restore, tr("Restore", "Restaurar")) { vm.restore(listOf(m), st) { n -> if (n > 0) list.remove(m) } },
            Act(Icons.Default.Delete, tr("Delete", "Eliminar")) { dialog = "delete" }
        )
    } else listOf(
        Act(Icons.Default.Share, tr("Share", "Enviar")) { shareMedia(ctx, listOf(m)) },
        Act(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, tr("Favorite", "Favorito")) { vm.toggleFavorite(listOf(m.path)) },
        Act(Icons.Default.Edit, tr("Edit", "Editar")) {
            if (m.isVideo) openExternal(ctx, m, Intent.ACTION_EDIT, tr("Edit with", "Editar con")) else vm.push(Screen.Editor(m))
        },
        Act(Icons.Default.Delete, tr("Delete", "Eliminar")) { vm.delete(listOf(m)) { n -> if (n > 0) list.remove(m) } },
        Act(Icons.Default.MoreHoriz, tr("More", "Más")) { more = true }
    )
    val extras: List<Act> = buildList {
        if (!m.isVideo) add(Act(Icons.Default.Wallpaper, tr("Wallpaper", "Fondo")) { dialog = "wall" })
        add(Act(Icons.Default.Folder, tr("Sort into", "Guardar en")) { panel = true })
        add(Act(Icons.Default.VisibilityOff, tr("Hide", "Ocultar")) { vm.hide(listOf(m)) { n -> if (n > 0) list.remove(m) } })
        add(Act(Icons.Default.Slideshow, tr("Slideshow", "Presentación")) { slideshow = true; photoChrome = false; videoChrome = false })
        add(Act(Icons.Default.DriveFileMove, tr("Move to", "Mover a")) { dialog = "move" })
        add(Act(Icons.Default.ContentCopy, tr("Copy to", "Copiar a")) { dialog = "copy" })
        add(Act(Icons.Default.Save, tr("Duplicate", "Duplicar")) { vm.saveCopy(m) })
        if (!m.isVideo) {
            add(Act(Icons.Default.PhotoSizeSelectLarge, tr("Resize", "Tamaño")) { dialog = "resize" })
            add(Act(Icons.Default.PushPin, tr("Set as", "Establecer")) { openExternal(ctx, m, Intent.ACTION_ATTACH_DATA, tr("Set as", "Establecer como")) })
        }
        add(Act(Icons.Default.OpenInNew, tr("Open with", "Abrir con")) { openExternal(ctx, m, Intent.ACTION_VIEW, tr("Open with", "Abrir con")) })
        add(Act(Icons.Default.DriveFileRenameOutline, tr("Rename", "Renombrar")) { dialog = "rename" })
        add(Act(Icons.Default.Info, tr("Details", "Detalles")) { dialog = "info" })
    }

    if (more) ModalBottomSheet(onDismissRequest = { more = false }, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        LazyVerticalGrid(columns = GridCells.Fixed(4), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp)) {
            gridItems(extras) { a -> ActionButton(Act(a.icon, a.label) { more = false; a.onClick() }) }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed && !locked,
            modifier = Modifier.fillMaxSize(),
            key = { idx -> list.getOrNull(idx)?.path ?: idx.toString() }
        ) { page ->
            val pm = list.getOrNull(page)
            if (pm != null) {
                if (pm.isVideo) {
                    VideoPage(
                        pm, active = page == pager.currentPage, controller = controller, locked = locked, fill = fill,
                        onFill = { fill = it }, onTap = { if (slideshow) slideshow = false; videoChrome = !videoChrome }
                    )
                } else {
                    ZoomableImage(pm, onZoom = { if (page == pager.currentPage) zoomed = it }, onTap = { if (slideshow) slideshow = false; photoChrome = !photoChrome }, onDismiss = { vm.pop() })
                }
            }
        }

        val controls = chrome && !vm.inPip && !locked

        AnimatedVisibility(
            visible = controls,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.ArrowBack, tr("Back", "Atrás"), tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(m.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                    Text(
                        SimpleDateFormat(if (Lang.es) "d MMM yyyy · HH:mm" else "MMM d, yyyy · HH:mm", Lang.locale).format(Date(m.date)) +
                            "  ·  ${pager.currentPage + 1}/${list.size}",
                        color = Color(0xFFBBBBBB), fontSize = 12.sp, maxLines = 1
                    )
                }
                if (m.isVideo) {
                    IconButton(onClick = {
                        activity?.requestedOrientation =
                            if (landscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        interaction++
                    }) { Icon(Icons.Default.ScreenRotation, tr("Rotate", "Girar"), tint = Color.White) }
                    IconButton(onClick = { (activity as? MainActivity)?.enterPip() }) {
                        Icon(Icons.Default.PictureInPictureAlt, tr("Mini player", "Mini pantalla"), tint = Color.White)
                    }
                }
                IconButton(onClick = { dialog = "info" }) { Icon(Icons.Default.Info, tr("Info", "Información"), tint = Color.White) }
            }
        }

        AnimatedVisibility(visible = controls && m.isVideo, modifier = Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
            CenterControls(controller, playback, { interaction++ })
        }

        AnimatedVisibility(
            visible = controls,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000))))
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(top = 16.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (m.isVideo) {
                    SeekBar(controller, playback) { interaction++ }
                    val tools: @Composable () -> Unit = {
                        VideoTools(controller, playback, fill, { fill = !fill }, { locked = true; videoChrome = false }) { interaction++ }
                    }
                    if (landscape) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        tools()
                        Row { actions.forEach { ActionButton(it) } }
                    } else {
                        tools()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { actions.forEach { ActionButton(it) } }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { actions.forEach { ActionButton(it) } }
                }
            }
        }

        if (locked && videoChrome && !vm.inPip) {
            Button(
                onClick = { locked = false },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp).neon(CircleShape)
            ) {
                Icon(Icons.Default.LockOpen, null)
                Text(tr("Unlock", "Desbloquear"), Modifier.padding(start = 8.dp))
            }
        }

        AnimatedVisibility(
            visible = panel && !vm.inPip,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it },
            exit = slideOutHorizontally { it }
        ) {
            QuickSortPanel(
                vm,
                onPick = { dir -> vm.move(listOf(m), dir) { n -> if (n > 0) list.remove(m) } },
                onNew = { dialog = "newfolder" },
                onClose = { panel = false }
            )
        }
    }

    when (dialog) {
        "delete" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(tr("Delete forever?", "¿Eliminar para siempre?")) },
            text = { Text(tr("This cannot be undone: ${m.name}", "No se puede deshacer: ${m.name}")) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = ""
                    vm.deleteForever(listOf(m), st) { n -> if (n > 0) list.remove(m) }
                }) { Text(tr("Delete", "Eliminar"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text(tr("Cancel", "Cancelar")) } }
        )
        "rename" -> TextInputDialog(tr("Rename", "Renombrar"), m.name.substringBeforeLast('.'), tr("Save", "Guardar"), { dialog = "" }) { name ->
            dialog = ""
            vm.rename(m, name) { nm ->
                if (nm != null) {
                    val i = list.indexOf(m)
                    if (i >= 0) list[i] = nm
                }
            }
        }
        "newfolder" -> TextInputDialog(tr("New folder", "Nueva carpeta"), "", tr("Create and move", "Crear y mover"), { dialog = "" }) { name ->
            dialog = ""
            vm.move(listOf(m), vm.folderPath(name)) { n -> if (n > 0) list.remove(m) }
        }
        "move" -> AlbumPickerDialog(vm, tr("Move to…", "Mover a…"), { dialog = "" }) { dir ->
            dialog = ""
            vm.move(listOf(m), dir) { n -> if (n > 0) list.remove(m) }
        }
        "copy" -> AlbumPickerDialog(vm, tr("Copy to…", "Copiar a…"), { dialog = "" }) { dir ->
            dialog = ""
            vm.copy(listOf(m), dir)
        }
        "resize" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(tr("Resize", "Cambiar tamaño")) },
            text = {
                Column {
                    Text(tr("A copy is saved; the original is not touched.", "Se guarda una copia; el original no se toca."), fontSize = 13.sp)
                    listOf(75, 50, 25).forEach { p ->
                        TextButton(onClick = { dialog = ""; vm.resize(m, p) }) { Text("$p% " + tr("of the original size", "del tamaño original")) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text(tr("Cancel", "Cancelar")) } }
        )
        "wall" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(tr("Set as wallpaper", "Poner como fondo")) },
            text = {
                Column {
                    TextButton(onClick = { dialog = ""; vm.wallpaper(m, WallpaperManager.FLAG_SYSTEM) }) { Text(tr("Home screen", "Pantalla de inicio")) }
                    TextButton(onClick = { dialog = ""; vm.wallpaper(m, WallpaperManager.FLAG_LOCK) }) { Text(tr("Lock screen", "Pantalla de bloqueo")) }
                    TextButton(onClick = { dialog = ""; vm.wallpaper(m, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK) }) { Text(tr("Both", "Ambas")) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text(tr("Cancel", "Cancelar")) } }
        )
        "info" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(tr("Details", "Detalles")) },
            text = {
                Column {
                    Text(tr("Name: ", "Nombre: ") + m.name, fontSize = 14.sp)
                    Text(tr("Type: ", "Tipo: ") + m.mime, fontSize = 14.sp)
                    Text(tr("Size: ", "Tamaño: ") + fmtSize(m.size), fontSize = 14.sp)
                    Text(tr("Date: ", "Fecha: ") + SimpleDateFormat("dd/MM/yyyy HH:mm", Lang.locale).format(Date(m.date)), fontSize = 14.sp)
                    Text(tr("Path: ", "Ruta: ") + m.path, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { dialog = "" }) { Text(tr("Close", "Cerrar")) } }
        )
    }
}

@Composable
fun ActionButton(a: Act) {
    Column(
        Modifier.width(72.dp).clip(RoundedCornerShape(14.dp)).clickable { a.onClick() }.padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(a.icon, a.label, tint = Color.White, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(4.dp))
        Text(a.label, color = Color.White, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
fun QuickSortPanel(vm: GalleryVM, onPick: (String) -> Unit, onNew: () -> Unit, onClose: () -> Unit) {
    val albums = vm.albums
    Column(
        Modifier
            .width(160.dp)
            .fillMaxHeight(0.72f)
            .clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp))
            .background(Color(0xEE101010))
            .navigationBarsPadding()
            .padding(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Move to…", "Mover a…"), Modifier.weight(1f).padding(start = 6.dp), color = Color.White, fontSize = 14.sp)
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, tr("Close", "Cerrar"), tint = Color.White) }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onNew() }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("New folder", "Nueva carpeta"), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
        }
        LazyColumn {
            items(albums, key = { it.dir }) { a ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(a.dir) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (a.dir in vm.pinned) Icons.Default.PushPin else Icons.Default.Folder,
                        null, tint = Color.White, modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(a.name, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Imagen con zoom

@Composable
fun ZoomableImage(m: Media, onZoom: (Boolean) -> Unit, onTap: () -> Unit, onDismiss: () -> Unit) {
    var pull by remember { mutableFloatStateOf(0f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var dx = 0f
                    var dy = 0f
                    var active = false
                    do {
                        val ev = awaitPointerEvent()
                        if (ev.changes.size > 1 || scale > 1f) { pull = 0f; return@awaitEachGesture }
                        val c = ev.changes.first()
                        dx += c.position.x - c.previousPosition.x
                        dy += c.position.y - c.previousPosition.y
                        if (!active && dy > 30f && dy > abs(dx) * 1.5f) active = true
                        if (active) { pull = dy.coerceAtLeast(0f); c.consume() }
                    } while (ev.changes.any { it.pressed })
                    if (pull > size.height * 0.16f) onDismiss() else pull = 0f
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                        onZoom(scale > 1f)
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent()
                        if (ev.changes.size > 1 || scale > 1f) {
                            val zoom = ev.calculateZoom()
                            val pan = ev.calculatePan()
                            val ns = (scale * zoom).coerceIn(1f, 6f)
                            val maxX = box.width * (ns - 1f) / 2f
                            val maxY = box.height * (ns - 1f) / 2f
                            offset = if (ns <= 1f) Offset.Zero else Offset(
                                (offset.x + pan.x).coerceIn(-maxX, maxX),
                                (offset.y + pan.y).coerceIn(-maxY, maxY)
                            )
                            scale = ns
                            onZoom(scale > 1f)
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
    ) {
        Photo(
            m, full = true,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y + pull
                alpha = 1f - (pull / 1500f).coerceIn(0f, 0.6f)
            }
        )
    }
}
