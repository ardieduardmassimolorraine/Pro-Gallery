@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.progallery.app

import android.app.WallpaperManager
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesomeMosaic
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.media3.common.VideoSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.ui.platform.LocalConfiguration
import android.content.ComponentName
import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.session.SessionToken
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.PlayArrow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

@Composable
fun ViewerScreen(vm: GalleryVM, list: SnapshotStateList<Media>, startIndex: Int, store: Int, autoSlideshow: Boolean = false) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    val view = LocalView.current

    if (list.isEmpty()) {
        LaunchedEffect(Unit) { vm.pop() }
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }

    if (store == 1) SecureWindow()

    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, list.size - 1)) { list.size }
    var photoChrome by remember { mutableStateOf(true) }
    var videoChrome by remember { mutableStateOf(false) }
    var interaction by remember { mutableStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var fill by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    var sheet by remember { mutableStateOf("") }
    var controller by remember { mutableStateOf<Player?>(null) }
    var subtitleSize by remember { mutableStateOf(vm.prefs.subtitleSize) }
    var shot by remember { mutableStateOf<Shot?>(null) }
    var resumed by remember { mutableStateOf("") }
    val zoom = remember { VideoZoom() }
    val surface = remember { VideoSurface() }
    val m = list.getOrNull(pager.currentPage) ?: list.last()
    val chrome = if (m.isVideo) videoChrome else photoChrome
    val playback = rememberPlayback(controller)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()

    // el video usa toda la pantalla, también el hueco de la cámara al girar
    DisposableEffect(Unit) {
        val w = activity?.window
        val before = w?.attributes?.layoutInDisplayCutoutMode ?: 0
        w?.let { val lp = it.attributes; lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES; it.attributes = lp }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            w?.let { val lp = it.attributes; lp.layoutInDisplayCutoutMode = before; it.attributes = lp }
        }
    }
    // los controles del video se esconden solos mientras se reproduce
    LaunchedEffect(videoChrome, playback.playing, playback.dragging, interaction, sheet) {
        if (videoChrome && playback.playing && !playback.dragging && sheet == "") {
            kotlinx.coroutines.delay(3500)
            videoChrome = false
        }
    }
    LaunchedEffect(pager.currentPage) { videoChrome = false; locked = false; fill = false; zoom.reset(); shot = null; resumed = "" }
    LaunchedEffect(vm.inPip) { if (vm.inPip) { zoom.reset(); sheet = "" } }
    LaunchedEffect(m.isVideo) { if (!m.isVideo) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    LaunchedEffect(shot?.id, shot?.state) { if (shot != null && shot?.state != 0) { kotlinx.coroutines.delay(2600); shot = null } }
    LaunchedEffect(resumed) { if (resumed != "") { kotlinx.coroutines.delay(5000); resumed = "" } }

    /** Se anota dónde quedó un video largo, para seguirlo después. */
    fun saveSpot(c: Player) {
        val id = c.currentMediaItem?.mediaId ?: return
        val video = list.firstOrNull { it.uri.toString() == id } ?: return
        val length = c.duration
        if (store != 0 || length < 60_000L) return
        val at = c.currentPosition
        vm.prefs.setResume(video.path, if (at > 5_000L && at < length - 10_000L) at else 0L)
    }

    // ---- reproductor en servicio (sigue con la pantalla apagada) ----
    DisposableEffect(Unit) {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            try { controller = future.get() } catch (e: Exception) { }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            controller?.let { saveSpot(it); it.stop(); it.clearMediaItems() }
            controller = null
            MediaController.releaseFuture(future)
            vm.pipEligible = false
            activity?.window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
                WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    DisposableEffect(controller) {
        val c = controller
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { vm.pipEligible = isPlaying && store != 1 }
            // la mini pantalla toma la forma del video (vertical u horizontal)
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    vm.pipAspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
        }
        c?.addListener(l)
        c?.videoSize?.let { l.onVideoSizeChanged(it) }
        onDispose { c?.removeListener(l) }
    }

    LaunchedEffect(pager.settledPage, controller, list.size) {
        zoomed = false
        val c = controller ?: return@LaunchedEffect
        val video = list.getOrNull(pager.settledPage) ?: list.lastOrNull() ?: return@LaunchedEffect
        if (video.isVideo) {
            val id = video.uri.toString()
            if (c.currentMediaItem?.mediaId != id) {
                saveSpot(c)
                c.pause()
                val subtitles = if (store == 0) withContext(Dispatchers.IO) { sidecarSubtitles(ctx, video.path) } else emptyList()
                val audio = if (store == 0) withContext(Dispatchers.IO) { externalAudio(ctx, video.path, vm.prefs.videoAudio(video.path)) } else emptyList()
                resetTracks(c)
                val start = if (store == 0) vm.prefs.resumeAt(video.path) else 0L
                c.setMediaItem(videoItem(video, subtitles, audio), start)
                c.prepare()
                c.playWhenReady = true
                if (start > 0) resumed = fmtDuration(start)
            }
            while (true) {
                kotlinx.coroutines.delay(3000)
                if (c.isPlaying) saveSpot(c)
            }
        } else if (c.mediaItemCount > 0) {
            saveSpot(c)
            c.stop()
            c.clearMediaItems()
        }
    }

    DisposableEffect(controller) {
        vm.onBackground = { controller?.pause() }
        onDispose { vm.onBackground = null }
    }

    // subtítulos elegidos a mano
    val pickSubtitle = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val c = controller
        val video = m
        if (uri != null && c != null && video.isVideo) scope.launch {
            val picked = withContext(Dispatchers.IO) { pickedSubtitle(ctx, uri) }
            if (picked == null) {
                Toast.makeText(ctx, tr("That is not a subtitle file (.srt, .vtt, .ass)", "Ese no es un archivo de subtítulos (.srt, .vtt, .ass)"), Toast.LENGTH_LONG).show()
            } else {
                val others = withContext(Dispatchers.IO) { sidecarSubtitles(ctx, video.path) }
                    .map { it.buildUpon().setSelectionFlags(0).build() }
                val audio = withContext(Dispatchers.IO) { externalAudio(ctx, video.path, vm.prefs.videoAudio(video.path)) }
                val at = c.currentPosition
                resetTracks(c)
                c.setMediaItem(videoItem(video, others + picked, audio), at)
                c.prepare()
                c.play()
            }
        }
    }

    // audio elegido a mano: la película doblada queda recordada para ese video
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val c = controller
        val video = m
        if (uri != null && c != null && video.isVideo) scope.launch {
            val name = withContext(Dispatchers.IO) { pickedAudioName(ctx, uri) }
            if (name == null) {
                Toast.makeText(ctx, tr("That is not an audio file", "Ese no es un archivo de audio"), Toast.LENGTH_LONG).show()
            } else {
                runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                vm.prefs.setVideoAudio(video.path, uri.toString(), name)
                val subtitles = withContext(Dispatchers.IO) { sidecarSubtitles(ctx, video.path) }
                val audio = withContext(Dispatchers.IO) { externalAudio(ctx, video.path, uri.toString() to name) }
                val at = c.currentPosition
                resetTracks(c)
                c.setMediaItem(videoItem(video, subtitles, audio), at)
                c.prepare()
                c.play()
            }
        }
    }
    // en cuanto cargan las pistas, suena la elegida; si no se eligió ninguna, la original del video
    DisposableEffect(controller) {
        val c = controller
        var settled = ""
        val l = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                val item = c?.currentMediaItem ?: return
                val extras = item.mediaMetadata.extras ?: return
                val names = extras.getStringArrayList("audioNames") ?: return
                val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                if (groups.size <= names.size) return
                val key = item.mediaId + names.joinToString() + extras.getInt("audioPick", -1)
                if (key == settled) return
                settled = key
                val pick = extras.getInt("audioPick", -1)
                // las pistas añadidas van al final, en el mismo orden
                val group = if (pick >= 0) groups[groups.size - names.size + pick] else groups.first()
                c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                    .build()
            }
        }
        c?.addListener(l)
        c?.currentTracks?.let { l.onTracksChanged(it) }
        onDispose { c?.removeListener(l) }
    }

    var slideshow by remember { mutableStateOf(autoSlideshow) }
    LaunchedEffect(Unit) { if (autoSlideshow) photoChrome = false }

    LaunchedEffect(chrome, m.isVideo, landscape) {
        val w = activity?.window ?: return@LaunchedEffect
        val c = WindowCompat.getInsetsController(w, view)
        if (chrome) {
            c.show(WindowInsetsCompat.Type.systemBars())
        } else {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    BackHandler { if (locked) locked = false else if (panel) panel = false else vm.pop() }

    // si se mueve sin querer, "Deshacer" la devuelve a su sitio y a la pantalla
    fun moveCurrent(dir: String) {
        val item = m
        val at = list.indexOf(item)
        vm.move(listOf(item), dir, restore = {
            if (item !in list) {
                val back = at.coerceIn(0, list.size)
                list.add(back, item)
                scope.launch { pager.scrollToPage(back) }
            }
        }) { n -> if (n > 0) list.remove(item) }
    }

    fun capture() {
        val s = Shot(surface.picture())
        shot = s
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        vm.grabFrame(m, playback.position) { file -> s.state = if (file != null) 1 else 2 }
    }

    val st = if (store == 2) Trash else Vault
    val fav = m.path in vm.favorites
    val share = Act(Icons.Default.Share, tr("Share", "Enviar")) { shareMedia(ctx, listOf(m)) }
    val favorite = Act(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, tr("Favorite", "Favorito")) { vm.toggleFavorite(listOf(m.path)) }
    val delete = Act(Icons.Default.Delete, tr("Delete", "Eliminar")) { vm.delete(listOf(m)) { n -> if (n > 0) list.remove(m) } }
    val more = Act(Icons.Default.MoreHoriz, tr("More", "Más")) { sheet = "more" }
    val edit = Act(Icons.Default.Edit, tr("Edit", "Editar")) {
        if (m.isVideo) openExternal(ctx, m, Intent.ACTION_EDIT, tr("Edit with", "Editar con")) else vm.push(Screen.Editor(m))
    }
    val actions: List<Act> = when {
        store != 0 -> listOf(
            Act(Icons.Default.Restore, tr("Restore", "Restaurar")) { vm.restore(listOf(m), st) { n -> if (n > 0) list.remove(m) } },
            Act(Icons.Default.Delete, tr("Delete", "Eliminar")) { dialog = "delete" }
        )
        m.isVideo -> listOf(
            share, favorite,
            Act(Icons.Default.Speed, if (playback.speed == 1f) tr("Speed", "Velocidad") else speedLabel(playback.speed)) { sheet = "speed" },
            Act(Icons.Default.PhotoCamera, tr("Capture", "Capturar")) { capture(); interaction++ },
            delete, more
        )
        else -> listOf(share, favorite, edit, delete, more)
    }
    val extras: List<Pair<Act, Boolean>> = buildList {
        fun item(icon: ImageVector, label: String, on: Boolean = false, run: () -> Unit) { add(Act(icon, label, run) to on) }
        if (m.isVideo) add(edit to false)
        item(Icons.Default.Wallpaper, tr("Wallpaper", "Fondo")) { if (m.isVideo) setVideoWallpaper(vm, m) else vm.push(Screen.Wallpaper(m)) }
        if (m.isVideo) {
            val pinned = m.path in vm.pinnedVideos
            item(Icons.Default.PushPin, if (pinned) tr("Unpin", "Desfijar") else tr("Pin video", "Fijar video"), pinned) { vm.togglePinVideo(m.path) }
        }
        item(Icons.Default.Folder, tr("Sort into", "Guardar en")) { panel = true }
        item(Icons.Default.DriveFileMove, tr("Move to", "Mover a")) { dialog = "move" }
        item(Icons.Default.ContentCopy, tr("Copy to", "Copiar a")) { dialog = "copy" }
        item(Icons.Default.VisibilityOff, tr("Hide", "Ocultar")) { vm.hide(listOf(m)) { n -> if (n > 0) list.remove(m) } }
        item(Icons.Default.DriveFileRenameOutline, tr("Rename", "Renombrar")) { dialog = "rename" }
        item(Icons.Default.Save, tr("Duplicate", "Duplicar")) { vm.saveCopy(m) }
        if (!m.isVideo) {
            item(Icons.Default.PhotoSizeSelectLarge, tr("Resize", "Tamaño")) { dialog = "resize" }
            item(Icons.Default.AutoAwesomeMosaic, tr("Collage", "Unir fotos")) { vm.push(Screen.Collage(listOf(m))) }
        }
        if (vm.covers[m.dir] == m.path) item(Icons.Default.PhotoAlbum, tr("Remove cover", "Quitar portada"), true) { vm.removeCover(m.dir) }
        else item(Icons.Default.PhotoAlbum, tr("Use as cover", "De portada")) { vm.setCover(m.dir, m.path) }
        if (m.isVideo) {
            item(Icons.Default.Repeat, tr("Repeat", "Repetir"), playback.repeat) {
                controller?.let { it.repeatMode = if (playback.repeat) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE }
            }
            item(Icons.Default.VolumeOff, tr("Mute", "Silenciar"), playback.muted) { controller?.let { it.volume = if (playback.muted) 1f else 0f } }
            item(Icons.Default.AspectRatio, tr("Fill screen", "Llenar"), fill) { fill = !fill; zoom.reset() }
        } else {
            item(Icons.Default.Slideshow, tr("Slideshow", "Presentación")) { slideshow = true; photoChrome = false; videoChrome = false }
            item(Icons.Default.ViewCarousel, tr("Thumbnails", "Miniaturas"), vm.filmstrip) { vm.updateFilmstrip(!vm.filmstrip) }
        }
        item(Icons.Default.OpenInNew, tr("Open with", "Abrir con")) { openExternal(ctx, m, Intent.ACTION_VIEW, tr("Open with", "Abrir con")) }
    }

    when (sheet) {
        "more" -> BottomSheet({ sheet = "" }) {
            LazyVerticalGrid(columns = GridCells.Fixed(4), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 18.dp)) {
                gridItems(extras) { (a, on) -> SheetItem(Act(a.icon, a.label) { sheet = ""; a.onClick() }, on) }
            }
        }
        "speed" -> SpeedSheet(playback.speed, { controller?.setPlaybackSpeed(it); sheet = ""; interaction++ }) { sheet = "" }
        "tracks" -> controller?.let { c ->
            TracksSheet(
                c, subtitleSize, { subtitleSize = it; vm.prefs.subtitleSize = it },
                onLoad = { sheet = ""; pickSubtitle.launch(arrayOf("*/*")) },
                onLoadAudio = if (store == 0) ({ sheet = ""; pickAudio.launch(arrayOf("audio/*", "application/octet-stream")) }) else null
            ) { sheet = "" }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            // el anterior y el siguiente ya están cargados antes de que asomen
            beyondBoundsPageCount = 1,
            // basta arrastrar un quinto de la pantalla para pasar
            flingBehavior = PagerDefaults.flingBehavior(state = pager, snapPositionalThreshold = 0.2f),
            userScrollEnabled = !zoomed && !zoom.zoomed && !locked,
            modifier = Modifier.fillMaxSize(),
            key = { idx -> list.getOrNull(idx)?.path ?: idx.toString() }
        ) { page ->
            val pm = list.getOrNull(page)
            if (pm != null) {
                if (pm.isVideo) {
                    VideoPage(
                        pm, active = page == pager.settledPage, controller = controller, locked = locked, fill = fill,
                        zoom = zoom, surface = surface,
                        subtitleScale = when (subtitleSize) { 0 -> 0.75f; 2 -> 1.4f; else -> 1f },
                        raiseSubtitles = videoChrome && !locked && !vm.inPip,
                        onTap = { videoChrome = !videoChrome }
                    )
                } else {
                    ZoomableImage(pm, onZoom = { if (page == pager.currentPage) zoomed = it }, onTap = { photoChrome = !photoChrome }, onDismiss = { vm.pop() })
                }
            }
        }

        val controls = chrome && !vm.inPip && !locked

        AnimatedVisibility(
            visible = controls,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.ArrowBack, tr("Back", "Atrás"), tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(m.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (m.isVideo && (maxOf(m.width, m.height) >= 3840 || minOf(m.width, m.height) >= 2160)) Text(
                            "4K", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(4.dp)).background(Color.White).padding(horizontal = 4.dp)
                        )
                        Text(
                            SimpleDateFormat(if (Lang.es) "d MMM yyyy · HH:mm" else "MMM d, yyyy · HH:mm", Lang.locale).format(Date(m.date)) +
                                "  ·  ${pager.currentPage + 1}/${list.size}",
                            color = Color(0xFFBBBBBB), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (m.isVideo) {
                    IconButton(onClick = { sheet = "tracks" }) {
                        Icon(Icons.Default.ClosedCaption, tr("Subtitles and audio", "Subtítulos y audio"), tint = Color.White)
                    }
                    if (store != 1) IconButton(onClick = { (activity as? MainActivity)?.enterPip() }) {
                        Icon(Icons.Default.PictureInPictureAlt, tr("Mini player", "Mini pantalla"), tint = Color.White)
                    }
                }
                IconButton(onClick = { dialog = "info" }) { Icon(Icons.Default.Info, tr("Info", "Información"), tint = Color.White) }
            }
        }

        AnimatedVisibility(visible = controls && m.isVideo, modifier = Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
            CenterControls(controller, playback, { interaction++ })
        }

        AnimatedVisibility(
            visible = controls,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000))))
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(top = 16.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (m.isVideo) {
                    val lockButton: @Composable () -> Unit = {
                        IconButton(onClick = { locked = true; videoChrome = false }) { Icon(Icons.Default.Lock, tr("Lock screen", "Bloquear pantalla"), tint = Color.White) }
                    }
                    val rotateButton: @Composable () -> Unit = {
                        IconButton(onClick = {
                            activity?.requestedOrientation =
                                if (landscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            interaction++
                        }) { Icon(Icons.Default.ScreenRotation, tr("Rotate", "Girar"), tint = Color.White) }
                    }
                    if (landscape) Row(verticalAlignment = Alignment.CenterVertically) {
                        lockButton()
                        Box(Modifier.weight(1f)) { SeekBar(controller, playback) { interaction++ } }
                        rotateButton()
                    } else {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            lockButton()
                            rotateButton()
                        }
                        SeekBar(controller, playback) { interaction++ }
                    }
                }
                if (vm.filmstrip && !m.isVideo && !landscape && list.size > 1) Filmstrip(list, pager.currentPage) { scope.launch { pager.scrollToPage(it) } }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    actions.forEach { ActionButton(it, Modifier.weight(1f)) }
                }
            }
        }

        // zoom del video: cuánto está acercado, fijar el encuadre o volver
        if (m.isVideo && zoom.zoomed && !locked && !vm.inPip) Row(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 78.dp)
                .clip(CircleShape).background(Color(0xB3000000)).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(String.format(java.util.Locale.US, "%.1f×", zoom.scale), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            ZoomChip(if (zoom.frozen) tr("Unlock frame", "Soltar encuadre") else tr("Lock frame", "Fijar encuadre"), zoom.frozen) { zoom.frozen = !zoom.frozen }
            ZoomChip(tr("Reset", "Quitar zoom"), false) { zoom.reset() }
        }

        if (m.isVideo && resumed != "" && !vm.inPip && !locked) Row(
            Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, bottom = if (controls) 190.dp else 40.dp)
                .clip(CircleShape).background(Color(0xE6000000)).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(tr("Resumed at $resumed", "Sigue en $resumed"), color = Color.White, fontSize = 13.sp)
            ZoomChip(tr("Start over", "Desde el inicio"), false) { controller?.seekTo(0); resumed = "" }
        }

        if (m.isVideo) {
            Flash(shot)
            shot?.let { ShotCard(it, Modifier.align(Alignment.TopStart).statusBarsPadding().displayCutoutPadding().padding(start = 14.dp, top = 76.dp)) }
        }

        if (locked && videoChrome && !vm.inPip) {
            Button(
                onClick = { locked = false },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp)
            ) {
                Icon(Icons.Default.LockOpen, null)
                Text(tr("Unlock", "Desbloquear"), Modifier.padding(start = 8.dp))
            }
        }

        AnimatedVisibility(
            visible = panel && !vm.inPip,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it },
            exit = slideOutHorizontally { it }
        ) {
            QuickSortPanel(
                vm, current = m.dir,
                onPick = { dir -> moveCurrent(dir) },
                onNew = { dialog = "newfolder" },
                onClose = { panel = false }
            )
        }
    
        if (slideshow) {
            val photos = remember(list.size) { list.filter { !it.isVideo } }
            val first = remember { photos.indexOfFirst { it.path == m.path }.coerceAtLeast(0) }
            if (photos.isEmpty()) LaunchedEffect(Unit) { slideshow = false }
            else Slideshow(vm, photos, first) { last ->
                if (autoSlideshow) vm.pop()
                else {
                    slideshow = false
                    photoChrome = true
                    val i = list.indexOfFirst { it.path == last.path }
                    if (i >= 0) scope.launch { pager.scrollToPage(i) }
                }
            }
        }
    }

    when (dialog) {
        "delete" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(tr("Delete forever?", "¿Eliminar para siempre?")) },
            text = { Text(tr("This cannot be undone: ${m.name}", "No se puede deshacer: ${m.name}")) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = ""
                    vm.deleteForever(listOf(m), st) { n -> if (n > 0) list.remove(m) }
                }) { Text(tr("Delete", "Eliminar"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text(tr("Cancel", "Cancelar")) } }
        )
        "rename" -> TextInputDialog(tr("Rename", "Renombrar"), m.name.substringBeforeLast('.'), tr("Save", "Guardar"), { dialog = "" }) { name ->
            dialog = ""
            vm.rename(m, name) { nm ->
                if (nm != null) {
                    val i = list.indexOf(m)
                    if (i >= 0) list[i] = nm
                }
            }
        }
        "newfolder" -> TextInputDialog(tr("New folder", "Nueva carpeta"), "", tr("Create and move", "Crear y mover"), { dialog = "" }) { name ->
            dialog = ""
            moveCurrent(vm.folderPath(name))
        }
        "move" -> AlbumPickerDialog(vm, tr("Move to…", "Mover a…"), { dialog = "" }) { dir ->
            dialog = ""
            moveCurrent(dir)
        }
        "copy" -> AlbumPickerDialog(vm, tr("Copy to…", "Copiar a…"), { dialog = "" }) { dir ->
            dialog = ""
            vm.copy(listOf(m), dir)
        }
        "resize" -> ResizeDialog(m, { dialog = "" }) { w, h -> dialog = ""; vm.resize(m, w, h) }
        "info" -> InfoDialog(m) { dialog = "" }
    }
}

/** Miniaturas de las fotos vecinas: un toque salta a cualquiera. */
@Composable
private fun Filmstrip(list: List<Media>, current: Int, onPick: (Int) -> Unit) {
    val state = rememberLazyListState(current)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        val side = (maxWidth - 46.dp) / 2
        LaunchedEffect(current) {
            if (abs(state.firstVisibleItemIndex - current) > 12) state.scrollToItem(current) else state.animateScrollToItem(current)
        }
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            items(list.size, key = { i -> list.getOrNull(i)?.path ?: i.toString() }) { i ->
                val item = list.getOrNull(i) ?: return@items
                val on = i == current
                Box(
                    Modifier.size(width = if (on) 46.dp else 32.dp, height = 50.dp).clip(RoundedCornerShape(9.dp))
                        .background(Color(0x33FFFFFF))
                        .then(if (on) Modifier.border(2.dp, Color.White, RoundedCornerShape(9.dp)) else Modifier)
                        .clickable { onPick(i) }
                        .semantics { contentDescription = "thumb ${i + 1}" }
                ) {
                    Photo(item, Modifier.fillMaxSize())
                    // en los videos se distingue con un triángulo
                    if (item.isVideo) Icon(Icons.Default.PlayArrow, null, Modifier.align(Alignment.Center).size(18.dp), tint = Color.White)
                }
            }
        }
    }
}

private fun videoItem(m: Media, subtitles: List<MediaItem.SubtitleConfiguration>, audio: List<ExternalAudio> = emptyList()): MediaItem {
    val info = MediaMetadata.Builder().setTitle(m.name)
    if (audio.isNotEmpty()) info.setExtras(Bundle().apply {
        putStringArrayList("audio", ArrayList(audio.map { it.uri }))
        putStringArrayList("audioNames", ArrayList(audio.map { it.name }))
        putInt("audioPick", audio.indexOfFirst { it.picked })
    })
    return MediaItem.Builder().setMediaId(m.uri.toString()).setUri(m.uri)
        .setSubtitleConfigurations(subtitles)
        .setMediaMetadata(info.build()).build()
}

@Composable
fun ActionButton(a: Act, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable { a.onClick() }.padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(a.icon, a.label, tint = Color.White, modifier = Modifier.size(25.dp))
        Spacer(Modifier.height(4.dp))
        Text(a.label, color = Color.White, fontSize = 11.sp, maxLines = 1)
    }
}

/** Opción de la tarjeta "Más", con los colores del tema elegido. */
@Composable
private fun SheetItem(a: Act, on: Boolean) {
    Column(
        Modifier.clip(RoundedCornerShape(18.dp)).clickable { a.onClick() }.padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(54.dp).clip(RoundedCornerShape(20.dp))
                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) { Icon(a.icon, null, tint = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
        Text(
            a.label, Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), fontSize = 11.sp, maxLines = 2,
            lineHeight = 13.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ZoomChip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp).clip(CircleShape)
            .background(if (on) Color.White else Color(0x33FFFFFF)).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
fun QuickSortPanel(vm: GalleryVM, current: String, onPick: (String) -> Unit, onNew: () -> Unit, onClose: () -> Unit) {
    val albums = vm.albums.filter { it.dir != current }
    Column(
        Modifier
            .width(208.dp)
            .fillMaxHeight(0.72f)
            .clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp))
            .background(Color(0xEE101010))
            .navigationBarsPadding()
            .padding(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Sort into…", "Guardar en…"), Modifier.weight(1f).padding(start = 6.dp), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, tr("Close", "Cerrar"), tint = Color.White) }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onNew() }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // el panel siempre es oscuro: en blanco se lee con cualquier tema
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(tr("New folder", "Nueva carpeta"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        LazyColumn {
            items(albums, key = { it.dir }) { a ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(a.dir) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Photo(a.cover, Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)))
                    Spacer(Modifier.width(10.dp))
                    Text(a.name, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (a.dir in vm.pinned) Icon(Icons.Default.PushPin, tr("Pinned", "Fijado"), tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Imagen con zoom

@Composable
fun ZoomableImage(m: Media, onZoom: (Boolean) -> Unit, onTap: () -> Unit, onDismiss: () -> Unit) {
    var pull by remember { mutableFloatStateOf(0f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var dx = 0f
                    var dy = 0f
                    var active = false
                    do {
                        val ev = awaitPointerEvent()
                        if (ev.changes.size > 1 || scale > 1f) { pull = 0f; return@awaitEachGesture }
                        val c = ev.changes.first()
                        dx += c.position.x - c.previousPosition.x
                        dy += c.position.y - c.previousPosition.y
                        if (!active && dy > 70f && dy > abs(dx) * 2f) active = true
                        if (active) { pull = dy.coerceAtLeast(0f); c.consume() }
                    } while (ev.changes.any { it.pressed })
                    if (pull > size.height * 0.16f) onDismiss() else pull = 0f
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                        onZoom(scale > 1f)
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent()
                        if (ev.changes.size > 1 || scale > 1f) {
                            val zoom = ev.calculateZoom()
                            val pan = ev.calculatePan()
                            val ns = (scale * zoom).coerceIn(1f, 6f)
                            val maxX = box.width * (ns - 1f) / 2f
                            val maxY = box.height * (ns - 1f) / 2f
                            offset = if (ns <= 1f) Offset.Zero else Offset(
                                (offset.x + pan.x).coerceIn(-maxX, maxX),
                                (offset.y + pan.y).coerceIn(-maxY, maxY)
                            )
                            scale = ns
                            onZoom(scale > 1f)
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
    ) {
        Photo(
            m, full = true,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y + pull
                alpha = 1f - (pull / 1500f).coerceIn(0f, 0.6f)
            }
        )
    }
}
