@file:OptIn(ExperimentalFoundationApi::class)

package com.progallery.app

import android.view.LayoutInflater
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** type: 0 = movido, 1 = para eliminar, 2 = conservado */
private data class Step(val m: Media, val type: Int, val newPath: String? = null, val dir: String? = null)

private val RED = Color(0xFFFF1744)
private val GREEN = Color(0xFF00E676)

/**
 * Organizar: toca una carpeta o arrastra la foto hasta ella para guardarla ahí.
 * Desliza a la izquierda para eliminar (rojo, se confirma al final) y a la derecha para conservar (verde).
 */
@Composable
fun OrganizeScreen(vm: GalleryVM, source: List<Media>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val queue = remember { mutableStateListOf<Media>().apply { addAll(source) } }
    val history = remember { mutableStateListOf<Step>() }
    var exit by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var folderMenu by remember { mutableStateOf<Album?>(null) }
    val extra = remember { mutableStateListOf<String>() }
    val albums = vm.albums
    val cur = queue.firstOrNull()
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    var hover by remember { mutableStateOf<String?>(null) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    var rowBounds by remember { mutableStateOf(Rect.Zero) }
    val row = rememberLazyListState()
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val toDelete = history.filter { it.type == 1 }.map { it.m }

    // ---- reproductor de los videos ----
    val player = remember { ExoPlayer.Builder(ctx).setAudioAttributes(AudioAttributes.DEFAULT, true).build() }
    var playing by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(listener)
        val owner = ctx.findActivity() as? ComponentActivity
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
        owner?.lifecycle?.addObserver(observer)
        onDispose {
            owner?.lifecycle?.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(cur?.path) {
        player.stop()
        player.clearMediaItems()
        if (cur != null && cur.isVideo) {
            player.setMediaItem(MediaItem.fromUri(cur.uri))
            player.prepare()
            player.playWhenReady = true
        }
    }
    fun togglePlay() {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        if (player.isPlaying) player.pause() else player.play()
    }

    fun finish() {
        player.pause()
        if (toDelete.isNotEmpty()) exit = true else { vm.refresh(); vm.pop() }
    }

    fun advance(step: Step) {
        history.add(step)
        queue.remove(step.m)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun saveTo(dir: String) {
        val m = queue.firstOrNull() ?: return
        if (busy) return
        if (m.dir == dir) { vm.toast = tr("Already in that folder", "Ya está en esa carpeta"); scope.launch { offset.animateTo(Offset.Zero) }; return }
        busy = true
        player.pause()
        scope.launch {
            val np = withContext(Dispatchers.IO) { try { Repo.moveOne(ctx, m, dir) } catch (e: Exception) { null } }
            if (np == null) vm.toast = tr("Could not move; the file stays where it was", "No se pudo mover; el archivo sigue en su lugar")
            else {
                advance(Step(m, 0, np, dir))
                vm.toast = tr("Saved in ", "Guardado en ") + File(dir).name
            }
            offset.snapTo(Offset.Zero)
            busy = false
        }
    }

    fun throwAway(type: Int) {
        val m = queue.firstOrNull() ?: return
        if (busy) return
        busy = true
        player.pause()
        scope.launch {
            // primero se ve el color (rojo o verde) y luego la tarjeta sale de la pantalla
            val side = if (type == 1) -1f else 1f
            offset.animateTo(Offset(side * 420f, offset.value.y), tween(130))
            delay(110)
            offset.animateTo(Offset(side * 1800f, offset.value.y), tween(170))
            advance(Step(m, type))
            offset.snapTo(Offset.Zero)
            busy = false
        }
    }

    fun undo() {
        val s = history.lastOrNull() ?: return
        if (busy) return
        busy = true
        scope.launch {
            val ok = s.type != 0 || withContext(Dispatchers.IO) {
                try { Repo.moveBack(ctx, s.newPath ?: "", s.m) } catch (e: Exception) { false }
            }
            if (ok) { history.remove(s); queue.add(0, s.m) } else vm.toast = tr("Could not undo", "No se pudo deshacer")
            busy = false
        }
    }

    // al arrastrar cerca de los bordes, la tira de carpetas avanza sola
    LaunchedEffect(finger != null) {
        while (finger != null) {
            val f = finger ?: break
            if (f.y > rowBounds.top) {
                if (f.x > rowBounds.right - 130f) row.scrollBy(22f) else if (f.x < rowBounds.left + 130f) row.scrollBy(-22f)
            }
            delay(16)
        }
    }

    BackHandler { finish() }

    /** -1 = eliminar del todo (rojo) … +1 = conservar del todo (verde) */
    fun swipeAmount(): Float {
        val o = offset.value
        return if (abs(o.y) > abs(o.x) * 1.2f) 0f else (o.x / 320f).coerceIn(-1f, 1f)
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .drawBehind {
                val a = swipeAmount()
                if (a < 0f) drawRect(Brush.horizontalGradient(listOf(RED.copy(alpha = -a * 0.55f), Color.Transparent), endX = size.width * 0.7f))
                if (a > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, GREEN.copy(alpha = a * 0.55f)), startX = size.width * 0.3f))
            }
            .statusBarsPadding().navigationBarsPadding()
    ) {
        Header(
            tr("Organize", "Organizar"),
            "${queue.size} " + tr("left", "por revisar") + " · ${history.count { it.type == 0 }} " + tr("moved", "movidas") +
                " · ${toDelete.size} " + tr("to delete", "a eliminar"),
            back = { finish() }
        ) {
            if (history.isNotEmpty()) CircleBtn(Icons.Default.Undo, tr("Undo", "Deshacer")) { undo() }
        }
        LinearProgressIndicator(
            progress = { (source.size - queue.size).toFloat() / source.size.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CircleShape)
        )
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).graphicsLayer { clip = false }, contentAlignment = Alignment.Center) {
            if (cur == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr("All done!", "¡Todo en orden!"), fontSize = 26.sp, fontWeight = FontWeight.Bold, style = neonText())
                    Button(onClick = { finish() }, Modifier.padding(top = 16.dp)) { Text(tr("Finish", "Terminar")) }
                }
            } else key(cur.path) {
                var origin by remember { mutableStateOf(Offset.Zero) }
                Box(
                    Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }
                        .pointerInput(Unit) {
                            var start = Offset.Zero
                            var total = Offset.Zero
                            detectDragGestures(
                                onDragStart = { start = it; total = Offset.Zero },
                                onDragEnd = {
                                    val target = hover
                                    finger = null; hover = null
                                    if (target != null) saveTo(target)
                                    else if (total.x < -size.width * 0.3f && abs(total.x) > abs(total.y)) throwAway(1)
                                    else if (total.x > size.width * 0.3f && abs(total.x) > abs(total.y)) throwAway(2)
                                    else scope.launch { offset.animateTo(Offset.Zero) }
                                },
                                onDragCancel = { finger = null; hover = null; scope.launch { offset.animateTo(Offset.Zero) } }
                            ) { change, d ->
                                change.consume()
                                total += d
                                val f = origin + start + total
                                finger = f
                                hover = bounds.entries.firstOrNull { it.value.contains(f) && f.y >= rowBounds.top }?.key
                                scope.launch { offset.snapTo(total) }
                            }
                        }
                        .pointerInput(Unit) { detectTapGestures(onTap = { if (cur.isVideo) togglePlay() }) }
                ) {
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer {
                                translationX = offset.value.x
                                translationY = offset.value.y
                                rotationZ = offset.value.x / 45f
                                // se encoge al bajar hacia las carpetas
                                val s = 1f - (offset.value.y / 1400f).coerceIn(0f, 0.6f)
                                scaleX = s; scaleY = s
                                alpha = if (hover != null) 0.85f else 1f
                            }
                            .clip(RoundedCornerShape(28.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Photo(cur, Modifier.fillMaxSize(), full = true)
                        if (cur.isVideo) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { LayoutInflater.from(it).inflate(R.layout.player_texture, null) as PlayerView },
                                update = { it.player = player; it.keepScreenOn = playing },
                                onRelease = { it.player = null }
                            )
                            // capa que recibe los toques en lugar del reproductor
                            Box(Modifier.fillMaxSize())
                            if (!playing) Box(
                                Modifier.align(Alignment.Center).size(76.dp).neon(CircleShape, 2.dp).clip(CircleShape).background(Color(0x88000000)),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.PlayArrow, tr("Play", "Reproducir"), Modifier.size(44.dp), tint = Color.White) }
                        }
                        Text(
                            File(cur.dir).name + "  ·  " + cur.name + "  ·  " + fmtSize(cur.size), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp).clip(CircleShape).background(Color(0xAA000000)).padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                        Stamp(RED, Icons.Default.Delete, tr("DELETE", "ELIMINAR"), -14f) { (-swipeAmount()).coerceAtLeast(0f) }
                        Stamp(GREEN, Icons.Default.Check, tr("KEEP", "CONSERVAR"), 14f) { swipeAmount().coerceAtLeast(0f) }
                    }
                }
            }
        }
        if (cur != null && cur.isVideo) VideoScrubber(player, playing, muted, { togglePlay() }) {
            muted = !muted
            player.volume = if (muted) 0f else 1f
        }
        Text(
            tr("Tap or drag to a folder  ·  hold a folder to pin it", "Toca o arrastra a una carpeta  ·  mantén una para fijarla"),
            Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(
            state = row,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).onGloballyPositioned { rowBounds = it.boundsInRoot() },
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Folder(tr("New", "Nueva"), false, false, { creating = true }, {}) {
                    Box(Modifier.fillMaxSize().background(Accent), contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, null, tint = Color.White) }
                }
            }
            items(extra.filter { e -> albums.none { it.dir == e } }, key = { "n:$it" }) { d ->
                Folder(File(d).name, hover == d, false, { saveTo(d) }, {}, Modifier.onGloballyPositioned { bounds[d] = it.boundsInRoot() }) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Icon(Icons.Default.Folder, null) }
                }
            }
            items(albums, key = { it.dir }) { a ->
                DisposableEffect(a.dir) { onDispose { bounds.remove(a.dir) } }
                Folder(a.name, hover == a.dir, a.dir in vm.pinned, { saveTo(a.dir) }, { folderMenu = a }, Modifier.onGloballyPositioned { bounds[a.dir] = it.boundsInRoot() }) {
                    Photo(a.cover, Modifier.fillMaxSize())
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Round(Icons.Default.Delete, tr("Delete", "Eliminar"), RED) { throwAway(1) }
            Round(Icons.Default.Favorite, tr("Favorite", "Favorito"), if (cur != null && cur.path in vm.favorites) Color(0xFFFF4D78) else Color(0xFF3A3338)) {
                cur?.let { vm.toggleFavorite(listOf(it.path)) }
            }
            Round(Icons.Default.Check, tr("Keep", "Conservar"), Color(0xFF00A152)) { throwAway(2) }
        }
    }

    folderMenu?.let { a ->
        val pinned = a.dir in vm.pinned
        AlertDialog(
            onDismissRequest = { folderMenu = null },
            title = { Text(a.name) },
            text = { Text(countLabel(a.items.size)) },
            confirmButton = {
                TextButton(onClick = { vm.togglePin(a.dir); folderMenu = null }) {
                    Text(if (pinned) tr("Unpin", "Quitar de fijados") else tr("Pin first", "Fijar primero"))
                }
            },
            dismissButton = { TextButton(onClick = { folderMenu = null; player.pause(); vm.openAlbum(a.dir) }) { Text(tr("Open folder", "Abrir carpeta")) } }
        )
    }
    if (creating) TextInputDialog(tr("New folder", "Nueva carpeta"), "", tr("Create and save", "Crear y guardar"), { creating = false }) { name ->
        creating = false
        val d = vm.folderPath(name)
        if (d !in extra) extra.add(d)
        saveTo(d)
    }
    if (exit) {
        AlertDialog(
            onDismissRequest = { exit = false },
            title = { Text(tr("Send ${toDelete.size} file(s) to the trash?", "¿Enviar ${toDelete.size} archivo(s) a la papelera?")) },
            text = { Text(tr("You can recover them for 30 days.", "Podrás recuperarlos durante 30 días.")) },
            confirmButton = { TextButton(onClick = { exit = false; vm.delete(toDelete) { vm.pop() } }) { Text(tr("Move to trash", "A la papelera"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { exit = false; vm.refresh(); vm.pop() }) { Text(tr("Keep them", "Conservarlos")) } }
        )
    }
}

/** Sello de color que aparece sobre la foto al deslizar. */
@Composable
private fun BoxScope.Stamp(color: Color, icon: ImageVector, text: String, angle: Float, amount: () -> Float) {
    Box(
        Modifier.matchParentSize().graphicsLayer { alpha = amount() }
            .background(color.copy(alpha = 0.45f)).border(6.dp, color, RoundedCornerShape(28.dp)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.rotate(angle).border(4.dp, Color.White, RoundedCornerShape(18.dp)).padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, null, Modifier.size(64.dp), tint = Color.White)
            Text(text, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun VideoScrubber(player: Player, playing: Boolean, muted: Boolean, onToggle: () -> Unit, onMute: () -> Unit) {
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var drag by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            delay(200)
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onToggle) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) tr("Pause", "Pausar") else tr("Play", "Reproducir")) }
        val shownAt = drag?.let { (it * duration).toLong() } ?: position
        Text(fmtDuration(shownAt), fontSize = 12.sp)
        Slider(
            value = drag ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            onValueChange = { drag = it; if (duration > 0) player.seekTo((it * duration).toLong()) },
            onValueChangeFinished = { drag = null },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
        )
        Text(fmtDuration(duration), fontSize = 12.sp)
        IconButton(onClick = onMute) { Icon(if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, tr("Sound", "Sonido")) }
    }
}

@Composable
private fun Folder(
    name: String, hot: Boolean, pinned: Boolean, onClick: () -> Unit, onLong: () -> Unit, modifier: Modifier = Modifier,
    cover: @Composable () -> Unit
) {
    Column(modifier.width(72.dp).combinedClickable(onClick = onClick, onLongClick = onLong), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(if (hot) 72.dp else 64.dp)) {
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp))
                    .border(if (hot) 3.dp else 1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (hot || pinned) 1f else 0.35f), RoundedCornerShape(20.dp))
            ) { cover() }
            if (pinned) Box(
                Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.PushPin, tr("Pinned", "Fijado"), Modifier.size(13.dp), tint = Color.White) }
        }
        Text(name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.size(52.dp).clip(CircleShape).background(color).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Color.White)
    }
}
