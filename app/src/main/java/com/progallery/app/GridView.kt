package com.progallery.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.toMutableStateList

/** store: 0 = galería, 1 = bóveda, 2 = papelera */
@Composable
fun MediaBrowser(
    vm: GalleryVM, id: String, media: List<Media>, store: Int, sel: Sel,
    modifier: Modifier = Modifier, memories: List<Memory> = emptyList(), bottom: Dp = 16.dp
) {
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val pad = with(LocalDensity.current) { bottom.roundToPx() }
    val selected = sel.paths.toSet()
    val mode = vm.viewMode
    val columns = vm.columns
    val favorites = vm.favorites
    val headers = vm.sortBy == 0
    val key = "$id:${vm.sortBy}:${vm.sortDesc}"
    AndroidView(
        modifier = modifier,
        factory = { GalleryGrid(it) },
        update = { g ->
            g.accent = accent
            g.list.setPadding(g.list.paddingLeft, 0, g.list.paddingRight, pad)
            g.onOpen = { i -> vm.push(Screen.Viewer(media.toMutableStateList(), i, store)) }
            g.onSelect = { s -> sel.paths.clear(); sel.paths.addAll(s) }
            g.onColumns = { vm.updateColumns(it.coerceIn(2, 6)) }
            g.onMemory = { mem -> vm.push(Screen.Viewer(mem.items.toMutableStateList(), 0, store)) }
            val first = g.tag != key
            g.show(media, mode, columns.coerceIn(2, 6), headers, selected, favorites, memories)
            if (first) { g.tag = key; g.restore(vm.scroll[key] ?: 0) }
        },
        onRelease = { vm.scroll[key] = it.firstVisible() }
    )
}
