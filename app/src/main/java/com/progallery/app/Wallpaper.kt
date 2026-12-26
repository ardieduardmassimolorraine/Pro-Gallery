package com.progallery.app

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.service.wallpaper.WallpaperService
import android.util.DisplayMetrics
import android.view.SurfaceHolder
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

private const val VIDEO_FILE = "wallpaper_video"

/** Poner una foto de fondo desde la propia app: se encuadra con los dedos y se elige dónde. */
@Composable
fun WallpaperScreen(vm: GalleryVM, m: Media) {
    val ctx = LocalContext.current
    var box by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf<Offset?>(null) }
    var working by remember { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(null, m.path) {
        value = withContext(Dispatchers.IO) { try { Repo.loadBitmap(m.path, maxDim = 3000) } catch (e: Exception) { null } }
    }
    val bmp = bitmap

    /** escala y esquina de la foto en pantalla: siempre cubre toda la pantalla */
    fun place(): Pair<Float, Offset> {
        val b = bmp ?: return 1f to Offset.Zero
        val scale = maxOf(box.width / b.width.toFloat(), box.height / b.height.toFloat()) * zoom
        val w = b.width * scale
        val h = b.height * scale
        val o = offset ?: Offset((box.width - w) / 2f, (box.height - h) / 2f)
        return scale to Offset(o.x.coerceIn(minOf(box.width - w, 0f), 0f), o.y.coerceIn(minOf(box.height - h, 0f), 0f))
    }

    fun apply(which: Int) {
        val b = bmp ?: return
        if (working || box.width == 0) return
        working = true
        val (scale, at) = place()
        val left = (-at.x / scale).toInt().coerceIn(0, b.width - 1)
        val top = (-at.y / scale).toInt().coerceIn(0, b.height - 1)
        val w = (box.width / scale).toInt().coerceIn(1, b.width - left)
        val h = (box.height / scale).toInt().coerceIn(1, b.height - top)
        val screen = DisplayMetrics().also { @Suppress("DEPRECATION") ctx.findActivity()?.windowManager?.defaultDisplay?.getRealMetrics(it) }
        var cut = Bitmap.createBitmap(b, left, top, w, h)
        if (screen.widthPixels > 0 && screen.heightPixels > 0) cut = Bitmap.createScaledBitmap(cut, screen.widthPixels, screen.heightPixels, true)
        vm.wallpaper(cut, which) { n -> working = false; if (n > 0) vm.pop() }
    }

    Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { box = it }) {
        if (bmp == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        else Canvas(
            Modifier.fillMaxSize().pointerInput(bmp) {
                detectTransformGestures { centroid, pan, gesture, _ ->
                    val (scale, at) = place()
                    val before = zoom
                    zoom = (zoom * gesture).coerceIn(1f, 5f)
                    val grown = zoom / before
                    offset = Offset(centroid.x - (centroid.x - at.x) * grown, centroid.y - (centroid.y - at.y) * grown) + pan
                    offset = place().second
                }
            }
        ) {
            val (scale, at) = place()
            drawIntoCanvas { it.nativeCanvas.drawBitmap(bmp, null, RectF(at.x, at.y, at.x + bmp.width * scale, at.y + bmp.height * scale), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
        }

        // hora de ejemplo, para ver cómo quedará
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(SimpleDateFormat("HH:mm", Lang.locale).format(Date()), fontSize = 62.sp, color = Color.White, fontWeight = FontWeight.Light)
            Text(SimpleDateFormat(if (Lang.es) "EEEE d 'de' MMMM" else "EEEE, MMMM d", Lang.locale).format(Date()), color = Color.White, fontSize = 14.sp)
        }
        IconButton(onClick = { vm.pop() }, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
            Icon(Icons.Default.ArrowBack, tr("Back", "Atrás"), tint = Color.White)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                .navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(tr("Drag and pinch to frame it", "Arrastra y pellizca para encuadrar"), color = Color(0xFFD8D8DC), fontSize = 13.sp)
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    tr("Home", "Inicio") to WallpaperManager.FLAG_SYSTEM,
                    tr("Lock", "Bloqueo") to WallpaperManager.FLAG_LOCK,
                    tr("Both", "Ambas") to (WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
                ).forEachIndexed { i, (label, which) ->
                    Box(
                        Modifier.weight(1f).clip(CircleShape).background(if (i == 2) Color.White else Color(0x40FFFFFF))
                            .clickable(enabled = !working) { apply(which) }.padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(label, color = if (i == 2) Color.Black else Color.White, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

/**
 * Video de fondo: se guarda una copia propia (así mover o borrar el original no lo rompe) y se abre
 * la vista previa de Android, donde hay que confirmar: el sistema no deja hacerlo sin ese paso.
 */
fun setVideoWallpaper(vm: GalleryVM, m: Media) = vm.background(
    work = { ctx ->
        val temp = File(ctx.filesDir, "$VIDEO_FILE.new")
        File(m.path).copyTo(temp, overwrite = true)
        check(temp.renameTo(File(ctx.filesDir, VIDEO_FILE)))
    },
    done = { ctx ->
        val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(ctx, VideoWallpaper::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(direct)
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) {
                vm.toast = tr("This phone does not allow video wallpapers", "Este teléfono no permite videos de fondo")
            }
        }
    }
)

class VideoWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = VideoEngine()

    private inner class VideoEngine : Engine() {
        private var player: ExoPlayer? = null
        private var stamp = 0L
        private val file get() = File(filesDir, VIDEO_FILE)

        private fun start() {
            stop()
            val f = file
            if (!f.exists() || !surfaceHolder.surface.isValid) return
            stamp = f.lastModified()
            player = ExoPlayer.Builder(this@VideoWallpaper).build().apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ALL
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
                setVideoSurface(surfaceHolder.surface)
                prepare()
                playWhenReady = isVisible
            }
        }

        private fun stop() {
            player?.release()
            player = null
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) { super.onSurfaceCreated(holder); start() }
        override fun onSurfaceDestroyed(holder: SurfaceHolder) { stop(); super.onSurfaceDestroyed(holder) }

        /** fuera de la vista se detiene para no gastar batería */
        override fun onVisibilityChanged(visible: Boolean) {
            if (visible && file.lastModified() != stamp) start() else player?.playWhenReady = visible
        }

        override fun onDestroy() { stop(); super.onDestroy() }
    }
}
