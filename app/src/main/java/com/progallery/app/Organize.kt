@file:OptIn(ExperimentalFoundationApi::class)

package com.progallery.app

import android.view.LayoutInflater
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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

private val RED = Color(0xFFE5555B)
private val GREEN = Color(0xFF2FA56F)

/**
 * Organizar: toca una carpeta o arrastra la foto hasta ella para guardarla ahí.
 * Desliza a la izquierda para eliminar (se confirma al final) y a la derecha para conservar.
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
    val freed = toDelete.sumOf { it.size }
    // la foto vuela hasta su botón (0 = en su sitio, 1 = guardada) y el botón la recibe con un saltito
    val fly = remember { Animatable(0f) }
    var flying by remember { mutableIntStateOf(0) }
    val bump = remember { Animatable(1f) }
    var bumped by remember { mutableIntStateOf(0) }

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
            flying = type
            val side = if (type == 1) -1f else 1f
            if (abs(offset.value.x) < 240f) offset.animateTo(Offset(side * 240f, offset.value.y), tween(130))
            fly.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
            advance(Step(m, type))
            offset.snapTo(Offset.Zero)
            fly.snapTo(0f)
            flying = 0
            busy = false
            bumped = type
            bump.snapTo(1.12f)
            bump.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium))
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
                Summary(history.count { it.type == 2 }, history.count { it.type == 0 }, toDelete.size, freed) { finish() }
            } else key(cur.path) {
                // la siguiente espera detrás y crece mientras se va la de arriba
                queue.getOrNull(1)?.let { next ->
                    Box(
                        Modifier.fillMaxSize().graphicsLayer {
                            val p = maxOf(abs(swipeAmount()), fly.value)
                            val s = 0.9f + 0.1f * p
                            scaleX = s; scaleY = s
                            alpha = p
                        }.clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                    ) { Photo(next, Modifier.fillMaxSize(), full = true) }
                }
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
                                val t = fly.value
                                val goX = if (flying == 1) -size.width * 0.32f else size.width * 0.32f
                                translationX = offset.value.x * (1f - t) + goX * t
                                translationY = offset.value.y * (1f - t) + size.height * 0.72f * t
                                rotationZ = offset.value.x / 45f * (1f - t)
                                // se encoge al bajar hacia las carpetas o al volar a su botón
                                val s = (1f - (offset.value.y / 1400f).coerceIn(0f, 0.6f)) * (1f - 0.9f * t)
                                scaleX = s; scaleY = s
                                alpha = if (hover != null) 0.85f else 1f - t * t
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
                                Modifier.align(Alignment.Center).size(76.dp).clip(CircleShape).background(Color(0x88000000)),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.PlayArrow, tr("Play", "Reproducir"), Modifier.size(44.dp), tint = Color.White) }
                        }
                        Text(
                            File(cur.dir).name + "  ·  " + cur.name + "  ·  " + fmtSize(cur.size), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp).clip(CircleShape).background(Color(0xAA000000)).padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                        Stamp(RED, Icons.Default.Delete, tr("Delete", "Eliminar")) { (-swipeAmount()).coerceAtLeast(0f) }
                        Stamp(GREEN, Icons.Default.Check, tr("Keep", "Conservar")) { swipeAmount().coerceAtLeast(0f) }
                    }
                }
            }
        }
        if (cur != null && cur.isVideo) VideoScrubber(player, playing, muted, { togglePlay() }) {
            muted = !muted
            player.volume = if (muted) 0f else 1f
        }
        if (cur != null) {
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
                        Box(Modifier.fillMaxSize().background(Accent), contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.onPrimary) }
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
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Decision(
                    Icons.Default.Delete, tr("Delete", "Eliminar"), if (toDelete.isEmpty()) "" else "${toDelete.size} · ${fmtSize(freed)}", RED,
                    grow = { if (bumped == 1) bump.value else 1f }, lit = { swipeAmount() < -0.45f || flying == 1 }
                ) { throwAway(1) }
                val liked = cur != null && cur.path in vm.favorites
                Box(
                    Modifier.size(66.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { cur?.let { vm.toggleFavorite(listOf(it.path)) } },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, tr("Favorite", "Favorito"), Modifier.size(30.dp),
                        tint = if (liked) Color(0xFFFF4D78) else MaterialTheme.colorScheme.onSurface
                    )
                }
                val kept = history.count { it.type == 2 }
                Decision(
                    Icons.Default.Check, tr("Keep", "Conservar"), if (kept == 0) "" else "$kept", GREEN,
                    grow = { if (bumped == 2) bump.value else 1f }, lit = { swipeAmount() > 0.45f || flying == 2 }
                ) { throwAway(2) }
            }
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

/** Etiqueta que aparece sobre la foto al deslizar y dice qué va a pasar. */
@Composable
private fun BoxScope.Stamp(color: Color, icon: ImageVector, text: String, amount: () -> Float) {
    Box(
        Modifier.matchParentSize().graphicsLayer { alpha = (amount() * 1.6f).coerceAtMost(1f) }
            .background(color.copy(alpha = 0.18f)).border(3.dp, color, RoundedCornerShape(28.dp)),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.graphicsLayer { val s = 0.7f + 0.45f * amount(); scaleX = s; scaleY = s }
                .clip(CircleShape).background(color).padding(horizontal = 26.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, Modifier.size(34.dp), tint = Color.White)
            Text(text, Modifier.padding(start = 10.dp), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

/** Botón largo de decidir: se enciende mientras la foto va hacia él. */
@Composable
private fun RowScope.Decision(
    icon: ImageVector, label: String, detail: String, color: Color,
    grow: () -> Float, lit: () -> Boolean, onClick: () -> Unit
) {
    val on by remember { derivedStateOf { lit() } }
    Row(
        Modifier.weight(1f).height(66.dp).graphicsLayer { val s = if (on) 1.05f else grow(); scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(22.dp)).background(if (on) color else color.copy(alpha = 0.16f)).clickable { onClick() },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = if (on) Color.White else color
        Icon(icon, null, Modifier.size(28.dp), tint = ink)
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, color = ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            if (detail.isNotEmpty()) Text(detail, color = ink, fontSize = 11.sp, maxLines = 1)
        }
    }
}

/** Al terminar: lo que se hizo, de un vistazo. */
@Composable
private fun Summary(kept: Int, moved: Int, deleted: Int, freed: Long, onFinish: () -> Unit) {
    val pop = remember { Animatable(0.3f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(110.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(CircleShape).background(GREEN),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Default.Check, null, Modifier.size(64.dp), tint = Color.White) }
        Text(tr("All done!", "¡Todo en orden!"), Modifier.padding(top = 18.dp), fontSize = 28.sp, fontWeight = FontWeight.Black)
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(kept to tr("kept", "conservadas"), moved to tr("moved", "movidas"), deleted to tr("to delete", "a eliminar")).forEach { (n, name) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("$n", fontSize = 26.sp, fontWeight = FontWeight.Black)
                    Text(name, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (freed > 0) Text(
            tr("You will free ${fmtSize(freed)}", "Vas a liberar ${fmtSize(freed)}"),
            Modifier.padding(top = 14.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold
        )
        Button(onClick = onFinish, Modifier.fillMaxWidth().padding(top = 22.dp).height(56.dp), shape = RoundedCornerShape(18.dp)) {
            Text(tr("Finish", "Terminar"), fontSize = 17.sp, fontWeight = FontWeight.Bold)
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
    Column(modifier.width(78.dp).combinedClickable(onClick = onClick, onLongClick = onLong), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(if (hot) 78.dp else 70.dp)) {
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp))
                    .then(if (hot) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp)) else Modifier)
            ) { cover() }
            if (pinned) Box(
                Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.PushPin, tr("Pinned", "Fijado"), Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onPrimary) }
        }
        Text(name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}
