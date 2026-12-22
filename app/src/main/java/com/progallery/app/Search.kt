@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun plain(s: String): String =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

/** Todo lo que se puede escribir para encontrar un archivo. */
private fun words(m: Media, month: SimpleDateFormat, favorite: Boolean): String {
    val dir = File(m.dir).name
    val extra = buildString {
        append(if (m.isVideo) " video videos " else " foto fotos imagen ")
        if (favorite) append(" favorito favoritos ")
        if (plain(dir).contains("screenshot") || plain(m.name).startsWith("screenshot")) append(" captura capturas pantallazo ")
        if (plain(dir).contains("camera")) append(" camara ")
    }
    return plain(m.name + " " + dir + " " + month.format(Date(m.date)) + extra)
}

@Composable
fun SearchScreen(vm: GalleryVM) {
    var query by rememberSaveable { mutableStateOf("") }
    val sel = remember { Sel() }
    val focus = remember { FocusRequester() }
    val index = remember(vm.all, vm.favorites) {
        val f = SimpleDateFormat("MMMM yyyy", Locale("es"))
        vm.all.map { it to words(it, f, it.path in vm.favorites) }
    }
    val results = remember(index, query, vm.sortBy, vm.sortDesc) {
        val terms = plain(query).split(' ').filter { it.isNotBlank() }
        if (terms.isEmpty()) emptyList() else vm.sorted(index.filter { (_, w) -> terms.all { w.contains(it) } }.map { it.first })
    }
    val albums = remember(vm.all, vm.pinned) { vm.albums() }
    val months = remember(vm.all) {
        val f = SimpleDateFormat("MMMM yyyy", Locale("es"))
        vm.all.sortedByDescending { it.date }.map { f.format(Date(it.date)) }.distinct().take(12)
    }

    LaunchedEffect(Unit) { if (query.isEmpty()) try { focus.requestFocus() } catch (e: Exception) { } }
    BackHandler(enabled = sel.active) { sel.clear() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.padding(12.dp).fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.ArrowBack, "Atrás") }
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Nombre, carpeta, mes, año…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BasicTextField(
                        value = query, onValueChange = { query = it; sel.clear() }, singleLine = true,
                        textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    )
                }
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Borrar") }
            }
            when {
                query.isBlank() -> Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Label("Rápido")
                    Chips(listOf("Fotos", "Videos", "Favoritos", "Capturas", "Camara", "WhatsApp")) { query = it }
                    Label("Carpetas")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(albums, key = { it.dir }) { a ->
                            Column(Modifier.width(92.dp).clickable { vm.push(Screen.AlbumView(a.dir)) }) {
                                Photo(a.cover, Modifier.size(92.dp).clip(RoundedCornerShape(20.dp)))
                                Text(a.name, Modifier.padding(top = 6.dp), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Label("Fechas")
                    Chips(months) { query = it }
                }
                results.isEmpty() -> EmptyState("Nada coincide con «$query»", Icons.Default.Search)
                else -> {
                    if (sel.active) SelectionHeader(sel, results)
                    else Label("  ${results.size} resultados")
                    MediaBrowser(vm, "search:$query", results, 0, sel, Modifier.fillMaxSize().padding(horizontal = 4.dp), bottom = 100.dp)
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
