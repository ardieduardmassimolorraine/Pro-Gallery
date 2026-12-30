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
private fun Chip(text: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled) { onClick() }.padding(horizontal = 13.dp, vertical = 7.dp).alpha(if (enabled) 1f else 0.4f)
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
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

@Composable
fun FilterPanel(
    ui: EditorUi, st: EditState, thumbs: List<Bitmap>, thumb: Bitmap?, mine: List<MyFilter>,
    onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit,
    onSaveMine: () -> Unit, onImport: () -> Unit, onMenu: (MyFilter) -> Unit
) {
    val groups = Filters.groups
    val row = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (st.filter > 1) row.scrollToItem(st.filter - 1) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chips(groups.map { tr(it.first, it.second) } + tr("My filters", "Mis filtros"), ui.filtersTab) { tab ->
            ui.filtersTab = tab
            if (tab < groups.size) scope.launch { row.animateScrollToItem(Filters.all.indexOfFirst { it.group == tab }.coerceAtLeast(0)) }
        }
        if (ui.filtersTab < groups.size) {
            LazyRow(state = row, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Filters.all.size) { i ->
                    Thumb(thumbs.getOrNull(i), label(Filters.all[i].name), st.filter == i, {
                        onApply(st.copy(filter = i, filterAmt = 1f))
                        if (Filters.all[i].group >= 0) ui.filtersTab = Filters.all[i].group
                    })
                }
            }
            if (st.filter != 0) Dial(
                tr("Strength", "Intensidad"), st.filterAmt * 100f, 0f, 100f,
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
                    Thumb(previews.getOrNull(i), f.name, look == f.state, { onApply(EditStore.applyLook(st, f.state)) }, { onMenu(f) })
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
        Chips(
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
    Chips(listOf(tr("All", "Todo"), tr("Red", "Rojo"), tr("Green", "Verde"), tr("Blue", "Azul")), ui.channel) { ui.channel = it }
    Row(Modifier.fillMaxWidth().height(200.dp).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CurvesGraph(photo, st, ui.channel, onLive, onCommit, Modifier.weight(1f).fillMaxHeight())
        Column(Modifier.width(92.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally) {
            Chip(tr("Contrast", "Contraste"), false) { put(CURVE_SHAPES[0]) }
            Chip(tr("Lighter", "Más luz"), false) { put(CURVE_SHAPES[1]) }
            Chip(tr("Darker", "Oscuro"), false) { put(CURVE_SHAPES[2]) }
            Chip(tr("Matte", "Mate"), false) { put(CURVE_SHAPES[3]) }
            Chip(tr("Reset", "Quitar"), false) { put(emptyList()) }
        }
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
        when (ui.cropTab) {
            0 -> {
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
                Chip(tr("Reset crop", "Quitar recorte"), false, st.crop != CropRect()) { onApply(st.copy(crop = CropRect(), cropRatio = 0)) }
            }
            1 -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onApply(st.copy(rot = (st.rot + 3) % 4, crop = CropRect(), cropRatio = 0)) }) { Icon(Icons.Default.RotateLeft, tr("Rotate left", "Girar izquierda")) }
                    IconButton(onClick = { onApply(st.copy(rot = (st.rot + 1) % 4, crop = CropRect(), cropRatio = 0)) }) { Icon(Icons.Default.RotateRight, tr("Rotate right", "Girar derecha")) }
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

@Composable
fun RetouchPanel(ui: EditorUi, st: EditState, onApply: (EditState) -> Unit, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val sel = st.locals.firstOrNull { it.id == ui.local }
        if (ui.retouchTab == 1 && sel != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("Delete point", "Borrar punto"), false) { onApply(st.copy(locals = st.locals.filter { it.id != sel.id })); ui.local = null }
            Chip(tr("Done", "Listo"), true) { ui.local = null }
        } else Chips(listOf(tr("Erase objects", "Borrar objetos"), tr("Adjust an area", "Ajustar una zona")), ui.retouchTab) { ui.retouchTab = it }
        if (ui.retouchTab == 0) {
            Note(tr("Paint it and it disappears. Works offline.", "Píntalo y desaparece. Funciona sin internet."))
            BrushSizes(ui.spotSize) { ui.spotSize = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Bring back the last one", "Devolver lo último"), false, st.erases.isNotEmpty()) { onApply(st.copy(erases = st.erases.dropLast(1))) }
                Chip(tr("Bring back all", "Devolver todo"), false, st.erases.isNotEmpty()) { onApply(st.copy(erases = emptyList())) }
            }
        } else {
            fun change(next: (Local) -> Local) = st.copy(locals = st.locals.map { if (it.id == sel?.id) next(it) else it })
            fun fade(kind: Int) {
                val id = System.nanoTime()
                val top = kind == LOCAL_TOP
                val new = Local(id, kind, 0.12f, if (top) 0.35f else 0.65f, brightness = -30f)
                ui.local = id
                ui.localPart = 0
                onApply(st.copy(locals = st.locals + new))
            }
            if (sel == null) {
                Note(tr("Touch the part of the photo you want to change. Similar colors change with it.", "Toca la parte de la foto que quieres cambiar. Los colores parecidos cambian con ella."))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(tr("Fade from top", "Degradado arriba"), false) { fade(LOCAL_TOP) }
                    Chip(tr("Fade from bottom", "Degradado abajo"), false) { fade(LOCAL_BOTTOM) }
                }
                if (st.locals.isNotEmpty()) Note(tr("Tap a circle to change it again.", "Toca un círculo para volver a cambiarlo."))
            } else {
                val names = listOf(tr("Light", "Luz"), tr("Contrast", "Contraste"), tr("Color", "Color"), tr("Warmth", "Calidez"), tr("Size", "Tamaño"))
                Chips(names, ui.localPart) { ui.localPart = it }
                when (ui.localPart) {
                    4 -> Dial(names[4], sel.size * 100f, 5f, 90f, onChange = { v -> onLive(change { it.copy(size = (v / 100f).coerceIn(0.05f, 0.9f)) }) }, onDone = onCommit)
                    else -> {
                        val value = when (ui.localPart) { 0 -> sel.brightness; 1 -> sel.contrast; 2 -> sel.saturation; else -> sel.warmth }
                        Dial(names[ui.localPart], value, -100f, 100f, onChange = { v ->
                            onLive(change {
                                when (ui.localPart) { 0 -> it.copy(brightness = v); 1 -> it.copy(contrast = v); 2 -> it.copy(saturation = v); else -> it.copy(warmth = v) }
                            })
                        }, onDone = onCommit)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- texto y dibujo

@Composable
fun TextPanel(st: EditState, selId: Long?, onAdd: () -> Unit, onEdit: (TextItem) -> Unit, onRemove: (TextItem) -> Unit) {
    val sel = st.texts.firstOrNull { it.id == selId }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onAdd) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text(tr("Add text", "Añadir texto")) }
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

/** Los tres tamaños del pincel de borrar. */
@Composable
private fun BrushSizes(chosen: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        SPOT_SIZES.forEachIndexed { i, dot ->
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .background(if (chosen == i) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                    .clickable { onPick(i) },
                contentAlignment = Alignment.Center
            ) { Box(Modifier.size((dot * 1.2f).dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface)) }
        }
    }
}

// ---------------------------------------------------------------- fondo

@Composable
fun BackgroundPanel(ui: EditorUi, st: EditState, onApply: (EditState) -> Unit, onPickPhoto: () -> Unit) {
    val cut = st.cutout
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (cut == null) {
            Button(onClick = { onApply(st.copy(cutout = Cutout())) }, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)) {
                Icon(Icons.Default.ContentCut, null)
                Spacer(Modifier.width(10.dp))
                Text(tr("Remove background", "Quitar fondo"), fontSize = 16.sp)
            }
            Note(tr("Cuts out the person or main object. Everything happens on your phone, without internet.", "Recorta a la persona u objeto principal. Todo pasa en tu teléfono, sin internet."))
        } else {
            Chips(listOf(tr("Transparent", "Sin fondo"), tr("Color", "Color"), tr("Blurred", "Desenfocado"), tr("Photo", "Otra foto")), cut.back) { kind ->
                ui.fix = 0
                if (kind == BACK_PHOTO && (cut.photo.isEmpty() || cut.back == BACK_PHOTO)) onPickPhoto()
                else onApply(st.copy(cutout = cut.copy(back = kind)))
            }
            when (cut.back) {
                BACK_COLOR -> ColorRow(cut.color, Modifier.height(36.dp)) { onApply(st.copy(cutout = cut.copy(color = it))) }
                BACK_CLEAR -> Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) { Note(tr("It is saved as PNG with a transparent background.", "Se guarda como PNG con fondo transparente.")) }
                BACK_PHOTO -> Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) { Note(tr("Tap \"Photo\" again to pick another.", "Toca \"Otra foto\" de nuevo para cambiarla.")) }
                else -> Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) { Note(tr("The same background, out of focus.", "El mismo fondo, fuera de foco.")) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip(tr("Remove more", "Quitar más"), ui.fix == 1) { ui.fix = if (ui.fix == 1) 0 else 1 }
                Chip(tr("Restore", "Recuperar"), ui.fix == 2) { ui.fix = if (ui.fix == 2) 0 else 2 }
                if (ui.fix != 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    SPOT_SIZES.forEachIndexed { i, dot ->
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(if (ui.fixSize == i) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                                .clickable { ui.fixSize = i },
                            contentAlignment = Alignment.Center
                        ) { Box(Modifier.size((dot * 0.8f).dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface)) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cut.fixes.isNotEmpty()) Chip(tr("Undo my touch-ups", "Quitar mis retoques"), false) { onApply(st.copy(cutout = cut.copy(fixes = emptyList()))) }
                Chip(tr("Bring the background back", "Devolver el fondo"), false) { ui.fix = 0; onApply(st.copy(cutout = null)) }
            }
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
