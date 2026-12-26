package com.progallery.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** store: 0 = galería, 1 = bóveda, 2 = papelera */
@Composable
fun MediaBrowser(
    vm: GalleryVM, id: String, media: List<Media>, store: Int, sel: Sel,
    modifier: Modifier = Modifier, folders: List<Album> = emptyList(), bottom: Dp = 16.dp,
    mode: Int = vm.viewMode, headers: Boolean = vm.sortBy == 0, picking: Boolean = false,
    onSwipe: ((Int) -> Unit)? = null,
    hero: Boolean = false, topInset: Int = 0,
    onHero: (Int) -> Unit = {}, onFolderMenu: (Album) -> Unit = {},
    columnsOverride: Int = 0, topBar: (@Composable () -> Unit)? = null
) {
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val pad = with(LocalDensity.current) { bottom.roundToPx() }
    val selected = sel.paths
    val columns = if (columnsOverride > 0) columnsOverride else if (mode == MODE_BIG) vm.videoColumns.coerceIn(2, 3) else vm.columns.coerceIn(2, 6)
    val favorites = vm.favorites
    val pinned = vm.pinned
    val look = GridLook(vm.corner, vm.gap, vm.animations, vm.sortBy == 2)
    val key = "$id:${vm.sortBy}:${vm.sortDesc}"
    AndroidView(
        modifier = modifier,
        factory = { GalleryGrid(it) },
        update = { g ->
            g.accent = accent
            g.picking = picking
            if (g.list.paddingBottom != pad) g.list.setPadding(0, 0, 0, pad)
            g.onOpen = { i -> vm.push(Screen.Viewer(media.toMutableStateList(), i, store)) }
            g.onSelect = { sel.paths = it }
            g.onColumns = { if (mode == MODE_BIG) vm.updateVideoColumns(it.coerceIn(2, 3)) else vm.updateColumns(it) }
            g.setTop(topBar)
            g.onFolder = { vm.openAlbum(it.dir) }
            g.onFolderMenu = onFolderMenu
            g.onHero = onHero
            g.onSwipe = onSwipe
            val first = g.tag != key
            g.show(media, mode, columns, headers, selected, favorites, folders, look, pinned, hero, topInset)
            if (first) { g.tag = key; g.restore(vm.scroll[key] ?: 0) }
        },
        onRelease = { vm.scroll[key] = it.firstVisible() }
    )
}
