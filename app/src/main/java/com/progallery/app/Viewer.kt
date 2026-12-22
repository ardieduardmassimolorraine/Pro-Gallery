@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.progallery.app

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.View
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
import androidx.compose.material.icons.filled.Brightness6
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    var controller by remember { mutableStateOf<Player?>(null) }
    val m = list.getOrNull(pager.currentPage) ?: list.last()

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

    LaunchedEffect(chrome) {
        val w = activity?.window ?: return@LaunchedEffect
        val c = WindowCompat.getInsetsController(w, view)
        if (chrome) {
            c.show(WindowInsetsCompat.Type.systemBars())
        } else {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    BackHandler { if (panel) panel = false else vm.pop() }

    val st = if (store == 2) Trash else Vault
    var more by remember { mutableStateOf(false) }
    val fav = m.path in vm.favorites
    val actions: List<Act> = if (store != 0) {
        listOf(
            Act(Icons.Default.Restore, "Restaurar") { vm.restore(listOf(m), st) { n -> if (n > 0) list.remove(m) } },
            Act(Icons.Default.Delete, "Eliminar") { dialog = "delete" }
        )
    } else listOf(
        Act(Icons.Default.Share, "Enviar") { shareMedia(ctx, listOf(m)) },
        Act(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorito") { vm.toggleFavorite(listOf(m.path)) },
        Act(Icons.Default.Edit, "Editar") {
            if (m.isVideo) openExternal(ctx, m, Intent.ACTION_EDIT, "Editar con") else vm.push(Screen.Editor(m))
        },
        Act(Icons.Default.Delete, "Eliminar") { vm.delete(listOf(m)) { n -> if (n > 0) list.remove(m) } },
        Act(Icons.Default.MoreHoriz, "Más") { more = true }
    )
    val extras: List<Act> = buildList {
        if (!m.isVideo) add(Act(Icons.Default.Wallpaper, "Fondo") { dialog = "wall" })
        add(Act(Icons.Default.Folder, "Guardar en") { panel = true })
        add(Act(Icons.Default.VisibilityOff, "Ocultar") { vm.hide(listOf(m)) { n -> if (n > 0) list.remove(m) } })
        add(Act(Icons.Default.Slideshow, "Presentación") { slideshow = true; chrome = false })
        add(Act(Icons.Default.DriveFileMove, "Mover a") { dialog = "move" })
        add(Act(Icons.Default.ContentCopy, "Copiar a") { dialog = "copy" })
        add(Act(Icons.Default.Save, "Duplicar") { vm.saveCopy(m) })
        if (!m.isVideo) {
            add(Act(Icons.Default.PhotoSizeSelectLarge, "Tamaño") { dialog = "resize" })
            add(Act(Icons.Default.PushPin, "Establecer") { openExternal(ctx, m, Intent.ACTION_ATTACH_DATA, "Establecer como") })
        }
        add(Act(Icons.Default.OpenInNew, "Abrir con") { openExternal(ctx, m, Intent.ACTION_VIEW, "Abrir con") })
        add(Act(Icons.Default.DriveFileRenameOutline, "Renombrar") { dialog = "rename" })
        add(Act(Icons.Default.Info, "Detalles") { dialog = "info" })
    }

    if (more) ModalBottomSheet(onDismissRequest = { more = false }, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        LazyVerticalGrid(columns = GridCells.Fixed(4), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp)) {
            gridItems(extras) { a -> ActionButton(Act(a.icon, a.label) { more = false; a.onClick() }) }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize(),
            key = { idx -> list.getOrNull(idx)?.path ?: idx.toString() }
        ) { page ->
            val pm = list.getOrNull(page)
            if (pm != null) {
                if (pm.isVideo) {
                    VideoPage(pm, active = page == pager.currentPage, controller = controller, inPip = vm.inPip, onChrome = { chrome = it })
                } else {
                    ZoomableImage(pm, onZoom = { if (page == pager.currentPage) zoomed = it }, onTap = { if (slideshow) slideshow = false; chrome = !chrome }, onDismiss = { vm.pop() })
                }
            }
        }

        AnimatedVisibility(
            visible = chrome && !vm.inPip,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.ArrowBack, "Atrás", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(m.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                    Text(SimpleDateFormat("d MMM yyyy · HH:mm", Locale("es")).format(Date(m.date)) + "  ·  ${pager.currentPage + 1}/${list.size}", color = Color(0xFFBBBBBB), fontSize = 12.sp)
                }
                if (m.isVideo) {
                    IconButton(onClick = { (activity as? MainActivity)?.enterPip() }) {
                        Icon(Icons.Default.PictureInPictureAlt, "Mini pantalla", tint = Color.White)
                    }
                }
                IconButton(onClick = { dialog = "info" }) { Icon(Icons.Default.Info, "Info", tint = Color.White) }
            }
        }

        AnimatedVisibility(
            visible = chrome && !vm.inPip,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000))))
                    .navigationBarsPadding()
                    .padding(top = 16.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                actions.forEach { ActionButton(it) }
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
            title = { Text("¿Eliminar para siempre?") },
            text = { Text("No se puede deshacer: ${m.name}") },
            confirmButton = {
                TextButton(onClick = {
                    dialog = ""
                    vm.deleteForever(listOf(m), st) { n -> if (n > 0) list.remove(m) }
                }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Cancelar") } }
        )
        "rename" -> TextInputDialog("Renombrar", m.name.substringBeforeLast('.'), "Guardar", { dialog = "" }) { name ->
            dialog = ""
            vm.rename(m, name) { nm ->
                if (nm != null) {
                    val i = list.indexOf(m)
                    if (i >= 0) list[i] = nm
                }
            }
        }
        "newfolder" -> TextInputDialog("Nueva carpeta", "", "Crear y mover", { dialog = "" }) { name ->
            dialog = ""
            vm.move(listOf(m), vm.folderPath(name)) { n -> if (n > 0) list.remove(m) }
        }
        "move" -> AlbumPickerDialog(vm, "Mover a…", { dialog = "" }) { dir ->
            dialog = ""
            vm.move(listOf(m), dir) { n -> if (n > 0) list.remove(m) }
        }
        "copy" -> AlbumPickerDialog(vm, "Copiar a…", { dialog = "" }) { dir ->
            dialog = ""
            vm.copy(listOf(m), dir)
        }
        "resize" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Cambiar tamaño") },
            text = {
                Column {
                    Text("Se guarda una copia; el original no se toca.", fontSize = 13.sp)
                    listOf(75, 50, 25).forEach { p ->
                        TextButton(onClick = { dialog = ""; vm.resize(m, p) }) { Text("$p% del tamaño original") }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Cancelar") } }
        )
        "wall" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Poner como fondo") },
            text = {
                Column {
                    TextButton(onClick = { dialog = ""; vm.wallpaper(m, WallpaperManager.FLAG_SYSTEM) }) { Text("Pantalla de inicio") }
                    TextButton(onClick = { dialog = ""; vm.wallpaper(m, WallpaperManager.FLAG_LOCK) }) { Text("Pantalla de bloqueo") }
                    TextButton(onClick = { dialog = ""; vm.wallpaper(m, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK) }) { Text("Ambas") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Cancelar") } }
        )
        "info" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Detalles") },
            text = {
                Column {
                    Text("Nombre: ${m.name}", fontSize = 14.sp)
                    Text("Tipo: ${m.mime}", fontSize = 14.sp)
                    Text("Tamaño: ${fmtSize(m.size)}", fontSize = 14.sp)
                    Text("Fecha: " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(m.date)), fontSize = 14.sp)
                    Text("Ruta: ${m.path}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { dialog = "" }) { Text("Cerrar") } }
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
    val albums = remember(vm.all, vm.pinned) { vm.albums() }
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
            Text("Mover a…", Modifier.weight(1f).padding(start = 6.dp), color = Color.White, fontSize = 14.sp)
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Cerrar", tint = Color.White) }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onNew() }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Nueva carpeta", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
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

// ---------------------------------------------------------------- Video

fun Modifier.verticalSideGestures(onLeft: (Float) -> Unit, onRight: (Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val h = size.height.toFloat()
        val w = size.width.toFloat()
        // zona segura: no interferir con la barra de progreso (abajo) ni con la parte superior
        if (down.position.y > h * 0.72f || down.position.y < h * 0.10f) return@awaitEachGesture
        val left = down.position.x < w / 2f
        var dx = 0f
        var dy = 0f
        var active = false
        do {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val c = ev.changes.firstOrNull() ?: break
            if (ev.changes.size > 1) break
            val ddx = c.position.x - c.previousPosition.x
            val ddy = c.position.y - c.previousPosition.y
            dx += ddx
            dy += ddy
            if (!active && abs(dy) > 28f && abs(dy) > abs(dx) * 1.5f) active = true
            if (active) {
                val d = -ddy / h * 1.3f
                if (left) onLeft(d) else onRight(d)
            }
        } while (ev.changes.any { it.pressed })
    }
}

@Composable
fun VideoPage(m: Media, active: Boolean, controller: Player?, inPip: Boolean, onChrome: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    var bright by remember {
        val b = activity?.window?.attributes?.screenBrightness ?: -1f
        mutableFloatStateOf(
            if (b >= 0f) b else try {
                android.provider.Settings.System.getInt(ctx.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
            } catch (e: Exception) { 0.5f }
        )
    }
    var vol by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVol.toFloat()) }
    var hud by remember { mutableStateOf<String?>(null) }
    var hudBrightness by remember { mutableStateOf(true) }

    LaunchedEffect(hud) {
        if (hud != null) {
            kotlinx.coroutines.delay(900)
            hud = null
        }
    }

    Box(
        Modifier.fillMaxSize().verticalSideGestures(
            onLeft = { d ->
                bright = (bright + d).coerceIn(0.02f, 1f)
                activity?.window?.let { w ->
                    val lp = w.attributes
                    lp.screenBrightness = bright
                    w.attributes = lp
                }
                hudBrightness = true
                hud = "Brillo ${(bright * 100).roundToInt()}%"
            },
            onRight = { d ->
                vol = (vol + d).coerceIn(0f, 1f)
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (vol * maxVol).roundToInt(), 0)
                hudBrightness = false
                hud = "Volumen ${(vol * 100).roundToInt()}%"
            }
        )
    ) {
        if (active && controller != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize().then(if (inPip) Modifier else Modifier.navigationBarsPadding().padding(bottom = 96.dp)),
                factory = { c ->
                    PlayerView(c).apply {
                        useController = true
                        setShowNextButton(false)
                        setShowPreviousButton(false)
                        controllerShowTimeoutMs = 3000
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> onChrome(v == View.VISIBLE) })
                    }
                },
                update = { it.player = controller },
                onRelease = { it.player = null }
            )
        } else {
            Photo(m, Modifier.fillMaxSize(), full = true)
            Icon(Icons.Default.PlayArrow, null, Modifier.align(Alignment.Center).size(64.dp), tint = Color.White)
        }
        hud?.let { text ->
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 110.dp).clip(RoundedCornerShape(50))
                    .background(Color(0xAA000000)).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (hudBrightness) Icons.Default.Brightness6 else Icons.Default.VolumeUp, null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(text, color = Color.White, fontSize = 14.sp)
            }
        }
    }
}
