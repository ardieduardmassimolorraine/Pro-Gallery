@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.progallery.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

fun fmtDuration(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val ss = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, ss) else "%d:%02d".format(m, ss)
}

fun fmtSize(b: Long): String = when {
    b >= (1L shl 30) -> "%.2f GB".format(b / 1073741824.0)
    b >= (1L shl 20) -> "%.1f MB".format(b / 1048576.0)
    else -> "${b / 1024} KB"
}

fun shareMedia(ctx: Context, list: List<Media>) {
    if (list.isEmpty()) return
    val i = if (list.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, list[0].uri).setType(list[0].mime)
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(list.map { it.uri }))
            .setType("*/*")
    }
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try { ctx.startActivity(Intent.createChooser(i, "Compartir")) } catch (e: Exception) { }
}

fun openExternal(ctx: Context, m: Media, action: String, title: String) {
    val i = Intent(action).setDataAndType(m.uri, m.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    try {
        ctx.startActivity(Intent.createChooser(i, title))
    } catch (e: Exception) {
        Toast.makeText(ctx, "No hay una app para esto", Toast.LENGTH_SHORT).show()
    }
}

data class Act(val icon: ImageVector, val label: String, val onClick: () -> Unit)

class Sel {
    val paths = androidx.compose.runtime.mutableStateListOf<String>()
    val active: Boolean get() = paths.isNotEmpty()
    fun toggle(p: String) { if (!paths.remove(p)) paths.add(p) }
    fun clear() { paths.clear() }
}

@Composable
fun EmptyState(text: String, icon: ImageVector) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(12.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, fontSize = 15.sp)
    }
}

@Composable
fun SortAction(vm: GalleryVM) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.Sort, "Ordenar") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf("Fecha", "Nombre", "Tamaño").forEachIndexed { i, label ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = { vm.updateSort(i, vm.sortDesc); open = false },
                    trailingIcon = { if (vm.sortBy == i) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (vm.sortDesc) "Descendente (nuevo / Z-A / grande)" else "Ascendente (viejo / A-Z / pequeño)") },
                onClick = { vm.updateSort(vm.sortBy, !vm.sortDesc); open = false }
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Miniaturas más grandes") },
                leadingIcon = { Icon(Icons.Default.ZoomIn, null) },
                onClick = { vm.updateColumns(vm.columns - 1) }
            )
            DropdownMenuItem(
                text = { Text("Miniaturas más pequeñas") },
                leadingIcon = { Icon(Icons.Default.ZoomOut, null) },
                onClick = { vm.updateColumns(vm.columns + 1) }
            )
        }
    }
}

@Composable
fun AlbumPickerDialog(vm: GalleryVM, title: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val albums = remember(vm.all, vm.pinned) { vm.albums() }
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Carpeta nueva") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = { onPick(vm.folderPath(newName)) }
                ) { Text("Crear y usar") }
                HorizontalDivider()
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(albums, key = { it.dir }) { a ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(a.dir) }.padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.size(12.dp))
                            Text(a.name, Modifier.weight(1f), maxLines = 1)
                            if (a.dir in vm.pinned) Icon(Icons.Default.PushPin, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.size(6.dp))
                            Text("${a.items.size}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun TextInputDialog(title: String, initial: String, okLabel: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onOk(text) }) { Text(okLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
