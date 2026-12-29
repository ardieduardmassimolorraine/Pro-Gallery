package com.progallery.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** store: 0 = galería, 1 = bóveda, 2 = papelera */
@Composable
fun MediaBrowser(
    vm: GalleryVM, id: String, media: List<Media>, store: Int, sel: Sel,
    modifier: Modifier = Modifier, bottom: Dp = 16.dp,
    mode: Int = vm.viewMode, headers: Boolean = vm.sortBy == 0, picking: Boolean = false,
    onSwipe: ((Int) -> Unit)? = null, hero: Boolean = false,
    columnsOverride: Int = 0, topBar: (@Composable () -> Unit)? = null,
    visible: Boolean = true
) {
    val pad = with(LocalDensity.current) { bottom.roundToPx() }
    val selected = sel.paths
    val columns = if (columnsOverride > 0) columnsOverride else if (mode == MODE_BIG) vm.videoColumns.coerceIn(2, 3) else vm.columns.coerceIn(2, 6)
    val favorites = vm.favorites
    val look = GridLook(vm.corner, vm.gap, vm.animations, vm.sortBy == 2)
    val cacheKey = "$id:${vm.sortBy}:${vm.sortDesc}"
    val theme = vm.themeIndex
    // las celdas toman los colores al crearse: con otro tema se hacen de nuevo
    key(theme) {
        AndroidView(
            modifier = modifier,
            factory = { GalleryGrid(it).apply { palette = paletteOf(theme) } },
            update = { g ->
                // las secciones preparadas fuera de la vista no cuentan como visibles
                g.visibility = if (visible) android.view.View.VISIBLE else android.view.View.INVISIBLE
                g.picking = picking
                if (g.list.paddingBottom != pad) g.list.setPadding(0, 0, 0, pad)
                g.onOpen = { i -> vm.push(Screen.Viewer(media.toMutableStateList(), i, store)) }
                g.onSelect = { sel.paths = it }
                g.onColumns = { if (mode == MODE_BIG) vm.updateVideoColumns(it.coerceIn(2, 3)) else vm.updateColumns(it) }
                g.setTop(topBar)
                g.onSwipe = onSwipe
                val first = g.tag != cacheKey
                g.show(media, mode, columns, headers, selected, favorites, look, hero)
                if (first) { g.tag = cacheKey; g.restore(vm.scroll[cacheKey] ?: 0) }
            },
            onRelease = { vm.scroll[cacheKey] = it.firstVisible() }
        )
    }
}
