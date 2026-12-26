@file:OptIn(ExperimentalFoundationApi::class)

package com.progallery.app

import android.view.LayoutInflater
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

private class Shelf(val id: String, val title: String, val items: List<Media>)

/**
 * Videos como en una sala de estreno: el último se reproduce solo (sin sonido) en grande
 * y debajo van estantes de pósters: recientes, los más largos y cada carpeta.
 */
@Composable
fun VideoStage(vm: GalleryVM, videos: List<Media>, sel: Sel, top: @Composable () -> Unit, bottom: androidx.compose.ui.unit.Dp) {
    if (videos.isEmpty()) return
    val newest = remember(videos) { videos.maxByOrNull { it.date }!! }
    val shelves = remember(videos, Lang.es) {
        val byDate = videos.sortedByDescending { it.date }
        buildList {
            add(Shelf("recent", tr("Latest", "Recientes"), byDate.take(20)))
            if (videos.size > 4) add(Shelf("long", tr("Longest", "Los más largos"), videos.sortedByDescending { it.duration }.take(12)))
            byDate.groupBy { it.dir }.entries.sortedByDescending { it.value.size }.forEach { (dir, l) ->
                add(Shelf(dir, File(dir).name, l))
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom)) {
        item(key = "top") { top() }
        item(key = "hero") { Premiere(vm, newest, shelves.first().items, sel) }
        items(shelves, key = { it.id }) { shelf ->
            Column(Modifier.padding(top = 18.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                    Text(shelf.title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${shelf.items.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(shelf.items, key = { it.path }) { m -> Poster(vm, m, shelf.items, sel) }
                }
            }
        }
    }
}

private fun open(vm: GalleryVM, m: Media, list: List<Media>) {
    vm.push(Screen.Viewer(list.toMutableStateList(), list.indexOf(m).coerceAtLeast(0), 0))
}

private fun toggle(sel: Sel, m: Media) {
    sel.paths = if (m.path in sel.paths) sel.paths - m.path else sel.paths + m.path
}

@Composable
private fun Premiere(vm: GalleryVM, m: Media, list: List<Media>, sel: Sel) {
    val selected = m.path in sel.paths
    Box(
        Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(390.dp).clip(RoundedCornerShape(30.dp))
            .combinedClickable(
                onClick = { if (sel.active) toggle(sel, m) else open(vm, m, list) },
                onLongClick = { toggle(sel, m) }
            )
            .semantics { contentDescription = "premiere " + m.name }
    ) {
        Preview(m)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xF2000000))))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            Text(tr("YOUR LATEST VIDEO", "TU ÚLTIMO VIDEO"), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = Color(0xFFCFCFD6))
            Text(
                SimpleDateFormat(if (Lang.es) "d 'de' MMMM" else "MMMM d", Lang.locale).format(Date(m.date)),
                fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1
            )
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

@Composable
private fun Poster(vm: GalleryVM, m: Media, list: List<Media>, sel: Sel) {
    val selected = m.path in sel.paths
    Box(
        Modifier.width(128.dp).height(190.dp).clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = { if (sel.active) toggle(sel, m) else open(vm, m, list) },
                onLongClick = { toggle(sel, m) }
            )
            .semantics { contentDescription = m.name }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { android.widget.ImageView(it).apply { scaleType = android.widget.ImageView.ScaleType.CENTER_CROP; setBackgroundColor(0xFF17171A.toInt()) } },
            update = { v -> if (v.tag != m.path) { v.tag = m.path; v.loadThumb(m, 360, 522) } }
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0xCC000000))))
        Row(Modifier.align(Alignment.BottomStart).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.PlayArrow, null, Modifier.size(15.dp), tint = Color.White)
            Text(fmtDuration(m.duration), Modifier.padding(start = 3.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        if (selected) SelectedVeil()
    }
}

/** El video corriendo en silencio; se libera en cuanto sale de la pantalla. */
@Composable
private fun Preview(m: Media) {
    val ctx = LocalContext.current
    var ready by remember(m.path) { mutableStateOf(false) }
    val player = remember(m.path) {
        ExoPlayer.Builder(ctx).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(
                MediaItem.Builder().setUri(m.uri)
                    .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(15_000).build())
                    .build()
            )
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { ready = true }
            })
            prepare()
            playWhenReady = true
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(player, owner) {
        val watch = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) player.pause() else if (e == Lifecycle.Event.ON_RESUME) player.play()
        }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch); player.release() }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { (LayoutInflater.from(it).inflate(R.layout.player_texture, null) as PlayerView).apply { resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM; useController = false } },
            update = { it.player = player },
            onRelease = { it.player = null }
        )
        if (!ready) Photo(m, Modifier.fillMaxSize())
    }
}
