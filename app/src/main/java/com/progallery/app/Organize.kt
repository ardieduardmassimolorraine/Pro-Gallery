@file:OptIn(ExperimentalFoundationApi::class)

package com.progallery.app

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** type: 0 = movido, 1 = para eliminar, 2 = saltado */
private data class Step(val m: Media, val type: Int, val newPath: String? = null, val dir: String? = null)

/**
 * Organizar: toca una carpeta o arrastra la foto hasta ella para guardarla ahí.
 * Desliza a la izquierda para eliminar (se confirma al final) y a la derecha para saltar.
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
    val extra = remember { mutableStateListOf<String>() }
    val albums = remember(vm.all, vm.pinned) { vm.albums() }
    val cur = queue.firstOrNull()
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    var hover by remember { mutableStateOf<String?>(null) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    var rowBounds by remember { mutableStateOf(Rect.Zero) }
    val row = rememberLazyListState()
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val toDelete = history.filter { it.type == 1 }.map { it.m }

    fun finish() {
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
        if (m.dir == dir) { vm.toast = "Ya está en esa carpeta"; scope.launch { offset.animateTo(Offset.Zero) }; return }
        busy = true
        scope.launch {
            val np = withContext(Dispatchers.IO) { try { Repo.moveOne(ctx, m, dir) } catch (e: Exception) { null } }
            if (np == null) vm.toast = "No se pudo mover; el archivo sigue en su lugar"
            else {
                advance(Step(m, 0, np, dir))
                vm.toast = "Guardado en ${File(dir).name}"
            }
            offset.snapTo(Offset.Zero)
            busy = false
        }
    }

    fun throwAway(type: Int) {
        val m = queue.firstOrNull() ?: return
        if (busy) return
        busy = true
        scope.launch {
            offset.animateTo(Offset(if (type == 1) -1600f else 1600f, offset.value.y), tween(170))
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
            if (ok) { history.remove(s); queue.add(0, s.m) } else vm.toast = "No se pudo deshacer"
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

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Header("Organizar", "${queue.size} por revisar · ${history.count { it.type == 0 }} guardadas · ${toDelete.size} a eliminar", back = { finish() }) {
            if (history.isNotEmpty()) CircleBtn(Icons.Default.Undo, "Deshacer") { undo() }
        }
        LinearProgressIndicator(
            progress = { (source.size - queue.size).toFloat() / source.size.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(CircleShape)
        )
        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp).graphicsLayer { clip = false }, contentAlignment = Alignment.Center) {
            if (cur == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("¡Todo en orden!", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = { finish() }, Modifier.padding(top = 16.dp)) { Text("Terminar") }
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
                        if (cur.isVideo) Icon(Icons.Default.PlayCircle, null, Modifier.align(Alignment.Center).size(72.dp), tint = Color.White)
                        Text(
                            File(cur.dir).name + "  ·  " + cur.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).clip(CircleShape).background(Color(0xAA000000)).padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
        Text(
            "Toca o arrastra hasta una carpeta · ← eliminar · saltar →",
            Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(
            state = row,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).onGloballyPositioned { rowBounds = it.boundsInRoot() },
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Folder("Nueva", false, { creating = true }, {}) {
                    Box(Modifier.fillMaxSize().background(Accent), contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, null, tint = Color.White) }
                }
            }
            items(extra.filter { e -> albums.none { it.dir == e } }, key = { "n:$it" }) { d ->
                Folder(File(d).name, hover == d, { saveTo(d) }, {}, Modifier.onGloballyPositioned { bounds[d] = it.boundsInRoot() }) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Icon(Icons.Default.Folder, null) }
                }
            }
            items(albums, key = { it.dir }) { a ->
                DisposableEffect(a.dir) { onDispose { bounds.remove(a.dir) } }
                Folder(a.name, hover == a.dir, { saveTo(a.dir) }, { vm.push(Screen.AlbumView(a.dir)) }, Modifier.onGloballyPositioned { bounds[a.dir] = it.boundsInRoot() }) {
                    Photo(a.cover, Modifier.fillMaxSize())
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Round(Icons.Default.Delete, "Eliminar", Color(0xFFE5173F)) { throwAway(1) }
            Round(Icons.Default.Favorite, "Favorito", if (cur != null && cur.path in vm.favorites) Color(0xFFFF4D78) else Color(0xFF3A3338)) {
                cur?.let { vm.toggleFavorite(listOf(it.path)) }
            }
            Round(Icons.Default.SkipNext, "Saltar", Color(0xFF3A3338)) { throwAway(2) }
        }
    }

    if (creating) TextInputDialog("Nueva carpeta", "", "Crear y guardar", { creating = false }) { name ->
        creating = false
        val d = vm.folderPath(name)
        if (d !in extra) extra.add(d)
        saveTo(d)
    }
    if (exit) {
        AlertDialog(
            onDismissRequest = { exit = false },
            title = { Text("¿Enviar ${toDelete.size} archivo(s) a la papelera?") },
            text = { Text("Podrás recuperarlos durante 30 días.") },
            confirmButton = { TextButton(onClick = { exit = false; vm.delete(toDelete) { vm.pop() } }) { Text("A la papelera", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { exit = false; vm.refresh(); vm.pop() }) { Text("Conservarlos") } }
        )
    }
}

@Composable
private fun Folder(
    name: String, hot: Boolean, onClick: () -> Unit, onLong: () -> Unit, modifier: Modifier = Modifier,
    cover: @Composable () -> Unit
) {
    Column(modifier.width(74.dp).combinedClickable(onClick = onClick, onLongClick = onLong), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(if (hot) 74.dp else 66.dp).clip(RoundedCornerShape(20.dp))
                .border(if (hot) 3.dp else 0.dp, if (hot) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(20.dp))
        ) { cover() }
        Text(name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.size(54.dp).clip(CircleShape).background(color).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Color.White)
    }
}
