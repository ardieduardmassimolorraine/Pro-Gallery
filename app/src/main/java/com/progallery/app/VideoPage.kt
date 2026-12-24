package com.progallery.app

import android.content.Context
import android.media.AudioManager
import android.view.LayoutInflater
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private class Hud(val brightness: Boolean, val level: Float, val tick: Long = System.nanoTime())

/**
 * El video a pantalla completa y sus gestos: toque = controles, doble toque = ±10 s, mantener = 2x,
 * arriba/abajo = brillo (izquierda) y volumen (derecha), pellizco = llenar la pantalla.
 * Deslizar en horizontal pasa al siguiente archivo.
 */
@Composable
fun VideoPage(
    m: Media, active: Boolean, controller: Player?, locked: Boolean, fill: Boolean,
    onFill: (Boolean) -> Unit, onTap: () -> Unit
) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    var skip by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    var boost by remember { mutableStateOf(false) }
    var showThumb by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf(false) }

    val currentLocked by rememberUpdatedState(locked)
    val currentController by rememberUpdatedState(controller)
    val currentTap by rememberUpdatedState(onTap)
    val currentFill by rememberUpdatedState(onFill)

    LaunchedEffect(hud) { if (hud != null) { delay(900); hud = null } }
    LaunchedEffect(skip) { if (skip != null) { delay(550); skip = null } }

    LaunchedEffect(active, controller) {
        showThumb = true
        val c = controller
        if (!active || c == null) return@LaunchedEffect
        val id = m.uri.toString()
        while (true) {
            if (showThumb && c.currentMediaItem?.mediaId == id && c.currentPosition > 0) showThumb = false
            playing = c.isPlaying
            delay(if (showThumb) 60 else 300)
        }
    }

    fun currentBrightness(): Float {
        val b = activity?.window?.attributes?.screenBrightness ?: -1f
        return if (b >= 0f) b else try {
            android.provider.Settings.System.getInt(ctx.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
        } catch (e: Exception) { 0.5f }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (active && controller != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { LayoutInflater.from(it).inflate(R.layout.player_texture, null) as PlayerView },
                update = {
                    it.player = controller
                    it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    it.keepScreenOn = playing
                },
                onRelease = { it.player = null }
            )
        }
        if (!active || showThumb) Photo(m, Modifier.fillMaxSize(), full = true)

        // capa de gestos (encima del reproductor)
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val h = size.height.toFloat()
                        val w = size.width.toFloat()
                        // no interferir con la barra de estado ni con los gestos del sistema
                        val edge = down.position.y < h * 0.08f || down.position.y > h * 0.92f
                        val left = down.position.x < w / 2f
                        var dx = 0f
                        var dy = 0f
                        var zoom = 1f
                        var vertical = false
                        var value = 0f
                        do {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            if (currentLocked) continue
                            if (ev.changes.size > 1) {
                                zoom *= ev.calculateZoom()
                                if (zoom > 1.15f) currentFill(true) else if (zoom < 0.87f) currentFill(false)
                                ev.changes.forEach { it.consume() }
                                continue
                            }
                            val c = ev.changes.firstOrNull() ?: break
                            if (edge || zoom != 1f) continue
                            val moveY = c.position.y - c.previousPosition.y
                            dx += c.position.x - c.previousPosition.x
                            dy += moveY
                            if (!vertical) {
                                if (abs(dx) > 40f && abs(dx) > abs(dy)) break // es horizontal: cambia de archivo
                                if (abs(dy) > 28f && abs(dy) > abs(dx) * 1.5f) {
                                    vertical = true
                                    value = if (left) currentBrightness()
                                    else audio.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVol.toFloat()
                                }
                            }
                            if (vertical) {
                                value = (value - moveY / h * 1.3f).coerceIn(0f, 1f)
                                if (left) activity?.window?.let { win ->
                                    val lp = win.attributes
                                    lp.screenBrightness = value.coerceAtLeast(0.02f)
                                    win.attributes = lp
                                } else audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * maxVol).roundToInt(), 0)
                                hud = Hud(left, value)
                                c.consume()
                            }
                        } while (ev.changes.any { it.pressed })
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { currentTap() },
                        onDoubleTap = { at ->
                            val c = currentController
                            if (currentLocked || c == null) currentTap()
                            else if (at.x < size.width / 3f) {
                                c.seekTo((c.currentPosition - 10_000).coerceAtLeast(0)); skip = -10 to System.nanoTime()
                            } else if (at.x > size.width * 2f / 3f) {
                                c.seekTo(c.currentPosition + 10_000); skip = 10 to System.nanoTime()
                            } else if (c.isPlaying) c.pause() else c.play()
                        },
                        onLongPress = {
                            val c = currentController
                            if (!currentLocked && c != null && c.isPlaying) { boost = true; c.setPlaybackSpeed(2f) }
                        },
                        onPress = {
                            val before = currentController?.playbackParameters?.speed ?: 1f
                            tryAwaitRelease()
                            if (boost) { boost = false; currentController?.setPlaybackSpeed(before) }
                        }
                    )
                }
        )

        skip?.let { (seconds, _) ->
            Row(
                Modifier.align(if (seconds < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 40.dp)
                    .clip(CircleShape).background(Color(0x99000000)).padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (seconds < 0) Icons.Default.FastRewind else Icons.Default.FastForward, null, tint = Color.White)
                Text("  ${abs(seconds)} s", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        if (boost) Text(
            "2x  ▶▶", color = Color.White, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 60.dp).clip(CircleShape).background(Color(0x99000000)).padding(horizontal = 18.dp, vertical = 8.dp)
        )

        // barra de brillo o volumen, en el lado contrario al dedo
        var last by remember { mutableStateOf<Hud?>(null) }
        hud?.let { last = it }
        AnimatedVisibility(
            visible = hud != null,
            modifier = Modifier.align(if (last?.brightness == true) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 36.dp),
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f)
        ) {
            last?.let { LevelBar(it) }
        }
    }
}

@Composable
private fun LevelBar(hud: Hud) {
    val level by animateFloatAsState(hud.level, label = "level")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.width(46.dp).height(190.dp).neon(CircleShape, 1.5.dp, 22.dp).clip(CircleShape).background(Color(0xB3000000)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(level.coerceIn(0f, 1f))
                    .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primary)))
            )
            Icon(
                if (hud.brightness) Icons.Default.Brightness6 else if (hud.level <= 0f) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                if (hud.brightness) tr("Brightness", "Brillo") else tr("Volume", "Volumen"),
                Modifier.padding(bottom = 12.dp).size(22.dp), tint = Color.White
            )
        }
        Text(
            "${(hud.level * 100).roundToInt()}%", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp).clip(CircleShape).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 3.dp)
        )
    }
}

// ---------------------------------------------------------------- controles

/** Estado del video que se está viendo, para los controles. */
class Playback {
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var speed by mutableFloatStateOf(1f)
    var repeat by mutableStateOf(false)
    var muted by mutableStateOf(false)
    var dragging by mutableStateOf(false)
}

@Composable
fun rememberPlayback(controller: Player?): Playback {
    val state = remember { Playback() }
    LaunchedEffect(controller) {
        val c = controller ?: return@LaunchedEffect
        while (true) {
            state.position = c.currentPosition.coerceAtLeast(0L)
            state.duration = c.duration.coerceAtLeast(0L)
            state.playing = c.isPlaying
            state.ended = c.playbackState == Player.STATE_ENDED
            state.speed = c.playbackParameters.speed
            state.repeat = c.repeatMode == Player.REPEAT_MODE_ONE
            state.muted = c.volume == 0f
            delay(200)
        }
    }
    return state
}

private fun togglePlay(c: Player) {
    if (c.playbackState == Player.STATE_ENDED) { c.seekTo(0); c.play() }
    else if (c.isPlaying) c.pause() else c.play()
}

/** Botones grandes del centro. */
@Composable
fun CenterControls(controller: Player?, state: Playback, onUse: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(34.dp), verticalAlignment = Alignment.CenterVertically) {
        BigButton(Icons.Default.Replay10, tr("Back 10 seconds", "Atrás 10 segundos"), 56) {
            controller?.let { it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) }; onUse()
        }
        BigButton(
            if (state.ended) Icons.Default.Replay else if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
            if (state.playing) tr("Pause", "Pausar") else tr("Play", "Reproducir"), 78, ring = true
        ) { controller?.let { togglePlay(it) }; onUse() }
        BigButton(Icons.Default.Forward10, tr("Forward 10 seconds", "Adelante 10 segundos"), 56) {
            controller?.let { it.seekTo(it.currentPosition + 10_000) }; onUse()
        }
    }
}

@Composable
private fun BigButton(icon: ImageVector, label: String, size: Int, ring: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).then(if (ring) Modifier.neon(CircleShape, 2.dp, 18.dp) else Modifier)
            .clip(CircleShape).background(Color(0x80000000)).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, Modifier.size((size * 0.55f).dp), tint = Color.White) }
}

/** Barra de tiempo para ir a cualquier momento del video. */
@Composable
fun SeekBar(controller: Player?, state: Playback, onUse: () -> Unit) {
    var drag by remember { mutableFloatStateOf(0f) }
    var lastSeek by remember { mutableLongStateOf(0L) }
    val fraction = if (state.dragging) drag else if (state.duration > 0) (state.position.toFloat() / state.duration).coerceIn(0f, 1f) else 0f
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(fmtDuration(if (state.dragging) (drag * state.duration).toLong() else state.position), color = Color.White, fontSize = 12.sp)
        Slider(
            value = fraction,
            onValueChange = {
                state.dragging = true
                drag = it
                val now = System.currentTimeMillis()
                if (now - lastSeek > 120 && state.duration > 0) { lastSeek = now; controller?.seekTo((it * state.duration).toLong()) }
                onUse()
            },
            onValueChangeFinished = {
                if (state.duration > 0) controller?.seekTo((drag * state.duration).toLong())
                state.position = (drag * state.duration).toLong()
                state.dragging = false
                onUse()
            },
            colors = SliderDefaults.colors(inactiveTrackColor = Color(0x66FFFFFF)),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
        )
        Text(fmtDuration(state.duration), color = Color.White, fontSize = 12.sp)
    }
}

/** Bloquear, velocidad, repetir, silencio y llenar pantalla. */
@Composable
fun VideoTools(controller: Player?, state: Playback, fill: Boolean, onFill: () -> Unit, onLock: () -> Unit, onUse: () -> Unit) {
    val on = MaterialTheme.colorScheme.primary
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onLock) { Icon(Icons.Default.Lock, tr("Lock screen", "Bloquear pantalla"), tint = Color.White) }
        TextButton(onClick = {
            val speeds = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)
            val next = speeds.firstOrNull { it > state.speed + 0.01f } ?: speeds.first()
            controller?.setPlaybackSpeed(next); state.speed = next; onUse()
        }) { Text(if (state.speed % 1f == 0f) "${state.speed.toInt()}x" else "${state.speed}x", color = Color.White, fontWeight = FontWeight.Bold) }
        IconButton(onClick = {
            controller?.let { it.repeatMode = if (state.repeat) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE }
            state.repeat = !state.repeat; onUse()
        }) { Icon(Icons.Default.RepeatOne, tr("Repeat", "Repetir"), tint = if (state.repeat) on else Color.White) }
        IconButton(onClick = {
            controller?.volume = if (state.muted) 1f else 0f
            state.muted = !state.muted; onUse()
        }) { Icon(if (state.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, tr("Sound", "Sonido"), tint = if (state.muted) on else Color.White) }
        IconButton(onClick = { onFill(); onUse() }) {
            Icon(Icons.Default.AspectRatio, tr("Fill screen", "Llenar pantalla"), tint = if (fill) on else Color.White)
        }
    }
}
