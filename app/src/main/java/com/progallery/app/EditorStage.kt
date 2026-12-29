package com.progallery.app

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Radios del corrector en la pantalla (dp): al acercar la foto se vuelven más finos. */
val SPOT_SIZES = listOf(6, 12, 22)

/**
 * La foto con todo encima, pintada al momento, y los gestos de la herramienta elegida.
 * Dos dedos acercan y mueven la foto.
 */
@Composable
fun Stage(
    layers: Layers, st: EditState, ui: EditorUi, plain: Bitmap?, original: Bitmap, comparing: Boolean,
    onLive: (EditState) -> Unit, onCommit: () -> Unit, onType: (TextItem) -> Unit
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val margin = with(LocalDensity.current) { 14.dp.toPx() }
    val tool = if (comparing) -1 else ui.tool
    val cropping = tool == TOOL_CROP && ui.cropTab == 0
    val frame = if (cropping) 0 else st.frame
    val box = Pipeline.frameBox(frame, layers.photo.width, layers.photo.height, st.frameSize)
    val fitScale = if (size.width == 0) 0f else min((size.width - margin * 2) / box.width, (size.height - margin * 2) / box.height)
    val zoomable = tool != TOOL_CROP && tool != TOOL_TEXT && tool != TOOL_FRAME && !ui.curvesOpen
    val scale = fitScale * (if (zoomable) zoom else 1f)

    fun clamp(p: Offset, z: Float): Offset {
        val mx = max(0f, (box.width * fitScale * z - size.width) / 2f + margin)
        val my = max(0f, (box.height * fitScale * z - size.height) / 2f + margin)
        return Offset(p.x.coerceIn(-mx, mx), p.y.coerceIn(-my, my))
    }
    val shift = if (zoomable) clamp(pan, zoom) else Offset.Zero
    val left = (size.width - box.width * scale) / 2f + shift.x
    val top = (size.height - box.height * scale) / 2f + shift.y
    // dónde quedó la foto en la pantalla
    val fit = Rect(
        Offset(left + box.left * scale, top + box.top * scale),
        Size(layers.photo.width * scale, layers.photo.height * scale)
    )
    val live = remember { mutableStateListOf<Offset>() }
    val clampNow by rememberUpdatedState({ p: Offset, z: Float -> clamp(p, z) })

    fun normalized(points: List<Offset>, area: Rect): List<Float> {
        val pts = ArrayList<Float>(points.size * 2)
        for (o in points) {
            pts.add(((o.x - area.left) / area.width).coerceIn(0f, 1f))
            pts.add(((o.y - area.top) / area.height).coerceIn(0f, 1f))
        }
        return pts
    }

    Box(
        Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInput(zoomable) {
            if (!zoomable) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    if (ev.changes.size > 1) {
                        val next = (zoom * ev.calculateZoom()).coerceIn(1f, 6f)
                        val focus = ev.calculateCentroid() - Offset(this@pointerInput.size.width / 2f, this@pointerInput.size.height / 2f)
                        if (ev.changes.all { it.pressed && it.previousPressed }) {
                            // el punto que está entre los dedos se queda bajo los dedos
                            val moved = pan + ev.calculatePan()
                            pan = clampNow(moved + (focus - moved) * (1f - next / zoom), next)
                            zoom = next
                        }
                        ev.changes.forEach { it.consume() }
                    }
                } while (ev.changes.any { it.pressed })
            }
        }
    ) {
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
                if (tool == TOOL_DRAW && live.isNotEmpty()) {
                    c.translate(box.left, box.top)
                    c.clipRect(0f, 0f, layers.photo.width.toFloat(), layers.photo.height.toFloat())
                    Pipeline.drawStroke(
                        c, InkStroke(ui.brushColor, ui.brushSize, normalized(live, fit), ui.brushMode),
                        layers.photo.width.toFloat(), layers.photo.height.toFloat(), layers.mosaic, Pipeline.colorMatrix(st)
                    )
                }
                c.restore()
            }
        }

        if (scale > 0f) when {
            ui.picking && !comparing -> Box(
                Modifier.fillMaxSize().pointerInput(fit, plain) {
                    detectTapGestures { p ->
                        val b = plain ?: return@detectTapGestures
                        if (!fit.contains(p)) return@detectTapGestures
                        val rgb = Engine.sample(b, (p.x - fit.left) / fit.width, (p.y - fit.top) / fit.height)
                        onLive(st.copy(wb = Engine.neutralize(rgb[0], rgb[1], rgb[2])))
                        onCommit()
                        ui.picking = false
                    }
                }
            )
            ui.curvesOpen && !comparing -> CurvesOverlay(layers.photo, st, ui.channel, onLive, onCommit)
            tool == TOOL_ADJUST -> AdjustGestures(st, ui, onLive, onCommit)
            cropping -> CropOverlay(
                fit = fit, crop = st.crop, ratio = ratioFor(st.cropRatio, fit.width / fit.height), iw = fit.width, ih = fit.height,
                onChange = { onLive(st.copy(crop = it)) }, onDone = onCommit
            )
            tool == TOOL_TEXT -> TextLayer(fit, layers.photo.width.toFloat(), st, ui.text, { ui.text = it }, onType, onLive, onCommit)
            tool == TOOL_RETOUCH && ui.retouchTab == 0 -> {
                val radius = with(LocalDensity.current) { SPOT_SIZES[ui.spotSize].dp.toPx() }
                val stNow by rememberUpdatedState(st)
                val fitNow by rememberUpdatedState(fit)
                val radiusNow by rememberUpdatedState(radius)
                val add by rememberUpdatedState(onLive)
                val done by rememberUpdatedState(onCommit)
                val source by rememberUpdatedState(original)
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            live.clear()
                            live.add(down.position)
                            var cancelled = false
                            do {
                                val ev = awaitPointerEvent()
                                if (ev.changes.size > 1) { cancelled = true; live.clear() }
                                val ch = ev.changes.first()
                                if (!cancelled && ch.positionChanged()) { live.add(ch.position); ch.consume() }
                            } while (ev.changes.any { it.pressed })
                            val spots = if (cancelled) emptyList() else spotsAlong(live.toList(), radiusNow, fitNow, source, stNow)
                            if (spots.isNotEmpty()) { add(stNow.copy(spots = stNow.spots + spots)); done() }
                            live.clear()
                        }
                    }
                ) {
                    for (p in live) drawCircle(Color(0x66FF5A5F), radius, p)
                    live.lastOrNull()?.let { drawCircle(Color.White, radius, it, style = Stroke(1.5.dp.toPx())) }
                }
            }
            tool == TOOL_RETOUCH -> ZonesLayer(fit, st, ui, onLive, onCommit)
            tool == TOOL_DRAW -> {
                val stNow by rememberUpdatedState(st)
                val fitNow by rememberUpdatedState(fit)
                val add by rememberUpdatedState(onLive)
                val done by rememberUpdatedState(onCommit)

                fun hit(p: Offset): Int = stNow.strokes.indexOfLast { s ->
                    val reach = s.width * inkScale(s.mode) * fitNow.width / 2f + 36f
                    val line = outline(s)
                    (0 until line.size - 1 step 2).any { i ->
                        hypot(fitNow.left + line[i] * fitNow.width - p.x, fitNow.top + line[i + 1] * fitNow.height - p.y) < reach
                    }
                }
                fun erase(p: Offset) {
                    val i = hit(p)
                    if (i >= 0) add(stNow.copy(strokes = stNow.strokes.filterIndexed { n, _ -> n != i }))
                }

                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val mode = ui.brushMode
                            val erasing = mode < 0
                            live.clear()
                            if (erasing) erase(down.position) else live.add(down.position)
                            var cancelled = false
                            do {
                                val ev = awaitPointerEvent()
                                if (ev.changes.size > 1) { cancelled = true; live.clear() }
                                val ch = ev.changes.first()
                                if (!cancelled && ch.positionChanged()) {
                                    if (erasing) erase(ch.position)
                                    else if (isShape(mode) && live.size > 1) live[1] = ch.position
                                    else live.add(ch.position)
                                    ch.consume()
                                }
                            } while (ev.changes.any { it.pressed })
                            if (erasing) done()
                            else if (!cancelled && live.isNotEmpty()) {
                                val tooSmall = isShape(mode) && (live.size < 2 || (live.last() - live.first()).getDistance() < 24f)
                                if (!tooSmall) {
                                    add(stNow.copy(strokes = stNow.strokes + InkStroke(ui.brushColor, ui.brushSize, normalized(live.toList(), fitNow), mode)))
                                    done()
                                }
                            }
                            live.clear()
                        }
                    }
                )
                if (st.strokes.isEmpty() && live.isEmpty() && !comparing) Hint(
                    if (ui.brushMode < 0) tr("Nothing to erase yet", "Todavía no hay nada que borrar")
                    else tr("Draw on the photo with your finger", "Dibuja sobre la foto con el dedo"),
                    Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        if (tool == TOOL_RETOUCH && ui.retouchTab == 0 && st.spots.isEmpty() && live.isEmpty()) Hint(
            tr("Tap a blemish, or paint over something small. Two fingers zoom in.", "Toca una mancha o pinta sobre algo pequeño. Con dos dedos acercas."),
            Modifier.align(Alignment.BottomCenter)
        )
        if (zoomable && zoom > 1.05f) Text(
            "${(zoom * 10).roundToInt() / 10f}×  ✕", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(CircleShape).background(Color(0xCC000000))
                .clickable { zoom = 1f; pan = Offset.Zero }.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun Hint(text: String, modifier: Modifier) {
    Text(
        text, color = Color.White, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier.padding(10.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xB3000000)).padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

/** Convierte el recorrido del dedo en toques del corrector, medidos sobre la foto original. */
private fun spotsAlong(path: List<Offset>, radius: Float, fit: Rect, source: Bitmap, st: EditState): List<Spot> {
    if (path.isEmpty() || fit.width <= 0f) return emptyList()
    val points = arrayListOf(path.first())
    for (i in 1 until path.size) {
        var from = points.last()
        val to = path[i]
        var d = (to - from).getDistance()
        while (d >= radius * 0.9f && points.size < 60) {
            from += (to - from) * (radius * 0.9f / d)
            points.add(from)
            d = (to - from).getDistance()
        }
    }
    val g = Engine.geometry(source.width, source.height, st)
    val back = android.graphics.Matrix()
    if (!g.matrix.invert(back)) return emptyList()
    val k = g.width / fit.width
    val r = back.mapRadius(radius * k) / source.width
    return points.filter { fit.inflate(radius).contains(it) }.map { p ->
        val xy = floatArrayOf((p.x - fit.left) * k, (p.y - fit.top) * k)
        back.mapPoints(xy)
        Spot(xy[0] / source.width, xy[1] / source.height, r)
    }
}

/** Como en los editores profesionales: hacia arriba o abajo se elige el ajuste, de lado se cambia. */
@Composable
private fun AdjustGestures(st: EditState, ui: EditorUi, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val view = LocalView.current
    val stNow by rememberUpdatedState(st)
    val live by rememberUpdatedState(onLive)
    val done by rememberUpdatedState(onCommit)
    var mode by remember { mutableIntStateOf(0) } // 1 cambiando el valor, 2 eligiendo
    val group = ui.group.coerceIn(0, 2)
    val list = groupAdjustments(group)

    Box(
        Modifier.fillMaxSize().pointerInput(group) {
            val row = 40.dp.toPx()
            awaitEachGesture {
                awaitFirstDown()
                var travel = Offset.Zero
                var raw = 0f
                val start = ui.chosen[group]
                var vertical = 0f
                var shown = 0f
                mode = 0
                do {
                    val ev = awaitPointerEvent()
                    if (ev.changes.size > 1) break
                    val ch = ev.changes.first()
                    val delta = ch.position - ch.previousPosition
                    travel += delta
                    if (mode == 0 && travel.getDistance() > viewConfiguration.touchSlop * 1.4f) {
                        mode = if (abs(travel.x) > abs(travel.y)) 1 else 2
                        shown = list[ui.chosen[group]].get(stNow)
                        raw = shown
                    }
                    if (mode == 1) {
                        val a = list[ui.chosen[group]]
                        raw = (raw + delta.x / size.width * 130f).coerceIn(a.min, 100f)
                        val v = if (abs(raw) < 3f) 0f else raw.roundToInt().toFloat()
                        if (v != shown) {
                            if (v == 0f) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            shown = v
                            live(a.set(stNow, v))
                        }
                        ch.consume()
                    } else if (mode == 2) {
                        vertical += delta.y
                        val next = (start + (vertical / row).roundToInt()).coerceIn(0, list.lastIndex)
                        if (next != ui.chosen[group]) {
                            ui.chosen[group] = next
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        ch.consume()
                    }
                } while (ev.changes.any { it.pressed })
                if (mode == 1) done()
                mode = 0
            }
        }
    ) {
        val a = list[ui.chosen[group].coerceIn(0, list.lastIndex)]
        val v = a.get(st).roundToInt()
        if (mode == 1) Column(
            Modifier.align(Alignment.TopCenter).padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xCC000000))
                .padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("${tr(a.en, a.es)}  ${if (v > 0) "+" else ""}$v", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Canvas(Modifier.padding(top = 6.dp).width(160.dp).height(4.dp)) {
                val y = this.size.height / 2
                drawLine(Color(0x55FFFFFF), Offset(0f, y), Offset(this.size.width, y), this.size.height, StrokeCap.Round)
                val zero = if (a.min < 0f) this.size.width / 2 else 0f
                val end = zero + (v / 100f) * (this.size.width - zero)
                drawLine(Color.White, Offset(zero, y), Offset(end, y), this.size.height, StrokeCap.Round)
            }
        }
        if (mode == 2) Column(
            Modifier.align(Alignment.Center).width(220.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xE6101014)).padding(8.dp)
        ) {
            list.forEachIndexed { i, item ->
                val on = i == ui.chosen[group]
                val value = item.get(st).roundToInt()
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(tr(item.en, item.es), Modifier.weight(1f), color = if (on) MaterialTheme.colorScheme.onPrimary else Color.White, fontSize = 13.sp)
                    Text("$value", color = if (on) MaterialTheme.colorScheme.onPrimary else Color(0xB3FFFFFF), fontSize = 13.sp)
                }
            }
        }
    }
}

/** Los puntos de los ajustes por zona: tocar la foto crea uno, arrastrarlo lo mueve. */
@Composable
private fun ZonesLayer(fit: Rect, st: EditState, ui: EditorUi, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val stNow by rememberUpdatedState(st)
    val fitNow by rememberUpdatedState(fit)
    val live by rememberUpdatedState(onLive)
    val done by rememberUpdatedState(onCommit)
    val accent = MaterialTheme.colorScheme.primary

    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val f = fitNow
                fun at(l: Local) = Offset(f.left + l.x * f.width, f.top + l.y * f.height)
                val hit = stNow.locals.lastOrNull { (at(it) - down.position).getDistance() < 30.dp.toPx() }
                if (hit != null) ui.local = hit.id
                var moved = false
                var cancelled = false
                var travel = Offset.Zero
                do {
                    val ev = awaitPointerEvent()
                    if (ev.changes.size > 1) cancelled = true
                    val ch = ev.changes.first()
                    travel += ch.position - ch.previousPosition
                    if (travel.getDistance() > viewConfiguration.touchSlop) moved = true
                    if (moved && !cancelled && hit != null) {
                        val x = ((ch.position.x - f.left) / f.width).coerceIn(0f, 1f)
                        val y = ((ch.position.y - f.top) / f.height).coerceIn(0f, 1f)
                        live(stNow.copy(locals = stNow.locals.map { if (it.id == hit.id) it.copy(x = x, y = y) else it }))
                        ch.consume()
                    }
                } while (ev.changes.any { it.pressed })
                if (cancelled) return@awaitEachGesture
                if (hit != null) { if (moved) done() }
                else if (!moved && f.contains(down.position) && stNow.locals.size < 8) {
                    val id = System.nanoTime()
                    val new = Local(id, LOCAL_POINT, (down.position.x - f.left) / f.width, (down.position.y - f.top) / f.height, brightness = 25f)
                    live(stNow.copy(locals = stNow.locals + new))
                    ui.local = id
                    ui.localPart = 0
                    done()
                }
            }
        }
    ) {
        for (l in st.locals) {
            val p = Offset(fit.left + l.x * fit.width, fit.top + l.y * fit.height)
            val on = l.id == ui.local
            if (on) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                if (l.kind == LOCAL_POINT) drawCircle(Color.White, l.size * max(fit.width, fit.height), p, style = Stroke(1.5.dp.toPx(), pathEffect = dash))
                else drawLine(Color.White, Offset(fit.left, p.y), Offset(fit.right, p.y), 1.5.dp.toPx(), pathEffect = dash)
            }
            drawCircle(Color(0x66000000), 15.dp.toPx(), p)
            drawCircle(if (on) accent else Color.White, 11.dp.toPx(), p)
            drawCircle(Color.White, 13.dp.toPx(), p, style = Stroke(2.5.dp.toPx()))
        }
    }
}

/** La gráfica de curvas sobre la foto, con el histograma detrás. */
@Composable
private fun BoxScope.CurvesOverlay(photo: Bitmap, st: EditState, channel: Int, onLive: (EditState) -> Unit, onCommit: () -> Unit) {
    val stNow by rememberUpdatedState(st)
    val live by rememberUpdatedState(onLive)
    val done by rememberUpdatedState(onCommit)
    val histogram = remember(photo, channel) { histogram(photo, channel) }
    val tint = listOf(Color.White, Color(0xFFFF6B6B), Color(0xFF5BD68A), Color(0xFF6FA8FF))[channel]

    fun pointsOf(s: EditState): List<Float> =
        listOf(s.curveAll, s.curveR, s.curveG, s.curveB)[channel].ifEmpty { listOf(0f, 0f, 1f, 1f) }
    fun with(s: EditState, p: List<Float>): EditState {
        val v = if (p == listOf(0f, 0f, 1f, 1f)) emptyList() else p
        return when (channel) { 0 -> s.copy(curveAll = v); 1 -> s.copy(curveR = v); 2 -> s.copy(curveG = v); else -> s.copy(curveB = v) }
    }

    Canvas(
        Modifier.align(Alignment.Center).fillMaxHeight(0.92f).aspectRatio(1f, matchHeightConstraintsFirst = true)
            .clip(RoundedCornerShape(16.dp)).background(Color(0x99000000)).pointerInput(channel) {
                val pad = 14.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val w = size.width - pad * 2
                    val h = size.height - pad * 2
                    fun toCurve(p: Offset) = Offset((p.x - pad) / w, 1f - (p.y - pad) / h)
                    val first = pointsOf(stNow)
                    val points = first.chunked(2).map { Offset(it[0], it[1]) }.toMutableList()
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
        val w = this.size.width - pad * 2
        val h = this.size.height - pad * 2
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
        drawPath(path, tint, style = Stroke(2.5.dp.toPx()))
        for (i in 0 until points.size / 2) {
            val p = at(points[i * 2], points[i * 2 + 1])
            drawCircle(Color.Black, 7.dp.toPx(), p)
            drawCircle(tint, 7.dp.toPx(), p, style = Stroke(2.5.dp.toPx()))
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
