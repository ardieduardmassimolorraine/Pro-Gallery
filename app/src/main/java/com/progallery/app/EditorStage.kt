package com.progallery.app

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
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

/** cuánto agranda la lupa */
private const val LOUPE = 2.4f

/**
 * La foto con todo encima, pintada al momento, y los gestos de la herramienta elegida.
 * Dos dedos acercan y mueven la foto. Mientras se pinta con el dedo aparece una lupa.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Stage(
    layers: Layers, st: EditState, ui: EditorUi, plain: Bitmap?, whole: Bitmap?, original: Bitmap, realSize: Pair<Int, Int>, comparing: Boolean,
    onLive: (EditState) -> Unit, onCommit: () -> Unit, onType: (TextItem) -> Unit
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val margin = with(density) { 14.dp.toPx() }
    val tool = if (comparing) -1 else ui.tool
    val cropping = tool == TOOL_CROP && ui.cropTab == 0
    val frame = if (cropping) 0 else st.frame
    val box = Pipeline.frameBox(frame, layers.photo.width, layers.photo.height, st.frameSize)
    val fitScale = if (size.width == 0) 0f else min((size.width - margin * 2) / box.width, (size.height - margin * 2) / box.height)
    val zoomable = tool != TOOL_CROP && tool != TOOL_TEXT && tool != TOOL_FRAME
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
    var finger by remember { mutableStateOf<Offset?>(null) }
    val clampNow by rememberUpdatedState({ p: Offset, z: Float -> clamp(p, z) })

    val erasing = tool == TOOL_RETOUCH && ui.retouchTab == 0
    val fixing = tool == TOOL_BACKGROUND && ui.fix != 0 && st.cutout != null
    val zoning = tool == TOOL_RETOUCH && ui.retouchTab == 1 && ui.zoneTool >= 0
    val drawing = tool == TOOL_DRAW
    val wanding = fixing && ui.fixTool == 2
    val lasso = (erasing && ui.eraseLasso) || (fixing && ui.fixTool == 1) || (zoning && ui.zoneTool == 1)
    val selecting = erasing || fixing || zoning
    val painting = selecting || drawing
    // radio del pincel en la pantalla
    val radius = with(density) {
        if (selecting) ui.brush.dp.toPx() / 2f else ui.brushSize * inkScale(ui.brushMode) * fit.width / 2f
    }
    // el color de lo que se está marcando dice qué va a pasar
    val marking = when {
        erasing && ui.eraseKind == ERASE_RESTORE -> 0x30D158
        erasing && ui.eraseKind == ERASE_SMOOTH -> 0x0A84FF
        fixing && ui.fix == 2 -> 0x30D158
        zoning && !ui.zoneMinus -> 0xFFC53D
        else -> 0xFF3B5C
    }
    val zone = if (zoning) st.locals.firstOrNull { it.id == ui.local && it.kind == LOCAL_PAINT } else null

    fun normalized(points: List<Offset>, area: Rect): List<Float> {
        val pts = ArrayList<Float>(points.size * 2)
        for (o in points) {
            pts.add(((o.x - area.left) / area.width).coerceIn(0f, 1f))
            pts.add(((o.y - area.top) / area.height).coerceIn(0f, 1f))
        }
        return pts
    }

    val checker = remember(density) { checkerPaint(with(density) { 9.dp.toPx() }.roundToInt()) }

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
                fun scene() {
                    c.save()
                    c.translate(left, top)
                    c.scale(scale, scale)
                    c.clipRect(0f, 0f, box.width.toFloat(), box.height.toFloat())
                    val shownState = if (cropping) st.copy(texts = emptyList(), strokes = emptyList(), frame = 0) else st
                    // el tablero se mide en la pantalla, no en la foto
                    checker.shader.setLocalMatrix(Matrix().apply { setScale(1f / scale, 1f / scale) })
                    Pipeline.draw(c, shownState, layers, empty = checker)
                    c.translate(box.left, box.top)
                    c.clipRect(0f, 0f, layers.photo.width.toFloat(), layers.photo.height.toFloat())
                    // al recuperar se ve en suave lo que se había quitado
                    if (fixing && ui.fix == 2 && whole != null) c.drawBitmap(whole, null, RectF(0f, 0f, layers.photo.width.toFloat(), layers.photo.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 90 })
                    // el trazo que se está haciendo
                    if (drawing && ui.brushMode >= 0 && live.isNotEmpty()) {
                        val style = if (ui.brushMode == INK_PIXEL) ui.pixStyle else ui.lineStyle
                        Pipeline.drawStroke(
                            c, InkStroke(ui.brushColor, ui.brushSize, normalized(live, fit), ui.brushMode, style),
                            layers.photo.width.toFloat(), layers.photo.height.toFloat(), layers.mosaics
                        )
                    }
                    c.restore()
                    // la zona ya pintada: se ve mientras se pinta o mientras no se haya cambiado nada
                    if (zone != null && (live.isNotEmpty() || zone.untouched)) {
                        val g = Engine.geometry(original.width, original.height, st)
                        val toScreen = Matrix(g.matrix).apply {
                            postScale(fit.width / g.width, fit.height / g.height)
                            postTranslate(fit.left, fit.top)
                        }
                        c.saveLayer(null, Paint().apply { alpha = 110 })
                        c.concat(toScreen)
                        for (m in zone.marks) {
                            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = 0xFFFFC53D.toInt()
                                if (m.kind == ERASE_RESTORE) xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
                            }
                            Marks.draw(c, m, original.width.toFloat(), original.height.toFloat(), p)
                        }
                        c.restore()
                    }
                    if (selecting && !wanding && live.isNotEmpty()) {
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = 0x88000000.toInt() or marking
                            strokeWidth = radius * 2f
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                        }
                        val path = android.graphics.Path()
                        path.moveTo(live[0].x, live[0].y)
                        for (i in 1 until live.size) path.lineTo(live[i].x, live[i].y)
                        if (lasso) {
                            p.style = Paint.Style.FILL
                            p.color = 0x55000000 or marking
                            c.drawPath(path, p)
                            p.style = Paint.Style.STROKE
                            p.color = -0x1
                            p.strokeWidth = 2.dp.toPx()
                            p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()), 0f)
                            c.drawPath(path, p)
                        } else if (live.size == 1) c.drawCircle(live[0].x, live[0].y, radius, p)
                        else {
                            p.style = Paint.Style.STROKE
                            c.drawPath(path, p)
                        }
                    }
                }
                scene()

                // la lupa: lo que tapa el dedo, ampliado en una esquina
                val at = finger
                if (painting && at != null) {
                    val r = 62.dp.toPx()
                    val gap = 10.dp.toPx()
                    val onLeft = !(at.x < r * 2 + gap * 4 && at.y < r * 2 + gap * 4)
                    val cx = if (onLeft) r + gap else size.width - r - gap
                    val cy = r + gap
                    val circle = android.graphics.Path().apply { addCircle(cx, cy, r, android.graphics.Path.Direction.CW) }
                    c.save()
                    c.clipPath(circle)
                    c.drawColor(0xFF101014.toInt())
                    c.translate(cx - at.x * LOUPE, cy - at.y * LOUPE)
                    c.scale(LOUPE, LOUPE)
                    scene()
                    c.restore()
                    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.dp.toPx(); color = -0x1 }
                    c.drawPath(circle, ring)
                    ring.strokeWidth = 1.5.dp.toPx()
                    c.drawCircle(cx, cy, if (lasso || wanding) 3.dp.toPx() else max(3.dp.toPx(), min(r * 0.9f, radius * LOUPE)), ring)
                }
                // al cambiar el grosor se ve en medio de la foto
                if (ui.showBrush && selecting) {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88000000.toInt() or marking }
                    c.drawCircle(size.width / 2f, size.height / 2f, radius, p)
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 2.dp.toPx()
                    p.color = -0x1
                    c.drawCircle(size.width / 2f, size.height / 2f, radius, p)
                }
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
            tool == TOOL_ADJUST && ui.group <= GROUP_DETAIL -> AdjustGestures(st, ui, onLive, onCommit)
            cropping -> {
                val full = Engine.geometry(realSize.first, realSize.second, st.copy(crop = CropRect()))
                CropOverlay(
                    fit = fit, crop = st.crop, ratio = cropRatioOf(st, fit.width / fit.height), iw = fit.width, ih = fit.height,
                    sizeText = if (st.outW > 0) "${st.outW} × ${st.outH} px"
                    else "${((st.crop.r - st.crop.l) * full.width).roundToInt()} × ${((st.crop.b - st.crop.t) * full.height).roundToInt()} px",
                    onChange = { onLive(st.copy(crop = it)) }, onDone = onCommit
                )
            }
            tool == TOOL_TEXT -> TextLayer(fit, layers.photo.width.toFloat(), st, ui.text, { ui.text = it }, onType, onLive, onCommit)
            tool == TOOL_RETOUCH && ui.retouchTab == 1 && !zoning -> ZonesLayer(fit, st, ui, onLive, onCommit)
            painting -> {
                val stNow by rememberUpdatedState(st)
                val fitNow by rememberUpdatedState(fit)
                val radiusNow by rememberUpdatedState(radius)
                val add by rememberUpdatedState(onLive)
                val done by rememberUpdatedState(onCommit)
                val source by rememberUpdatedState(original)
                val eraseNow by rememberUpdatedState(erasing)
                val drawNow by rememberUpdatedState(drawing)
                val zoneNow by rememberUpdatedState(zoning)
                val lassoNow by rememberUpdatedState(lasso)
                val wandNow by rememberUpdatedState(wanding)

                fun hit(p: Offset): Int = stNow.strokes.indexOfLast { s ->
                    val reach = s.width * inkScale(s.mode) * fitNow.width / 2f + 36f
                    val line = outline(s)
                    (0 until line.size - 1 step 2).any { i ->
                        hypot(fitNow.left + line[i] * fitNow.width - p.x, fitNow.top + line[i + 1] * fitNow.height - p.y) < reach
                    }
                }
                fun rub(p: Offset) {
                    val i = hit(p)
                    if (i >= 0) add(stNow.copy(strokes = stNow.strokes.filterIndexed { n, _ -> n != i }))
                }

                fun finish(points: List<Offset>, mode: Int) {
                    if (points.isEmpty()) return
                    if (drawNow) {
                        val tooSmall = isShape(mode) && (points.size < 2 || (points.last() - points.first()).getDistance() < 24f)
                        if (tooSmall) return
                        val style = when (mode) { INK_PIXEL -> ui.pixStyle; INK_MARKER -> 0; else -> ui.lineStyle }
                        add(stNow.copy(strokes = stNow.strokes + InkStroke(ui.brushColor, ui.brushSize, normalized(points, fitNow), mode, style)))
                    } else {
                        // un lazo necesita encerrar algo
                        if (lassoNow && (points.size < 4 || points.maxOf { (it - points.first()).getDistance() } < 24f)) return
                        val (pts, width) = toOriginal(points, radiusNow, fitNow, source, stNow) ?: return
                        val r = if (lassoNow) 0f else width
                        val now = stNow
                        if (eraseNow) add(now.copy(erases = now.erases + Erase(pts, r, lassoNow, ui.eraseKind)))
                        else if (zoneNow) {
                            val mark = Erase(pts, r, lassoNow, if (ui.zoneMinus) ERASE_RESTORE else ERASE_OBJECT)
                            val old = now.locals.firstOrNull { it.id == ui.local && it.kind == LOCAL_PAINT }
                            if (old != null) add(now.copy(locals = now.locals.map { if (it.id == old.id) it.copy(marks = it.marks + mark) else it }))
                            else {
                                val id = System.nanoTime()
                                add(now.copy(locals = now.locals + Local(id, LOCAL_PAINT, 0.5f, 0.5f, marks = listOf(mark))))
                                ui.local = id
                                ui.localPart = 0
                                ui.zoneMinus = false
                            }
                        } else now.cutout?.let { add(now.copy(cutout = it.copy(fixes = it.fixes + Fix(pts, r, ui.fix == 2, lassoNow)))) }
                    }
                    done()
                }

                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val mode = ui.brushMode
                            val rubbing = drawNow && mode < 0
                            live.clear()
                            if (wandNow) {
                                // cada punto por donde pasa el dedo suma su color, y se ve al momento
                                val before = stNow
                                val cut = before.cutout ?: return@awaitEachGesture
                                val seeds = ArrayList<Float>()
                                var last = down.position
                                fun seed(p: Offset) {
                                    if (!fitNow.contains(p)) return
                                    val (pts, _) = toOriginal(listOf(p), 1f, fitNow, source, before) ?: return
                                    seeds.addAll(pts)
                                    add(before.copy(cutout = cut.copy(fixes = cut.fixes + Fix(seeds.toList(), 0f, ui.fix == 2, tol = ui.wandTol))))
                                }
                                var pinched = false
                                var started = false
                                finger = down.position
                                do {
                                    val ev = awaitPointerEvent()
                                    if (ev.changes.size > 1) pinched = true
                                    val ch = ev.changes.first()
                                    if (!pinched) {
                                        finger = ch.position
                                        if (!started && (!ch.pressed || (ch.position - down.position).getDistance() > viewConfiguration.touchSlop)) { seed(down.position); started = true }
                                        if (started && (ch.position - last).getDistance() > 26.dp.toPx()) { seed(ch.position); last = ch.position }
                                        ch.consume()
                                    }
                                } while (ev.changes.any { it.pressed })
                                if (pinched) add(before) else if (seeds.isNotEmpty()) done()
                                finger = null
                                return@awaitEachGesture
                            }
                            if (rubbing) rub(down.position) else { live.add(down.position); finger = down.position }
                            var cancelled = false
                            do {
                                val ev = awaitPointerEvent()
                                if (ev.changes.size > 1) { cancelled = true; live.clear(); finger = null }
                                val ch = ev.changes.first()
                                if (!cancelled && ch.positionChanged()) {
                                    if (rubbing) rub(ch.position)
                                    else {
                                        finger = ch.position
                                        if (drawNow && isShape(mode) && live.size > 1) live[1] = ch.position
                                        else {
                                            // Android junta varios movimientos en un solo aviso: se toman todos,
                                            // así el trazo no se corta en esquinas aunque el teléfono vaya ocupado
                                            if (!(drawNow && isShape(mode))) for (h in ch.historical) {
                                                if (live.isEmpty() || (h.position - live.last()).getDistance() > 3f) live.add(h.position)
                                            }
                                            if (live.isEmpty() || (ch.position - live.last()).getDistance() > 3f) live.add(ch.position)
                                        }
                                    }
                                    ch.consume()
                                }
                            } while (ev.changes.any { it.pressed })
                            if (rubbing) done() else if (!cancelled) finish(live.toList(), mode)
                            live.clear()
                            finger = null
                        }
                    }
                )
            }
        }

        val hint = when {
            comparing || live.isNotEmpty() -> null
            erasing && st.erases.isEmpty() -> if (ui.eraseLasso) tr("Draw around what you want gone. Two fingers zoom in.", "Rodea lo que quieres borrar. Con dos dedos acercas.")
            else tr("Paint over what you want gone. Two fingers zoom in.", "Pinta encima de lo que quieres borrar. Con dos dedos acercas.")
            fixing -> if (ui.fixTool == 2) {
                if (ui.fix == 2) tr("Tap the color you want back", "Toca el color que quieres recuperar") else tr("Tap the color you want gone", "Toca el color que quieres quitar")
            } else if (ui.fix == 2) tr("Mark what you want back", "Marca lo que quieres recuperar") else tr("Mark what still needs to go", "Marca lo que falta quitar")
            drawing && st.strokes.isEmpty() -> if (ui.brushMode < 0) tr("Nothing to erase yet", "Todavía no hay nada que borrar")
            else tr("Draw on the photo with your finger", "Dibuja sobre la foto con el dedo")
            else -> null
        }
        hint?.let { Hint(it, Modifier.align(Alignment.BottomCenter)) }
        if (zoomable && zoom > 1.05f) Text(
            "${(zoom * 10).roundToInt() / 10f}×  ✕", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(CircleShape).background(Color(0xCC000000))
                .clickable { zoom = 1f; pan = Offset.Zero }.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

/** El tablero gris de "aquí no hay nada". */
private fun checkerPaint(cell: Int): Paint {
    val c = max(4, cell)
    val tile = Bitmap.createBitmap(c * 2, c * 2, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(tile)
    canvas.drawColor(0xFFE6E6EA.toInt())
    val dark = Paint().apply { color = 0xFFBDBDC4.toInt() }
    canvas.drawRect(0f, 0f, c.toFloat(), c.toFloat(), dark)
    canvas.drawRect(c.toFloat(), c.toFloat(), c * 2f, c * 2f, dark)
    return Paint().apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
}

@Composable
private fun Hint(text: String, modifier: Modifier) {
    Text(
        text, color = Color.White, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier.padding(10.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xB3000000)).padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

/** El recorrido del dedo llevado a la foto original (0..1) y el grosor del pincel en esa foto. */
private fun toOriginal(path: List<Offset>, radius: Float, fit: Rect, source: Bitmap, st: EditState): Pair<List<Float>, Float>? {
    if (path.isEmpty() || fit.width <= 0f || path.none { fit.inflate(radius).contains(it) }) return null
    val g = Engine.geometry(source.width, source.height, st)
    val back = Matrix()
    if (!g.matrix.invert(back)) return null
    val k = g.width / fit.width
    val r = back.mapRadius(radius * k) / source.width
    val out = ArrayList<Float>(path.size * 2)
    for (p in path) {
        val xy = floatArrayOf((p.x - fit.left) * k, (p.y - fit.top) * k)
        back.mapPoints(xy)
        out.add((xy[0] / source.width).coerceIn(0f, 1f))
        out.add((xy[1] / source.height).coerceIn(0f, 1f))
    }
    return out to r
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
                        raw = (raw + delta.x / size.width * 230f).coerceIn(a.min, 100f)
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
                        .background(if (on) Color.White else Color.Transparent)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(tr(item.en, item.es), Modifier.weight(1f), color = if (on) Color.Black else Color.White, fontSize = 13.sp)
                    Text("$value", color = if (on) Color.Black else Color(0xB3FFFFFF), fontSize = 13.sp)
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
                val hit = stNow.locals.lastOrNull { it.kind != LOCAL_PAINT && (at(it) - down.position).getDistance() < 30.dp.toPx() }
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
            if (l.kind == LOCAL_PAINT) continue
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
