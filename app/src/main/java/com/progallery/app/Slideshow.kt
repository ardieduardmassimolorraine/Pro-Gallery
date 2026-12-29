package com.progallery.app

import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.bumptech.glide.signature.ObjectKey
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

private val SPEEDS = listOf(3, 5, 8)

/**
 * Presentación como una película: cada foto se acerca despacio y se funde con la siguiente.
 * Toque a los lados: anterior o siguiente. Toque al centro: controles.
 */
@Composable
fun Slideshow(vm: GalleryVM, photos: List<Media>, start: Int, onClose: (Media) -> Unit) {
    if (photos.isEmpty()) return
    val n = photos.size
    var step by remember { mutableIntStateOf(start.coerceIn(0, n - 1)) }
    var playing by remember { mutableStateOf(true) }
    var controls by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    val index = ((step % n) + n) % n
    val m = photos[index]
    val seconds = vm.slideSeconds.coerceIn(2, 10)
    // cuánto lleva la foto actual en pantalla (milisegundos)
    val elapsed = remember(step) { mutableFloatStateOf(0f) }
    val view = LocalView.current
    val ctx = LocalContext.current

    fun go(by: Int) { step += by }
    fun close() = onClose(photos[index])

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    BackHandler { close() }
    // se cuenta el tiempo real: así funciona igual con las animaciones del teléfono apagadas
    LaunchedEffect(step, playing, seconds) {
        if (!playing || n < 2) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (elapsed.floatValue < seconds * 1000f) {
            withFrameNanos { now -> elapsed.floatValue += (now - last) / 1_000_000f; last = now }
        }
        step += 1
    }
    LaunchedEffect(controls, playing, touched) {
        if (controls && playing) { delay(2800); controls = false }
    }
    // la que sigue se carga antes, para que el fundido no muestre una imagen borrosa
    LaunchedEffect(index) {
        val next = photos[(index + 1) % n]
        Glide.with(ctx.applicationContext).load(modelOf(next))
            .signature(ObjectKey("${next.path}:${next.size}:${next.date}"))
            .override(2200).fitCenter().preload()
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    when {
                        p.x < size.width * 0.28f -> go(-1)
                        p.x > size.width * 0.72f -> go(1)
                        else -> { controls = !controls; touched++ }
                    }
                }
            }
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (abs(total) > 40.dp.toPx()) go(if (total < 0) 1 else -1) }
                ) { change, d -> change.consume(); total += d }
            }
            .semantics { contentDescription = "slideshow ${index + 1} / $n" }
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn(tween(900)) togetherWith fadeOut(tween(900)) },
            label = "slide",
            modifier = Modifier.fillMaxSize()
        ) { s -> Slide(photos[((s % n) + n) % n], s, playing, seconds) }

        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x80000000), 0.18f to Color.Transparent, 0.68f to Color.Transparent, 1f to Color(0xD9000000))))

        // avance: un tramo por foto, o una sola barra si son muchas
        Box(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().displayCutoutPadding().padding(horizontal = 14.dp, vertical = 12.dp)
                .fillMaxWidth().height(3.dp)
                .drawBehind {
                    val part = (elapsed.floatValue / (seconds * 1000f)).coerceIn(0f, 1f)
                    val round = CornerRadius(size.height / 2)
                    if (n <= 24) {
                        val gap = 4.dp.toPx()
                        val w = (size.width - gap * (n - 1)) / n
                        for (i in 0 until n) {
                            val x = i * (w + gap)
                            drawRoundRect(Color(0x55FFFFFF), androidx.compose.ui.geometry.Offset(x, 0f), Size(w, size.height), round)
                            val f = if (i < index) 1f else if (i == index) part else 0f
                            if (f > 0f) drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(x, 0f), Size(w * f, size.height), round)
                        }
                    } else {
                        drawRoundRect(Color(0x55FFFFFF), size = size, cornerRadius = round)
                        drawRoundRect(Color.White, size = Size(size.width * ((index + part) / n), size.height), cornerRadius = round)
                    }
                }
        )

        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 20.dp)) {
            val day = remember(m.date, Lang.es) { SimpleDateFormat(if (Lang.es) "d 'de' MMMM" else "MMMM d", Lang.locale).format(Date(m.date)) }
            val year = remember(m.date, Lang.es) { SimpleDateFormat("yyyy", Lang.locale).format(Date(m.date)) }
            Text("PRO GALLERY", color = Color(0xB3FFFFFF), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Text(day, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, letterSpacing = (-0.5).sp)
            Text(
                "$year  ·  ${File(m.dir).name}  ·  ${index + 1} / $n",
                color = Color(0xFFD8D8DC), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            AnimatedVisibility(visible = controls, enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    RoundControl(Icons.Default.Close, tr("Close", "Cerrar")) { close() }
                    RoundControl(Icons.Default.SkipPrevious, tr("Previous", "Anterior")) { go(-1); touched++ }
                    RoundControl(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) tr("Pause", "Pausar") else tr("Play", "Reproducir"), big = true) {
                        playing = !playing; touched++
                    }
                    RoundControl(Icons.Default.SkipNext, tr("Next", "Siguiente")) { go(1); touched++ }
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(Color(0x33FFFFFF)).clickable {
                            vm.updateSlideSeconds(SPEEDS[(SPEEDS.indexOfFirst { it >= seconds }.coerceAtLeast(0) + 1) % SPEEDS.size]); touched++
                        },
                        contentAlignment = Alignment.Center
                    ) { Text("$seconds s", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun RoundControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, big: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(if (big) 64.dp else 48.dp).clip(CircleShape).background(if (big) Color.White else Color(0x33FFFFFF)).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, Modifier.size(if (big) 32.dp else 24.dp), tint = if (big) Color.Black else Color.White) }
}

/** Una foto: fondo difuminado con sus propios colores y un acercamiento lento. */
@Composable
private fun Slide(m: Media, step: Int, playing: Boolean, seconds: Int) {
    val life = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now -> life.floatValue += (now - last) / 1_000_000f; last = now }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // una miniatura diminuta estirada queda suave: hace de fondo sin gastar nada
        AndroidView(
            modifier = Modifier.fillMaxSize().alpha(0.45f),
            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP; thumbRequest(Glide.with(this), m, 18, 32).into(this) } },
            onRelease = { Glide.with(it.context.applicationContext).clear(it) }
        )
        Photo(
            m,
            Modifier.fillMaxSize().graphicsLayer {
                val t = (life.floatValue / ((seconds + 1) * 1000f)).coerceIn(0f, 1f)
                // alterna: unas se acercan y otras se alejan
                val zoom = if (step % 2 == 0) 1f + 0.10f * t else 1.10f - 0.10f * t
                scaleX = zoom; scaleY = zoom
                translationX = (if (step % 4 < 2) 1 else -1) * 10.dp.toPx() * t
            },
            full = true
        )
    }
}
