package com.progallery.app

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding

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
    // la primera vez se muestra todo lo que se puede hacer
    if (!vm.toured) {
        TourScreen(vm)
        return
    }
    BackHandler(enabled = vm.stack.size > 1) { vm.pop() }

    val holder = rememberSaveableStateHolder()
    val animate = vm.animations
    AnimatedContent(
        targetState = vm.screen,
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentKey = { it.key },
        transitionSpec = {
            if (animate) (fadeIn(tween(170)) + scaleIn(tween(210), initialScale = 0.95f)) togetherWith fadeOut(tween(110))
            else EnterTransition.None togetherWith ExitTransition.None
        },
        label = "screen"
    ) { s ->
        holder.SaveableStateProvider(s.key) {
            when (s) {
                is Screen.Home -> HomeScreen(vm)
                is Screen.AlbumView -> AlbumScreen(vm, s.dir)
                is Screen.Viewer -> ViewerScreen(vm, s.items, s.index, s.store, s.slideshow)
                is Screen.Organize -> OrganizeScreen(vm, s.items)
                is Screen.Search -> SearchScreen(vm)
                is Screen.Editor -> EditorScreen(vm, s.media)
                is Screen.VaultPick -> VaultPickScreen(vm)
                is Screen.Storage -> StorageScreen(vm)
                is Screen.Trash -> TrashScreen(vm)
                is Screen.Settings -> SettingsScreen(vm)
                is Screen.Wallpaper -> WallpaperScreen(vm, s.media)
                is Screen.Duplicates -> DuplicatesScreen(vm)
                is Screen.Connect -> ConnectScreen(vm)
                is Screen.Collage -> CollageScreen(vm, s.items)
            }
        }
    }

    vm.undo?.let { u ->
        LaunchedEffect(u) { delay(7000); if (vm.undo === u) vm.undo = null }
        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 96.dp), contentAlignment = Alignment.BottomCenter) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xF2202024)).padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(u.text, Modifier.weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    tr("Undo", "Deshacer"), color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).background(Color.White).clickable { u.run() }.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }

    vm.pendingHide?.let { (items, done) ->
        NewPinDialog(vm, onDismiss = { vm.pendingHide = null }) {
            vm.pendingHide = null
            vm.hide(items, done)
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
        Text("Pro Gallery", fontSize = 34.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(12.dp))
        Text(
            tr(
                "To show your photos and videos, move them between folders and hide them safely, I need access to your files. Nothing is uploaded anywhere: your files stay on your phone.",
                "Para mostrar tus fotos y videos, moverlos entre carpetas y ocultarlos sin riesgo de perderlos, necesito acceso a tus archivos. Nada se sube a internet: tus archivos se quedan en tu teléfono."
            ),
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) { Text(tr("Allow access", "Conceder acceso")) }
    }
}
