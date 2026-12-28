package com.progallery.app

import android.content.Intent
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.roundToInt

/** El tamaño exacto que uno quiera: por porcentaje o escribiendo el ancho o el alto. */
@Composable
fun ResizeDialog(m: Media, onDismiss: () -> Unit, onOk: (Int, Int) -> Unit) {
    val real by produceState<Pair<Int, Int>?>(null, m.path) {
        value = withContext(Dispatchers.IO) { Repo.imageSize(m.path) }
    }
    val (fullW, fullH) = real ?: return
    if (fullW <= 0 || fullH <= 0) return
    var width by remember { mutableStateOf("$fullW") }
    var height by remember { mutableStateOf("$fullH") }
    var percent by remember { mutableFloatStateOf(100f) }
    fun digits(t: String) = t.filter { it.isDigit() }.take(5)
    fun byPercent(p: Float) {
        percent = p
        width = "${(fullW * p / 100f).roundToInt().coerceAtLeast(1)}"
        height = "${(fullH * p / 100f).roundToInt().coerceAtLeast(1)}"
    }
    val w = width.toIntOrNull() ?: 0
    val h = height.toIntOrNull() ?: 0
    val valid = w in 1..minOf(fullW * 2, 10000) && h in 1..minOf(fullH * 2, 10000)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Resize", "Cambiar tamaño")) },
        text = {
            Column {
                Text(tr("Original: $fullW × $fullH. A copy is saved.", "Original: $fullW × $fullH. Se guarda una copia."), fontSize = 13.sp)
                Text("${percent.roundToInt()}%", Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp), fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                Slider(value = percent.coerceIn(1f, 100f), onValueChange = { byPercent(it.roundToInt().toFloat()) }, valueRange = 1f..100f)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = width, singleLine = true, modifier = Modifier.weight(1f), label = { Text(tr("Width", "Ancho")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        onValueChange = { t ->
                            width = digits(t)
                            width.toIntOrNull()?.let { percent = it * 100f / fullW; height = "${(it.toLong() * fullH / fullW).coerceAtLeast(1)}" }
                        }
                    )
                    OutlinedTextField(
                        value = height, singleLine = true, modifier = Modifier.weight(1f), label = { Text(tr("Height", "Alto")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        onValueChange = { t ->
                            height = digits(t)
                            height.toIntOrNull()?.let { percent = it * 100f / fullH; width = "${(it.toLong() * fullW / fullH).coerceAtLeast(1)}" }
                        }
                    )
                }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onOk(w, h) }) { Text(tr("Save copy", "Guardar copia")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Cancelar")) } }
    )
}

private class Details(val rows: List<Pair<String, String>>, val place: Pair<Float, Float>?)

private fun details(m: Media): Details {
    val rows = ArrayList<Pair<String, String>>()
    var place: Pair<Float, Float>? = null
    rows.add(tr("Name", "Nombre") to m.name)
    rows.add(tr("Date", "Fecha") to SimpleDateFormat("dd/MM/yyyy HH:mm", Lang.locale).format(Date(m.date)))
    rows.add(tr("Size", "Peso") to fmtSize(m.size))
    rows.add(tr("Format", "Formato") to m.mime)
    if (m.isVideo) {
        if (m.width > 0) rows.add(tr("Resolution", "Resolución") to "${m.width} × ${m.height}")
        rows.add(tr("Length", "Duración") to fmtDuration(m.duration))
    } else {
        val (w, h) = Repo.imageSize(m.path)
        if (w > 0) rows.add(tr("Resolution", "Resolución") to "$w × $h  (${"%.1f".format(w * h / 1e6)} MP)")
        try {
            val e = ExifInterface(m.path)
            val camera = listOfNotNull(e.getAttribute(ExifInterface.TAG_MAKE), e.getAttribute(ExifInterface.TAG_MODEL)).joinToString(" ").trim()
            if (camera.isNotEmpty()) rows.add(tr("Camera", "Cámara") to camera)
            val shot = listOfNotNull(
                e.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                e.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let { if (it > 0 && it < 1) "1/${(1 / it).roundToInt()} s" else "$it s" },
                e.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)?.let { "ISO $it" }
            ).joinToString("  ·  ")
            if (shot.isNotEmpty()) rows.add(tr("Shot", "Toma") to shot)
            val at = FloatArray(2)
            @Suppress("DEPRECATION")
            if (e.getLatLong(at)) {
                place = at[0] to at[1]
                rows.add(tr("Location", "Lugar") to "%.5f, %.5f".format(java.util.Locale.US, at[0], at[1]))
            }
        } catch (e: Exception) { /* sin datos de cámara */ }
    }
    rows.add(tr("Path", "Ruta") to m.path)
    return Details(rows, place)
}

@Composable
fun InfoDialog(m: Media, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val info by produceState<Details?>(null, m.path) { value = withContext(Dispatchers.IO) { details(m) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Details", "Detalles")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                info?.rows?.forEach { (label, value) ->
                    Text(label, Modifier.padding(top = 8.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, fontSize = 14.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close", "Cerrar")) } },
        dismissButton = {
            info?.place?.let { (lat, lon) ->
                TextButton(onClick = {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon"))) }
                    catch (e: Exception) { }
                }) { Text(tr("Open in map", "Ver en el mapa")) }
            }
        }
    )
}
