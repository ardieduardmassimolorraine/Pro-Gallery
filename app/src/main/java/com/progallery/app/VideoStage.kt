@file:OptIn(ExperimentalFoundationApi::class)

package com.progallery.app

import android.view.LayoutInflater
import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.bumptech.glide.Glide
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

private class Shelf(val id: String, val title: String, val items: List<Media>, val pinned: Boolean = false)

/** El video de estreno: el reproductor vive aparte de la lista para no crearse de nuevo en cada deslizada. */
private class Trailer {
    var player by mutableStateOf<ExoPlayer?>(null)
    /** ya hay imagen en movimiento (antes se ve la portada quieta) */
    var ready by mutableStateOf(false)
}

/**
 * Videos como en una sala de estreno: el último se reproduce solo (sin sonido) en grande
 * y debajo van estantes de pósters: los fijados, los recientes y cada carpeta.
 */
@Composable
fun VideoStage(vm: GalleryVM, videos: List<Media>, sel: Sel, top: (@Composable () -> Unit)?, bottom: androidx.compose.ui.unit.Dp, active: Boolean = true) {
    if (videos.isEmpty()) return
    val newest = remember(videos) { videos.maxByOrNull { it.date }!! }
    val pinnedVideos = vm.pinnedVideos
    val pinnedFolders = vm.pinned
    val shelves = remember(videos, pinnedVideos, pinnedFolders, Lang.es) {
        val byDate = videos.sortedByDescending { it.date }
        buildList {
            val chosen = byDate.filter { it.path in pinnedVideos }
            if (chosen.isNotEmpty()) add(Shelf("pinned", tr("Pinned", "Fijados"), chosen, true))
            add(Shelf("recent", tr("Latest", "Recientes"), byDate.take(20)))
            byDate.groupBy { it.dir }.entries
                .sortedWith(compareByDescending<Map.Entry<String, List<Media>>> { it.key in pinnedFolders }.thenByDescending { it.value.size })
                .forEach { (dir, l) -> add(Shelf(dir, File(dir).name, l, dir in pinnedFolders)) }
        }
    }
    val state = rememberLazyListState()
    val heroVisible by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.let { v -> v.isEmpty() || v.any { it.key == "hero" } } } }
    val trailer = rememberTrailer(newest, active && heroVisible && !sel.active, active)
    // al activar o quitar los botones de arriba, la pantalla vuelve al inicio para que se note
    var hadTop by remember { mutableStateOf(top != null) }
    LaunchedEffect(top != null) { if (hadTop != (top != null)) { hadTop = top != null; state.scrollToItem(0) } }
    val latest = remember(videos) { videos.sortedByDescending { it.date }.take(20) }

    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = bottom)) {
        if (top != null) item(key = "top", contentType = "top") { top() }
        item(key = "hero", contentType = "hero") { Premiere(vm, newest, latest, sel, trailer) }
        items(shelves, key = { it.id }, contentType = { "shelf" }) { shelf ->
            Column(Modifier.padding(top = 18.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (shelf.pinned) Icon(Icons.Default.PushPin, null, Modifier.padding(end = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(shelf.title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${shelf.items.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(shelf.items, key = { it.path }, contentType = { "poster" }) { m ->
                        Poster(vm, m, shelf.items, sel, m.path in pinnedVideos)
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberTrailer(m: Media, playing: Boolean, shown: Boolean): Trailer {
    val ctx = LocalContext.current
    val trailer = remember(m.path) { Trailer() }
    var resumed by remember { mutableStateOf(true) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val watch = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) resumed = false else if (e == Lifecycle.Event.ON_RESUME) resumed = true
        }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch) }
    }
    // primero se pinta la pantalla y recién después se enciende el reproductor;
    // si la sección queda fuera de la vista, se apaga para no ocupar la memoria
    LaunchedEffect(trailer, shown) {
        if (!shown) {
            delay(1500)
            trailer.player?.release(); trailer.player = null; trailer.ready = false
            return@LaunchedEffect
        }
        if (trailer.player != null) return@LaunchedEffect
        delay(350)
        trailer.player = ExoPlayer.Builder(ctx.applicationContext).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(
                MediaItem.Builder().setUri(m.uri)
                    .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(15_000).build())
                    .build()
            )
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { trailer.ready = true }
            })
            prepare()
        }
    }
    DisposableEffect(trailer) {
        onDispose { trailer.player?.release(); trailer.player = null }
    }
    val player = trailer.player
    LaunchedEffect(player, playing, resumed) { player?.playWhenReady = playing && resumed }
    LaunchedEffect(playing) { if (!playing) trailer.ready = false }
    return trailer
}

private fun open(vm: GalleryVM, m: Media, list: List<Media>) {
    vm.push(Screen.Viewer(list.toMutableStateList(), list.indexOf(m).coerceAtLeast(0), 0))
}

private fun toggle(sel: Sel, m: Media) {
    sel.paths = if (m.path in sel.paths) sel.paths - m.path else sel.paths + m.path
}

@Composable
private fun Premiere(vm: GalleryVM, m: Media, list: List<Media>, sel: Sel, trailer: Trailer) {
    val selected = m.path in sel.paths
    val date = remember(m.date, Lang.es) { SimpleDateFormat(if (Lang.es) "d 'de' MMMM" else "MMMM d", Lang.locale).format(Date(m.date)) }
    Box(
        Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(390.dp).clip(RoundedCornerShape(30.dp))
            .background(Color.Black)
            .combinedClickable(
                onClick = { if (sel.active) toggle(sel, m) else open(vm, m, list) },
                onLongClick = { toggle(sel, m) }
            )
            .semantics { contentDescription = "premiere " + m.name }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { (LayoutInflater.from(it).inflate(R.layout.player_texture, null) as PlayerView).apply { resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM; useController = false } },
            update = { it.player = trailer.player },
            onReset = { it.player = null },
            onRelease = { it.player = null }
        )
        if (!trailer.ready) Photo(m, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xE6000000))))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            Text(tr("YOUR LATEST VIDEO", "TU ÚLTIMO VIDEO"), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = Color(0xFFCFCFD6))
            Text(date, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1)
            Text(
                listOf(fmtDuration(m.duration), fmtSize(m.size), File(m.dir).name).joinToString("  ·  "),
                fontSize = 13.sp, color = Color(0xFFD8D8DC), maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(Icons.Default.PlayArrow, tr("Play", "Reproducir"), solid = true) { open(vm, m, list) }
                PillButton(Icons.Default.Wallpaper, tr("As wallpaper", "De fondo"), solid = false) { setVideoWallpaper(vm, m) }
            }
        }
        if (selected) SelectedVeil()
    }
}

@Composable
private fun PillButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, solid: Boolean, onClick: () -> Unit) {
    val ink = if (solid) Color.Black else Color.White
    Row(
        Modifier.clip(CircleShape).background(if (solid) Color.White else Color(0x40FFFFFF)).clickable { onClick() }.padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = ink)
        Text(label, Modifier.padding(start = 8.dp), color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BoxScope.SelectedVeil() {
    Box(Modifier.matchParentSize().background(Color(0x66000000)))
    Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Check, tr("Selected", "Elegido"), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
    }
}

private val posterShade = Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0xCC000000))

@Composable
private fun Poster(vm: GalleryVM, m: Media, list: List<Media>, sel: Sel, pinned: Boolean) {
    val selected = m.path in sel.paths
    Box(
        Modifier.width(128.dp).height(190.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onClick = { if (sel.active) toggle(sel, m) else open(vm, m, list) },
                onLongClick = { toggle(sel, m) }
            )
            .semantics { contentDescription = m.name }
    ) {
        // la misma vista se reutiliza al deslizar; la sombra se dibuja encima sin capas de más
        AndroidView(
            modifier = Modifier.fillMaxSize().drawWithContent { drawContent(); drawRect(posterShade) },
            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            update = { v -> if (v.tag != m.path) { v.tag = m.path; v.loadThumb(m, 360, 522) } },
            onReset = { it.tag = null; Glide.with(it).clear(it) },
            onRelease = { Glide.with(it.context.applicationContext).clear(it) }
        )
        Row(Modifier.align(Alignment.BottomStart).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.PlayArrow, null, Modifier.size(15.dp), tint = Color.White)
            Text(fmtDuration(m.duration), Modifier.padding(start = 3.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        if (pinned) Box(Modifier.align(Alignment.TopStart).padding(8.dp).size(24.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.PushPin, null, Modifier.size(14.dp), tint = Color.Black)
        }
        if (selected) SelectedVeil()
    }
}
