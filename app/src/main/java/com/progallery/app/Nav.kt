package com.progallery.app

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AppRoot(vm: GalleryVM, onRequestAccess: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(vm.toast) {
        vm.toast?.let {
            Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show()
            vm.toast = null
        }
    }
    if (!vm.permission) {
        PermissionScreen(onRequestAccess)
        return
    }
    BackHandler(enabled = vm.stack.size > 1) { vm.pop() }

    val holder = rememberSaveableStateHolder()
    val s = vm.screen
    holder.SaveableStateProvider(s.key) {
        when (s) {
            is Screen.Home -> HomeScreen(vm)
            is Screen.AlbumView -> AlbumScreen(vm, s.dir)
            is Screen.Viewer -> ViewerScreen(vm, s.items, s.index, s.store)
            is Screen.Organize -> OrganizeScreen(vm, s.items)
            is Screen.Search -> SearchScreen(vm)
            is Screen.Editor -> EditorScreen(vm, s.media)
            is Screen.Trash -> TrashScreen(vm)
            is Screen.Settings -> SettingsScreen(vm)
        }
    }
}

@Composable
fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.PhotoAlbum, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(20.dp))
        Text("GALERÍA PRO", fontSize = 26.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, letterSpacing = 3.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            "Para mostrar tus fotos y videos, moverlos entre carpetas y ocultarlos sin riesgo de perderlos, " +
                "necesito acceso a tus archivos. Todo se queda en tu teléfono: la app no usa internet.",
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) { Text("Conceder acceso") }
    }
}
