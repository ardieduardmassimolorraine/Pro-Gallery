package com.progallery.app

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val PALETTE: List<Int> = listOf(
    0xFFFFFFFF, 0xFF111114, 0xFFE5484D, 0xFFF76B15, 0xFFFFC53D,
    0xFF30A46C, 0xFF12A594, 0xFF3E63DD, 0xFF8E4EC6, 0xFFE93D82, 0xFFF2D5B1, 0xFF7C5E43
).map { it.toInt() }

private val ASPECTS = listOf(
    "Libre" to 0f, "Original" to -1f, "1:1" to 1f, "4:5" to 0.8f, "4:3" to 4f / 3f, "3:4" to 3f / 4f,
    "16:9" to 16f / 9f, "9:16" to 9f / 16f, "3:2" to 1.5f, "2:3" to 2f / 3f
)

private class Adj(
    val label: String,
    val icon: ImageVector,
    val min: Float,
    val get: (EditState) -> Float,
    val set: (EditState, Float) -> EditState
)

private val ADJ = listOf(
    Adj("Brillo", Icons.Default.LightMode, -100f, { it.brightness }, { s, v -> s.copy(brightness = v) }),
    Adj("Contraste", Icons.Default.Contrast, -100f, { it.contrast }, { s, v -> s.copy(contrast = v) }),
    Adj("Exposición", Icons.Default.Exposure, -100f, { it.exposure }, { s, v -> s.copy(exposure = v) }),
    Adj("Luces", Icons.Default.WbSunny, -100f, { it.highlights }, { s, v -> s.copy(highlights = v) }),
    Adj("Sombras", Icons.Default.Tonality, -100f, { it.shadows }, { s, v -> s.copy(shadows = v) }),
    Adj("Saturación", Icons.Default.Palette, -100f, { it.saturation }, { s, v -> s.copy(saturation = v) }),
    Adj("Calidez", Icons.Default.Thermostat, -100f, { it.warmth }, { s, v -> s.copy(warmth = v) }),
    Adj("Tinte", Icons.Default.InvertColors, -100f, { it.tint }, { s, v -> s.copy(tint = v) }),
    Adj("Nitidez", Icons.Default.ChangeHistory, 0f, { it.sharpen }, { s, v -> s.copy(sharpen = v) }),
    Adj("Desvanecer", Icons.Default.Opacity, 0f, { it.fade }, { s, v -> s.copy(fade = v) }),
    Adj("Viñeta", Icons.Default.Vignette, 0f, { it.vignette }, { s, v -> s.copy(vignette = v) }),
    Adj("Grano", Icons.Default.Grain, 0f, { it.grain }, { s, v -> s.copy(grain = v) })
)

private const val TOOL_FILTERS = 0
private const val TOOL_ADJUST = 1
private const val TOOL_CROP = 2
private const val TOOL_TEXT = 3
private const val TOOL_DRAW = 4
private const val TOOL_FRAME = 5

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

/** Lo que obliga a preparar de nuevo las imágenes (lo demás se pinta al momento). */
private data class Work(
    val rot: Int, val flip: Boolean, val straighten: Float, val crop: CropRect,
    val highlights: Float, val shadows: Float, val sharpen: Float,
    val filter: Int, val soft: Boolean, val mosaic: Boolean
)

@Composable
fun EditorScreen(vm: GalleryVM, m: Media) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var src by remember { mutableStateOf<Bitmap?>(null) }
    var thumbs by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var layers by remember { mutableStateOf<Layers?>(null) }
    var st by remember { mutableStateOf(EditState()) }
    var committed by remember { mutableStateOf(EditState()) }
    val undo = remember { mutableStateListOf<EditState>() }
    val redo = remember { mutableStateListOf<EditState>() }
    var tool by remember { mutableIntStateOf(TOOL_FILTERS) }
    var adjIdx by remember { mutableIntStateOf(0) }
    var showOriginal by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var selText by remember { mutableStateOf<Long?>(null) }
    var typing by remember { mutableStateOf<TextItem?>(null) }
    var discard by remember { mutableStateOf(false) }
    var brushColor by remember { mutableIntStateOf(PALETTE[2]) }
    var brushSize by remember { mutableFloatStateOf(0.012f) }
    var brushMode by remember { mutableIntStateOf(INK_PEN) }

    val changed = st != EditState()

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
        val b = withContext(Dispatchers.IO) { try { Repo.loadBitmap(m.path, 1440) } catch (e: Throwable) { null } }
        if (b == null) {
            vm.toast = tr("Could not open the image for editing", "No se pudo abrir la imagen para editar")
            vm.pop()
            return@LaunchedEffect
        }
        src = b
        thumbs = withContext(Dispatchers.Default) {
            val t = Pipeline.squareThumb(b, 150)
            Filters.all.indices.map { Pipeline.render(t, EditState(filter = it)) }
        }
    }

    // las imágenes se preparan en segundo plano; mientras tanto se sigue viendo la anterior
    LaunchedEffect(src) {
        val s = src ?: return@LaunchedEffect
        var baseKey: List<Any>? = null
        var base: Bitmap = s
        var toneKey: List<Any>? = null
        var photo: Bitmap = s
        var lookKey: List<Any>? = null
        var look: Bitmap? = null
        snapshotFlow {
            Work(
                st.rot, st.flip, st.straighten, if (tool == TOOL_CROP) CropRect() else st.crop,
                st.highlights, st.shadows, st.sharpen, st.filter, st.frame == 1, st.strokes.any { it.mode == INK_PIXEL } || (tool == TOOL_DRAW && brushMode == INK_PIXEL)
            )
        }.conflate().collect { w ->
            layers = withContext(Dispatchers.Default) {
                val k1 = listOf(w.rot, w.flip, w.straighten, w.crop)
                if (k1 != baseKey) { base = Pipeline.geometry(s, w.rot, w.flip, w.straighten, w.crop); baseKey = k1 }
                val k2 = listOf<Any>(k1, w.highlights, w.shadows, w.sharpen)
                if (k2 != toneKey) { photo = Pipeline.tone(base, w.highlights, w.shadows, w.sharpen); toneKey = k2 }
                val k3 = listOf<Any>(k2, w.filter)
                if (k3 != lookKey) { look = Pipeline.look(photo, w.filter); lookKey = k3 }
                Layers(photo, look, if (w.mosaic) Pipeline.mosaic(photo) else null, if (w.soft) Pipeline.soft(photo) else null)
            }
        }
    }

    fun close() { if (changed) discard = true else vm.pop() }
    BackHandler { if (typing != null) typing = null else close() }

    fun save() {
        if (!changed) {
            vm.toast = tr("No changes made", "No hiciste cambios")
            return
        }
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { Pipeline.saveEdited(ctx, m, st) }
            saving = false
            vm.toast = if (ok) tr("Saved as a copy (_edit)", "Guardada como copia (_edit)") else tr("Could not save", "No se pudo guardar")
            if (ok) { vm.refresh(); vm.pop() }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { close() }) { Icon(Icons.Default.Close, tr("Close", "Cerrar")) }
                IconButton(enabled = undo.isNotEmpty(), onClick = { doUndo() }) {
                    Icon(Icons.Default.Undo, tr("Undo", "Deshacer"), Modifier.alpha(if (undo.isNotEmpty()) 1f else 0.3f))
                }
                IconButton(enabled = redo.isNotEmpty(), onClick = { doRedo() }) {
                    Icon(Icons.Default.Redo, tr("Redo", "Rehacer"), Modifier.alpha(if (redo.isNotEmpty()) 1f else 0.3f))
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(48.dp).pointerInput(Unit) {
                        detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
                    },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Compare, tr("Hold to see the original", "Mantén para ver el original")) }
                IconButton(enabled = src != null, onClick = { src?.let { apply(Pipeline.auto(it, st)); vm.toast = tr("Enhanced", "Foto mejorada") } }) {
                    Icon(Icons.Default.AutoFixHigh, tr("Auto enhance", "Mejorar sola"))
                }
                Button(
                    enabled = !saving && src != null, onClick = { save() },
                    contentPadding = PaddingValues(horizontal = 18.dp), modifier = Modifier.padding(horizontal = 6.dp)
                ) { Text(tr("Save", "Guardar"), maxLines = 1) }
            }

            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                val shown = layers
                val original = src
                if (shown != null && original != null) {
                    Stage(
                        layers = if (showOriginal) Layers(original, null, null, null) else shown,
                        st = if (showOriginal) EditState() else st,
                        tool = if (showOriginal) -1 else tool,
                        selId = selText,
                        brushColor = brushColor, brushSize = brushSize, brushMode = brushMode,
                        onLive = { st = it }, onCommit = { commit() },
                        onSelect = { selText = it }, onType = { typing = it },
                        onStroke = { apply(st.copy(strokes = st.strokes + it)) },
                        onErase = { index -> if (index in st.strokes.indices) st = st.copy(strokes = st.strokes.filterIndexed { i, _ -> i != index }) }
                    )
                } else CircularProgressIndicator(Modifier.align(Alignment.Center))
                if (changed && !showOriginal) Row(
                    Modifier.align(Alignment.TopCenter).padding(top = 6.dp).clip(CircleShape).background(Color(0xB3000000))
                        .clickable { apply(EditState()); selText = null; vm.toast = tr("Back to the original (you can undo)", "Volvió al original (puedes deshacer)") }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Restore, null, Modifier.size(16.dp), tint = Color.White)
                    Text(tr("Remove all changes", "Quitar todo"), Modifier.padding(start = 6.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                if (showOriginal) Text(
                    "Original", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp).clip(CircleShape).background(Color(0xB3000000)).padding(horizontal = 14.dp, vertical = 8.dp)
                )
                if (saving) Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }

            Box(Modifier.fillMaxWidth().height(192.dp), contentAlignment = Alignment.Center) {
                when (tool) {
                    TOOL_FILTERS -> FilterPanel(st, thumbs, onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() })
                    TOOL_ADJUST -> AdjustPanel(st, adjIdx, { adjIdx = it }, onLive = { st = it }, onCommit = { commit() })
                    TOOL_CROP -> CropPanel(st, layers?.photo, onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() })
                    TOOL_TEXT -> TextPanel(
                        st, selText,
                        onAdd = { typing = TextItem(0L, "", 0.5f, 0.5f, 0.09f, PALETTE[0]) },
                        onEdit = { typing = it },
                        onRemove = { t -> apply(st.copy(texts = st.texts.filter { it.id != t.id })); selText = null }
                    )
                    TOOL_DRAW -> DrawPanel(
                        brushMode, { brushMode = it; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) },
                        brushColor, { brushColor = it }, brushSize, { brushSize = it }
                    )
                    TOOL_FRAME -> FramePanel(st, layers?.photo) { apply(it) }
                }
            }

            Row(Modifier.fillMaxWidth()) {
                val tabs = listOf(
                    Triple(tr("Filters", "Filtros"), Icons.Default.AutoAwesome, TOOL_FILTERS),
                    Triple(tr("Adjust", "Ajustes"), Icons.Default.Tune, TOOL_ADJUST),
                    Triple(tr("Crop", "Recorte"), Icons.Default.Crop, TOOL_CROP),
                    Triple(tr("Text", "Texto"), Icons.Default.TextFields, TOOL_TEXT),
                    Triple(tr("Draw", "Dibujo"), Icons.Default.Brush, TOOL_DRAW),
                    Triple(tr("Frame", "Marco"), Icons.Default.FilterFrames, TOOL_FRAME),
                    Triple(tr("Join", "Unir"), Icons.Default.AutoAwesomeMosaic, -1)
                )
                tabs.forEach { (name, icon, id) ->
                    val on = tool == id
                    val color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                            .clickable { if (id >= 0) tool = id else vm.push(Screen.Collage(listOf(m))) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) { Icon(icon, null, Modifier.size(26.dp), tint = color) }
                        Text(name, fontSize = 11.sp, color = color, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }

        typing?.let { item ->
            TextComposer(item, onCancel = { typing = null }) { result ->
                typing = null
                if (result.text.isBlank()) {
                    if (result.id != 0L) apply(st.copy(texts = st.texts.filter { it.id != result.id }))
                } else if (result.id == 0L) {
                    val id = System.nanoTime()
                    apply(st.copy(texts = st.texts + result.copy(id = id)))
                    selText = id
                } else apply(st.copy(texts = st.texts.map { if (it.id == result.id) result else it }))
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
}

// ---------------------------------------------------------------- la foto

/**
 * La foto con todo encima, pintada al momento (nada se vuelve a calcular al mover un texto
 * o un control), y los gestos de la herramienta elegida.
 */
@Composable
private fun Stage(
    layers: Layers, st: EditState, tool: Int, selId: Long?,
    brushColor: Int, brushSize: Float, brushMode: Int,
    onLive: (EditState) -> Unit, onCommit: () -> Unit,
    onSelect: (Long?) -> Unit, onType: (TextItem) -> Unit,
    onStroke: (InkStroke) -> Unit, onErase: (Int) -> Unit
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val margin = with(LocalDensity.current) { 14.dp.toPx() }
    val cropping = tool == TOOL_CROP
    val frame = if (cropping) 0 else st.frame
    val box = Pipeline.frameBox(frame, layers.photo.width, layers.photo.height)
    val scale = if (size.width == 0) 0f else min((size.width - margin * 2) / box.width, (size.height - margin * 2) / box.height)
    val left = (size.width - box.width * scale) / 2f
    val top = (size.height - box.height * scale) / 2f
    // dónde quedó la foto en la pantalla
    val fit = Rect(
        Offset(left + box.left * scale, top + box.top * scale),
        Size(layers.photo.width * scale, layers.photo.height * scale)
    )
    val live = remember { mutableStateListOf<Offset>() }

    fun normalized(points: List<Offset>): List<Float> {
        val pts = ArrayList<Float>(points.size * 2)
        for (o in points) {
            pts.add(((o.x - fit.left) / fit.width).coerceIn(0f, 1f))
            pts.add(((o.y - fit.top) / fit.height).coerceIn(0f, 1f))
        }
        return pts
    }

    Box(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        Canvas(Modifier.fillMaxSize()) {
            if (scale <= 0f) return@Canvas
            drawIntoCanvas { canvas ->
                val c = canvas.nativeCanvas
                c.save()
                c.translate(left, top)
                c.scale(scale, scale)
                c.clipRect(0f, 0f, box.width.toFloat(), box.height.toFloat())
                val shownState = if (cropping) st.copy(texts = emptyList(), strokes = emptyList(), frame = 0) else st
                Pipeline.draw(c, shownState, layers)
                // el trazo que se está haciendo
                if (live.isNotEmpty()) {
                    c.translate(box.left, box.top)
                    c.clipRect(0f, 0f, layers.photo.width.toFloat(), layers.photo.height.toFloat())
                    Pipeline.drawStroke(
                        c, InkStroke(brushColor, brushSize, normalized(live), brushMode),
                        layers.photo.width.toFloat(), layers.photo.height.toFloat(), layers.mosaic, Pipeline.colorMatrix(st)
                    )
                }
                c.restore()
            }
        }
        if (scale > 0f) when (tool) {
            TOOL_CROP -> CropOverlay(
                fit = fit, crop = st.crop, ratio = ratioFor(st.cropRatio, fit.width / fit.height), iw = fit.width, ih = fit.height,
                onChange = { onLive(st.copy(crop = it)) }, onDone = onCommit
            )
            TOOL_TEXT -> TextLayer(fit, layers.photo.width.toFloat(), st, selId, onSelect, onType, onLive, onCommit)
            TOOL_DRAW -> {
                val strokes by rememberUpdatedState(st.strokes)
                val fitNow by rememberUpdatedState(fit)
                val color by rememberUpdatedState(brushColor)
                val width by rememberUpdatedState(brushSize)
                val mode by rememberUpdatedState(brushMode)
                val add by rememberUpdatedState(onStroke)
                val erase by rememberUpdatedState(onErase)
                val done by rememberUpdatedState(onCommit)

                fun hit(p: Offset): Int = strokes.indexOfLast { s ->
                    val reach = s.width * inkScale(s.mode) * fitNow.width / 2f + 36f
                    (0 until s.pts.size - 1 step 2).any { i ->
                        hypot(fitNow.left + s.pts[i] * fitNow.width - p.x, fitNow.top + s.pts[i + 1] * fitNow.height - p.y) < reach
                    }
                }

                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val erasing = mode < 0
                            live.clear()
                            if (erasing) hit(down.position).let { if (it >= 0) erase(it) } else live.add(down.position)
                            do {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.first()
                                if (ch.positionChanged()) {
                                    if (erasing) hit(ch.position).let { if (it >= 0) erase(it) } else live.add(ch.position)
                                    ch.consume()
                                }
                            } while (ev.changes.any { it.pressed })
                            if (erasing) done() else if (live.isNotEmpty()) add(InkStroke(color, width, normalized(live.toList()), mode))
                            live.clear()
                        }
                    }
                )
            }
        }
    }
}

// ---------------------------------------------------------------- texto sobre la foto

private fun turn(p: Offset, degrees: Float): Offset {
    val a = Math.toRadians(degrees.toDouble())
    val c = cos(a).toFloat()
    val s = sin(a).toFloat()
    return Offset(p.x * c - p.y * s, p.x * s + p.y * c)
}

/** Imanta a derecho (0°, 90°…) cuando está casi alineado. */
private fun snapAngle(deg: Float): Float {
    var d = deg % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    val near = (d / 90f).roundToInt() * 90f
    return if (abs(d - near) < 4f) near else d
}

/**
 * Un dedo mueve el texto; dos dedos lo agrandan y lo giran. El elegido tiene además un botón
 * para borrarlo y otro en la esquina para girarlo y agrandarlo con un solo dedo.
 */
@Composable
private fun TextLayer(
    fit: Rect, photoW: Float, st: EditState, selId: Long?,
    onSelect: (Long?) -> Unit, onType: (TextItem) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit
) {
    val stNow by rememberUpdatedState(st)
    val selNow by rememberUpdatedState(selId)
    val fitNow by rememberUpdatedState(fit)
    val select by rememberUpdatedState(onSelect)
    val type by rememberUpdatedState(onType)
    val liveNow by rememberUpdatedState(onLive)
    val done by rememberUpdatedState(onCommit)
    val view = LocalView.current
    val accent = MaterialTheme.colorScheme.primary
    val handle = with(LocalDensity.current) { 15.dp.toPx() }

    fun center(t: TextItem) = Offset(fitNow.left + t.x * fitNow.width, fitNow.top + t.y * fitNow.height)
    fun half(t: TextItem): Offset {
        val (w, h) = Pipeline.textBox(t, photoW)
        val k = fitNow.width / photoW
        return Offset((w * k / 2f).coerceAtLeast(handle), (h * k / 2f).coerceAtLeast(handle))
    }
    fun contains(t: TextItem, p: Offset): Boolean {
        val local = turn(p - center(t), -t.rot)
        val h = half(t)
        return abs(local.x) <= h.x + handle * 0.6f && abs(local.y) <= h.y + handle * 0.6f
    }
    fun corner(t: TextItem, sx: Float, sy: Float): Offset {
        val h = half(t)
        return center(t) + turn(Offset(h.x * sx, h.y * sy), t.rot)
    }
    fun change(id: Long, edit: (TextItem) -> TextItem) {
        liveNow(stNow.copy(texts = stNow.texts.map { if (it.id == id) edit(it) else it }))
    }

    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val selected = stNow.texts.firstOrNull { it.id == selNow }
                if (selected != null && (down.position - corner(selected, -1f, -1f)).getDistance() < handle * 1.7f) {
                    // botón de borrar
                    do { val ev = awaitPointerEvent() } while (ev.changes.any { it.pressed })
                    liveNow(stNow.copy(texts = stNow.texts.filter { it.id != selected.id }))
                    select(null)
                    done()
                    return@awaitEachGesture
                }
                val resizing = selected != null && (down.position - corner(selected, 1f, 1f)).getDistance() < handle * 1.7f
                val hit = if (resizing) selected else stNow.texts.lastOrNull { contains(it, down.position) }
                val wasSelected = hit != null && hit.id == selNow
                if (hit != null) select(hit.id)
                var target = hit?.id ?: selNow
                var moved = false
                var fingers = 1
                var rawAngle = stNow.texts.firstOrNull { it.id == target }?.rot ?: 0f
                var travel = Offset.Zero
                var previous = down.position
                do {
                    val ev = awaitPointerEvent()
                    val t = stNow.texts.firstOrNull { it.id == target }
                    if (ev.changes.size > 1) {
                        fingers = 2
                        if (t != null && ev.changes.all { it.previousPressed && it.pressed }) {
                            rawAngle += ev.calculateRotation()
                            val zoom = ev.calculateZoom()
                            val pan = ev.calculatePan()
                            val angle = snapAngle(rawAngle)
                            change(t.id) {
                                it.copy(
                                    size = (it.size * zoom).coerceIn(0.02f, 0.6f), rot = angle,
                                    x = (it.x + pan.x / fitNow.width).coerceIn(0f, 1f), y = (it.y + pan.y / fitNow.height).coerceIn(0f, 1f)
                                )
                            }
                            moved = true
                        }
                        ev.changes.forEach { it.consume() }
                    } else if (fingers == 1 && t != null && (hit != null)) {
                        val c = ev.changes.first()
                        travel += c.position - c.previousPosition
                        if (!moved && travel.getDistance() > viewConfiguration.touchSlop) moved = true
                        if (moved) {
                            if (resizing) {
                                val mid = center(t)
                                val before = previous - mid
                                val after = c.position - mid
                                val grow = if (before.getDistance() > 1f) after.getDistance() / before.getDistance() else 1f
                                rawAngle += Math.toDegrees((atan2(after.y, after.x) - atan2(before.y, before.x)).toDouble()).toFloat()
                                    .let { d -> if (d > 180f) d - 360f else if (d < -180f) d + 360f else d }
                                val angle = snapAngle(rawAngle)
                                if (angle != t.rot && angle % 90f == 0f) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                change(t.id) { it.copy(size = (it.size * grow).coerceIn(0.02f, 0.6f), rot = angle) }
                            } else {
                                val step = c.position - previous
                                change(t.id) { it.copy(x = (it.x + step.x / fitNow.width).coerceIn(0f, 1f), y = (it.y + step.y / fitNow.height).coerceIn(0f, 1f)) }
                            }
                            c.consume()
                        }
                        previous = c.position
                    }
                } while (ev.changes.any { it.pressed })
                if (moved) done()
                else if (fingers == 1) {
                    if (hit == null) select(null)
                    else if (wasSelected) type(hit)
                }
            }
        }
    ) {
        val t = st.texts.firstOrNull { it.id == selId } ?: return@Canvas
        val h = half(t)
        val mid = center(t)
        val points = listOf(Offset(-h.x, -h.y), Offset(h.x, -h.y), Offset(h.x, h.y), Offset(-h.x, h.y)).map { mid + turn(it, t.rot) }
        for (i in 0..3) {
            drawLine(Color(0x66000000), points[i], points[(i + 1) % 4], 3.5.dp.toPx())
            drawLine(Color.White, points[i], points[(i + 1) % 4], 1.5.dp.toPx())
        }
        // borrar (arriba a la izquierda) y girar/agrandar (abajo a la derecha)
        drawCircle(Color.White, handle, points[0])
        val k = handle * 0.4f
        drawLine(Color(0xFF222228), points[0] + Offset(-k, -k), points[0] + Offset(k, k), 2.5.dp.toPx())
        drawLine(Color(0xFF222228), points[0] + Offset(k, -k), points[0] + Offset(-k, k), 2.5.dp.toPx())
        drawCircle(Color.White, handle, points[2])
        drawArc(accent, -30f, 270f, false, points[2] - Offset(k, k), Size(k * 2, k * 2), style = Stroke(2.5.dp.toPx()))
    }
}

/** Escribir a pantalla completa: letra grande, estilo, color y fondo. */
@Composable
private fun TextComposer(item: TextItem, onCancel: () -> Unit, onDone: (TextItem) -> Unit) {
    var t by remember { mutableStateOf(item) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val color = Color(t.color)
    val dark = android.graphics.Color.luminance(t.color) < 0.45f
    val ink = if (t.back == 1) (if (dark) Color.White else Color(0xFF121216)) else color

    Column(
        Modifier.fillMaxSize().background(Color(0xE6121216)).statusBarsPadding().navigationBarsPadding().imePadding()
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel) { Text(tr("Cancel", "Cancelar"), color = Color.White) }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.clip(CircleShape).background(Color(0x26FFFFFF)).clickable { t = t.copy(back = (t.back + 1) % 3) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) { Text(listOf(tr("No background", "Sin fondo"), tr("Label", "Etiqueta"), tr("Shade", "Sombra"))[t.back], color = Color.White, fontSize = 13.sp) }
            Spacer(Modifier.weight(1f))
            Button(onClick = { onDone(t) }) { Text(tr("Done", "Listo")) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            val style = TextStyle(
                color = ink, fontSize = 34.sp, textAlign = TextAlign.Center,
                fontFamily = when (t.style) { 2 -> FontFamily.Serif; 3 -> FontFamily.Cursive; 4 -> FontFamily.Monospace; else -> FontFamily.SansSerif },
                fontWeight = if (t.style == 0) FontWeight.Normal else if (t.style == 1) FontWeight.Black else FontWeight.Bold
            )
            BasicTextField(
                value = t.text, onValueChange = { t = t.copy(text = it) },
                textStyle = style, cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.Center) {
                        if (t.text.isEmpty()) Text(tr("Type here", "Escribe aquí"), style = style.copy(color = Color(0x80FFFFFF)))
                        Box(
                            Modifier.clip(RoundedCornerShape(14.dp))
                                .background(if (t.back == 1) color else if (t.back == 2) Color(0x99000000) else Color.Transparent)
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) { field() }
                    }
                }
            )
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(TEXT_STYLES.size) { i ->
                val on = t.style == i
                Box(
                    Modifier.clip(CircleShape).background(if (on) Color.White else Color(0x26FFFFFF))
                        .clickable { t = t.copy(style = i) }.padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text(label(TEXT_STYLES[i].name), color = if (on) Color(0xFF121216) else Color.White, fontSize = 13.sp) }
            }
        }
        ColorRow(t.color, Modifier.padding(vertical = 8.dp)) { t = t.copy(color = it) }
    }
}

// ---------------------------------------------------------------- paneles

/**
 * Regla para ajustar un valor: se desliza con el dedo, se "pega" al cero y vibra al pasar.
 * Tocar el número lo devuelve a cero.
 */
@Composable
fun Dial(
    name: String, value: Float, min: Float, max: Float, unit: String = "",
    step: Float = 2f, onChange: (Float) -> Unit, onDone: () -> Unit
) {
    val view = LocalView.current
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val accent = MaterialTheme.colorScheme.primary
    val tick = MaterialTheme.colorScheme.outline
    val zero = MaterialTheme.colorScheme.onSurface

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "$name  ${if (value.roundToInt() > 0 && min < 0) "+" else ""}${value.roundToInt()}$unit",
            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (value.roundToInt() != 0) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clip(CircleShape).clickable { change(0f); done() }.padding(horizontal = 14.dp, vertical = 4.dp)
        )
        Canvas(
            Modifier.fillMaxWidth().height(42.dp).pointerInput(name) {
                var raw = 0f
                detectHorizontalDragGestures(
                    onDragStart = { raw = now },
                    onDragEnd = { done() },
                    onDragCancel = { done() }
                ) { ch, dx ->
                    ch.consume()
                    val unitPx = 9.dp.toPx() / step
                    raw = (raw - dx / unitPx).coerceIn(min, max)
                    val v = if (abs(raw) < step * 1.5f) 0f else raw.roundToInt().toFloat()
                    if (v != now) {
                        if (v == 0f) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        change(v)
                    }
                }
            }
        ) {
            val mid = size.width / 2f
            val gap = 9.dp.toPx()
            val first = (min / step).toInt()
            val last = (max / step).toInt()
            for (i in first..last) {
                val x = mid + (i * step - value) / step * gap
                if (x < 0f || x > size.width) continue
                val fade = (1f - abs(x - mid) / mid).coerceIn(0.1f, 1f)
                val big = i % 5 == 0
                val h = if (i == 0) 24.dp.toPx() else if (big) 18.dp.toPx() else 10.dp.toPx()
                drawLine(
                    (if (i == 0) zero else tick).copy(alpha = fade),
                    Offset(x, size.height / 2f - h / 2f), Offset(x, size.height / 2f + h / 2f), if (big) 2.dp.toPx() else 1.2.dp.toPx()
                )
            }
            drawLine(accent, Offset(mid, 4.dp.toPx()), Offset(mid, size.height - 4.dp.toPx()), 3.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }.padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
    }
}

/** Botón cuadrado: dibujo arriba y nombre abajo. */
@Composable
private fun Square(name: String, on: Boolean, modifier: Modifier, onClick: () -> Unit, picture: @Composable (Color) -> Unit) {
    val ink = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Column(
        modifier.height(66.dp).clip(RoundedCornerShape(16.dp))
            .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() },
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { picture(ink) }
        Text(name, fontSize = 11.sp, color = ink, maxLines = 1, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun FilterPanel(st: EditState, thumbs: List<Bitmap>, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Filters.all.size) { i ->
                val on = st.filter == i
                Column(Modifier.clickable { onApply(st.copy(filter = i, filterAmt = 1f)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(width = 68.dp, height = 82.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                    ) {
                        thumbs.getOrNull(i)?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                    Text(
                        label(Filters.all[i].name), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 1,
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
        if (st.filter != 0) Dial(
            tr("Strength", "Intensidad"), st.filterAmt * 100f, 0f, 100f,
            onChange = { onLive(st.copy(filterAmt = it / 100f)) }, onDone = onCommit
        )
    }
}

@Composable
private fun AdjustPanel(st: EditState, idx: Int, onIdx: (Int) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val a = ADJ[idx]
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            items(ADJ.size) { i ->
                val ad = ADJ[i]
                val on = idx == i
                val used = ad.get(st) != 0f
                Column(
                    Modifier.width(68.dp).clip(RoundedCornerShape(14.dp)).clickable { onIdx(i) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(54.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                            .border(if (used && !on) 2.dp else 0.dp, if (used && !on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) { Icon(ad.icon, null, Modifier.size(26.dp), tint = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
                    Text(label(ad.label), fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Dial(label(a.label), a.get(st), a.min, 100f, onChange = { onLive(a.set(st, it)) }, onDone = onCommit)
    }
}

@Composable
private fun CropPanel(st: EditState, photo: Bitmap?, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val iw = photo?.width?.toFloat() ?: 1f
    val ih = photo?.height?.toFloat() ?: 1f
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ASPECTS.size) { i ->
                Square(label(ASPECTS[i].first), st.cropRatio == i, Modifier.width(66.dp), {
                    val r = ratioFor(i, iw / ih)
                    onApply(st.copy(cropRatio = i, crop = if (r > 0f) fitCrop(r, iw, ih) else st.crop))
                }) { ink ->
                    val shape = ASPECTS[i].second
                    val r = if (shape > 0f) shape else iw / ih
                    if (shape == 0f) Icon(Icons.Default.CropFree, null, Modifier.size(28.dp), tint = ink)
                    else Box(
                        Modifier.size(width = if (r >= 1f) 28.dp else (28f * r).dp, height = if (r >= 1f) (28f / r).dp else 28.dp)
                            .border(2.dp, ink, RoundedCornerShape(4.dp))
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onApply(st.copy(rot = (st.rot + 3) % 4, crop = CropRect(), cropRatio = 0)) }) { Icon(Icons.Default.RotateLeft, tr("Rotate left", "Girar izquierda")) }
            IconButton(onClick = { onApply(st.copy(rot = (st.rot + 1) % 4, crop = CropRect(), cropRatio = 0)) }) { Icon(Icons.Default.RotateRight, tr("Rotate right", "Girar derecha")) }
            IconButton(onClick = { onApply(st.copy(flip = !st.flip)) }) { Icon(Icons.Default.Flip, tr("Flip", "Voltear")) }
            TextButton(onClick = { onApply(st.copy(crop = CropRect(), cropRatio = 0, straighten = 0f, rot = 0, flip = false)) }) { Text(tr("Reset", "Restablecer")) }
        }
        Dial(tr("Straighten", "Enderezar"), st.straighten, -45f, 45f, "°", step = 1f, onChange = { onLive(st.copy(straighten = it)) }, onDone = onCommit)
    }
}

@Composable
private fun TextPanel(st: EditState, selId: Long?, onAdd: () -> Unit, onEdit: (TextItem) -> Unit, onRemove: (TextItem) -> Unit) {
    val sel = st.texts.firstOrNull { it.id == selId }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onAdd) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text(tr("Add text", "Añadir texto")) }
        if (sel != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("Change style", "Cambiar estilo"), false) { onEdit(sel) }
            Chip(tr("Remove", "Quitar"), false) { onRemove(sel) }
        }
        Text(
            if (st.texts.isEmpty()) tr("Move it with one finger; pinch and turn it with two.", "Muévelo con un dedo; agrándalo y gíralo con dos.")
            else tr("Tap a selected text again to rewrite it.", "Toca otra vez un texto elegido para reescribirlo."),
            Modifier.padding(horizontal = 24.dp), fontSize = 13.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DrawPanel(mode: Int, onMode: (Int) -> Unit, color: Int, onColor: (Int) -> Unit, size: Float, onSize: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(INK_PEN, tr("Pen", "Lápiz"), Icons.Default.Edit),
                Triple(INK_MARKER, tr("Marker", "Resaltador"), Icons.Default.BorderColor),
                Triple(INK_ARROW, tr("Arrow", "Flecha"), Icons.Default.NorthEast),
                Triple(INK_PIXEL, tr("Pixelate", "Pixelar"), Icons.Default.BlurOn),
                Triple(-1, tr("Eraser", "Borrador"), Icons.Default.AutoFixNormal)
            ).forEach { (id, name, icon) ->
                Square(name, mode == id, Modifier.weight(1f), { onMode(id) }) { Icon(icon, null, Modifier.size(28.dp), tint = it) }
            }
        }
        when (mode) {
            INK_PIXEL -> Text(tr("Swipe over faces or data to hide them.", "Pasa el dedo sobre caras o datos para taparlos."), Modifier.height(36.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            -1 -> Text(tr("Touch a line to remove it.", "Toca un trazo para borrarlo."), Modifier.height(36.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> ColorRow(color, Modifier.height(36.dp), onColor)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(0.005f to 6, 0.012f to 11, 0.022f to 17, 0.036f to 25).forEach { (w, dot) ->
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(if (size == w) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                        .clickable { onSize(w) },
                    contentAlignment = Alignment.Center
                ) { Box(Modifier.size(dot.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface)) }
            }
        }
    }
}

@Composable
private fun FramePanel(st: EditState, photo: Bitmap?, onApply: (EditState) -> Unit) {
    // cada marco se muestra puesto sobre la propia foto
    val previews by produceState<List<Bitmap>>(emptyList(), photo) {
        val p = photo ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val k = 150f / maxOf(p.width, p.height)
            val small = Bitmap.createScaledBitmap(p, (p.width * k).toInt().coerceAtLeast(1), (p.height * k).toInt().coerceAtLeast(1), true)
            FRAMES.indices.map { Pipeline.render(small, EditState(frame = it)) }
        }
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(FRAMES.size) { i ->
            val on = st.frame == i
            Column(Modifier.clickable { onApply(st.copy(frame = i)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(width = 86.dp, height = 104.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    previews.getOrNull(i)?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                }
                Text(
                    label(FRAMES[i]), fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp),
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ColorRow(selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        items(PALETTE) { c ->
            val on = c == selected
            Box(
                Modifier.size(if (on) 36.dp else 30.dp).clip(CircleShape).background(Color(c))
                    .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Color(0x66808088), CircleShape)
                    .clickable { onPick(c) }
            )
        }
    }
}

// ---------------------------------------------------------------- recorte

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
                val th = 48.dp.toPx()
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
        val dim = Color(0x99000000)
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
