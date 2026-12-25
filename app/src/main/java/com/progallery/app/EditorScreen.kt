@file:OptIn(ExperimentalMaterial3Api::class)

package com.progallery.app

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private val PALETTE: List<Int> = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFFFF1744, 0xFFFF9100, 0xFFFFEA00,
    0xFF00E676, 0xFF00E5FF, 0xFF2979FF, 0xFFAA00FF, 0xFFFF4081
).map { it.toInt() }

private val STICKERS = listOf("❤️", "😂", "😍", "😎", "🥳", "🔥", "⭐", "✨", "👑", "🎉", "🎂", "💯", "🙏", "🌹", "☀️", "🐶")

private val ASPECTS = listOf(
    "Libre" to 0f, "Original" to -1f, "1:1" to 1f, "4:3" to 4f / 3f, "3:4" to 3f / 4f,
    "16:9" to 16f / 9f, "9:16" to 9f / 16f, "3:2" to 1.5f, "2:3" to 2f / 3f
)

private class Adj(
    val label: String,
    val min: Float,
    val max: Float,
    val get: (EditState) -> Float,
    val set: (EditState, Float) -> EditState
)

private val ADJ = listOf(
    Adj("Exposición", -100f, 100f, { it.exposure }, { s, v -> s.copy(exposure = v) }),
    Adj("Brillo", -100f, 100f, { it.brightness }, { s, v -> s.copy(brightness = v) }),
    Adj("Contraste", -100f, 100f, { it.contrast }, { s, v -> s.copy(contrast = v) }),
    Adj("Saturación", -100f, 100f, { it.saturation }, { s, v -> s.copy(saturation = v) }),
    Adj("Calidez", -100f, 100f, { it.warmth }, { s, v -> s.copy(warmth = v) }),
    Adj("Tinte", -100f, 100f, { it.tint }, { s, v -> s.copy(tint = v) }),
    Adj("Luces", -100f, 100f, { it.highlights }, { s, v -> s.copy(highlights = v) }),
    Adj("Sombras", -100f, 100f, { it.shadows }, { s, v -> s.copy(shadows = v) }),
    Adj("Desvanecer", 0f, 100f, { it.fade }, { s, v -> s.copy(fade = v) }),
    Adj("Viñeta", 0f, 100f, { it.vignette }, { s, v -> s.copy(vignette = v) }),
    Adj("Grano", 0f, 100f, { it.grain }, { s, v -> s.copy(grain = v) }),
    Adj("Nitidez", 0f, 100f, { it.sharpen }, { s, v -> s.copy(sharpen = v) })
)

private fun fitRect(cw: Float, ch: Float, iw: Float, ih: Float): Rect {
    if (cw <= 0f || ch <= 0f || iw <= 0f || ih <= 0f) return Rect(0f, 0f, 1f, 1f)
    val s = min(cw / iw, ch / ih)
    val w = iw * s
    val h = ih * s
    return Rect((cw - w) / 2f, (ch - h) / 2f, (cw + w) / 2f, (ch + h) / 2f)
}

private fun ratioFor(idx: Int, imgRatio: Float): Float {
    val v = ASPECTS.getOrNull(idx)?.second ?: 0f
    return if (v < 0f) imgRatio else v
}

private fun fitCrop(ratio: Float, iw: Float, ih: Float): CropRect {
    var w = 1f
    var h = (iw / ratio) / ih
    if (h > 1f) {
        h = 1f
        w = (ih * ratio) / iw
    }
    return CropRect((1f - w) / 2f, (1f - h) / 2f, (1f + w) / 2f, (1f + h) / 2f)
}

@Composable
fun EditorScreen(vm: GalleryVM, m: Media) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var src by remember { mutableStateOf<Bitmap?>(null) }
    var thumbs by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var st by remember { mutableStateOf(EditState()) }
    var committed by remember { mutableStateOf(EditState()) }
    val undo = remember { mutableStateListOf<EditState>() }
    val redo = remember { mutableStateListOf<EditState>() }
    var tool by remember { mutableIntStateOf(0) }
    var adjIdx by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var showOriginal by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var selText by remember { mutableStateOf<Long?>(null) }
    var textDialog by remember { mutableStateOf("") }
    var discard by remember { mutableStateOf(false) }
    var brushColor by remember { mutableIntStateOf(PALETTE[2]) }
    var brushSize by remember { mutableFloatStateOf(0.012f) }
    var brushMode by remember { mutableIntStateOf(INK_PEN) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    fun commit() {
        if (st != committed) {
            undo.add(committed)
            redo.clear()
            committed = st
        }
    }
    fun apply(ns: EditState) { st = ns; commit() }
    fun doUndo() {
        if (undo.isNotEmpty()) { redo.add(st); st = undo.removeAt(undo.lastIndex); committed = st }
    }
    fun doRedo() {
        if (redo.isNotEmpty()) { undo.add(st); st = redo.removeAt(redo.lastIndex); committed = st }
    }

    LaunchedEffect(m.path) {
        val b = withContext(Dispatchers.IO) { try { Repo.loadBitmap(m.path, 1280) } catch (e: Throwable) { null } }
        if (b == null) {
            vm.toast = tr("Could not open the image for editing", "No se pudo abrir la imagen para editar")
            vm.pop()
            return@LaunchedEffect
        }
        src = b
        thumbs = withContext(Dispatchers.Default) {
            val t = Pipeline.squareThumb(b, 120)
            Filters.all.indices.map { Pipeline.render(t, EditState(filter = it)) }
        }
    }

    // en modo recorte se ve la imagen completa (sin recorte ni texto/dibujo)
    // y al escribir o dibujar se ve sin marco, para que el dedo coincida con la foto
    val renderKey = when (tool) {
        2 -> st.copy(crop = CropRect(), cropRatio = 0, texts = emptyList(), strokes = emptyList(), frame = 0)
        3, 4 -> st.copy(frame = 0)
        else -> st
    }
    LaunchedEffect(src, renderKey, tool == 2) {
        val s = src ?: return@LaunchedEffect
        preview = withContext(Dispatchers.Default) { Pipeline.render(s, renderKey, forCrop = tool == 2) }
    }

    BackHandler { if (st != EditState()) discard = true else vm.pop() }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
                navigationIcon = {
                    IconButton(onClick = { if (st != EditState()) discard = true else vm.pop() }) { Icon(Icons.Default.Close, tr("Close", "Cerrar")) }
                },
                title = {},
                actions = {
                    IconButton(enabled = undo.isNotEmpty(), onClick = { doUndo() }) {
                        Icon(Icons.Default.Undo, tr("Undo", "Deshacer"), modifier = Modifier.alpha(if (undo.isNotEmpty()) 1f else 0.35f))
                    }
                    IconButton(enabled = redo.isNotEmpty(), onClick = { doRedo() }) {
                        Icon(Icons.Default.Redo, tr("Redo", "Rehacer"), modifier = Modifier.alpha(if (redo.isNotEmpty()) 1f else 0.35f))
                    }
                    IconButton(enabled = src != null, onClick = { src?.let { apply(Pipeline.auto(it, st)); vm.toast = tr("Enhanced", "Foto mejorada") } }) {
                        Icon(Icons.Default.AutoFixHigh, tr("Auto enhance", "Mejorar sola"))
                    }
                    Box(
                        Modifier.size(48.dp).pointerInput(Unit) {
                            detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
                        },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.Compare, tr("Hold to see the original", "Mantén para ver el original")) }
                    Button(
                        enabled = !saving && src != null,
                        onClick = {
                            if (st == EditState()) {
                                vm.toast = tr("No changes made", "No hiciste cambios")
                            } else {
                                saving = true
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) { Pipeline.saveEdited(ctx, m, st) }
                                    saving = false
                                    vm.toast = if (ok) tr("Saved as a copy (_edit)", "Guardada como copia (_edit)") else tr("Could not save", "No se pudo guardar")
                                    if (ok) { vm.refresh(); vm.pop() }
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) { Text(tr("Save", "Guardar")) }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Box(
                Modifier.weight(1f).fillMaxWidth().onSizeChanged { box = it },
                contentAlignment = Alignment.Center
            ) {
                val shown = if (showOriginal) src else preview
                if (shown != null) {
                    Image(shown.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    val iw = shown.width.toFloat()
                    val ih = shown.height.toFloat()
                    val fit = fitRect(box.width.toFloat(), box.height.toFloat(), iw, ih)
                    if (!showOriginal) when (tool) {
                        2 -> CropOverlay(
                            fit = fit, crop = st.crop, ratio = ratioFor(st.cropRatio, iw / ih), iw = iw, ih = ih,
                            onChange = { st = st.copy(crop = it) }, onDone = { commit() }
                        )
                        3 -> TextLayer(
                            fit = fit, texts = st.texts, selId = selText,
                            onSelect = { selText = it },
                            onMove = { id, dx, dy ->
                                st = st.copy(texts = st.texts.map {
                                    if (it.id == id) it.copy(x = (it.x + dx).coerceIn(0f, 1f), y = (it.y + dy).coerceIn(0f, 1f)) else it
                                })
                            },
                            onEnd = { commit() }
                        )
                        4 -> DrawLayer(
                            fit = fit, color = brushColor, widthNorm = brushSize, mode = brushMode,
                            onStroke = { apply(st.copy(strokes = st.strokes + it)) }
                        )
                    }
                } else {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                if (saving) {
                    Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 132.dp).padding(vertical = 8.dp)) {
                    when (tool) {
                        0 -> FilterPanel(st, thumbs, onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() })
                        1 -> AdjustPanel(st, adjIdx, { adjIdx = it }, onLive = { st = it }, onCommit = { commit() })
                        2 -> {
                            val pv = preview
                            val iw = pv?.width?.toFloat() ?: 1f
                            val ih = pv?.height?.toFloat() ?: 1f
                            CropPanel(
                                st = st, iw = iw, ih = ih,
                                onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() }
                            )
                        }
                        3 -> TextPanel(
                            st = st, selId = selText,
                            onSelect = { selText = it },
                            onAdd = { textDialog = "new" },
                            onSticker = { e ->
                                val id = System.nanoTime()
                                apply(st.copy(texts = st.texts + TextItem(id, e, 0.5f, 0.5f, 0.18f, PALETTE[0], false)))
                                selText = id
                            },
                            onEdit = { textDialog = "edit" },
                            onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() }
                        )
                        5 -> FramePanel(st) { apply(it) }
                        else -> DrawPanel(
                            st = st, mode = brushMode, onMode = { brushMode = it },
                            color = brushColor, onColor = { brushColor = it },
                            size = brushSize, onSize = { brushSize = it },
                            onApply = { apply(it) }
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().navigationBarsPadding()) {
                    val tabs = listOf(
                        tr("Filters", "Filtros") to Icons.Default.AutoAwesome,
                        tr("Adjust", "Ajustes") to Icons.Default.Tune,
                        tr("Crop", "Recorte") to Icons.Default.Crop,
                        tr("Text", "Texto") to Icons.Default.TextFields,
                        tr("Draw", "Dibujo") to Icons.Default.Brush,
                        tr("Frame", "Marco") to Icons.Default.FilterFrames
                    )
                    tabs.forEachIndexed { i, (label, icon) ->
                        val on = tool == i
                        Column(
                            Modifier.weight(1f).clickable { tool = i }.padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(icon, label, tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                label, fontSize = 11.sp,
                                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    }

    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(tr("Discard changes?", "¿Descartar los cambios?")) },
            text = { Text(tr("Your edits will be lost. The original is not touched.", "Perderás lo que editaste. El original no se toca.")) },
            confirmButton = { TextButton(onClick = { discard = false; vm.pop() }) { Text(tr("Discard", "Descartar"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text(tr("Keep editing", "Seguir editando")) } }
        )
    }
    if (textDialog == "new") {
        TextInputDialog(tr("Add text", "Añadir texto"), "", tr("Add", "Añadir"), { textDialog = "" }) { t ->
            textDialog = ""
            val id = System.nanoTime()
            apply(st.copy(texts = st.texts + TextItem(id, t, 0.5f, 0.5f, 0.07f, PALETTE[0], true)))
            selText = id
        }
    }
    if (textDialog == "edit") {
        val cur = st.texts.firstOrNull { it.id == selText }
        if (cur == null) textDialog = "" else {
            TextInputDialog(tr("Edit text", "Editar texto"), cur.text, tr("Save", "Guardar"), { textDialog = "" }) { t ->
                textDialog = ""
                apply(st.copy(texts = st.texts.map { if (it.id == cur.id) it.copy(text = t) else it }))
            }
        }
    }
}

// ---------------------------------------------------------------- paneles

@Composable
private fun FilterPanel(st: EditState, thumbs: List<Bitmap>, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    Column {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Filters.all.size) { i ->
                val on = st.filter == i
                Column(Modifier.clickable { onApply(st.copy(filter = i, filterAmt = 1f)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(68.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF222222))
                            .border(if (on) 2.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
                    ) {
                        thumbs.getOrNull(i)?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                    Text(
                        label(Filters.all[i].name), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp),
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (st.filter != 0) {
            LabeledSlider(tr("Strength", "Intensidad"), st.filterAmt * 100f, 0f, 100f, onChange = { onLive(st.copy(filterAmt = it / 100f)) }, onFinish = onCommit)
        }
    }
}

@Composable
private fun AdjustPanel(st: EditState, idx: Int, onIdx: (Int) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val a = ADJ[idx]
    Column {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ADJ.size) { i ->
                val ad = ADJ[i]
                val used = ad.get(st) != 0f
                FilterChip(
                    selected = idx == i,
                    onClick = { onIdx(i) },
                    label = { Text(label(ad.label) + if (used) " •" else "") }
                )
            }
        }
        LabeledSlider(
            label(a.label), a.get(st), a.min, a.max,
            onChange = { onLive(a.set(st, it)) },
            onFinish = onCommit,
            onReset = { onLive(a.set(st, 0f)); onCommit() }
        )
    }
}

@Composable
private fun CropPanel(st: EditState, iw: Float, ih: Float, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    Column {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ASPECTS.size) { i ->
                FilterChip(
                    selected = st.cropRatio == i,
                    onClick = {
                        val r = ratioFor(i, iw / ih)
                        onApply(st.copy(cropRatio = i, crop = if (r > 0f) fitCrop(r, iw, ih) else st.crop))
                    },
                    label = { Text(label(ASPECTS[i].first)) }
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            IconButton(onClick = { onApply(st.copy(rot = (st.rot + 3) % 4, crop = CropRect(), cropRatio = 0)) }) { Icon(Icons.Default.RotateLeft, tr("Rotate left", "Girar izquierda")) }
            IconButton(onClick = { onApply(st.copy(rot = (st.rot + 1) % 4, crop = CropRect(), cropRatio = 0)) }) { Icon(Icons.Default.RotateRight, tr("Rotate right", "Girar derecha")) }
            IconButton(onClick = { onApply(st.copy(flip = !st.flip)) }) { Icon(Icons.Default.Flip, tr("Flip", "Voltear")) }
            TextButton(onClick = { onApply(st.copy(crop = CropRect(), cropRatio = 0, straighten = 0f)) }) { Text(tr("Reset", "Restablecer")) }
        }
        LabeledSlider(tr("Straighten", "Enderezar"), st.straighten, -45f, 45f, onChange = { onLive(st.copy(straighten = it)) }, onFinish = onCommit, unit = "°")
    }
}

@Composable
private fun TextPanel(
    st: EditState, selId: Long?, onSelect: (Long?) -> Unit, onAdd: () -> Unit, onSticker: (String) -> Unit, onEdit: () -> Unit,
    onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit
) {
    val sel = st.texts.firstOrNull { it.id == selId }
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAdd) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text(tr("Add text", "Añadir texto")) }
            if (sel != null) {
                TextButton(onClick = onEdit) { Text(tr("Edit", "Editar")) }
                IconButton(onClick = { onApply(st.copy(texts = st.texts.map { if (it.id == sel.id) it.copy(bold = !it.bold) else it })) }) {
                    Icon(Icons.Default.FormatBold, tr("Bold", "Negrita"), tint = if (sel.bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { onApply(st.copy(texts = st.texts.filter { it.id != sel.id })); onSelect(null) }) { Icon(Icons.Default.Delete, tr("Remove text", "Quitar texto")) }
            }
        }
        if (sel != null) {
            ColorRow(sel.color) { c -> onApply(st.copy(texts = st.texts.map { if (it.id == sel.id) it.copy(color = c) else it })) }
            LabeledSlider(tr("Size", "Tamaño"), sel.size * 100f, 2f, 45f,
                onChange = { v -> onLive(st.copy(texts = st.texts.map { if (it.id == sel.id) it.copy(size = v / 100f) else it })) },
                onFinish = onCommit)
            TextButton(onClick = { onSelect(null) }, modifier = Modifier.padding(start = 8.dp)) { Text(tr("Done", "Listo")) }
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(STICKERS) { e ->
                    Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0x14FFFFFF)).clickable { onSticker(e) }, contentAlignment = Alignment.Center) {
                        Text(e, fontSize = 24.sp)
                    }
                }
            }
            Text(
                if (st.texts.isEmpty()) tr("Add text and drag it over the photo.", "Añade un texto y arrástralo sobre la foto.") else tr("Tap a text on the photo to edit it.", "Toca un texto en la foto para editarlo."),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FramePanel(st: EditState, onApply: (EditState) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(FRAMES.size) { i ->
            FilterChip(selected = st.frame == i, onClick = { onApply(st.copy(frame = i)) }, label = { Text(label(FRAMES[i])) })
        }
    }
}

@Composable
private fun DrawPanel(st: EditState, mode: Int, onMode: (Int) -> Unit, color: Int, onColor: (Int) -> Unit, size: Float, onSize: (Float) -> Unit, onApply: (EditState) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(tr("Pen", "Lápiz"), tr("Marker", "Resaltador"), tr("Pixelate", "Pixelar")).forEachIndexed { i, l ->
                FilterChip(selected = mode == i, onClick = { onMode(i) }, label = { Text(l) })
            }
        }
        if (mode == INK_PIXEL) Text(tr("Swipe over faces or data to hide them.", "Pasa el dedo sobre caras o datos para taparlos."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else ColorRow(color, onColor)
        LabeledSlider(tr("Thickness", "Grosor"), size * 1000f, 3f, 40f, onChange = { onSize(it / 1000f) }, onFinish = {})
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = st.strokes.isNotEmpty(), onClick = { onApply(st.copy(strokes = st.strokes.dropLast(1))) }) { Text(tr("Undo stroke", "Deshacer trazo")) }
            TextButton(enabled = st.strokes.isNotEmpty(), onClick = { onApply(st.copy(strokes = emptyList())) }) { Text(tr("Clear all", "Borrar todo")) }
        }
    }
}

@Composable
private fun ColorRow(selected: Int, onPick: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(PALETTE) { c ->
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) MaterialTheme.colorScheme.primary else Color(0xFF666666), CircleShape)
                    .clickable { onPick(c) }
            )
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String, value: Float, min: Float, max: Float,
    onChange: (Float) -> Unit, onFinish: () -> Unit, onReset: (() -> Unit)? = null, unit: String = ""
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(84.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = value.coerceIn(min, max), onValueChange = onChange, onValueChangeFinished = onFinish, valueRange = min..max, modifier = Modifier.weight(1f))
        Text(
            "${value.roundToInt()}$unit", Modifier.width(44.dp).let { mod -> if (onReset != null) mod.clickable { onReset() } else mod },
            fontSize = 13.sp, color = MaterialTheme.colorScheme.primary
        )
    }
}

// ---------------------------------------------------------------- capas sobre la foto

@Composable
private fun CropOverlay(
    fit: Rect, crop: CropRect, ratio: Float, iw: Float, ih: Float,
    onChange: (CropRect) -> Unit, onDone: () -> Unit
) {
    val cropNow by rememberUpdatedState(crop)
    val onChangeNow by rememberUpdatedState(onChange)
    val onDoneNow by rememberUpdatedState(onDone)
    val accent = MaterialTheme.colorScheme.primary

    Canvas(
        Modifier.fillMaxSize().pointerInput(fit, ratio) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val c0 = cropNow
                val l = fit.left + c0.l * fit.width
                val t = fit.top + c0.t * fit.height
                val r = fit.left + c0.r * fit.width
                val b = fit.top + c0.b * fit.height
                val th = 56.dp.toPx()
                val corners = listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b))
                val ci = corners.indexOfFirst { (it - down.position).getDistance() < th }
                val mode = if (ci >= 0) ci else if (down.position.x in l..r && down.position.y in t..b) 4 else -1
                if (mode < 0) return@awaitEachGesture
                var cur = c0
                do {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.first()
                    if (ch.positionChanged()) {
                        val nx = ((ch.position.x - fit.left) / fit.width).coerceIn(0f, 1f)
                        val ny = ((ch.position.y - fit.top) / fit.height).coerceIn(0f, 1f)
                        val min = 0.08f
                        var nl = cur.l
                        var nt = cur.t
                        var nr = cur.r
                        var nb = cur.b
                        if (mode == 4) {
                            val dx = (ch.position.x - ch.previousPosition.x) / fit.width
                            val dy = (ch.position.y - ch.previousPosition.y) / fit.height
                            val w = cur.r - cur.l
                            val h = cur.b - cur.t
                            nl = (cur.l + dx).coerceIn(0f, 1f - w)
                            nt = (cur.t + dy).coerceIn(0f, 1f - h)
                            nr = nl + w
                            nb = nt + h
                        } else {
                            if (mode == 0 || mode == 2) nl = nx.coerceAtMost(cur.r - min) else nr = nx.coerceAtLeast(cur.l + min)
                            if (mode == 0 || mode == 1) nt = ny.coerceAtMost(cur.b - min) else nb = ny.coerceAtLeast(cur.t + min)
                            if (ratio > 0f) {
                                val w = nr - nl
                                val h = (w * iw / ratio) / ih
                                if (mode == 0 || mode == 1) nt = nb - h else nb = nt + h
                                if (nt < 0f) {
                                    nt = 0f
                                    val ww = (nb - nt) * ih * ratio / iw
                                    if (mode == 0 || mode == 2) nl = nr - ww else nr = nl + ww
                                }
                                if (nb > 1f) {
                                    nb = 1f
                                    val ww = (nb - nt) * ih * ratio / iw
                                    if (mode == 0 || mode == 2) nl = nr - ww else nr = nl + ww
                                }
                                nl = nl.coerceIn(0f, 1f)
                                nr = nr.coerceIn(0f, 1f)
                            }
                        }
                        cur = CropRect(nl, nt, nr, nb)
                        onChangeNow(cur)
                        ch.consume()
                    }
                } while (ev.changes.any { it.pressed })
                onDoneNow()
            }
        }
    ) {
        val l = fit.left + crop.l * fit.width
        val t = fit.top + crop.t * fit.height
        val r = fit.left + crop.r * fit.width
        val b = fit.top + crop.b * fit.height
        val dim = Color(0xAA000000)
        drawRect(dim, Offset(fit.left, fit.top), Size(fit.width, t - fit.top))
        drawRect(dim, Offset(fit.left, b), Size(fit.width, fit.bottom - b))
        drawRect(dim, Offset(fit.left, t), Size(l - fit.left, b - t))
        drawRect(dim, Offset(r, t), Size(fit.right - r, b - t))
        drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(2.dp.toPx()))
        val gl = Color(0x66FFFFFF)
        for (k in 1..2) {
            val gx = l + (r - l) * k / 3f
            val gy = t + (b - t) * k / 3f
            drawLine(gl, Offset(gx, t), Offset(gx, b), 1.dp.toPx())
            drawLine(gl, Offset(l, gy), Offset(r, gy), 1.dp.toPx())
        }
        val hl = 22.dp.toPx()
        val sw = 4.dp.toPx()
        for ((cx, cy, sx, sy) in listOf(listOf(l, t, 1f, 1f), listOf(r, t, -1f, 1f), listOf(l, b, 1f, -1f), listOf(r, b, -1f, -1f))) {
            drawLine(accent, Offset(cx, cy), Offset(cx + sx * hl, cy), sw)
            drawLine(accent, Offset(cx, cy), Offset(cx, cy + sy * hl), sw)
        }
    }
}

@Composable
private fun TextLayer(
    fit: Rect, texts: List<TextItem>, selId: Long?,
    onSelect: (Long?) -> Unit, onMove: (Long, Float, Float) -> Unit, onEnd: () -> Unit
) {
    val textsNow by rememberUpdatedState(texts)
    val selNow by rememberUpdatedState(selId)
    val onSelectNow by rememberUpdatedState(onSelect)
    val onMoveNow by rememberUpdatedState(onMove)
    val onEndNow by rememberUpdatedState(onEnd)
    val accent = MaterialTheme.colorScheme.primary

    fun nearest(p: Offset): Long? = textsNow.minByOrNull {
        hypot(fit.left + it.x * fit.width - p.x, fit.top + it.y * fit.height - p.y)
    }?.id

    Canvas(
        Modifier.fillMaxSize()
            .pointerInput(fit) { detectTapGestures { p -> onSelectNow(nearest(p)) } }
            .pointerInput(fit) {
                detectDragGestures(
                    onDragStart = { p -> nearest(p)?.let { onSelectNow(it) } },
                    onDragEnd = { onEndNow() },
                    onDragCancel = { onEndNow() }
                ) { change, d ->
                    change.consume()
                    selNow?.let { onMoveNow(it, d.x / fit.width, d.y / fit.height) }
                }
            }
    ) {
        textsNow.firstOrNull { it.id == selNow }?.let { t ->
            val w = (t.text.split('\n').maxOf { it.length } * t.size * fit.width * 0.58f).coerceAtLeast(40.dp.toPx())
            val h = t.size * fit.width * 1.3f * t.text.split('\n').size
            val cx = fit.left + t.x * fit.width
            val cy = fit.top + t.y * fit.height
            drawRect(accent, Offset(cx - w / 2f - 8f, cy - h / 2f - 8f), Size(w + 16f, h + 16f), style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun DrawLayer(fit: Rect, color: Int, widthNorm: Float, mode: Int, onStroke: (InkStroke) -> Unit) {
    val live = remember { mutableStateListOf<Offset>() }
    val colorNow by rememberUpdatedState(color)
    val widthNow by rememberUpdatedState(widthNorm)
    val onStrokeNow by rememberUpdatedState(onStroke)
    val modeNow by rememberUpdatedState(mode)

    fun finish() {
        if (live.isNotEmpty()) {
            val pts = ArrayList<Float>(live.size * 2)
            for (o in live) {
                pts.add(((o.x - fit.left) / fit.width).coerceIn(0f, 1f))
                pts.add(((o.y - fit.top) / fit.height).coerceIn(0f, 1f))
            }
            onStrokeNow(InkStroke(colorNow, widthNow, pts, modeNow))
        }
        live.clear()
    }

    Canvas(
        Modifier.fillMaxSize().pointerInput(fit) {
            detectDragGestures(
                onDragStart = { p -> live.clear(); live.add(p) },
                onDragEnd = { finish() },
                onDragCancel = { live.clear() }
            ) { change, _ ->
                change.consume()
                live.add(change.position)
            }
        }
    ) {
        val ink = when (mode) { INK_PIXEL -> Color(0xAAB0B0B0); INK_MARKER -> Color(color).copy(alpha = 0.4f); else -> Color(color) }
        val thick = widthNorm * inkScale(mode) * fit.width
        if (live.size == 1) {
            drawCircle(ink, thick / 2f, live[0])
        } else if (live.size > 1) {
            val path = Path()
            path.moveTo(live[0].x, live[0].y)
            for (i in 1 until live.size) path.lineTo(live[i].x, live[i].y)
            drawPath(path, ink, style = Stroke(width = thick, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
