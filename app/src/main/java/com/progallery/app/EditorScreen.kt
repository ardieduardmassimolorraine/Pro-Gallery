package com.progallery.app

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val TOOL_FILTERS = 0
const val TOOL_ADJUST = 1
const val TOOL_CROP = 2
const val TOOL_RETOUCH = 3
const val TOOL_TEXT = 4
const val TOOL_DRAW = 5
const val TOOL_FRAME = 6
const val TOOL_BACKGROUND = 7

/** lado mayor de la foto con la que se trabaja en pantalla; la copia se guarda a tamaño completo */
private const val PREVIEW = 1280

/** Lo que el editor tiene entre manos además de la foto: qué herramienta, qué pincel, qué zona. */
class EditorUi {
    var tool by mutableIntStateOf(TOOL_FILTERS)
    /** familia de filtros elegida; Filters.groups.size = Mis filtros */
    var filtersTab by mutableIntStateOf(0)
    var group by mutableIntStateOf(GROUP_LIGHT)
    val chosen = mutableStateListOf(0, 0, 0)
    var channel by mutableIntStateOf(0)
    var hslColor by mutableIntStateOf(0)
    var hslPart by mutableIntStateOf(1)
    var picking by mutableStateOf(false)
    var cropTab by mutableIntStateOf(0)
    var retouchTab by mutableIntStateOf(0)
    var spotSize by mutableIntStateOf(1)
    var pixStyle by mutableIntStateOf(PIX_MEDIUM)
    var lineStyle by mutableIntStateOf(LINE_SOLID)
    /** retoque del fondo: 0 nada, 1 quitar más, 2 recuperar */
    var fix by mutableIntStateOf(0)
    var fixSize by mutableIntStateOf(1)
    /** trabajo largo en marcha ("Borrando…"), o null */
    var working by mutableStateOf<String?>(null)
    var local by mutableStateOf<Long?>(null)
    var localPart by mutableIntStateOf(0)
    var text by mutableStateOf<Long?>(null)
    var brushColor by mutableIntStateOf(PALETTE[2])
    var brushSize by mutableFloatStateOf(0.012f)
    var brushMode by mutableIntStateOf(INK_PEN)

    val curvesOpen get() = tool == TOOL_ADJUST && group == GROUP_CURVES
}

/** Los pasos de la edición: se puede volver a cualquiera. */
private class History {
    val steps = mutableStateListOf(EditState())
    var at by mutableIntStateOf(0)
    fun add(s: EditState) {
        if (s == steps[at]) return
        while (steps.size > at + 1) steps.removeAt(steps.lastIndex)
        steps.add(s)
        if (steps.size > 60) steps.removeAt(1)
        at = steps.lastIndex
    }
}

/** Cómo se llama un paso: lo que cambió respecto del anterior. */
private fun stepName(a: EditState, b: EditState): String {
    fun num(name: String, x: Float, y: Float): String? =
        if (x == y) null else "$name ${if (y > 0) "+" else ""}${y.toInt()}"
    val changes = ADJUSTMENTS.mapNotNull { num(tr(it.en, it.es), it.get(a), it.get(b)) }
    if (changes.size > 2) return tr("Several adjustments", "Varios ajustes")
    if (b == EditState()) return tr("Back to the original", "Volver al original")
    return when {
        a.filter != b.filter -> tr("Filter: ", "Filtro: ") + label(Filters.all[b.filter].name)
        a.filterAmt != b.filterAmt -> tr("Filter strength", "Intensidad del filtro")
        changes.isNotEmpty() -> changes.joinToString(", ")
        a.crop != b.crop || a.cropRatio != b.cropRatio -> tr("Crop", "Recorte")
        a.rot != b.rot -> tr("Rotate", "Girar")
        a.flip != b.flip -> tr("Flip", "Voltear")
        a.straighten != b.straighten -> tr("Straighten", "Enderezar")
        a.persV != b.persV || a.persH != b.persH -> tr("Perspective", "Perspectiva")
        a.erases != b.erases -> tr("Object erased", "Objeto borrado")
        a.cutout != b.cutout -> tr("Background", "Fondo")
        a.locals != b.locals -> tr("Area adjustment", "Ajuste por zona")
        a.curveAll != b.curveAll || a.curveR != b.curveR || a.curveG != b.curveG || a.curveB != b.curveB -> tr("Curves", "Curvas")
        a.hsl != b.hsl -> tr("Color mix", "Mezcla de color")
        a.wb != b.wb -> tr("White balance", "Balance de blancos")
        a.texts != b.texts -> tr("Text", "Texto")
        a.strokes != b.strokes -> tr("Drawing", "Dibujo")
        a.frame != b.frame || a.frameSize != b.frameSize -> tr("Frame", "Marco")
        else -> tr("Change", "Cambio")
    }
}

/** Lo que obliga a preparar de nuevo las imágenes. */
private data class Work(
    val erases: List<Erase>, val shape: EditState, val light: EditState, val cutout: Cutout?,
    val soft: Boolean, val mosaics: Set<Int>
)

private fun shapeOf(s: EditState) = EditState(rot = s.rot, flip = s.flip, straighten = s.straighten, persV = s.persV, persH = s.persH, crop = s.crop)

/** todo lo que se revela en la tarjeta gráfica: luz, color, detalle y filtro */
private fun lightOf(s: EditState) = s.copy(
    rot = 0, flip = false, straighten = 0f, crop = CropRect(), cropRatio = 0, texts = emptyList(), strokes = emptyList(),
    frame = 0, frameSize = 1f, caption = "", persV = 0f, persH = 0f, erases = emptyList(), cutout = null
)

/**
 * Prepara las imágenes de la vista previa, rehaciendo solo lo que cambió: objetos borrados → giro y recorte →
 * luz y color (tarjeta gráfica) → fondo quitado. Guarda lo anterior para que deshacer sea inmediato.
 */
private class Preview(val source: Bitmap) {
    private val erased = LinkedHashMap<List<Erase>, Bitmap>()
    private var shapeKey: Any? = null
    private var shaped = source
    private var lightKey: Any? = null
    private var photo = source
    // tres imágenes que se turnan: así nunca se escribe sobre la que se está viendo
    private val ring = arrayOfNulls<Bitmap>(3)
    private var turn = 0
    private var subjectOf: Bitmap? = null
    private var subject: Bitmap? = null
    private var maskKey: Any? = null
    private var mask: Bitmap? = null
    private var cutKey: Any? = null
    private var cut: Bitmap? = null
    private var softOf: Any? = null
    private var soft: Bitmap? = null
    private var mosaicOf: Any? = null
    private val mosaics = HashMap<Int, Bitmap>()
    private var backKey: Any? = null
    private var back: Bitmap? = null

    /** la foto con la geometría puesta pero sin luz ni color: de ahí se toma el blanco */
    val plain get() = shaped
    /** la foto revelada con su fondo, para ver qué se puede recuperar */
    val whole get() = photo

    fun erasedReady(list: List<Erase>) = list.isEmpty() || erased.containsKey(list)
    fun base(list: List<Erase>): Bitmap {
        if (list.isEmpty()) return source
        erased[list]?.let { return it }
        val result = Ai.erase(base(list.dropLast(1)), listOf(list.last()))
        erased[list] = result
        // no se guardan todas: con unas cuantas para deshacer basta
        while (erased.size > 5) erased.remove(erased.keys.first())
        return result
    }

    fun needsSubject(w: Work) = w.cutout != null && subjectOf !== (if (erasedReady(w.erases)) base(w.erases) else null)

    fun build(w: Work): Layers {
        val base = base(w.erases)
        val sk: Any = listOf(System.identityHashCode(base), w.shape)
        if (sk != shapeKey) { shaped = Engine.shape(base, w.shape); shapeKey = sk; lightKey = null }
        val lk: Any = listOf(sk, w.light)
        if (lk != lightKey) {
            turn = (turn + 1) % ring.size
            val out = Gpu.develop(shaped, w.light, ring[turn])
            if (out !== shaped) ring[turn] = out
            photo = out
            lightKey = lk
        }
        var front = photo
        val cutout = w.cutout
        if (cutout != null) {
            if (subjectOf !== base) { subject = Ai.subject(base); subjectOf = base; maskKey = null }
            val mk: Any = listOf(System.identityHashCode(subject), cutout.fixes, sk)
            if (mk != maskKey) { mask = Pipeline.shapeMask(Pipeline.fixedMask(subject!!, cutout.fixes), base.width, base.height, w.shape); maskKey = mk }
            val ck: Any = listOf(lk, mk)
            if (ck != cutKey) { cut = Pipeline.cut(photo, mask!!); cutKey = ck }
            front = cut!!
        }
        if (mosaicOf != lk) { mosaics.clear(); mosaicOf = lk }
        for (style in w.mosaics) mosaics.getOrPut(style) { Pipeline.mosaic(photo, style) }
        if (w.soft && softOf != lk) { soft = Pipeline.soft(photo); softOf = lk }
        when (cutout?.back) {
            BACK_BLUR -> { val k: Any = lk; if (k != backKey) { back = Pipeline.blurred(photo); backKey = k } }
            BACK_PHOTO -> { val k: Any = cutout.photo; if (k != backKey) { back = Pipeline.backPicture(cutout.photo); backKey = k } }
            else -> { back = null; backKey = null }
        }
        return Layers(
            front, HashMap(mosaics), if (w.soft) soft else null, back,
            if (cutout?.back == BACK_COLOR) cutout.color else 0
        )
    }
}

@Composable
fun EditorScreen(vm: GalleryVM, m: Media) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var path by remember { mutableStateOf(m.path) }
    var src by remember { mutableStateOf<Bitmap?>(null) }
    var thumb by remember { mutableStateOf<Bitmap?>(null) }
    var thumbs by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var layers by remember { mutableStateOf<Layers?>(null) }
    var plain by remember { mutableStateOf<Bitmap?>(null) } // antes del color: para tomar el blanco
    var whole by remember { mutableStateOf<Bitmap?>(null) } // con fondo, para el retoque del recorte
    var st by remember { mutableStateOf(EditState()) }
    val history = remember { History() }
    val ui = remember { EditorUi() }
    var showOriginal by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf<TextItem?>(null) }
    var discard by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf("") }
    var earlier by remember { mutableStateOf<Pair<String, EditState>?>(null) }
    var mine by remember { mutableStateOf<List<MyFilter>>(emptyList()) }
    var menuFilter by remember { mutableStateOf<MyFilter?>(null) }

    val changed = st != EditState()

    fun commit() = history.add(st)
    fun apply(ns: EditState) { st = ns; commit() }
    fun jump(to: Int) {
        history.at = to.coerceIn(0, history.steps.lastIndex)
        st = history.steps[history.at]
    }
    fun doUndo() {
        // si hay algo a medio mover, primero queda anotado
        commit()
        if (history.at > 0) jump(history.at - 1)
    }
    fun doRedo() { if (history.at < history.steps.lastIndex) jump(history.at + 1) }

    DisposableEffect(Unit) { onDispose { Thread { Ai.release() }.start() } }

    LaunchedEffect(Unit) {
        earlier = withContext(Dispatchers.IO) { EditStore.recall(ctx, m.path) }
        mine = withContext(Dispatchers.IO) { EditStore.filters(ctx) }
    }

    LaunchedEffect(path) {
        val b = withContext(Dispatchers.IO) { try { Repo.loadBitmap(path, PREVIEW) } catch (e: Throwable) { null } }
        if (b == null) {
            vm.toast = tr("Could not open the image for editing", "No se pudo abrir la imagen para editar")
            vm.pop()
            return@LaunchedEffect
        }
        src = b
        val t = withContext(Dispatchers.Default) { Pipeline.squareThumb(b, 150) }
        thumb = t
        thumbs = withContext(Dispatchers.Default) { Filters.all.indices.map { Pipeline.render(t, EditState(filter = it)) } }
    }

    // las imágenes se preparan en segundo plano; mientras tanto se sigue viendo la anterior
    LaunchedEffect(src) {
        val s = src ?: return@LaunchedEffect
        val preview = Preview(s)
        snapshotFlow {
            val shape = shapeOf(st).let { if (ui.tool == TOOL_CROP && ui.cropTab == 0) it.copy(crop = CropRect()) else it }
            val pixel = if (ui.tool == TOOL_DRAW && ui.brushMode == INK_PIXEL && ui.pixStyle != PIX_BLACK) setOf(ui.pixStyle) else emptySet()
            Work(st.erases, shape, lightOf(st), st.cutout, Pipeline.needsSoft(st.frame), Pipeline.mosaicStyles(st) + pixel)
        }.conflate().collect { w ->
            // solo lo que tarda (la inteligencia) avisa; la luz y el color se ven al momento
            ui.working = when {
                !preview.erasedReady(w.erases) -> tr("Erasing…", "Borrando…")
                preview.needsSubject(w) -> tr("Finding the subject…", "Buscando la persona u objeto…")
                else -> null
            }
            try {
                layers = withContext(Dispatchers.Default) { preview.build(w) }
                plain = preview.plain
                whole = preview.whole
            } catch (e: OutOfMemoryError) {
                android.util.Log.w("ProGallery", "preview: not enough memory", e)
                vm.toast = tr("Not enough memory for that", "No alcanzó la memoria para eso")
            } catch (e: Exception) {
                android.util.Log.e("ProGallery", "preview", e)
                vm.toast = tr("That could not be done on this photo", "No se pudo hacer eso en esta foto")
            }
            ui.working = null
        }
    }

    fun close() { if (changed) discard = true else vm.pop() }
    BackHandler {
        when {
            typing != null -> typing = null
            ui.picking -> ui.picking = false
            else -> close()
        }
    }

    fun save(options: ExportOptions) {
        sheet = ""
        saving = true
        val state = st
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                Pipeline.saveEdited(ctx, m.copy(path = path), state, options)?.also { EditStore.remember(ctx, it, path, state) }
            }
            saving = false
            vm.toast = if (file != null) tr("Saved as a copy (_edit)", "Guardada como copia (_edit)") else tr("Could not save", "No se pudo guardar")
            if (file != null) { vm.refresh(); vm.pop() }
        }
    }

    val importFilter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val list = withContext(Dispatchers.IO) { EditStore.importFilter(ctx, uri) }
            if (list == null) vm.toast = tr("That is not a Pro Gallery filter", "Ese no es un filtro de Pro Gallery")
            else { mine = list; vm.toast = tr("Filter added", "Filtro añadido") }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TopIcon(Icons.Default.Close, tr("Close", "Cerrar")) { close() }
                TopIcon(Icons.Default.Undo, tr("Undo", "Deshacer"), history.at > 0 || st != history.steps[history.at]) { doUndo() }
                TopIcon(Icons.Default.Redo, tr("Redo", "Rehacer"), history.at < history.steps.lastIndex) { doRedo() }
                TopIcon(Icons.Default.History, tr("History", "Historial"), history.steps.size > 1) { sheet = "history" }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(42.dp).pointerInput(Unit) {
                        detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
                    },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Compare, tr("Hold to see the original", "Mantén para ver el original")) }
                TopIcon(Icons.Default.AutoAwesome, tr("Auto enhance", "Mejorar sola"), src != null) {
                    src?.let { apply(Pipeline.auto(it, st)); vm.toast = tr("Enhanced", "Foto mejorada") }
                }
                Button(
                    enabled = !saving && src != null,
                    onClick = { if (changed) sheet = "save" else vm.toast = tr("No changes made", "No hiciste cambios") },
                    contentPadding = PaddingValues(horizontal = 18.dp), modifier = Modifier.padding(horizontal = 6.dp)
                ) { Text(tr("Save", "Guardar"), maxLines = 1) }
            }

            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                val shown = layers
                val original = src
                if (shown != null && original != null) {
                    Stage(
                        layers = if (showOriginal) Layers(original, emptyMap(), null) else shown,
                        st = if (showOriginal) EditState() else st,
                        ui = ui, plain = plain, whole = whole, original = original, comparing = showOriginal,
                        onLive = { st = it }, onCommit = { commit() }, onType = { typing = it }
                    )
                } else CircularProgressIndicator(Modifier.align(Alignment.Center))

                if (showOriginal) Banner("Original", Modifier.align(Alignment.TopCenter))
                else if (ui.picking) Banner(
                    tr("Tap something that should be white or grey", "Toca algo que deba ser blanco o gris"),
                    Modifier.align(Alignment.TopCenter)
                ) else earlier?.let { (source, state) ->
                    if (!changed) Banner(
                        tr("Edited here before · continue from the original", "Ya la editaste · seguir desde el original"),
                        Modifier.align(Alignment.TopCenter).clickable {
                            src = null
                            layers = null
                            path = source
                            history.add(state)
                            st = state
                            earlier = null
                        }
                    )
                }
                ui.working?.let { text ->
                    Row(
                        Modifier.align(Alignment.Center).clip(CircleShape).background(Color(0xE0101014)).padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        Text(text, Modifier.padding(start = 12.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (saving) Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }

            val panel = when {
                ui.curvesOpen -> 318
                ui.tool == TOOL_FILTERS -> 216
                ui.tool == TOOL_DRAW -> 230
                else -> 204
            }
            Box(Modifier.fillMaxWidth().height(panel.dp), contentAlignment = Alignment.Center) {
                when (ui.tool) {
                    TOOL_FILTERS -> FilterPanel(
                        ui, st, thumbs, thumb, mine,
                        onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() },
                        onSaveMine = {
                            val state = st
                            scope.launch {
                                mine = withContext(Dispatchers.IO) { EditStore.addFilter(ctx, tr("My filter", "Mi filtro") + " ${mine.size + 1}", state) }
                                vm.toast = tr("Saved in My filters", "Guardado en Mis filtros")
                            }
                        },
                        onImport = { importFilter.launch(arrayOf("*/*")) },
                        onMenu = { menuFilter = it }
                    )
                    TOOL_ADJUST -> AdjustPanel(
                        ui, st, layers?.photo, onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() }
                    )
                    TOOL_BACKGROUND -> BackgroundPanel(ui, st, onApply = { apply(it) }, onPickPhoto = { sheet = "background" })
                    TOOL_CROP -> CropPanel(ui, st, layers?.photo, onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() })
                    TOOL_RETOUCH -> RetouchPanel(ui, st, onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() })
                    TOOL_TEXT -> TextPanel(
                        st, ui.text,
                        onAdd = { typing = TextItem(0L, "", 0.5f, 0.5f, 0.09f, PALETTE[0]) },
                        onEdit = { typing = it },
                        onRemove = { t -> apply(st.copy(texts = st.texts.filter { it.id != t.id })); ui.text = null }
                    )
                    TOOL_DRAW -> DrawPanel(
                        ui, st.strokes.isNotEmpty(),
                        onMode = { ui.brushMode = it; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) },
                        onClear = { apply(st.copy(strokes = emptyList())) }
                    )
                    TOOL_FRAME -> FramePanel(st, layers?.photo, m.date, onApply = { apply(it) }, onLive = { st = it }, onCommit = { commit() })
                }
            }

            val tabs = listOf(
                Triple(tr("Filters", "Filtros"), Icons.Default.AutoAwesome, TOOL_FILTERS),
                Triple(tr("Adjust", "Ajustes"), Icons.Default.Tune, TOOL_ADJUST),
                Triple(tr("Crop", "Recorte"), Icons.Default.Crop, TOOL_CROP),
                Triple(tr("Erase", "Borrar"), Icons.Default.AutoFixHigh, TOOL_RETOUCH),
                Triple(tr("Cut out", "Fondo"), Icons.Default.Wallpaper, TOOL_BACKGROUND),
                Triple(tr("Text", "Texto"), Icons.Default.TextFields, TOOL_TEXT),
                Triple(tr("Draw", "Dibujo"), Icons.Default.Brush, TOOL_DRAW),
                Triple(tr("Frame", "Marco"), Icons.Default.FilterFrames, TOOL_FRAME),
                Triple(tr("Join", "Unir"), Icons.Default.AutoAwesomeMosaic, -1)
            )
            val tabRow = rememberLazyListState()
            // se deja ver parte del siguiente: así se entiende que la barra se desliza
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val each = maxWidth / 6.4f
                LazyRow(state = tabRow, contentPadding = PaddingValues(horizontal = 2.dp)) {
                    items(tabs.size) { i ->
                        val (name, icon, id) = tabs[i]
                        val on = ui.tool == id
                        val color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        Column(
                            Modifier.width(each).clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    ui.picking = false
                                    ui.fix = 0
                                    if (id >= 0) ui.tool = id else sheet = "join"
                                }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                Modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) { Icon(icon, null, Modifier.size(24.dp), tint = color) }
                            Text(name, fontSize = 11.sp, color = color, maxLines = 1, softWrap = false, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                        }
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
                    ui.text = id
                } else apply(st.copy(texts = st.texts.map { if (it.id == result.id) result else it }))
            }
        }

        if (sheet == "background") PhotoPicker(
            vm, emptyList(), 1, min = 1, action = tr("Use", "Usar"),
            onClose = { sheet = "" },
            onDone = { picked ->
                sheet = ""
                picked.firstOrNull()?.let { apply(st.copy(cutout = (st.cutout ?: Cutout()).copy(back = BACK_PHOTO, photo = it.path))) }
            }
        )
        if (sheet == "join") PhotoPicker(
            vm, listOf(m), COLLAGE_MAX, min = 2, action = tr("Join", "Unir"),
            onClose = { sheet = "" },
            onDone = { sheet = ""; vm.push(Screen.Collage(it)) }
        )
    }

    if (sheet == "save") SaveSheet(onDismiss = { sheet = "" }, onSave = { save(it) })

    if (sheet == "history") BottomSheet({ sheet = "" }) {
        Text(tr("History", "Historial"), Modifier.padding(start = 20.dp, bottom = 8.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 16.dp)) {
            for (i in history.steps.indices.reversed()) {
                val on = i == history.at
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (on) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                        .clickable { jump(i); sheet = "" }.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$i", Modifier.width(30.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    Text(
                        if (i == 0) tr("Original photo", "Foto original") else stepName(history.steps[i - 1], history.steps[i]),
                        Modifier.weight(1f), fontSize = 15.sp, maxLines = 1,
                        color = if (i > history.at) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    if (on) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    menuFilter?.let { f ->
        BottomSheet({ menuFilter = null }) {
            Text(f.name, Modifier.padding(start = 20.dp, bottom = 8.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 16.dp)) {
                SheetRow(Icons.Default.FileDownload, tr("Export to Downloads", "Exportar a Descargas")) {
                    menuFilter = null
                    scope.launch {
                        val file = withContext(Dispatchers.IO) { EditStore.exportFilter(ctx, f) }
                        vm.toast = if (file != null) tr("In Downloads › ProGallery", "En Descargas › ProGallery") else tr("Could not save", "No se pudo guardar")
                    }
                }
                SheetRow(Icons.Default.Delete, tr("Delete this filter", "Borrar este filtro")) {
                    menuFilter = null
                    scope.launch { mine = withContext(Dispatchers.IO) { EditStore.removeFilter(ctx, f.name) } }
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
}

@Composable
private fun TopIcon(icon: ImageVector, name: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, name, Modifier.alpha(if (enabled) 1f else 0.3f)) }
}

@Composable
private fun Banner(text: String, modifier: Modifier) {
    Text(
        text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = modifier.padding(top = 6.dp, start = 12.dp, end = 12.dp).clip(CircleShape)
            .background(Color(0xCC000000)).padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
private fun SheetRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
        Text(text, Modifier.padding(start = 14.dp), fontSize = 15.sp)
    }
}

@Composable
private fun SaveSheet(onDismiss: () -> Unit, onSave: (ExportOptions) -> Unit) {
    var size by remember { mutableIntStateOf(0) }
    var format by remember { mutableIntStateOf(0) }
    var quality by remember { mutableIntStateOf(0) }
    BottomSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Save a copy", "Guardar una copia"), fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(tr("The original is never changed.", "El original nunca se cambia."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Choices(tr("Size", "Tamaño"), listOf(tr("Full", "Completo"), "2048 px", "1080 px"), size) { size = it }
            Choices(tr("Format", "Formato"), listOf("JPG", "PNG", "WebP"), format) { format = it }
            if (format != 1) Choices(tr("Quality", "Calidad"), listOf(tr("High", "Alta"), tr("Medium", "Media"), tr("Light", "Ligera")), quality) { quality = it }
            Button(
                onClick = { onSave(ExportOptions(listOf(0, 2048, 1080)[size], format, listOf(95, 85, 72)[quality])) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) { Text(tr("Save copy", "Guardar copia")) }
        }
    }
}

@Composable
private fun Choices(name: String, options: List<String>, chosen: Int, onPick: (Int) -> Unit) {
    Column {
        Text(name, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, option ->
                val on = i == chosen
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onPick(i) }.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) { Text(option, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}
