package com.progallery.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

// ---------------------------------------------------------------- subtítulos externos

private val SUBTITLE_TYPES = mapOf(
    "srt" to MimeTypes.APPLICATION_SUBRIP, "vtt" to MimeTypes.TEXT_VTT,
    "ssa" to MimeTypes.TEXT_SSA, "ass" to MimeTypes.TEXT_SSA
)

/** Muchos .srt en español vienen en Latin-1: se pasan a UTF-8 para que no se rompan las tildes. */
private fun utf8Copy(ctx: Context, bytes: ByteArray, name: String): Uri {
    val utf16 = bytes.size > 1 && ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) || (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
    val text: String = if (utf16) String(bytes, Charsets.UTF_16) else try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: Exception) {
        String(bytes, Charset.forName("windows-1252"))
    }
    val dir = File(ctx.cacheDir, "subs").apply { mkdirs() }
    val out = File(dir, "${text.hashCode()}_${name.takeLast(60).replace('/', '_')}")
    out.writeText(text.removePrefix("\uFEFF"))
    return Uri.fromFile(out)
}

private fun subtitle(uri: Uri, ext: String, label: String, language: String?, forced: Boolean): MediaItem.SubtitleConfiguration =
    MediaItem.SubtitleConfiguration.Builder(uri)
        .setMimeType(SUBTITLE_TYPES[ext] ?: MimeTypes.APPLICATION_SUBRIP)
        .setLabel(label)
        .setLanguage(language)
        .setSelectionFlags(if (forced) C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED else 0)
        .build()

/** Los archivos con el mismo nombre que el video (pelicula.srt, pelicula.es.srt…). El primero se muestra solo. */
fun sidecarSubtitles(ctx: Context, path: String): List<MediaItem.SubtitleConfiguration> {
    return try {
        val video = File(path)
        val base = video.nameWithoutExtension
        val found = video.parentFile?.listFiles()?.filter { f ->
            f.isFile && f.extension.lowercase() in SUBTITLE_TYPES && f.length() < 5_000_000L &&
                (f.nameWithoutExtension.equals(base, true) || f.nameWithoutExtension.startsWith("$base.", true))
        }?.sortedBy { it.name.length } ?: emptyList()
        found.mapIndexed { i, f ->
            val suffix = f.nameWithoutExtension.drop(base.length).trim('.')
            val language = suffix.takeIf { it.length in 2..3 }
            subtitle(utf8Copy(ctx, f.readBytes(), f.name), f.extension.lowercase(), f.name, language, i == 0)
        }
    } catch (e: Exception) { emptyList() }
}

/** Un archivo de subtítulos elegido a mano. null si no es un formato conocido. */
fun pickedSubtitle(ctx: Context, uri: Uri): MediaItem.SubtitleConfiguration? {
    return try {
        var name = uri.lastPathSegment ?: "subtitles.srt"
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0) ?: name
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in SUBTITLE_TYPES) return null
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.size > 5_000_000) return null
        subtitle(utf8Copy(ctx, bytes, name), ext, name, null, true)
    } catch (e: Exception) { null }
}

// ---------------------------------------------------------------- audio aparte (películas dobladas)

private val AUDIO_EXTENSIONS = setOf("m4a", "mp3", "aac", "ac3", "eac3", "ogg", "opus", "flac", "wav", "mka", "dts")

class ExternalAudio(val uri: String, val name: String, val picked: Boolean)

/** Los audios que acompañan al video: los que se llaman como él y el elegido a mano. */
fun externalAudio(ctx: Context, path: String, chosen: Pair<String, String>?): List<ExternalAudio> {
    val out = ArrayList<ExternalAudio>()
    try {
        val video = File(path)
        val base = video.nameWithoutExtension
        video.parentFile?.listFiles()?.filter { f ->
            f.isFile && f.extension.lowercase() in AUDIO_EXTENSIONS &&
                (f.nameWithoutExtension.equals(base, true) || f.nameWithoutExtension.startsWith("$base.", true))
        }?.sortedBy { it.name }?.take(4)?.forEach { out.add(ExternalAudio(Uri.fromFile(it).toString(), it.name, false)) }
    } catch (e: Exception) { }
    if (chosen != null) {
        // si el archivo elegido ya no está, simplemente no se ofrece
        val there = try { ctx.contentResolver.openInputStream(Uri.parse(chosen.first))?.close(); true } catch (e: Exception) { false }
        if (there) {
            val same = out.indexOfFirst { it.name == chosen.second }
            if (same >= 0) out[same] = ExternalAudio(out[same].uri, out[same].name, true)
            else out.add(ExternalAudio(chosen.first, chosen.second, true))
        }
    }
    return out
}

/** El nombre del archivo elegido, o null si no es un audio. */
fun pickedAudioName(ctx: Context, uri: Uri): String? = try {
    var name = uri.lastPathSegment ?: "audio"
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) name = it.getString(0) ?: name
    }
    val type = ctx.contentResolver.getType(uri) ?: ""
    if (type.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS) name else null
} catch (e: Exception) { null }

// ---------------------------------------------------------------- pistas

private fun languageName(code: String?): String? {
    if (code.isNullOrBlank() || code == C.LANGUAGE_UNDETERMINED) return null
    val name = Locale.forLanguageTag(code).getDisplayLanguage(Lang.locale)
    return name.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }
}

private fun audioDetail(f: Format): String {
    val channels = when (f.channelCount) {
        Format.NO_VALUE -> null
        1 -> "Mono"
        2 -> tr("Stereo", "Estéreo")
        6 -> "5.1"
        8 -> "7.1"
        else -> "${f.channelCount} ch"
    }
    val codec = when (f.sampleMimeType) {
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_AC3 -> "Dolby AC3"
        MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital+"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        else -> f.sampleMimeType?.substringAfter('/')?.uppercase()
    }
    return listOfNotNull(codec, channels).joinToString(" · ")
}

/** Pone los subtítulos y el audio como vienen: nada elegido del video anterior. */
fun resetTracks(c: Player) {
    c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
        .clearOverrides()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        .build()
}

@Composable
fun TracksSheet(c: Player, size: Int, onSize: (Int) -> Unit, onLoad: () -> Unit, onLoadAudio: (() -> Unit)? = null, onDismiss: () -> Unit) {
    var tracks by remember { mutableStateOf(c.currentTracks) }
    var params by remember { mutableStateOf(c.trackSelectionParameters) }
    DisposableEffect(c) {
        val l = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) { tracks = t }
            override fun onTrackSelectionParametersChanged(p: TrackSelectionParameters) { params = p }
        }
        c.addListener(l)
        onDispose { c.removeListener(l) }
    }

    fun choose(group: Tracks.Group, index: Int) {
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(group.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
        params = c.trackSelectionParameters
    }

    val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val text = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val textOff = C.TRACK_TYPE_TEXT in params.disabledTrackTypes

    BottomSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 18.dp)) {
            SheetTitle(tr("Subtitles", "Subtítulos"))
            val anyText = !textOff && text.any { it.isSelected }
            TrackRow(tr("Off", "Sin subtítulos"), "", !anyText, true) {
                c.trackSelectionParameters = c.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                params = c.trackSelectionParameters
            }
            var n = 0
            text.forEach { g ->
                for (i in 0 until g.length) {
                    n++
                    val f = g.getTrackFormat(i)
                    val language = languageName(f.language)
                    TrackRow(f.label ?: language ?: tr("Subtitles $n", "Subtítulos $n"), if (f.label != null) language ?: "" else "", !textOff && g.isTrackSelected(i), g.isTrackSupported(i)) { choose(g, i) }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onLoad() }.padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.FileOpen, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text(tr("Load a subtitle file…", "Cargar archivo de subtítulos…"), Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
            if (text.isEmpty()) Text(
                tr("A .srt file with the same name as the video loads by itself.", "Un .srt con el mismo nombre que el video se carga solo."),
                Modifier.padding(horizontal = 12.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(tr("Text size", "Tamaño de letra"), Modifier.padding(start = 12.dp, top = 10.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Segments(
                listOf(LayoutOption(0, "Small", "Chica", null), LayoutOption(1, "Medium", "Media", null), LayoutOption(2, "Large", "Grande", null)),
                size, onSize, Modifier.padding(start = 8.dp, top = 6.dp)
            )

            SheetTitle(tr("Audio", "Pista de audio"))
            if (audio.isEmpty()) Text(tr("This video has no sound", "Este video no tiene sonido"), Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            // las pistas añadidas desde archivos van al final y llevan su nombre
            val added = c.currentMediaItem?.mediaMetadata?.extras?.getStringArrayList("audioNames").orEmpty()
            var k = 0
            audio.forEachIndexed { at, g ->
                val file = if (audio.size > added.size) added.getOrNull(at - (audio.size - added.size)) else null
                for (i in 0 until g.length) {
                    k++
                    val f = g.getTrackFormat(i)
                    val name = file ?: f.label ?: languageName(f.language) ?: tr("Track $k", "Pista $k")
                    val supported = g.isTrackSupported(i)
                    TrackRow(name, if (supported) audioDetail(f) else audioDetail(f) + " · " + tr("this phone can't play it", "este teléfono no la reproduce"), g.isTrackSelected(i), supported) { choose(g, i) }
                }
            }
            if (onLoadAudio != null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onLoadAudio() }.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.LibraryMusic, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(tr("Add an audio file (dubbing)…", "Añadir un audio (doblaje)…"), Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    tr("An audio file named like the video (movie.es.m4a) shows up by itself.", "Un audio con el mismo nombre que el video (pelicula.es.m4a) aparece solo."),
                    Modifier.padding(horizontal = 12.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun TrackRow(name: String, detail: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .clickable(enabled = enabled) { onClick() }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
            if (detail.isNotEmpty()) Text(detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Default.Check, tr("Selected", "Elegida"), tint = MaterialTheme.colorScheme.primary)
    }
}

// ---------------------------------------------------------------- velocidad

fun speedLabel(speed: Float): String = (if (speed == speed.toInt().toFloat()) "${speed.toInt()}" else "$speed") + "×"

@Composable
fun SpeedSheet(current: Float, onPick: (Float) -> Unit, onDismiss: () -> Unit) {
    BottomSheet(onDismiss) {
        SheetTitle(tr("Speed", "Velocidad"))
        listOf(listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f), listOf(1.5f, 1.75f, 2f, 3f, 4f)).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { s ->
                    val on = s == current
                    Box(
                        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { onPick(s) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(speedLabel(s), color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------------------------------------------------------------- captura de cuadro

/** [state]: 0 guardando, 1 guardada, 2 no se pudo. */
class Shot(val picture: Bitmap?, val id: Long = System.nanoTime()) {
    var state by mutableIntStateOf(0)
}

/** El destello de cámara: se ve al instante que la captura se tomó. */
@Composable
fun Flash(shot: Shot?) {
    val light = remember { Animatable(0f) }
    LaunchedEffect(shot?.id) {
        if (shot != null) {
            light.snapTo(0.85f)
            light.animateTo(0f, tween(420))
        }
    }
    if (light.value > 0.01f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = light.value)))
}

/** La miniatura de lo capturado, con dónde quedó guardado. */
@Composable
fun ShotCard(shot: Shot, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xF2FFFFFF)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        shot.picture?.let { b ->
            val ratio = (b.width.toFloat() / b.height).coerceIn(0.5f, 1.9f)
            Image(
                b.asImageBitmap(), null,
                Modifier.height(72.dp).width(72.dp * ratio).clip(RoundedCornerShape(12.dp)).background(Color.Black),
                contentScale = ContentScale.Crop
            )
        }
        Column(Modifier.padding(start = 12.dp, end = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (shot.state == 1) Box(Modifier.padding(end = 6.dp).size(18.dp).clip(CircleShape).background(Color(0xFF1FA45B)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, null, Modifier.size(13.dp), tint = Color.White)
                }
                Text(
                    when (shot.state) { 0 -> tr("Saving…", "Guardando…"); 1 -> tr("Photo saved", "Foto guardada"); else -> tr("Couldn't save it", "No se pudo guardar") },
                    color = Color(0xFF16161C), fontWeight = FontWeight.Bold, fontSize = 14.sp
                )
            }
            if (shot.state == 1) Text(tr("in Pictures › ProGallery", "en Pictures › ProGallery"), color = Color(0xFF5A5A66), fontSize = 12.sp)
        }
    }
}
