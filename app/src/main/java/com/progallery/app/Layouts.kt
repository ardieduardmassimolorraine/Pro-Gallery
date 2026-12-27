package com.progallery.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** una forma de ver una sección; value es lo que se guarda */
class LayoutOption(val value: Int, private val en: String, private val es: String, val icon: ImageVector?) {
    val label: String get() = tr(en, es)
}

val PHOTO_LAYOUTS = listOf(
    LayoutOption(MODE_CINE, "Cinema", "Cine", Icons.Default.ViewQuilt),
    LayoutOption(MODE_GRID, "Grid", "Cuadros", Icons.Default.GridView),
    LayoutOption(MODE_MOSAIC, "Mosaic", "Mosaico", Icons.Default.Dashboard),
    LayoutOption(MODE_LIST, "List", "Lista", Icons.Default.ViewList)
)

const val VIDEO_STAGE = 0
const val VIDEO_POSTERS = 1
/** cuadrícula "Cine", como en las fotos */
const val VIDEO_CINE = 2
const val VIDEO_LIST = 3
val VIDEO_LAYOUTS = listOf(
    LayoutOption(VIDEO_STAGE, "Stage", "Estreno", Icons.Default.Theaters),
    LayoutOption(VIDEO_POSTERS, "Posters", "Pósters", Icons.Default.ViewModule),
    LayoutOption(VIDEO_CINE, "Cinema", "Cine", Icons.Default.ViewQuilt),
    LayoutOption(VIDEO_LIST, "List", "Lista", Icons.Default.ViewList)
)

/** "Cine": los fijados en grande y el resto como mosaicos de tres fotos */
const val ALBUM_CINE = 0
const val ALBUM_COVERS = 1
const val ALBUM_LIST = 3
val ALBUM_LAYOUTS = listOf(
    LayoutOption(ALBUM_CINE, "Cinema", "Cine", Icons.Default.ViewQuilt),
    LayoutOption(ALBUM_COVERS, "Covers", "Portadas", Icons.Default.GridView),
    LayoutOption(ALBUM_LIST, "List", "Lista", Icons.Default.ViewList)
)

/** Fila de opciones siempre a la vista: un toque cambia y se ve cuál está puesta. */
@Composable
fun Segments(options: List<LayoutOption>, selected: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier, tag: String = "") {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).padding(4.dp)) {
        options.forEach { o ->
            val on = o.value == selected
            val tint = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onPick(o.value) }
                    .then(if (tag.isNotEmpty()) Modifier.semantics(mergeDescendants = true) { contentDescription = "$tag ${o.label}" } else Modifier)
                    .padding(vertical = if (o.icon != null) 6.dp else 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (o.icon != null) Icon(o.icon, null, Modifier.size(19.dp), tint = tint)
                Text(o.label, fontSize = if (o.icon != null) 11.sp else 13.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1)
            }
        }
    }
}

fun choices(vararg labels: Pair<String, String>): List<LayoutOption> = labels.mapIndexed { i, l -> LayoutOption(i, l.first, l.second, null) }

/** El selector de diseño que va arriba de cada sección, dentro de su contenido. */
@Composable
fun LayoutBar(vm: GalleryVM, options: List<LayoutOption>, selected: Int, onPick: (Int) -> Unit) {
    GalleryTheme(vm.themeIndex) {
        Segments(options, selected, onPick, Modifier.padding(horizontal = 10.dp, vertical = 8.dp), tag = "layout")
    }
}
