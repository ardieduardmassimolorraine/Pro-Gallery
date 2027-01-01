package com.progallery.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Environment
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val COLLAGE_MAX = 9

/** Una foto dentro de su hueco: acercamiento y posición (-1..1 de lo que sobra). */
private data class Piece(val media: Media, val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f)

/** Un diseño: huecos (0..1) o, si [join] no es 0, las fotos enteras pegadas (1 hacia abajo, 2 de lado). */
private class Design(val cells: List<RectF> = emptyList(), val join: Int = 0)

private fun rows(vararg counts: Int): Design {
    val out = ArrayList<RectF>()
    counts.forEachIndexed { r, n ->
        for (i in 0 until n) out.add(RectF(i / n.toFloat(), r / counts.size.toFloat(), (i + 1) / n.toFloat(), (r + 1) / counts.size.toFloat()))
    }
    return Design(out)
}

private fun cols(vararg counts: Int): Design {
    val out = ArrayList<RectF>()
    counts.forEachIndexed { c, n ->
        for (i in 0 until n) out.add(RectF(c / counts.size.toFloat(), i / n.toFloat(), (c + 1) / counts.size.toFloat(), (i + 1) / n.toFloat()))
    }
    return Design(out)
}

/** Una grande (ocupa [share] del alto o del ancho) y las demás en fila. */
private fun hero(n: Int, top: Boolean, share: Float = 0.64f): Design {
    val rest = n - 1
    val out = ArrayList<RectF>()
    out.add(if (top) RectF(0f, 0f, 1f, share) else RectF(0f, 0f, share, 1f))
    for (i in 0 until rest) {
        val a = i / rest.toFloat()
        val b = (i + 1) / rest.toFloat()
        out.add(if (top) RectF(a, share, b, 1f) else RectF(share, a, 1f, b))
    }
    return Design(out)
}

private fun designs(n: Int): List<Design> {
    val join = listOf(Design(join = 1), Design(join = 2))
    return join + when (n) {
        1 -> listOf(rows(1))
        2 -> listOf(rows(2), rows(1, 1), hero(2, true), hero(2, false))
        3 -> listOf(hero(3, true), hero(3, false), rows(3), rows(1, 1, 1), rows(2, 1))
        4 -> listOf(rows(2, 2), hero(4, true), hero(4, false), rows(1, 1, 1, 1), rows(1, 2, 1))
        5 -> listOf(rows(2, 3), rows(3, 2), hero(5, true), cols(2, 3), rows(2, 1, 2))
        6 -> listOf(rows(3, 3), rows(2, 2, 2), hero(6, true), rows(1, 2, 3), cols(2, 2, 2))
        7 -> listOf(rows(3, 4), rows(2, 3, 2), rows(1, 3, 3), hero(7, true))
        8 -> listOf(rows(4, 4), rows(2, 2, 2, 2), rows(3, 2, 3), hero(8, true))
        else -> listOf(rows(3, 3, 3), rows(2, 3, 4), rows(4, 1, 4), hero(9, true))
    }
}

private val RATIOS = listOf("1:1" to 1f, "4:5" to 0.8f, "3:4" to 0.75f, "9:16" to 9f / 16f, "4:3" to 4f / 3f, "16:9" to 16f / 9f)

private class Board(val width: Float, val height: Float, val cells: List<RectF>)

/** Tamaño del lienzo y dónde va cada foto. [gap] y medidas en unidades del lienzo (1000 = lado base). */
private fun board(design: Design, ratio: Float, gap: Float, shapes: List<Float>): Board {
    if (design.join != 0) {
        val cells = ArrayList<RectF>()
        var at = gap
        for (shape in shapes) {
            if (design.join == 1) {
                val h = (1000f - gap * 2) / shape
                cells.add(RectF(gap, at, 1000f - gap, at + h))
                at += h + gap
            } else {
                val w = (1000f - gap * 2) * shape
                cells.add(RectF(at, gap, at + w, 1000f - gap))
                at += w + gap
            }
        }
        return if (design.join == 1) Board(1000f, at, cells) else Board(at, 1000f, cells)
    }
    val w = if (ratio >= 1f) 1000f * ratio else 1000f
    val h = if (ratio >= 1f) 1000f else 1000f / ratio
    val inner = RectF(gap / 2f, gap / 2f, w - gap / 2f, h - gap / 2f)
    return Board(w, h, design.cells.map { c ->
        RectF(
            inner.left + c.left * inner.width() + gap / 2f, inner.top + c.top * inner.height() + gap / 2f,
            inner.left + c.right * inner.width() - gap / 2f, inner.top + c.bottom * inner.height() - gap / 2f
        )
    })
}

/** La foto llena su hueco (como "recortar al centro"), con el acercamiento y la posición elegidos. */
private fun paintPiece(c: Canvas, b: Bitmap, cell: RectF, piece: Piece, radius: Float, paint: Paint) {
    val s = max(cell.width() / b.width, cell.height() / b.height) * piece.zoom
    val w = b.width * s
    val h = b.height * s
    val left = cell.centerX() - w / 2f + piece.x * (w - cell.width()) / 2f
    val top = cell.centerY() - h / 2f + piece.y * (h - cell.height()) / 2f
    c.save()
    c.clipPath(Path().apply { addRoundRect(cell, radius, radius, Path.Direction.CW) })
    c.drawBitmap(b, null, RectF(left, top, left + w, top + h), paint)
    c.restore()
}

private fun paintBoard(c: Canvas, board: Board, pieces: List<Piece>, pictures: Map<String, Bitmap>, radius: Float, color: Int) {
    c.drawRect(0f, 0f, board.width, board.height, Paint().apply { this.color = color })
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    pieces.forEachIndexed { i, p ->
        val b = pictures[p.media.path] ?: return@forEachIndexed
        val cell = board.cells.getOrNull(i) ?: return@forEachIndexed
        paintPiece(c, b, cell, p, radius, paint)
    }
}

private fun saveCollage(ctx: Context, design: Design, ratio: Float, gap: Float, radius: Float, color: Int, pieces: List<Piece>): Boolean = try {
    val size = when { pieces.size <= 2 -> 2400; pieces.size <= 4 -> 2000; else -> 1400 }
    val pictures = pieces.associate { it.media.path to Repo.loadBitmap(it.media.path, size) }
    val shapes = pieces.map { val b = pictures.getValue(it.media.path); b.width.toFloat() / b.height }
    val board = board(design, ratio, gap, shapes)
    // lado base de 2400 px, sin pasar de 8000 en las tiras largas
    val scale = min(2.4f, 8000f / max(board.width, board.height))
    val out = Bitmap.createBitmap((board.width * scale).roundToInt(), (board.height * scale).roundToInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.scale(scale, scale)
    paintBoard(c, board, pieces, pictures, radius, color)
    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "ProGallery")
    Repo.saveBitmap(ctx, out, dir, "collage_" + System.currentTimeMillis() / 1000, false)
    true
} catch (e: Throwable) {
    android.util.Log.e("ProGallery", "collage", e)
    false
}

private val BACKGROUNDS = listOf(0xFFFFFFFF, 0xFF000000, 0xFFF4EBDD, 0xFFFBE7EC, 0xFFEDE8FD, 0xFFE3F0E8, 0xFFDCEBFB, 0xFF26272D, 0xFFE5484D, 0xFFFFC53D).map { it.toInt() }

/** Unir fotos: en tira (sin recortar nada) o en un diseño de cuadros. */
@Composable
fun CollageScreen(vm: GalleryVM, items: List<Media>) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val pieces = remember { mutableStateListOf<Piece>().apply { addAll(items.filter { !it.isVideo }.take(COLLAGE_MAX).map { Piece(it) }) } }
    val pictures = remember { mutableStateMapOf<String, Bitmap>() }
    var chosen by remember { mutableIntStateOf(if (items.size > 1) 2 else 0) }
    var ratio by remember { mutableIntStateOf(0) }
    var gap by remember { mutableFloatStateOf(14f) }
    var radius by remember { mutableFloatStateOf(0f) }
    var color by remember { mutableIntStateOf(BACKGROUNDS[0]) }
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember { mutableIntStateOf(-1) }
    var dragging by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    var picking by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    BackHandler { vm.pop() }

    val wanted = pieces.map { it.media.path }
    LaunchedEffect(wanted) {
        for (path in wanted) {
            if (path in pictures) continue
            val b = withContext(Dispatchers.IO) { try { Repo.loadBitmap(path, 1080) } catch (e: Throwable) { null } }
            if (b != null) pictures[path] = b
        }
    }

    val list = designs(pieces.size.coerceAtLeast(1))
    val design = list[chosen.coerceIn(0, list.lastIndex)]
    val shapes = pieces.map { p -> pictures[p.media.path]?.let { it.width.toFloat() / it.height } ?: 1f }
    val current = board(design, RATIOS[ratio].second, gap, shapes)
    val margin = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.toPx() }
    val scale = if (size.width == 0) 0f else min((size.width - margin * 2) / current.width, (size.height - margin * 2) / current.height)
    val left = (size.width - current.width * scale) / 2f
    val top = (size.height - current.height * scale) / 2f

    val boardNow by rememberUpdatedState(current)
    val scaleNow by rememberUpdatedState(scale)
    val originNow by rememberUpdatedState(Offset(left, top))
    val joinNow by rememberUpdatedState(design.join)

    fun cellAt(p: Offset): Int {
        val x = (p.x - originNow.x) / scaleNow
        val y = (p.y - originNow.y) / scaleNow
        return boardNow.cells.indexOfFirst { it.contains(x, y) }
    }

    fun save() {
        if (pieces.size < 2) {
            vm.toast = tr("Add at least one more photo", "Añade al menos una foto más")
            return
        }
        saving = true
        val snapshot = pieces.toList()
        scope.launch {
            val ok = withContext(Dispatchers.IO) { saveCollage(ctx, design, RATIOS[ratio].second, gap, radius, color, snapshot) }
            saving = false
            vm.toast = if (ok) tr("Saved in Pictures › ProGallery", "Guardado en Pictures › ProGallery") else tr("Could not save", "No se pudo guardar")
            if (ok) { vm.refresh(); vm.pop() }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.Close, tr("Close", "Cerrar")) }
            Text(tr("Join photos", "Unir fotos"), Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (pieces.size < COLLAGE_MAX) IconButton(onClick = { picking = -1 }) { Icon(Icons.Default.AddPhotoAlternate, tr("Add photos", "Añadir fotos")) }
            Button(enabled = !saving, onClick = { save() }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(tr("Save", "Guardar")) }
        }

        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { size = it }) {
            ComposeCanvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val at = cellAt(down.position)
                        if (at < 0) { selected = -1; return@awaitEachGesture }
                        var moved = false
                        var travel = Offset.Zero
                        var up = false
                        // mantener pulsado: se levanta la foto para cambiarla de lugar
                        val held = withTimeoutOrNull(380) {
                            while (true) {
                                val ev = awaitPointerEvent()
                                if (ev.changes.all { !it.pressed }) { up = true; break }
                                travel += ev.calculatePan()
                                if (ev.changes.size > 1 || travel.getDistance() > viewConfiguration.touchSlop) break
                            }
                            true
                        } == null
                        if (held) {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            var last = down.position
                            do {
                                val ev = awaitPointerEvent()
                                last = ev.changes.first().position
                                dragging = at to last
                                ev.changes.forEach { it.consume() }
                            } while (ev.changes.any { it.pressed })
                            val to = cellAt(last)
                            if (to >= 0 && to != at && to < pieces.size && at < pieces.size) {
                                val a = pieces[at]
                                pieces[at] = pieces[to].copy(x = 0f, y = 0f, zoom = 1f)
                                pieces[to] = a.copy(x = 0f, y = 0f, zoom = 1f)
                                selected = to
                            }
                            dragging = null
                            return@awaitEachGesture
                        }
                        if (up) { selected = if (selected == at) -1 else at; return@awaitEachGesture }
                        // arrastrar o pellizcar: encuadrar la foto dentro de su hueco
                        do {
                            val ev = awaitPointerEvent()
                            val piece = pieces.getOrNull(at) ?: break
                            val picture = pictures[piece.media.path]
                            val cell = boardNow.cells.getOrNull(at)
                            if (joinNow == 0 && picture != null && cell != null) {
                                val zoom = (piece.zoom * ev.calculateZoom()).coerceIn(1f, 5f)
                                val s = max(cell.width() / picture.width, cell.height() / picture.height) * zoom
                                val spareX = (picture.width * s - cell.width()) / 2f
                                val spareY = (picture.height * s - cell.height()) / 2f
                                val pan = ev.calculatePan() / scaleNow
                                pieces[at] = piece.copy(
                                    zoom = zoom,
                                    x = if (spareX > 0.5f) (piece.x + pan.x / spareX).coerceIn(-1f, 1f) else 0f,
                                    y = if (spareY > 0.5f) (piece.y + pan.y / spareY).coerceIn(-1f, 1f) else 0f
                                )
                                moved = true
                                ev.changes.forEach { it.consume() }
                            }
                        } while (ev.changes.any { it.pressed })
                        if (moved) selected = at
                    }
                }
            ) {
                if (scale <= 0f) return@ComposeCanvas
                drawIntoCanvas { canvas ->
                    val c = canvas.nativeCanvas
                    c.save()
                    c.translate(left, top)
                    c.scale(scale, scale)
                    paintBoard(c, current, pieces, pictures, radius, color)
                    c.restore()
                }
                current.cells.getOrNull(selected)?.let { cell ->
                    drawRect(
                        Color.White, Offset(left + cell.left * scale, top + cell.top * scale),
                        androidx.compose.ui.geometry.Size(cell.width() * scale, cell.height() * scale),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx())
                    )
                    drawRect(
                        Color(0xFF3E63DD), Offset(left + cell.left * scale, top + cell.top * scale),
                        androidx.compose.ui.geometry.Size(cell.width() * scale, cell.height() * scale),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())
                    )
                }
                dragging?.let { (i, p) ->
                    val piece = pieces.getOrNull(i) ?: return@let
                    val picture = pictures[piece.media.path] ?: return@let
                    val half = 60.dp.toPx()
                    drawIntoCanvas { canvas ->
                        paintPiece(
                            canvas.nativeCanvas, picture, RectF(p.x - half, p.y - half, p.x + half, p.y + half),
                            Piece(piece.media), 24f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 220 }
                        )
                    }
                }
            }
            if (saving || pieces.any { it.media.path !in pictures }) CircularProgressIndicator(Modifier.align(Alignment.Center))
        }

        if (selected in pieces.indices) Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center
        ) {
            Pill(tr("Change photo", "Cambiar foto"), false) { picking = selected }
            Spacer(Modifier.width(8.dp))
            Pill(tr("Remove", "Quitar"), false) { if (pieces.size > 1) { pieces.removeAt(selected); selected = -1; chosen = if (design.join != 0) chosen else 2 } }
        } else Text(
            tr("Drag or pinch a photo to frame it. Hold it to swap places.", "Arrastra o pellizca una foto para encuadrarla. Mantenla pulsada para cambiarla de lugar."),
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )

        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.Center) {
            listOf(tr("Design", "Diseño"), tr("Size", "Formato"), tr("Border", "Borde")).forEachIndexed { i, name ->
                Pill(name, tab == i) { tab = i }
                Spacer(Modifier.width(8.dp))
            }
        }

        Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
            when (tab) {
                // los diseños en cuadrícula: se ven varios a la vez y se desliza hacia abajo para ver el resto
                0 -> LazyVerticalGrid(
                    GridCells.Fixed(4), Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    gridItems(list.indices.toList()) { i ->
                        val on = chosen == i
                        val d = list[i]
                        val ink = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        Column(Modifier.clickable { chosen = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                            ComposeCanvas(
                                Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                                    .border(if (on) 2.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                                    .padding(12.dp)
                            ) {
                                val cells = when (d.join) {
                                    1 -> rows(1, 1, 1).cells
                                    2 -> rows(3).cells
                                    else -> d.cells
                                }
                                val g = 2.dp.toPx()
                                for (cell in cells) drawRoundRect(
                                    ink, Offset(cell.left * this.size.width + g / 2, cell.top * this.size.height + g / 2),
                                    androidx.compose.ui.geometry.Size(cell.width() * this.size.width - g, cell.height() * this.size.height - g),
                                    androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
                                )
                            }
                            Text(
                                when (d.join) { 1 -> tr("Stack", "Hacia abajo"); 2 -> tr("Side by side", "De lado"); else -> tr("Grid ${i - 1}", "Cuadro ${i - 1}") },
                                fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                1 -> if (design.join != 0) Text(
                    tr("A strip keeps every photo whole: nothing gets cut.", "La tira deja cada foto entera: no se recorta nada."),
                    Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center
                ) else LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(RATIOS.size) { i -> Pill(RATIOS[i].first, ratio == i) { ratio = i } }
                }
                else -> Column {
                    Dial(tr("Spacing", "Separación"), gap, 0f, 60f, step = 1f, onChange = { gap = it }, onDone = {})
                    Dial(tr("Round", "Redondeo"), radius, 0f, 90f, onChange = { radius = it }, onDone = {})
                    ColorDots(color) { color = it }
                }
            }
        }
    }

    if (picking == -1) PhotoPicker(
        vm, pieces.map { it.media }, COLLAGE_MAX, min = 2, action = tr("Use", "Usar"),
        onClose = { picking = null },
        onDone = { list ->
            // las que ya estaban conservan su encuadre
            val kept = pieces.toList().associateBy { it.media.path }
            pieces.clear()
            pieces.addAll(list.map { kept[it.path] ?: Piece(it) })
            selected = -1
            if (chosen > 1) chosen = 2
            picking = null
        }
    )

    picking?.takeIf { it >= 0 }?.let { slot ->
        val photos = remember(vm.all) { vm.all.filter { !it.isVideo }.sortedByDescending { it.date } }
        BottomSheet({ picking = null }) {
            Text(
                tr("Choose the new photo", "Elige la nueva foto"),
                Modifier.padding(start = 20.dp, bottom = 10.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(4), modifier = Modifier.heightIn(max = 420.dp),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                gridItems(photos, key = { it.path }) { m ->
                    Photo(
                        m, Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).clickable {
                            if (slot < pieces.size) pieces[slot] = Piece(m)
                            picking = null
                        }
                    )
                }
            }
        }
    }
}

/** Elegir varias fotos a la vez: se marcan con un toque y salen numeradas en el orden elegido. */
@Composable
fun PhotoPicker(
    vm: GalleryVM, initial: List<Media>, max: Int, min: Int, action: String,
    onClose: () -> Unit, onDone: (List<Media>) -> Unit
) {
    val chosen = remember { mutableStateListOf<Media>().apply { addAll(initial.take(max)) } }
    val photos = remember(vm.all) {
        val first = initial.map { it.path }.toSet()
        initial + vm.all.filter { !it.isVideo && it.path !in first }.sortedByDescending { it.date }
    }
    BackHandler { onClose() }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
            .statusBarsPadding().navigationBarsPadding()
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, tr("Close", "Cerrar")) }
            Text(tr("Choose photos", "Elige las fotos"), Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Button(enabled = chosen.size >= min, onClick = { onDone(chosen.toList()) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("$action ${chosen.size}", maxLines = 1)
            }
        }
        Text(
            if (max == 1) tr("Tap the photo you want.", "Toca la foto que quieras.")
            else tr("Tap all the photos you want (from $min to $max).", "Toca todas las fotos que quieras (de $min a $max)."),
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(3), modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            gridItems(photos, key = { it.path }) { m ->
                val at = chosen.indexOfFirst { it.path == m.path }
                Box(
                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).clickable {
                        if (at >= 0) chosen.removeAt(at) else if (chosen.size < max) chosen.add(m) else if (max == 1) { chosen.clear(); chosen.add(m) }
                    }
                ) {
                    Photo(m, Modifier.fillMaxSize())
                    if (at >= 0) Box(Modifier.fillMaxSize().border(4.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)))
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).clip(CircleShape)
                            .background(if (at >= 0) MaterialTheme.colorScheme.primary else Color(0x66000000))
                            .border(2.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) { if (at >= 0) Text("${at + 1}", color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ColorDots(selected: Int, onPick: (Int) -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth().padding(top = 2.dp), contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        items(BACKGROUNDS.size) { i ->
            val c = BACKGROUNDS[i]
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) MaterialTheme.colorScheme.primary else Color(0x66808088), CircleShape)
                    .clickable { onPick(c) }
            )
        }
    }
}
