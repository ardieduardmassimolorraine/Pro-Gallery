@file:OptIn(ExperimentalLayoutApi::class)

package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val MARKS = Regex("\\p{M}+")

private fun plain(s: String): String =
    MARKS.replace(Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD), "")

private class Indexed(val m: Media, val words: String)

private class Index(val items: List<Indexed>, val months: List<Date>)

/** Todo lo que se puede escribir para encontrar un archivo (en inglés o en español). Se arma fuera del hilo de la pantalla. */
private fun buildIndex(all: List<Media>, favorites: Set<String>): Index {
    val en = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
    val es = SimpleDateFormat("MMMM yyyy", Locale("es"))
    val cal = Calendar.getInstance()
    val monthWords = LinkedHashMap<Int, String>()
    val monthDates = HashMap<Int, Date>()
    val folderWords = HashMap<String, String>()
    val items = ArrayList<Indexed>(all.size)
    for (m in all.sortedByDescending { it.date }) {
        cal.timeInMillis = m.date
        val key = cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH)
        val month = monthWords.getOrPut(key) {
            val d = Date(m.date)
            monthDates[key] = d
            plain(en.format(d) + " " + es.format(d))
        }
        val dir = folderWords.getOrPut(m.dir) {
            val name = plain(File(m.dir).name)
            var w = name
            if (name.contains("screenshot")) w += " screenshot screenshots captura capturas pantallazo"
            if (name.contains("camera")) w += " camera camara"
            w
        }
        val name = plain(m.name)
        val words = StringBuilder(name).append(' ').append(dir).append(' ').append(month)
        words.append(if (m.isVideo) " video videos" else " photo photos picture image foto fotos imagen")
        if (m.path in favorites) words.append(" favorite favorites favorito favoritos")
        if (name.startsWith("screenshot")) words.append(" screenshots captura capturas pantallazo")
        items.add(Indexed(m, words.toString()))
    }
    return Index(items, monthWords.keys.take(12).mapNotNull { monthDates[it] })
}

@Composable
fun SearchScreen(vm: GalleryVM) {
    var query by rememberSaveable { mutableStateOf("") }
    val sel = remember { Sel() }
    val all = vm.all
    val favorites = vm.favorites
    val index by produceState<Index?>(null, all, favorites) {
        value = withContext(Dispatchers.Default) { buildIndex(all, favorites) }
    }
    val sortBy = vm.sortBy
    val desc = vm.sortDesc
    val found by produceState<Pair<String, List<Media>>?>(null, index, query, sortBy, desc) {
        val data = index ?: return@produceState
        val q = query
        if (q.isBlank()) { value = null; return@produceState }
        delay(90) // espera a que termine de escribir
        value = q to withContext(Dispatchers.Default) {
            val terms = plain(q).split(' ').filter { it.isNotBlank() }
            vm.sorted(data.items.filter { item -> terms.all { item.words.contains(it) } }.map { it.m })
        }
    }
    val results = found?.second ?: emptyList()

    BackHandler(enabled = sel.active) { sel.clear() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.padding(12.dp).fillMaxWidth().soft(CircleShape).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.ArrowBack, tr("Back", "Atrás")) }
                // toda la barra responde al toque, no solo la línea del texto
                BasicTextField(
                    value = query, onValueChange = { query = it; sel.clear() }, singleLine = true,
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { field ->
                        Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text(tr("Name, folder, month, year…", "Nombre, carpeta, mes, año…"), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            field()
                        }
                    }
                )
                if (query.isNotEmpty()) IconButton(onClick = { query = ""; sel.clear() }) { Icon(Icons.Default.Close, tr("Clear", "Borrar")) }
            }
            when {
                query.isBlank() -> Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Label(tr("Quick", "Rápido"))
                    Chips(
                        listOf(tr("Photos", "Fotos"), "Videos", tr("Favorites", "Favoritos"), tr("Screenshots", "Capturas"), tr("Camera", "Cámara"), "WhatsApp")
                    ) { query = it }
                    Label(tr("Folders", "Carpetas"))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(vm.albums, key = { it.dir }) { a ->
                            Column(Modifier.width(88.dp).clickable { vm.openAlbum(a.dir) }) {
                                Photo(a.cover, Modifier.size(88.dp).clip(RoundedCornerShape(20.dp)))
                                Text(a.name, Modifier.padding(top = 6.dp), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Label(tr("Dates", "Fechas"))
                    val months = index?.months ?: emptyList()
                    val format = SimpleDateFormat("MMMM yyyy", Lang.locale)
                    Chips(months.map { format.format(it) }) { query = it }
                    Spacer(Modifier.height(32.dp))
                }
                found == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                results.isEmpty() -> EmptyState(tr("Nothing matches “$query”", "Nada coincide con «$query»"), Icons.Default.Search)
                else -> {
                    if (sel.active) SelectionHeader(sel, results)
                    else Label("  ${results.size} " + tr("results", "resultados"))
                    MediaBrowser(vm, "search:${found?.first}", results, 0, sel, Modifier.fillMaxSize().padding(horizontal = 4.dp), bottom = if (sel.active) SELECTION_SPACE else 100.dp)
                }
            }
        }
        if (sel.active) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) {
            SelectionActions(vm, sel, results, 0)
        }
    }
}

@Composable
private fun Label(t: String) {
    Text(t, Modifier.padding(top = 14.dp, bottom = 10.dp), fontWeight = FontWeight.Bold, fontSize = 15.sp)
}

@Composable
private fun Chips(list: List<String>, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { t ->
            Text(
                t.replaceFirstChar { it.uppercase() },
                Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable { onPick(t) }.padding(horizontal = 16.dp, vertical = 9.dp),
                fontSize = 13.sp
            )
        }
    }
}
