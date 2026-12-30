package com.progallery.app

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val PALETTE: List<Int> = listOf(
    0xFFFFFFFF, 0xFF111114, 0xFFE5484D, 0xFFF76B15, 0xFFFFC53D,
    0xFF30A46C, 0xFF12A594, 0xFF3E63DD, 0xFF8E4EC6, 0xFFE93D82, 0xFFF2D5B1, 0xFF7C5E43
).map { it.toInt() }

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
fun TextLayer(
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
                    var clean = true
                    do {
                        val ev = awaitPointerEvent()
                        if (ev.changes.size > 1 || (ev.changes.first().position - down.position).getDistance() > viewConfiguration.touchSlop * 2) clean = false
                    } while (ev.changes.any { it.pressed })
                    if (clean) {
                        liveNow(stNow.copy(texts = stNow.texts.filter { it.id != selected.id }))
                        select(null)
                        done()
                    }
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
fun TextComposer(item: TextItem, onCancel: () -> Unit, onDone: (TextItem) -> Unit) {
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

/** Botón cuadrado: dibujo arriba y nombre abajo. */
@Composable
fun Square(name: String, on: Boolean, modifier: Modifier, onClick: () -> Unit, picture: @Composable (Color) -> Unit) {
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
fun CropOverlay(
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
