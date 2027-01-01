package com.progallery.app

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.max

const val GROUP_LIGHT = 0
const val GROUP_COLOR = 1
const val GROUP_DETAIL = 2
const val GROUP_CURVES = 3
const val GROUP_MIX = 4

class Adj(
    val en: String,
    val es: String,
    val icon: ImageVector,
    val min: Float,
    val get: (EditState) -> Float,
    val set: (EditState, Float) -> EditState
)

private val LIGHT = listOf(
    Adj("Brightness", "Brillo", Icons.Default.LightMode, -100f, { it.brightness }, { s, v -> s.copy(brightness = v) }),
    Adj("Exposure", "Exposición", Icons.Default.Exposure, -100f, { it.exposure }, { s, v -> s.copy(exposure = v) }),
    Adj("Contrast", "Contraste", Icons.Default.Contrast, -100f, { it.contrast }, { s, v -> s.copy(contrast = v) }),
    Adj("Highlights", "Luces", Icons.Default.WbSunny, -100f, { it.highlights }, { s, v -> s.copy(highlights = v) }),
    Adj("Shadows", "Sombras", Icons.Default.Tonality, -100f, { it.shadows }, { s, v -> s.copy(shadows = v) }),
    Adj("Whites", "Blancos", Icons.Default.Brightness7, -100f, { it.whites }, { s, v -> s.copy(whites = v) }),
    Adj("Blacks", "Negros", Icons.Default.Brightness3, -100f, { it.blacks }, { s, v -> s.copy(blacks = v) }),
    Adj("Fade", "Desvanecer", Icons.Default.Opacity, 0f, { it.fade }, { s, v -> s.copy(fade = v) })
)

private val COLOR = listOf(
    Adj("Temperature", "Temperatura", Icons.Default.Thermostat, -100f, { it.warmth }, { s, v -> s.copy(warmth = v) }),
    Adj("Tint", "Matiz", Icons.Default.InvertColors, -100f, { it.tint }, { s, v -> s.copy(tint = v) }),
    Adj("Saturation", "Saturación", Icons.Default.Palette, -100f, { it.saturation }, { s, v -> s.copy(saturation = v) }),
    Adj("Vibrance", "Intensidad", Icons.Default.Flare, -100f, { it.vibrance }, { s, v -> s.copy(vibrance = v) })
)

private val DETAIL = listOf(
    Adj("Sharpness", "Nitidez", Icons.Default.ChangeHistory, 0f, { it.sharpen }, { s, v -> s.copy(sharpen = v) }),
    Adj("Structure", "Estructura", Icons.Default.Texture, -100f, { it.structure }, { s, v -> s.copy(structure = v) }),
    Adj("Clarity", "Claridad", Icons.Default.Details, -100f, { it.clarity }, { s, v -> s.copy(clarity = v) }),
    Adj("Noise", "Ruido", Icons.Default.BlurLinear, 0f, { it.denoise }, { s, v -> s.copy(denoise = v) }),
    Adj("Vignette", "Viñeta", Icons.Default.Vignette, 0f, { it.vignette }, { s, v -> s.copy(vignette = v) }),
    Adj("Grain", "Grano", Icons.Default.Grain, 0f, { it.grain }, { s, v -> s.copy(grain = v) })
)

val ADJUSTMENTS: List<Adj> = LIGHT + COLOR + DETAIL

fun groupAdjustments(group: Int): List<Adj> = when (group) { GROUP_COLOR -> COLOR; GROUP_DETAIL -> DETAIL; else -> LIGHT }

val ASPECTS = listOf(
    "Libre" to 0f, "Original" to -1f, "1:1" to 1f, "4:5" to 0.8f, "4:3" to 4f / 3f, "3:4" to 3f / 4f,
    "16:9" to 16f / 9f, "9:16" to 9f / 16f, "3:2" to 1.5f, "2:3" to 2f / 3f
)

fun ratioFor(idx: Int, imgRatio: Float): Float {
    val v = ASPECTS.getOrNull(idx)?.second ?: 0f
    return if (v < 0f) imgRatio else v
}

/** la forma "con medidas": va después de las de la lista */
val CUSTOM_SHAPE = ASPECTS.size

/** La proporción que debe mantener el recorte (0 = libre). */
fun cropRatioOf(st: EditState, imgRatio: Float): Float =
    if (st.outW > 0 && st.outH > 0) st.outW / st.outH.toFloat() else ratioFor(st.cropRatio, imgRatio)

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
private fun Chip(text: String, on: Boolean, enabled: Boolean = true, small: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled) { onClick() }.padding(horizontal = if (small) 10.dp else 13.dp, vertical = 7.dp).alpha(if (enabled) 1f else 0.4f)
    ) {
        Text(text, fontSize = if (small) 12.sp else 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun Chips(names: List<String>, chosen: Int, onPick: (Int) -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        items(names.size) { i -> Chip(names[i], i == chosen) { onPick(i) } }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, Modifier.padding(horizontal = 22.dp), fontSize = 13.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Tile(name: String, icon: ImageVector, on: Boolean, used: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(68.dp).clip(RoundedCornerShape(14.dp)).clickable { onClick() }.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(50.dp).clip(RoundedCornerShape(16.dp))
                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                .border(if (used && !on) 2.dp else 0.dp, if (used && !on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.size(25.dp), tint = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
        Text(name, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- filtros

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Thumb(picture: Bitmap?, name: String, on: Boolean, onClick: () -> Unit, onHold: (() -> Unit)? = null) {
    Column(Modifier.combinedClickable(onClick = onClick, onLongClick = onHold), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(width = 72.dp, height = 86.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
        ) {
            picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Text(
            name, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp).widthIn(max = 76.dp), maxLines = 1,
            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun ActionThumb(name: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Column(Modifier.alpha(if (enabled) 1f else 0.4f).clickable(enabled = enabled) { onClick() }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(width = 64.dp, height = 76.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary) }
        Text(name, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

const val RETRO_GROUP = 6
/** El orden en que salen las secciones: lo retro primero. */
private val GROUP_ORDER = listOf(RETRO_GROUP, 0, 1, 2, 3, 4, 5)
const val MY_FILTERS = -1

@Composable
fun FilterPanel(
    ui: EditorUi, st: EditState, date: Long, thumbs: List<Bitmap>, thumb: Bitmap?, mine: List<MyFilter>,
    onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit,
    onSaveMine: () -> Unit, onImport: () -> Unit, onMenu: (MyFilter) -> Unit
) {
    val row = rememberLazyListState()
    val group = ui.filterGroup
    // en cada sección solo salen sus filtros (y el original, para comparar)
    val shown = remember(group) { listOf(0) + Filters.all.indices.filter { Filters.all[it].group == group } }
    LaunchedEffect(group) {
        val at = shown.indexOf(st.filter)
        row.scrollToItem(max(0, at - 1))
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val sections = GROUP_ORDER.map { tr(Filters.groups[it].first, Filters.groups[it].second) } + tr("My filters", "Mis filtros")
        Chips(sections, GROUP_ORDER.indexOf(group).let { if (it < 0) sections.lastIndex else it }) { tab ->
            ui.filterGroup = GROUP_ORDER.getOrElse(tab) { MY_FILTERS }
        }
        if (group != MY_FILTERS) {
            LazyRow(state = row, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown.size) { n ->
                    val i = shown[n]
                    Thumb(thumbs.getOrNull(i), label(Filters.all[i].name), st.filter == i, {
                        onApply(st.copy(filter = i, filterAmt = 1f, stampDate = date))
                    })
                }
            }
            if (st.filter != 0) Dial(
                tr("Strength", "Intensidad"), st.filterAmt * 100f, 0f, 100f, reset = 100f,
                onChange = { onLive(st.copy(filterAmt = it / 100f)) }, onDone = onCommit
            )
        } else {
            val previews by produceState<List<Bitmap>>(emptyList(), mine, thumb) {
                val t = thumb ?: return@produceState
                value = withContext(Dispatchers.Default) { mine.map { Pipeline.render(t, it.state) } }
            }
            val look = EditStore.lookOf(st)
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item { ActionThumb(tr("Save this", "Guardar este"), Icons.Default.Add, look != EditState(), onSaveMine) }
                item { ActionThumb(tr("Import", "Importar"), Icons.Default.FileOpen, true, onImport) }
                items(mine.size) { i ->
                    val f = mine[i]
                    Thumb(previews.getOrNull(i), f.name, look == f.state, { onApply(EditStore.applyLook(st, f.state).copy(stampDate = date)) }, { onMenu(f) })
                }
            }
            Note(
                if (mine.isEmpty()) tr("Adjust a photo and save that look to use it on any other.", "Ajusta una foto y guarda ese estilo para ponérselo a cualquier otra.")
                else tr("Hold a filter to export or delete it.", "Mantén pulsado un filtro para exportarlo o borrarlo.")
            )
        }
    }
}

// ---------------------------------------------------------------- ajustes

private val MIX_COLORS = listOf(0xFFE5484D, 0xFFF76B15, 0xFFFFD33D, 0xFF30A46C, 0xFF29C5C9, 0xFF3E63DD, 0xFF8E4EC6, 0xFFE93D82).map { Color(it) }

private val CURVE_SHAPES = listOf(
    listOf(0f, 0f, 0.25f, 0.13f, 0.75f, 0.88f, 1f, 1f),
    listOf(0f, 0f, 0.5f, 0.68f, 1f, 1f),
    listOf(0f, 0f, 0.5f, 0.32f, 1f, 1f),
    listOf(0f, 0.17f, 0.25f, 0.29f, 0.75f, 0.76f, 1f, 0.92f)
)

@Composable
fun AdjustPanel(ui: EditorUi, st: EditState, photo: Bitmap?, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // con las curvas abiertas esta fila se quita para dejar sitio a la foto
        if (ui.group != GROUP_CURVES) Chips(
            listOf(tr("Light", "Luz"), tr("Color", "Color"), tr("Detail", "Detalle"), tr("Curves", "Curvas"), tr("Mix", "Mezcla")), ui.group
        ) { ui.group = it; ui.picking = false }
        when (ui.group) {
            GROUP_CURVES -> CurvesPanel(ui, st, photo, onApply, onLive, onCommit)
            GROUP_MIX -> MixPanel(ui, st, onApply, onLive, onCommit)
            else -> {
                val group = ui.group
                val list = groupAdjustments(group)
                val chosen = ui.chosen[group].coerceIn(0, list.lastIndex)
                val row = rememberLazyListState()
                LaunchedEffect(group, chosen) {
                    val visible = row.layoutInfo.visibleItemsInfo
                    if (visible.none { it.index == chosen }) row.animateScrollToItem(max(0, chosen - 2))
                }
                LazyRow(state = row, contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(list.size) { i ->
                        val a = list[i]
                        Tile(tr(a.en, a.es), a.icon, chosen == i, a.get(st) != 0f) { ui.chosen[group] = i; ui.picking = false }
                    }
                    if (group == GROUP_COLOR) {
                        item {
                            Tile(tr("Auto white", "Blanco auto"), Icons.Default.WbAuto, false, false) {
                                val p = photo ?: return@Tile
                                val small = Bitmap.createScaledBitmap(p, 64, 64, true)
                                val px = IntArray(64 * 64)
                                small.getPixels(px, 0, 64, 0, 0, 64, 64)
                                var r = 0f
                                var g = 0f
                                var b = 0f
                                for (c in px) { r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255 }
                                // sobre la foto tal como se ve: la corrección se suma a la que hubiera
                                val add = Engine.neutralize(r / px.size, g / px.size, b / px.size, 0.8f, 0.2f)
                                val old = if (st.wb.size == 3) st.wb else listOf(1f, 1f, 1f)
                                onApply(st.copy(wb = List(3) { old[it] * add[it] }))
                            }
                        }
                        item { Tile(tr("Pick white", "Tocar blanco"), Icons.Default.Colorize, ui.picking, st.wb.isNotEmpty()) { ui.picking = !ui.picking } }
                        if (st.wb.isNotEmpty()) item {
                            Tile(tr("As shot", "Como salió"), Icons.Default.Restore, false, false) { onApply(st.copy(wb = emptyList())) }
                        }
                    }
                }
                val a = list[chosen]
                Dial(tr(a.en, a.es), a.get(st), a.min, 100f, onChange = { onLive(a.set(st, it)) }, onDone = onCommit)
            }
        }
    }
}

@Composable
private fun CurvesPanel(ui: EditorUi, st: EditState, photo: Bitmap?, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    fun put(points: List<Float>) = onApply(
        when (ui.channel) { 0 -> st.copy(curveAll = points); 1 -> st.copy(curveR = points); 2 -> st.copy(curveG = points); else -> st.copy(curveB = points) }
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("\u2713 " + tr("Done", "Listo"), true) { ui.group = GROUP_LIGHT }
        Spacer(Modifier.weight(1f))
        listOf(tr("All", "Todo"), tr("Red", "Rojo"), tr("Green", "Verde"), tr("Blue", "Azul")).forEachIndexed { i, name ->
            Chip(name, ui.channel == i) { ui.channel = i }
        }
    }
    CurvesGraph(photo, st, ui.channel, onLive, onCommit, Modifier.fillMaxWidth().height(178.dp).padding(horizontal = 12.dp))
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Chip(tr("Contrast", "Contraste"), false) { put(CURVE_SHAPES[0]) } }
        item { Chip(tr("Lighter", "Más luz"), false) { put(CURVE_SHAPES[1]) } }
        item { Chip(tr("Darker", "Oscuro"), false) { put(CURVE_SHAPES[2]) } }
        item { Chip(tr("Matte", "Mate"), false) { put(CURVE_SHAPES[3]) } }
        item { Chip(tr("Reset", "Quitar"), false) { put(emptyList()) } }
    }
}

/** La curva: tocar la línea crea un punto, arrastrarlo la mueve, sacarlo fuera lo borra. */
@Composable
private fun CurvesGraph(photo: Bitmap?, st: EditState, channel: Int, onLive: (EditState) -> Unit, onCommit: () -> Unit, modifier: Modifier) {
    val stNow by rememberUpdatedState(st)
    val live by rememberUpdatedState(onLive)
    val done by rememberUpdatedState(onCommit)
    val histogram = remember(photo, channel) { if (photo == null) IntArray(64) else histogram(photo, channel) }
    val tint = listOf(Color.White, Color(0xFFFF6B6B), Color(0xFF5BD68A), Color(0xFF6FA8FF))[channel]

    fun pointsOf(s: EditState): List<Float> =
        listOf(s.curveAll, s.curveR, s.curveG, s.curveB)[channel].ifEmpty { listOf(0f, 0f, 1f, 1f) }
    fun with(s: EditState, p: List<Float>): EditState {
        val v = if (p == listOf(0f, 0f, 1f, 1f)) emptyList() else p
        return when (channel) { 0 -> s.copy(curveAll = v); 1 -> s.copy(curveR = v); 2 -> s.copy(curveG = v); else -> s.copy(curveB = v) }
    }

    Canvas(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF17171C)).pointerInput(channel) {
            val pad = 14.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val w = size.width - pad * 2
                val h = size.height - pad * 2
                fun toCurve(p: Offset) = Offset((p.x - pad) / w, 1f - (p.y - pad) / h)
                val points = pointsOf(stNow).chunked(2).map { Offset(it[0], it[1]) }.toMutableList()
                val at = toCurve(down.position)
                var i = points.indices.minBy { abs(points[it].x - at.x) * w + abs(points[it].y - at.y) * h * 0.4f }
                if (abs(points[i].x - at.x) * w > 26.dp.toPx() && points.size < 9 && at.x > points.first().x && at.x < points.last().x) {
                    i = points.indexOfFirst { it.x > at.x }
                    points.add(i, Offset(at.x, at.y.coerceIn(0f, 1f)))
                }
                var removed = false
                fun push() = live(with(stNow, points.flatMap { listOf(it.x, it.y) }))
                push()
                do {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.first()
                    if (ch.positionChanged() && !removed) {
                        val c = toCurve(ch.position)
                        val inner = i > 0 && i < points.lastIndex
                        // sacar un punto fuera de la gráfica lo borra
                        if (inner && (c.y > 1.18f || c.y < -0.18f)) {
                            points.removeAt(i)
                            removed = true
                        } else {
                            val x = if (inner) c.x.coerceIn(points[i - 1].x + 0.04f, max(points[i - 1].x + 0.04f, points[i + 1].x - 0.04f)) else points[i].x
                            points[i] = Offset(x, c.y.coerceIn(0f, 1f))
                        }
                        push()
                        ch.consume()
                    }
                } while (ev.changes.any { it.pressed })
                done()
            }
        }
    ) {
        val pad = 14.dp.toPx()
        val w = size.width - pad * 2
        val h = size.height - pad * 2
        fun at(x: Float, y: Float) = Offset(pad + x * w, pad + (1f - y) * h)
        val top = histogram.maxOrNull()?.coerceAtLeast(1) ?: 1
        for (v in 0 until 64) {
            val bar = (histogram[v].toFloat() / top) * h * 0.7f
            drawRect(tint.copy(alpha = 0.22f), Offset(pad + v * w / 64f, pad + h - bar), Size(w / 64f, bar))
        }
        for (i in 0..4) {
            drawLine(Color(0x33FFFFFF), at(i / 4f, 0f), at(i / 4f, 1f), 1f)
            drawLine(Color(0x33FFFFFF), at(0f, i / 4f), at(1f, i / 4f), 1f)
        }
        drawLine(Color(0x55FFFFFF), at(0f, 0f), at(1f, 1f), 1.dp.toPx())
        val points = pointsOf(st)
        val table = Engine.curveTable(points)
        val path = Path()
        for (i in 0..255) {
            val p = at(i / 255f, table[i])
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, tint, style = Stroke(3.dp.toPx()))
        for (i in 0 until points.size / 2) {
            val p = at(points[i * 2], points[i * 2 + 1])
            drawCircle(Color.Black, 9.dp.toPx(), p)
            drawCircle(tint, 9.dp.toPx(), p, style = Stroke(3.dp.toPx()))
        }
    }
}

/** Cuántos puntos de la foto hay en cada nivel (64 barras). canal 0 = luz. */
private fun histogram(photo: Bitmap, channel: Int): IntArray {
    val small = Bitmap.createScaledBitmap(photo, 128, 128, true)
    val px = IntArray(128 * 128)
    small.getPixels(px, 0, 128, 0, 0, 128, 128)
    val out = IntArray(64)
    for (p in px) {
        val r = (p shr 16) and 255
        val g = (p shr 8) and 255
        val b = p and 255
        val v = when (channel) { 1 -> r; 2 -> g; 3 -> b; else -> (r * 54 + g * 183 + b * 19) shr 8 }
        out[v / 4]++
    }
    return out
}

@Composable
private fun MixPanel(ui: EditorUi, st: EditState, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val values = if (st.hsl.size == 24) st.hsl else List(24) { 0f }
    val at = ui.hslColor * 3 + ui.hslPart
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        MIX_COLORS.forEachIndexed { i, color ->
            val on = i == ui.hslColor
            val used = (0..2).any { values[i * 3 + it] != 0f }
            Box(
                Modifier.size(if (on) 36.dp else 30.dp).clip(CircleShape).background(color)
                    .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                    .clickable { ui.hslColor = i },
                contentAlignment = Alignment.Center
            ) { if (used) Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White)) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(tr("Hue", "Tono"), tr("Saturation", "Saturación"), tr("Light", "Luz")).forEachIndexed { i, name ->
            Chip(name, ui.hslPart == i) { ui.hslPart = i }
        }
        Chip(tr("Reset", "Quitar"), false, st.hsl.isNotEmpty()) { onApply(st.copy(hsl = emptyList())) }
    }
    Dial(
        listOf(tr("Hue", "Tono"), tr("Saturation", "Saturación"), tr("Light", "Luz"))[ui.hslPart], values[at], -100f, 100f,
        onChange = { v ->
            val next = values.toMutableList().also { it[at] = v }
            onLive(st.copy(hsl = if (next.all { it == 0f }) emptyList() else next))
        },
        onDone = onCommit
    )
}

// ---------------------------------------------------------------- recorte

@Composable
fun CropPanel(ui: EditorUi, st: EditState, photo: Bitmap?, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val iw = photo?.width?.toFloat() ?: 1f
    val ih = photo?.height?.toFloat() ?: 1f
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Chips(listOf(tr("Shape", "Forma"), tr("Rotate", "Girar"), tr("Perspective", "Perspectiva")), ui.cropTab) { ui.cropTab = it }
        var sizing by remember { mutableStateOf(false) }
        if (sizing) SizeDialog(st, onDismiss = { sizing = false }) { w, h ->
            sizing = false
            onApply(st.copy(cropRatio = CUSTOM_SHAPE, outW = w, outH = h, crop = fitCrop(w / h.toFloat(), iw, ih)))
        }
        when (ui.cropTab) {
            0 -> {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Square(tr("Size", "Medidas"), st.cropRatio == CUSTOM_SHAPE, Modifier.width(76.dp), { sizing = true }) { ink ->
                            Icon(Icons.Default.AspectRatio, null, Modifier.size(28.dp), tint = ink)
                        }
                    }
                    items(ASPECTS.size) { i ->
                        Square(label(ASPECTS[i].first), st.cropRatio == i, Modifier.width(66.dp), {
                            val r = ratioFor(i, iw / ih)
                            onApply(st.copy(cropRatio = i, outW = 0, outH = 0, crop = if (r > 0f) fitCrop(r, iw, ih) else st.crop))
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
                Note(
                    if (st.outW > 0) tr("It will be saved at exactly ${st.outW} × ${st.outH} px. Move the frame to choose the part.", "Se guardará a ${st.outW} × ${st.outH} px exactos. Mueve el marco para elegir la parte.")
                    else if (st.cropRatio == 0) tr("Free: drag any corner or side.", "Libre: arrastra cualquier esquina o lado.")
                    else tr("Drag the frame or its corners.", "Arrastra el marco o sus esquinas.")
                )
                Chip(tr("Reset crop", "Quitar recorte"), false, st.crop != CropRect() || st.outW > 0) { onApply(st.copy(crop = CropRect(), cropRatio = 0, outW = 0, outH = 0)) }
            }
            1 -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onApply(st.copy(rot = (st.rot + 3) % 4, crop = CropRect(), cropRatio = 0, outW = 0, outH = 0)) }) { Icon(Icons.Default.RotateLeft, tr("Rotate left", "Girar izquierda")) }
                    IconButton(onClick = { onApply(st.copy(rot = (st.rot + 1) % 4, crop = CropRect(), cropRatio = 0, outW = 0, outH = 0)) }) { Icon(Icons.Default.RotateRight, tr("Rotate right", "Girar derecha")) }
                    IconButton(onClick = { onApply(st.copy(flip = !st.flip)) }) { Icon(Icons.Default.Flip, tr("Flip", "Voltear")) }
                    TextButton(onClick = { onApply(st.copy(straighten = 0f, rot = 0, flip = false)) }) { Text(tr("Reset", "Restablecer")) }
                }
                Dial(tr("Straighten", "Enderezar"), st.straighten, -45f, 45f, "°", step = 1f, onChange = { onLive(st.copy(straighten = it)) }, onDone = onCommit)
            }
            else -> {
                Dial(tr("Vertical", "Vertical"), st.persV, -100f, 100f, onChange = { onLive(st.copy(persV = it)) }, onDone = onCommit)
                Dial(tr("Horizontal", "Horizontal"), st.persH, -100f, 100f, onChange = { onLive(st.copy(persH = it)) }, onDone = onCommit)
            }
        }
    }
}

// ---------------------------------------------------------------- retocar

/** El grosor del pincel, con un círculo en la foto mientras se cambia. */
@Composable
private fun BrushSlider(ui: EditorUi) {
    Dial(
        tr("Brush size", "Grosor del pincel"), ui.brush, 6f, 90f, reset = 30f,
        onChange = { ui.brush = it; ui.showBrush = true }, onDone = { ui.showBrush = false }
    )
}

@Composable
private fun Toggles(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun Divide() {
    Box(Modifier.padding(horizontal = 3.dp).width(1.dp).height(22.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

@Composable
fun RetouchPanel(ui: EditorUi, st: EditState, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Chips(listOf(tr("Erase objects", "Borrar objetos"), tr("Adjust an area", "Ajustar una zona")), ui.retouchTab) {
            ui.retouchTab = it
            ui.local = null
            ui.zoneTool = -1
        }
        if (ui.retouchTab == 0) {
            // las cinco opciones tienen que verse de una vez en un teléfono angosto
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip(tr("Brush", "Pincel"), !ui.eraseLasso, small = true) { ui.eraseLasso = false }
                Chip(tr("Lasso", "Lazo"), ui.eraseLasso, small = true) { ui.eraseLasso = true }
                Box(Modifier.width(1.dp).height(22.dp).background(MaterialTheme.colorScheme.outlineVariant))
                Chip(tr("Erase", "Borrar"), ui.eraseKind == ERASE_OBJECT, small = true) { ui.eraseKind = ERASE_OBJECT }
                Chip(tr("Smooth", "Liso"), ui.eraseKind == ERASE_SMOOTH, small = true) { ui.eraseKind = ERASE_SMOOTH }
                Chip(tr("Restore", "Devolver"), ui.eraseKind == ERASE_RESTORE, small = true) { ui.eraseKind = ERASE_RESTORE }
            }
            if (ui.eraseLasso) Box(Modifier.height(60.dp), contentAlignment = Alignment.Center) {
                Note(tr("Draw around something: everything inside is selected.", "Rodea algo con el dedo: se selecciona todo lo de dentro."))
            } else BrushSlider(ui)
            // sin nada borrado, una explicación; después, ese sitio es para deshacerlo todo
            if (st.erases.isEmpty()) Note(
                when (ui.eraseKind) {
                    ERASE_SMOOTH -> tr("Fills with the surrounding color: walls, sky, black.", "Rellena con el color de alrededor: pared, cielo, negro.")
                    ERASE_RESTORE -> tr("Paint to bring the original back there.", "Pinta para que vuelva la foto original.")
                    else -> tr("Select it and it disappears. Offline.", "Selecciónalo y desaparece. Sin internet.")
                }
            )
            else Chip(tr("Bring back everything", "Devolver todo"), false) { onApply(st.copy(erases = emptyList())) }
        } else ZonePanel(ui, st, onApply, onLive, onCommit)
    }
}

@Composable
private fun ZonePanel(ui: EditorUi, st: EditState, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val sel = st.locals.firstOrNull { it.id == ui.local }
    fun change(next: (Local) -> Local) = st.copy(locals = st.locals.map { if (it.id == sel?.id) next(it) else it })
    fun close() { ui.local = null; ui.zoneTool = -1; ui.zoneMinus = false }
    fun fade(kind: Int) {
        val id = System.nanoTime()
        val new = Local(id, kind, 0.12f, if (kind == LOCAL_TOP) 0.35f else 0.65f, brightness = -30f)
        ui.local = id
        ui.localPart = 0
        onApply(st.copy(locals = st.locals + new))
    }
    val painted = sel?.kind == LOCAL_PAINT || (sel == null && ui.zoneTool >= 0)
    if (painted) {
        Toggles {
            item { Chip(tr("Brush", "Pincel"), ui.zoneTool == 0 && !ui.zoneMinus) { ui.zoneTool = 0; ui.zoneMinus = false } }
            item { Chip(tr("Lasso", "Lazo"), ui.zoneTool == 1 && !ui.zoneMinus) { ui.zoneTool = 1; ui.zoneMinus = false } }
            if (sel != null) item { Chip("\u2212 " + tr("Subtract", "Quitar"), ui.zoneMinus) { ui.zoneMinus = !ui.zoneMinus } }
            item { Divide() }
            item { Chip("\u2713 " + tr("Done", "Listo"), true) { close() } }
            if (sel != null) item { Chip(tr("Delete", "Borrar zona"), false) { onApply(st.copy(locals = st.locals.filter { it.id != sel.id })); close() } }
        }
        if (sel == null) {
            Note(tr("Paint the part you want to change.", "Pinta la parte que quieres cambiar."))
            if (ui.zoneTool == 0) BrushSlider(ui)
        } else {
            val names = listOf(
                tr("Light", "Luz"), tr("Contrast", "Contraste"), tr("Color", "Color"), tr("Warmth", "Calidez"),
                tr("Tint", "Matiz"), tr("Sharpness", "Nitidez"), tr("Blur", "Desenfoque"), tr("Brush", "Pincel")
            )
            Chips(names, ui.localPart) { ui.localPart = it }
            val part = ui.localPart.coerceIn(0, names.lastIndex)
            if (part == 7) BrushSlider(ui) else {
                val values = listOf(sel.brightness, sel.contrast, sel.saturation, sel.warmth, sel.tint, sel.sharpen, sel.blur)
                Dial(names[part], values[part], if (part >= 5) 0f else -100f, 100f, onChange = { v ->
                    onLive(change {
                        when (part) {
                            0 -> it.copy(brightness = v); 1 -> it.copy(contrast = v); 2 -> it.copy(saturation = v); 3 -> it.copy(warmth = v)
                            4 -> it.copy(tint = v); 5 -> it.copy(sharpen = v); else -> it.copy(blur = v)
                        }
                    })
                }, onDone = onCommit)
            }
        }
    } else if (sel == null) {
        Note(tr("Paint the exact area, or tap the photo to pick a point.", "Pinta la zona exacta, o toca la foto para marcar un punto."))
        Toggles {
            item { Chip(tr("Paint area", "Pintar zona"), false) { ui.zoneTool = 0; ui.zoneMinus = false; ui.localPart = 0 } }
            item { Chip(tr("Lasso", "Lazo"), false) { ui.zoneTool = 1; ui.zoneMinus = false; ui.localPart = 0 } }
        }
        Toggles {
            item { Chip(tr("Fade from top", "Degradado arriba"), false) { fade(LOCAL_TOP) } }
            item { Chip(tr("Fade from bottom", "Degradado abajo"), false) { fade(LOCAL_BOTTOM) } }
        }
        if (st.locals.isNotEmpty()) Toggles {
            items(st.locals.size) { i ->
                Chip(tr("Area ${i + 1}", "Zona ${i + 1}"), false) {
                    val l = st.locals[i]
                    ui.local = l.id
                    ui.localPart = 0
                    ui.zoneTool = if (l.kind == LOCAL_PAINT) 0 else -1
                }
            }
        }
    } else {
        Toggles {
            item { Chip(tr("Delete point", "Borrar punto"), false) { onApply(st.copy(locals = st.locals.filter { it.id != sel.id })); close() } }
            item { Chip("\u2713 " + tr("Done", "Listo"), true) { close() } }
        }
        val names = listOf(tr("Light", "Luz"), tr("Contrast", "Contraste"), tr("Color", "Color"), tr("Warmth", "Calidez"), tr("Size", "Tamaño"))
        val part = ui.localPart.coerceIn(0, 4)
        Chips(names, part) { ui.localPart = it }
        if (part == 4) Dial(names[4], sel.size * 100f, 5f, 90f, reset = 25f, onChange = { v -> onLive(change { it.copy(size = (v / 100f).coerceIn(0.05f, 0.9f)) }) }, onDone = onCommit)
        else {
            val value = when (part) { 0 -> sel.brightness; 1 -> sel.contrast; 2 -> sel.saturation; else -> sel.warmth }
            Dial(names[part], value, -100f, 100f, onChange = { v ->
                onLive(change {
                    when (part) { 0 -> it.copy(brightness = v); 1 -> it.copy(contrast = v); 2 -> it.copy(saturation = v); else -> it.copy(warmth = v) }
                })
            }, onDone = onCommit)
        }
    }
}

// ---------------------------------------------------------------- texto y dibujo

@Composable
fun TextPanel(st: EditState, selId: Long?, onAdd: () -> Unit, onSticker: () -> Unit, onEdit: (TextItem) -> Unit, onRemove: (TextItem) -> Unit) {
    val sel = st.texts.firstOrNull { it.id == selId }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onAdd) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text(tr("Add text", "Añadir texto"), maxLines = 1) }
            FilledTonalButton(onClick = onSticker) { Icon(Icons.Default.EmojiEmotions, null); Spacer(Modifier.width(6.dp)); Text("Stickers", maxLines = 1) }
        }
        if (sel != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("Change style", "Cambiar estilo"), false) { onEdit(sel) }
            Chip(tr("Remove", "Quitar"), false) { onRemove(sel) }
        }
        Note(
            if (st.texts.isEmpty()) tr("Move it with one finger; pinch and turn it with two.", "Muévelo con un dedo; agrándalo y gíralo con dos.")
            else tr("Tap a selected text again to rewrite it.", "Toca otra vez un texto elegido para reescribirlo.")
        )
    }
}

@Composable
fun DrawPanel(ui: EditorUi, hasStrokes: Boolean, onMode: (Int) -> Unit, onClear: () -> Unit) {
    val tools = listOf(
        Triple(INK_PEN, tr("Pen", "Lápiz"), Icons.Default.Edit),
        Triple(INK_MARKER, tr("Marker", "Resaltar"), Icons.Default.BorderColor),
        Triple(INK_PIXEL, tr("Pixelate", "Pixelar"), Icons.Default.BlurOn),
        Triple(INK_ARROW, tr("Arrow", "Flecha"), Icons.Default.NorthEast),
        Triple(INK_LINE, tr("Line", "Línea"), Icons.Default.HorizontalRule),
        Triple(INK_RECT, tr("Box", "Cuadro"), Icons.Default.CropSquare),
        Triple(INK_OVAL, tr("Circle", "Círculo"), Icons.Default.RadioButtonUnchecked),
        Triple(-1, tr("Eraser", "Borrador"), Icons.Default.AutoFixNormal)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tools) { (id, name, icon) ->
                Square(name, ui.brushMode == id, Modifier.width(64.dp), { onMode(id) }) { Icon(icon, null, Modifier.size(28.dp), tint = it) }
            }
        }
        when (ui.brushMode) {
            INK_PIXEL -> {
                Chips(listOf(tr("Fine", "Fino"), tr("Medium", "Medio"), tr("Big", "Grande"), tr("Blur", "Borroso"), tr("Honeycomb", "Panal"), tr("Black", "Negro")), ui.pixStyle) { ui.pixStyle = it }
                Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) { Note(tr("Paint over faces or data to hide them.", "Pinta sobre caras o datos para taparlos.")) }
            }
            -1 -> Box(Modifier.height(72.dp), contentAlignment = Alignment.Center) { Note(tr("Touch a drawing to erase it.", "Toca un dibujo para borrarlo.")) }
            INK_MARKER -> Box(Modifier.height(72.dp), contentAlignment = Alignment.Center) { ColorRow(ui.brushColor) { ui.brushColor = it } }
            else -> {
                ColorRow(ui.brushColor, Modifier.height(36.dp)) { ui.brushColor = it }
                Chips(listOf(tr("Solid", "Sólido"), tr("Outlined", "Con borde"), tr("Dashed", "Punteado")), ui.lineStyle) { ui.lineStyle = it }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(0.005f to 6, 0.012f to 11, 0.022f to 17, 0.036f to 25).forEach { (w, dot) ->
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(if (ui.brushSize == w) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                        .clickable { ui.brushSize = w },
                    contentAlignment = Alignment.Center
                ) { Box(Modifier.size(dot.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface)) }
            }
            Chip(tr("Erase all", "Borrar todo"), false, hasStrokes, onClear)
        }
    }
}

// ---------------------------------------------------------------- fondo

@Composable
fun BackgroundPanel(ui: EditorUi, st: EditState, onApply: (EditState) -> Unit, onPickPhoto: () -> Unit) {
    val cut = st.cutout
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (cut == null) {
            Button(onClick = { ui.fix = 0; onApply(st.copy(cutout = Cutout())) }, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)) {
                Icon(Icons.Default.ContentCut, null)
                Spacer(Modifier.width(10.dp))
                Text(tr("Remove background", "Quitar fondo"), fontSize = 16.sp)
            }
            FilledTonalButton(onClick = { ui.fix = 1; ui.fixTool = 2; onApply(st.copy(cutout = Cutout(auto = false))) }) {
                Icon(Icons.Default.AutoFixHigh, null)
                Spacer(Modifier.width(10.dp))
                Text(tr("Magic wand (by color)", "Varita mágica (por color)"))
            }
            Note(tr("Automatic for people and objects; the wand removes by color. Without internet.", "Automático para personas y objetos; la varita quita por color. Sin internet."))
        } else if (ui.fix != 0) {
            Toggles {
                item { Chip(tr("Remove", "Quitar"), ui.fix == 1) { ui.fix = 1 } }
                item { Chip(tr("Restore", "Recuperar"), ui.fix == 2) { ui.fix = 2 } }
                item { Divide() }
                item { Chip("\u2713 " + tr("Done", "Listo"), true) { ui.fix = 0 } }
            }
            Toggles {
                item { Chip(tr("Magic wand", "Varita"), ui.fixTool == 2) { ui.fixTool = 2 } }
                item { Chip(tr("Lasso", "Lazo"), ui.fixTool == 1) { ui.fixTool = 1 } }
                item { Chip(tr("Brush", "Pincel"), ui.fixTool == 0) { ui.fixTool = 0 } }
            }
            when (ui.fixTool) {
                2 -> Dial(tr("Color reach", "Alcance de color"), ui.wandTol, 4f, 100f, reset = 30f, onChange = { ui.wandTol = it }, onDone = {})
                1 -> Box(Modifier.height(60.dp), contentAlignment = Alignment.Center) { Note(tr("Draw around the part.", "Rodea la parte con el dedo.")) }
                else -> BrushSlider(ui)
            }
            if (ui.fixTool == 2) Note(tr("Tap or slide over a color; it spreads through similar ones.", "Toca o desliza sobre un color; se extiende por los parecidos."))
            if (cut.fixes.isNotEmpty()) Chip(tr("Undo my touch-ups", "Quitar mis retoques"), false) { onApply(st.copy(cutout = cut.copy(fixes = emptyList()))) }
        } else {
            Chips(listOf(tr("Transparent", "Sin fondo"), tr("Color", "Color"), tr("Blurred", "Desenfocado"), tr("Photo", "Otra foto")), cut.back) { kind ->
                if (kind == BACK_PHOTO && (cut.photo.isEmpty() || cut.back == BACK_PHOTO)) onPickPhoto()
                else onApply(st.copy(cutout = cut.copy(back = kind)))
            }
            when (cut.back) {
                BACK_COLOR -> ColorRow(cut.color, Modifier.height(36.dp)) { onApply(st.copy(cutout = cut.copy(color = it))) }
                BACK_CLEAR -> Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) { Note(tr("Saved as PNG, with no background.", "Se guarda como PNG con fondo transparente.")) }
                BACK_PHOTO -> Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) { Note(tr("Tap \"Photo\" again to pick another.", "Toca \"Otra foto\" de nuevo para cambiarla.")) }
                else -> Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) { Note(tr("The same background, out of focus.", "El mismo fondo, fuera de foco.")) }
            }
            Toggles {
                item { Chip(tr("Magic wand", "Varita mágica"), false) { ui.fix = 1; ui.fixTool = 2 } }
                item { Chip(tr("Touch up by hand", "Retocar a mano"), false) { ui.fix = 1; ui.fixTool = 0 } }
            }
            Chip(tr("Bring the background back", "Devolver el fondo"), false) { onApply(st.copy(cutout = null)) }
        }
    }
}

// ---------------------------------------------------------------- marcos

@Composable
fun FramePanel(st: EditState, photo: Bitmap?, date: Long, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val caption = remember(date, Lang.es) { SimpleDateFormat(if (Lang.es) "d 'de' MMMM yyyy" else "MMMM d, yyyy", Lang.locale).format(Date(date)) }
    // cada marco se muestra puesto sobre la propia foto
    val previews by produceState<List<Bitmap>>(emptyList(), photo) {
        val p = photo ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val k = 150f / maxOf(p.width, p.height)
            val small = Bitmap.createScaledBitmap(p, (p.width * k).toInt().coerceAtLeast(1), (p.height * k).toInt().coerceAtLeast(1), true)
            FRAMES.indices.map { Pipeline.render(small, EditState(frame = it, caption = caption)) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(FRAMES.size) { i ->
                val on = st.frame == i
                Column(
                    Modifier.clickable { onApply(st.copy(frame = i, frameSize = 1f, caption = if (i == FRAME_DATE) caption else "")) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.size(width = 80.dp, height = 96.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                            .padding(7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        previews.getOrNull(i)?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    }
                    Text(
                        label(FRAMES[i]), fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp),
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (st.frame != 0 && st.frame != 7 && st.frame != FRAME_DATE) Dial(
            tr("Thickness", "Grosor"), (st.frameSize - 1f) * 100f, -60f, 100f,
            onChange = { onLive(st.copy(frameSize = 1f + it / 100f)) }, onDone = onCommit
        )
    }
}

// ---------------------------------------------------------------- medidas exactas

@Composable
private fun SizeDialog(st: EditState, onDismiss: () -> Unit, onDone: (Int, Int) -> Unit) {
    var width by remember { mutableStateOf(if (st.outW > 0) "${st.outW}" else "1080") }
    var height by remember { mutableStateOf(if (st.outH > 0) "${st.outH}" else "1920") }
    val w = width.toIntOrNull() ?: 0
    val h = height.toIntOrNull() ?: 0
    val valid = w in 32..8000 && h in 32..8000 && w / h.toFloat() in 0.1f..10f
    val screen = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics
    val presets = listOf(
        tr("Square", "Cuadrada") to (1080 to 1080),
        tr("Story", "Historia") to (1080 to 1920),
        "Post 4:5" to (1080 to 1350),
        "YouTube" to (1280 to 720),
        tr("My screen", "Mi pantalla") to (screen.widthPixels to screen.heightPixels)
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Exact size", "Medidas exactas")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        width, { width = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), singleLine = true,
                        label = { Text(tr("Width", "Ancho")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        height, { height = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), singleLine = true,
                        label = { Text(tr("Height", "Alto")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                Toggles {
                    items(presets.size) { i ->
                        val (name, size) = presets[i]
                        Chip(name, w == size.first && h == size.second) { width = "${size.first}"; height = "${size.second}" }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onDone(w, h) }) { Text(tr("Use", "Usar")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Cancelar")) } }
    )
}
