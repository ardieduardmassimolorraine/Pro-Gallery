package com.progallery.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class FolderSize(val album: Album, val bytes: Long)

/** Qué ocupa espacio: los archivos más pesados primero, y las carpetas más grandes. */
@Composable
fun StorageScreen(vm: GalleryVM) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val sel = remember { Sel() }
    BackHandler(enabled = sel.active) { sel.clear() }

    val total = remember(vm.all) { vm.all.sumOf { it.size } }
    val shown = remember(vm.all, filter) {
        when (filter) {
            1 -> vm.all.filter { it.isVideo }
            2 -> vm.all.filter { !it.isVideo }
            else -> vm.all
        }.sortedByDescending { it.size }
    }
    val folders = remember(vm.albums) { vm.albums.map { a -> FolderSize(a, a.items.sumOf { it.size }) }.sortedByDescending { it.bytes } }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (sel.active) SelectionHeader(sel, shown)
            else Header(tr("Storage", "Almacenamiento"), fmtSize(total) + " · " + countLabel(vm.all.size), back = { vm.pop() }) {}
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val chips = listOf(tr("Biggest", "Más pesados"), "Videos", tr("Photos", "Fotos"), tr("Folders", "Carpetas"))
                items(chips.size) { i ->
                    FilterChip(selected = filter == i, onClick = { filter = i; sel.clear() }, label = { Text(chips[i]) })
                }
            }
            if (filter == 3) {
                val biggest = folders.firstOrNull()?.bytes?.coerceAtLeast(1) ?: 1
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp)) {
                    items(folders, key = { it.album.dir }) { f ->
                        Row(Modifier.fillMaxWidth().clickable { vm.openAlbum(f.album.dir) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Photo(f.album.cover, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)))
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Row {
                                    Text(f.album.name, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(fmtSize(f.bytes), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                }
                                Text(countLabel(f.album.items.size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                    Box(Modifier.fillMaxWidth((f.bytes.toFloat() / biggest).coerceIn(0.02f, 1f)).fillMaxHeight().background(Accent))
                                }
                            }
                        }
                    }
                }
            } else if (shown.isEmpty()) EmptyState(tr("Nothing here", "No hay archivos"), Icons.Default.PhotoLibrary)
            else key(filter) {
                MediaBrowser(
                    vm, "storage$filter", shown, 0, sel, Modifier.fillMaxSize().padding(horizontal = 4.dp),
                    bottom = if (sel.active) SELECTION_SPACE else 110.dp, mode = MODE_LIST, headers = false
                )
            }
        }
        if (sel.active) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) {
            SelectionActions(vm, sel, shown, 0)
        }
    }
}
