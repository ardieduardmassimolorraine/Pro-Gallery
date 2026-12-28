@file:OptIn(ExperimentalFoundationApi::class)

package com.progallery.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Copias exactas (vienen marcadas las sobrantes) y fotos parecidas (se eligen a mano). */
@Composable
fun DuplicatesScreen(vm: GalleryVM) {
    val indexed = ImageIndex.done
    // al avanzar el análisis se vuelve a calcular, pero no en cada foto
    val step = indexed / 50 + if (indexed >= vm.all.size) 1 else 0
    val groups by produceState<List<DupGroup>?>(null, vm.all, step) { value = withContext(Dispatchers.IO) { findDuplicates(vm.all) } }
    var marked by remember { mutableStateOf<Set<String>?>(null) }
    val list = groups
    val chosen = marked ?: list?.filter { it.exact }?.flatMapTo(HashSet()) { g -> g.items.drop(1).map { it.path } } ?: emptySet()
    val toDelete = list?.flatMap { it.items }?.filter { it.path in chosen } ?: emptyList()

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Header(
                tr("Duplicates", "Duplicados"),
                if (indexed < vm.all.size) tr("Analyzing $indexed of ${vm.all.size}…", "Analizando $indexed de ${vm.all.size}…")
                else "${list?.size ?: 0} " + tr("groups", "grupos"),
                back = { vm.pop() }
            ) {}
            when {
                list == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
                list.isEmpty() -> EmptyState(tr("No duplicates found", "No hay duplicados"), Icons.Default.ContentCopy)
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
                    items(list, key = { it.items[0].path }) { g ->
                        Column(Modifier.padding(top = 14.dp)) {
                            Text(
                                if (g.exact) tr("Identical copies", "Copias idénticas") else tr("Look alike · check before deleting", "Se parecen · revisa antes de borrar"),
                                Modifier.padding(start = 16.dp, bottom = 8.dp), fontWeight = FontWeight.Bold, fontSize = 14.sp
                            )
                            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(g.items, key = { it.path }) { m ->
                                    val on = m.path in chosen
                                    Column(Modifier.width(124.dp)) {
                                        Box(
                                            Modifier.size(124.dp).clip(RoundedCornerShape(18.dp))
                                                .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(18.dp))
                                                .combinedClickable(
                                                    onClick = { marked = if (on) chosen - m.path else chosen + m.path },
                                                    onLongClick = { vm.push(Screen.Viewer(g.items.toMutableStateList(), g.items.indexOf(m), 0)) }
                                                )
                                                .semantics { contentDescription = "copy " + m.name }
                                        ) {
                                            Photo(m, Modifier.fillMaxSize())
                                            if (on) Box(
                                                Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                                                contentAlignment = Alignment.Center
                                            ) { Icon(Icons.Default.Check, tr("Marked", "Marcada"), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary) }
                                        }
                                        Text(
                                            (if (m == g.items[0]) tr("Best · ", "Mejor · ") else "") + fmtSize(m.size),
                                            Modifier.padding(top = 4.dp), fontSize = 11.sp, maxLines = 1
                                        )
                                        Text(m.name, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (toDelete.isNotEmpty()) Button(
            onClick = { vm.delete(toDelete) { marked = null } },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).fillMaxWidth().height(54.dp)
        ) { Text(tr("Move ${toDelete.size} to trash", "Mandar ${toDelete.size} a la papelera"), fontWeight = FontWeight.Bold) }
    }
}
