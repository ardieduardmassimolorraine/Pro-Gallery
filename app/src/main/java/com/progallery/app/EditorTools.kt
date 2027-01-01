package com.progallery.app

import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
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
    0xFF30A46C, 0xFF12A594, 0xFF3E63DD, 0xFF8E4EC6, 0xFFE93D82, 0xFFF2D5B1, 0xFF7C5E43,
    0xFF8E8E93, 0xFFFFF07A, 0xFFB6F36A, 0xFF29E5FF, 0xFF0A84FF, 0xFFBF5AF2, 0xFFFF9ECF, 0xFF9B1C31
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
                // la X borra solo con un toque: si el dedo se arrastra mueve el texto, y con dos dedos se pellizca
                val deleting = selected != null && (down.position - corner(selected, -1f, -1f)).getDistance() < handle * 1.7f
                val resizing = !deleting && selected != null && (down.position - corner(selected, 1f, 1f)).getDistance() < handle * 1.7f
                val hit = if (deleting || resizing) selected else stNow.texts.lastOrNull { contains(it, down.position) }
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
                    if (deleting) {
                        liveNow(stNow.copy(texts = stNow.texts.filter { it.id != target }))
                        select(null)
                        done()
                    } else if (hit == null) select(null)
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

/** Escribir a pantalla completa: letra, color, efectos y fondo, viendo cómo queda. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextComposer(item: TextItem, onCancel: () -> Unit, onDone: (TextItem) -> Unit) {
    var t by remember { mutableStateOf(item) }
    var tab by remember { mutableIntStateOf(0) }
    var mine by remember { mutableStateOf(Fonts.ownList()) }
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { if (item.text.isEmpty()) focus.requestFocus() }
    val importFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = Fonts.add(uri)
            if (name != null) { mine = Fonts.ownList(); t = t.copy(font = name) }
            else android.widget.Toast.makeText(ctx, tr("That file is not a font (.ttf or .otf)", "Ese archivo no es una letra (.ttf u .otf)"), android.widget.Toast.LENGTH_LONG).show()
        }
    }
    Column(
        Modifier.fillMaxSize().background(Color(0xF2121216)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
            .statusBarsPadding().navigationBarsPadding().imePadding()
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel) { Text(tr("Cancel", "Cancelar"), color = Color.White) }
            Spacer(Modifier.weight(1f))
            Button(onClick = { onDone(t) }) { Text(tr("Done", "Listo")) }
        }
        // así quedará en la foto
        Canvas(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) {
            val shown = t.copy(text = t.text.ifEmpty { tr("Your text", "Tu texto") }, x = 0.5f, y = 0.5f, rot = 0f, size = 0.12f)
            val (w, h) = Pipeline.textBox(shown, size.width)
            val fits = minOf(1f, size.width / w, size.height / h)
            drawIntoCanvas { Pipeline.drawText(it.nativeCanvas, shown.copy(size = shown.size * fits), size.width, size.height) }
        }
        BasicTextField(
            value = t.text, onValueChange = { t = t.copy(text = it) },
            textStyle = TextStyle(color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(Color.White), maxLines = 3,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).focusRequester(focus),
            decorationBox = { field ->
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x26FFFFFF)).padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (t.text.isEmpty()) Text(tr("Type here", "Escribe aquí"), color = Color(0x80FFFFFF), fontSize = 17.sp)
                    field()
                }
            }
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(tr("Font", "Letra"), tr("Color", "Color"), tr("Effects", "Efectos"), tr("Back", "Fondo")).forEachIndexed { i, name ->
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(if (tab == i) Color.White else Color(0x1FFFFFFF))
                        .clickable { tab = i; manager.clearFocus() }.padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) { Text(name, color = if (tab == i) Color(0xFF121216) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
        // la pestaña de efectos lleva más cosas y necesita más alto
        Column(Modifier.fillMaxWidth().height(if (tab == 2) 204.dp else 150.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            @Composable
            fun pill(name: String, on: Boolean, face: FontFamily? = null, onClick: () -> Unit) {
                Box(
                    Modifier.clip(CircleShape).background(if (on) Color.White else Color(0x26FFFFFF)).clickable { onClick() }.padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text(name, color = if (on) Color(0xFF121216) else Color.White, fontSize = 15.sp, fontFamily = face, maxLines = 1) }
            }
            when (tab) {
                0 -> {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(TEXT_STYLES.size) { i ->
                            val face = remember(i) { FontFamily(TEXT_STYLES[i].face()) }
                            pill(label(TEXT_STYLES[i].name), t.font.isEmpty() && t.style == i, face) { t = t.copy(style = i, font = "") }
                        }
                    }
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { pill(tr("+ My own font", "+ Mi letra"), false) { importFont.launch(arrayOf("*/*")) } }
                        items(mine.size) { i ->
                            val name = mine[i]
                            val face = remember(name) { Fonts.own(name)?.let { FontFamily(it) } }
                            pill(name.substringBeforeLast('.').take(20), t.font == name, face) { t = t.copy(font = name) }
                        }
                    }
                }
                1 -> {
                    ColorRow(t.color) { t = t.copy(color = it) }
                    Dial(tr("Opacity", "Opacidad"), t.alpha * 100f, 10f, 100f, reset = 100f, onChange = { t = t.copy(alpha = it / 100f) }, onDone = {})
                }
                2 -> {
                    Row(Modifier.fillMaxWidth()) {
                        Box(Modifier.weight(1f)) { Dial(tr("Spacing", "Espacio"), t.spacing * 100f, -5f, 80f, onChange = { t = t.copy(spacing = it / 100f) }, onDone = {}) }
                        Box(Modifier.weight(1f)) { Dial("Glow", t.glow * 100f, 0f, 100f, onChange = { t = t.copy(glow = it / 100f) }, onDone = {}) }
                    }
                    if (t.glow > 0f) ColorRow(t.glowColor, Modifier.height(34.dp)) { t = t.copy(glowColor = it) }
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        item { pill(tr("Behind the person", "Detrás de la persona"), t.behind) { t = t.copy(behind = !t.behind) } }
                        if (t.behind) item { Text(tr("You will see it on the photo", "Se ve en la foto"), color = Color(0x99FFFFFF), fontSize = 12.sp) }
                    }
                }
                else -> {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val names = listOf(tr("None", "Sin fondo"), tr("Label", "Etiqueta"), tr("Shade", "Sombra"), tr("Outline", "Contorno"), tr("3D", "Relieve"))
                        items(names.size) { i -> pill(names[i], t.back == i) { t = t.copy(back = i) } }
                    }
                    if (t.back == 1 || t.back == 2) {
                        Text(tr("Background color", "Color del fondo"), Modifier.padding(start = 14.dp), color = Color(0x99FFFFFF), fontSize = 12.sp)
                        ColorRow(t.backColor) { t = t.copy(backColor = it) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- stickers

private val EMOJIS = listOf(
    "Caras" to "😀 😂 🤣 😍 🥰 😘 😎 🤩 🥳 😜 🤪 🤔 🙄 😴 🥺 😭 😡 🤯 😱 🤮 🤑 🤠 😈 👻 💀 👽 🤖 💩 🙈 🙉",
    "Amor" to "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 💔 💕 💞 💘 💝 💋 🌹 💐 🥂 💍 👑 🦋",
    "Fiesta" to "🎉 🎊 🎈 🎁 🎂 🍾 🍻 🍹 🎆 🎇 ✨ ⭐ 🌟 💫 🔥 ⚡ 💥 💯 🏆 🎶",
    "Gestos" to "👍 👎 👏 🙌 🙏 💪 ✌️ 🤟 🤘 👌 🤙 👊 ✊ 👋 👀 👅 👄 🧠 👉 👈",
    "Cosas" to "😺 🐶 🐻 🐼 🦁 🐸 🐵 🦄 🐍 🦅 🌈 ☀️ 🌙 ☁️ ❄️ 🌊 🌴 🌵 🍕 🍔 🍟 🍩 🍓 🥑 ⚽ 🏀 🎮 🚗 ✈️ 🚀"
)

/** Palabras ya armadas, con su letra y su efecto. */
private fun words(): List<TextItem> {
    fun style(name: String) = TEXT_STYLES.indexOfFirst { it.name == name }.coerceAtLeast(0)
    fun make(text: String, font: String, color: Long, back: Int = 0, glow: Float = 0f, glowColor: Long = 0xFFFFFFFF, rot: Float = 0f, spacing: Float = 0f) =
        TextItem(0L, text, 0.5f, 0.5f, 0.14f, color.toInt(), style(font), back, rot, spacing, glow, glowColor.toInt())
    return listOf(
        make("WOW!", "Cómic", 0xFFFFC53D, 3, rot = -8f),
        make("LOL", "Impacto", 0xFFFFFFFF, 4),
        make("love", "Caligrafía", 0xFFFFFFFF, 0, 0.8f, 0xFFE93D82),
        make("VIBES", "Moderna", 0xFFFFFFFF, 0, 1f, 0xFF29C5C9, spacing = 0.18f),
        make("OMG", "Bloque", 0xFFE5484D, 3, rot = 6f),
        make("¡Feliz\n2027!", "Caligrafía", 0xFFFFD33D, 0, 0.7f, 0xFFF76B15),
        make("MOOD", "Máquina", 0xFF111114, 1, spacing = 0.12f),
        make("crush", "A mano", 0xFFE93D82, 3),
        make("TOP", "Impacto", 0xFF111114, 1, rot = -5f),
        make("goals", "Elegante", 0xFFFFFFFF, 2)
    )
}

@Composable
fun StickerGrid(onPick: (TextItem) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val words = remember { words() }
    Column {
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val names = listOf(tr("Words", "Palabras"), tr("Faces", "Caras"), tr("Love", "Amor"), tr("Party", "Fiesta"), tr("Hands", "Gestos"), tr("Things", "Cosas"))
            items(names.size) { i ->
                Box(
                    Modifier.clip(CircleShape).background(if (tab == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { tab = i }.padding(horizontal = 13.dp, vertical = 7.dp)
                ) { Text(names[i], fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (tab == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
            }
        }
        if (tab == 0) LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.fillMaxWidth().height(300.dp), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            gridItems(words) { w ->
                Canvas(Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF5A5A66)).clickable { onPick(w) }) {
                    val shown = w.copy(size = 0.2f)
                    val (tw, th) = Pipeline.textBox(shown, size.width)
                    val fits = minOf(1f, size.width / tw, size.height / th)
                    drawIntoCanvas { Pipeline.drawText(it.nativeCanvas, shown.copy(size = shown.size * fits), size.width, size.height) }
                }
            }
        } else {
            val list = remember(tab) { EMOJIS[tab - 1].second.split(" ") }
            LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxWidth().height(300.dp), contentPadding = PaddingValues(12.dp)) {
                gridItems(list) { e ->
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable { onPick(TextItem(0L, e, 0.5f, 0.5f, 0.2f, -1, 0)) }, contentAlignment = Alignment.Center) {
                        Text(e, fontSize = 30.sp)
                    }
                }
            }
        }
    }
}

/**
 * Deslizador de un valor: todo el ancho es todo el recorrido, se puede tocar donde uno quiera,
 * se "pega" al cero y vibra al pasar por él. Tocar el nombre lo devuelve a cero.
 */
@Composable
fun Dial(
    name: String, value: Float, min: Float, max: Float, unit: String = "",
    step: Float = 2f, reset: Float = 0f, onChange: (Float) -> Unit, onDone: () -> Unit
) {
    val view = LocalView.current
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val accent = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val mark = MaterialTheme.colorScheme.onSurfaceVariant

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "$name  ${if (value.roundToInt() > 0 && min < 0) "+" else ""}${value.roundToInt()}$unit",
            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (value.roundToInt() != 0) accent else mark,
            modifier = Modifier.clip(CircleShape).clickable { change(reset.coerceIn(min, max)); done() }.padding(horizontal = 14.dp, vertical = 2.dp)
        )
        Canvas(
            Modifier.fillMaxWidth().height(40.dp).pointerInput(min, max) {
                val side = 24.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var last = now
                    fun at(x: Float) {
                        var v = min + ((x - side) / (size.width - side * 2)).coerceIn(0f, 1f) * (max - min)
                        if (min < 0f && abs(v) < (max - min) * 0.025f) v = 0f
                        v = v.roundToInt().toFloat()
                        if (v != last) {
                            if (v == 0f || (min < 0f && v * last < 0f)) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            last = v
                            change(v)
                        }
                    }
                    down.consume()
                    at(down.position.x)
                    do {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.first()
                        if (ch.positionChanged()) { at(ch.position.x); ch.consume() }
                    } while (ev.changes.any { it.pressed })
                    done()
                }
            }
        ) {
            val side = 24.dp.toPx()
            val w = size.width - side * 2
            val y = size.height / 2f
            fun x(v: Float) = side + (v - min) / (max - min) * w
            val from = x(0f.coerceIn(min, max))
            val to = x(value.coerceIn(min, max))
            drawLine(track, Offset(side, y), Offset(side + w, y), 6.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(accent, Offset(from, y), Offset(to, y), 6.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
            if (min < 0f) drawLine(mark, Offset(from, y - 8.dp.toPx()), Offset(from, y + 8.dp.toPx()), 2.dp.toPx())
            drawCircle(Color.White, 13.dp.toPx(), Offset(to, y))
            drawCircle(accent, 9.dp.toPx(), Offset(to, y))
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
    fit: Rect, crop: CropRect, ratio: Float, iw: Float, ih: Float, sizeText: String,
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
                // en libre también se puede tirar de un solo lado
                val sides = listOf(Offset(l, (t + b) / 2), Offset(r, (t + b) / 2), Offset((l + r) / 2, t), Offset((l + r) / 2, b))
                val si = if (ci < 0 && ratio <= 0f) sides.indexOfFirst { (it - down.position).getDistance() < th * 0.75f } else -1
                val mode = if (ci >= 0) ci else if (si >= 0) 5 + si else if (down.position.x in l..r && down.position.y in t..b) 4 else -1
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
                        } else if (mode >= 5) {
                            when (mode) {
                                5 -> nl = nx.coerceAtMost(cur.r - min)
                                6 -> nr = nx.coerceAtLeast(cur.l + min)
                                7 -> nt = ny.coerceAtMost(cur.b - min)
                                else -> nb = ny.coerceAtLeast(cur.t + min)
                            }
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
        if (ratio <= 0f) {
            drawLine(Color.White, Offset(l, (t + b) / 2 - hl / 2), Offset(l, (t + b) / 2 + hl / 2), sw)
            drawLine(Color.White, Offset(r, (t + b) / 2 - hl / 2), Offset(r, (t + b) / 2 + hl / 2), sw)
            drawLine(Color.White, Offset((l + r) / 2 - hl / 2, t), Offset((l + r) / 2 + hl / 2, t), sw)
            drawLine(Color.White, Offset((l + r) / 2 - hl / 2, b), Offset((l + r) / 2 + hl / 2, b), sw)
        }
        // cuánto mide lo que queda
        drawIntoCanvas { canvas ->
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = -0x1
                textSize = 12.sp.toPx()
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
            val half = p.measureText(sizeText) / 2 + 10.dp.toPx()
            val cx = (l + r) / 2
            val y = (b - 30.dp.toPx()).coerceAtLeast(t + 22.dp.toPx())
            val back = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3000000.toInt() }
            canvas.nativeCanvas.drawRoundRect(android.graphics.RectF(cx - half, y - 15.sp.toPx(), cx + half, y + 7.sp.toPx()), 12.dp.toPx(), 12.dp.toPx(), back)
            canvas.nativeCanvas.drawText(sizeText, cx, y, p)
        }
    }
}
