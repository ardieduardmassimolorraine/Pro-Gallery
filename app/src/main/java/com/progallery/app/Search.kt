package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    /** color elegido para buscar (-1 = ninguno) */
    var color by rememberSaveable { mutableIntStateOf(-1) }
    val indexed = ImageIndex.done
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
    val step = indexed / 25 + if (indexed >= all.size) 1 else 0
    val byColor = remember(color, all, step) {
        if (color < 0) emptyList() else all.mapNotNull { m ->
            val share = ImageIndex.traits[ImageIndex.key(m)]?.colors?.getOrNull(color) ?: 0
            if (share >= 22) m to share else null
        }.sortedByDescending { it.second }.map { it.first }
    }
    val results = if (color >= 0) byColor else found?.second ?: emptyList()

    BackHandler(enabled = sel.active || color >= 0) { if (sel.active) sel.clear() else color = -1 }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.padding(start = 4.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.ArrowBack, tr("Back", "Atrás")) }
                Text(tr("Search", "Buscar"), fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp)
            }
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                // toda la barra responde al toque, no solo la línea del texto
                BasicTextField(
                    value = query, onValueChange = { query = it; color = -1; sel.clear() }, singleLine = true,
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { field ->
                        Box(Modifier.fillMaxWidth().height(54.dp).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text(tr("Name, folder, month, year…", "Nombre, carpeta, mes, año…"), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            field()
                        }
                    }
                )
                if (query.isNotEmpty()) IconButton(onClick = { query = ""; sel.clear() }) { Icon(Icons.Default.Close, tr("Clear", "Borrar")) }
            }
            when {
                color >= 0 -> {
                    if (sel.active) SelectionHeader(sel, results)
                    else Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(26.dp).clip(CircleShape).background(Color(SWATCHES[color].argb)))
                        Text(
                            "  ${SWATCHES[color].name} · ${results.size} " + tr("results", "resultados") +
                                if (indexed < all.size) tr(" (analyzing…)", " (analizando…)") else "",
                            Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { color = -1 }) { Icon(Icons.Default.Close, tr("Clear color", "Quitar color")) }
                    }
                    MediaBrowser(vm, "color:$color", results, 0, sel, Modifier.fillMaxSize().padding(horizontal = 4.dp), bottom = if (sel.active) SELECTION_SPACE else 100.dp, headers = false)
                }
                query.isBlank() -> Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                    // accesos rápidos: cada uno con una foto suya de portada
                    Label(tr("Quick", "Rápido"))
                    val quick = remember(all, favorites, Lang.es) {
                        fun cover(test: (Media) -> Boolean) = all.filter(test).maxByOrNull { it.date }
                        fun inDir(m: Media, word: String) = File(m.dir).name.contains(word, true)
                        listOf(
                            tr("Favorites", "Favoritos") to cover { it.path in favorites },
                            "Videos" to cover { it.isVideo },
                            tr("Screenshots", "Capturas") to cover { inDir(it, "screenshot") || it.name.startsWith("screenshot", true) },
                            tr("Camera", "Cámara") to cover { inDir(it, "camera") },
                            "WhatsApp" to cover { inDir(it, "whatsapp") || it.path.contains("WhatsApp/", true) },
                            tr("Photos", "Fotos") to cover { !it.isVideo }
                        ).mapNotNull { (name, m) -> m?.let { name to it } }
                    }
                    quick.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { (name, m) -> Tile(name, m, Modifier.weight(1f).aspectRatio(1.05f)) { query = name } }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Label(tr("By color", "Por color"))
                    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(SWATCHES) { i, w ->
                            Box(
                                Modifier.size(46.dp).clip(CircleShape).background(Color(w.argb))
                                    .border(1.dp, Color(0x33808080), CircleShape)
                                    .clickable { color = i }.semantics { contentDescription = "color " + w.name }
                            )
                        }
                    }
                    val months = index?.months ?: emptyList()
                    if (months.isNotEmpty()) {
                        Label(tr("Dates", "Fechas"))
                        val format = SimpleDateFormat("MMMM yyyy", Lang.locale)
                        val covers = remember(all, months) {
                            val key = SimpleDateFormat("yyyyMM", Locale.US)
                            val newest = HashMap<String, Media>()
                            for (m in all) {
                                val k = key.format(Date(m.date))
                                val old = newest[k]
                                if (old == null || m.date > old.date) newest[k] = m
                            }
                            months.map { newest[key.format(it)] }
                        }
                        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(months) { i, d ->
                                covers.getOrNull(i)?.let { m ->
                                    val name = format.format(d).replaceFirstChar { it.uppercase() }
                                    Tile(name, m, Modifier.size(width = 132.dp, height = 160.dp)) { query = format.format(d) }
                                }
                            }
                        }
                    }
                    Label(tr("Folders", "Carpetas"))
                    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(vm.albums, key = { it.dir }) { a ->
                            Column(Modifier.width(96.dp).clickable { vm.openAlbum(a.dir) }) {
                                Photo(a.cover, Modifier.size(96.dp).clip(RoundedCornerShape(22.dp)))
                                Text(a.name, Modifier.padding(top = 6.dp), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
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
    Text(t, Modifier.padding(start = 16.dp, top = 18.dp, bottom = 10.dp), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
}

@Composable
private fun Tile(name: String, m: Media, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(22.dp)).clickable { onClick() }) {
        Photo(m, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xB3000000))))
        Text(
            name, Modifier.align(Alignment.BottomStart).padding(10.dp), color = Color.White,
            fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}
