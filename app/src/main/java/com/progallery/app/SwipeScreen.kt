@file:OptIn(ExperimentalMaterial3Api::class)

package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

data class SwipeAction(val m: Media, val deleted: Boolean, val newPath: String?)

/**
 * Modo deslizar: derecha = mover a la carpeta elegida, izquierda = marcar para eliminar.
 * Nada se borra hasta que confirmas al terminar. Se puede deshacer.
 */
@Composable
fun SwipeScreen(vm: GalleryVM, source: List<Media>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val queue = remember { mutableStateListOf<Media>().apply { addAll(source) } }
    val toDelete = remember { mutableStateListOf<Media>() }
    val history = remember { mutableStateListOf<SwipeAction>() }
    var destDir by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(true) }
    var exit by remember { mutableStateOf(false) }
    var kept by remember { mutableIntStateOf(0) }
    val widthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val cur = queue.firstOrNull()
    val haptic = LocalHapticFeedback.current
    val total = remember { source.size.coerceAtLeast(1) }
    val chips = remember(vm.all, vm.pinned) { vm.albums().take(10) }
    val primary = MaterialTheme.colorScheme.primary

    fun finish() {
        if (toDelete.isNotEmpty()) exit = true else { vm.refresh(); vm.pop() }
    }

    suspend fun commitLeft(): Boolean {
        val m = queue.firstOrNull() ?: return false
        toDelete.add(m)
        history.add(SwipeAction(m, true, null))
        queue.removeAt(0)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        return true
    }

    suspend fun commitRight(): Boolean {
        val m = queue.firstOrNull() ?: return false
        val d = destDir ?: return false
        val np = withContext(Dispatchers.IO) { try { Repo.moveOne(ctx, m, d) } catch (e: Exception) { null } }
        if (np == null) {
            vm.toast = "No se pudo mover; el archivo sigue en su lugar"
            return false
        }
        history.add(SwipeAction(m, false, np))
        queue.removeAt(0)
        kept++
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        return true
    }

    fun undo() {
        if (history.isEmpty()) return
        val a = history.removeAt(history.lastIndex)
        if (a.deleted) {
            toDelete.remove(a.m)
            queue.add(0, a.m)
        } else {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try { Repo.moveBack(ctx, a.newPath ?: "", a.m) } catch (e: Exception) { false }
                }
                if (ok) { queue.add(0, a.m); kept-- } else { history.add(a); vm.toast = "No se pudo deshacer" }
            }
        }
    }

    BackHandler { finish() }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { finish() }) { Icon(Icons.Default.Close, "Salir", tint = Color.White) }
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { picking = true }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Folder, null, tint = primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    destDir?.let { "Destino: " + File(it).name } ?: "Elegir carpeta destino",
                    color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Text("${queue.size} faltan", color = Color(0xFFBBBBBB), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp))
        }

        LinearProgressIndicator(
            progress = { (total - queue.size).toFloat() / total },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            color = primary
        )
        if (chips.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chips, key = { it.dir }) { a ->
                    FilterChip(selected = destDir == a.dir, onClick = { destDir = a.dir }, label = { Text(a.name, maxLines = 1) })
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            if (cur == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("¡Listo!", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("Movidos: $kept · Para eliminar: ${toDelete.size}", color = Color(0xFFBBBBBB))
                }
            } else {
                queue.getOrNull(1)?.let { nxt ->
                    Box(
                        Modifier.fillMaxSize().graphicsLayer { scaleX = 0.94f; scaleY = 0.94f }
                            .clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                    ) { AsyncImage(File(nxt.path), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                }
                key(cur.path) {
                    val x = remember { Animatable(0f) }
                    val threshold = widthPx * 0.30f
                    Box(
                        Modifier
                            .fillMaxSize()
                            .offset { IntOffset(x.value.roundToInt(), 0) }
                            .graphicsLayer { rotationZ = x.value / 40f }
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .pointerInput(cur.path) {
                                detectDragGestures(
                                    onDragEnd = {
                                        scope.launch {
                                            if (x.value > threshold) {
                                                if (destDir == null) {
                                                    picking = true
                                                    x.animateTo(0f)
                                                } else {
                                                    x.animateTo(widthPx * 1.3f, tween(160))
                                                    if (!commitRight()) x.animateTo(0f)
                                                }
                                            } else if (x.value < -threshold) {
                                                x.animateTo(-widthPx * 1.3f, tween(160))
                                                if (!commitLeft()) x.animateTo(0f)
                                            } else {
                                                x.animateTo(0f)
                                            }
                                        }
                                    },
                                    onDragCancel = { scope.launch { x.animateTo(0f) } },
                                    onDrag = { change, drag ->
                                        change.consume()
                                        scope.launch { x.snapTo(x.value + drag.x) }
                                    }
                                )
                            }
                    ) {
                        AsyncImage(File(cur.path), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        if (cur.isVideo) Icon(Icons.Default.PlayArrow, null, Modifier.align(Alignment.Center).size(64.dp), tint = Color.White)
                        val a = (abs(x.value) / threshold).coerceIn(0f, 1f) * 0.55f
                        if (x.value > 0f) Box(Modifier.fillMaxSize().background(Color(0xFF00C853).copy(alpha = a)), contentAlignment = Alignment.Center) {
                            if (a > 0.1f) Text("GUARDAR", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                        }
                        if (x.value < 0f) Box(Modifier.fillMaxSize().background(Color(0xFFFF1744).copy(alpha = a)), contentAlignment = Alignment.Center) {
                            if (a > 0.1f) Text("ELIMINAR", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                        }
                        Text(
                            cur.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0x88000000)).padding(8.dp)
                        )
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            RoundBtn(Icons.Default.Delete, Color(0xFFFF1744), 64) { scope.launch { commitLeft() } }
            RoundBtn(Icons.Default.Undo, Color(0xFF555555), 48) { undo() }
            RoundBtn(Icons.Default.Check, Color(0xFF00C853), 64) {
                if (destDir == null) picking = true else scope.launch { commitRight() }
            }
        }
    }

    if (picking) {
        AlbumPickerDialog(vm, "¿Dónde guardar lo que deslices a la derecha?", { picking = false }) { dir ->
            destDir = dir
            picking = false
        }
    }
    if (exit) {
        AlertDialog(
            onDismissRequest = { exit = false },
            title = { Text("¿Enviar ${toDelete.size} archivo(s) a la papelera?") },
            text = { Text("Son los que deslizaste a la izquierda. Podrás recuperarlos 30 días.") },
            confirmButton = {
                TextButton(onClick = {
                    exit = false
                    vm.delete(toDelete.toList()) { vm.pop() }
                }) { Text("A la papelera", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { exit = false }) { Text("Seguir") }
                    TextButton(onClick = { exit = false; toDelete.clear(); vm.refresh(); vm.pop() }) { Text("Conservarlos") }
                }
            }
        )
    }
}

@Composable
private fun RoundBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, size: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(color).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size((size * 0.45f).dp)) }
}
