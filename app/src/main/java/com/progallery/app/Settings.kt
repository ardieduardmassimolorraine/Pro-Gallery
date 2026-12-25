@file:OptIn(ExperimentalLayoutApi::class)

package com.progallery.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsScreen(vm: GalleryVM) {
    val ctx = LocalContext.current
    var pinDialog by remember { mutableStateOf(false) }
    val photos = remember(vm.all) { vm.all.filter { !it.isVideo } }
    val videos = remember(vm.all) { vm.all.filter { it.isVideo } }
    val ps = remember(photos) { photos.sumOf { it.size } }
    val vs = remember(videos) { videos.sumOf { it.size } }
    val version = remember { try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Header(tr("Settings", "Ajustes"), "Pro Gallery", back = { vm.pop() }) {}
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).navigationBarsPadding()) {
            Column(
                Modifier.fillMaxWidth().soft(RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp))
                    .background(Accent).clickable { vm.push(Screen.Storage) }.padding(20.dp)
            ) {
                Text(tr("Your gallery uses", "Tu galería ocupa"), color = Color(0xCCFFFFFF), fontSize = 13.sp)
                Text(fmtSize(ps + vs), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                val frac = if (ps + vs > 0) ps.toFloat() / (ps + vs) else 0.5f
                Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(Color(0x55000000))) {
                    Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Color.White))
                }
                Text(
                    "${photos.size} " + tr("photos", "fotos") + " (${fmtSize(ps)})  ·  ${videos.size} videos (${fmtSize(vs)})",
                    color = Color.White, fontSize = 12.sp
                )
                Text(tr("See the biggest files  →", "Ver los archivos más pesados  →"), Modifier.padding(top = 10.dp), color = Color.White, fontWeight = FontWeight.Bold)
            }

            Card(tr("Language", "Idioma")) {
                Choices(listOf("English", "Español"), if (Lang.es) 1 else 0) { vm.updateSpanish(it == 1) }
            }

            Card(tr("Color", "Color")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                    AppThemes.forEachIndexed { i, t ->
                        Box(
                            Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(t.accent, t.accent2)))
                                .border(if (vm.themeIndex == i) 3.dp else 0.dp, if (vm.themeIndex == i) Color.White else Color.Transparent, CircleShape)
                                .clickable { vm.updateTheme(i) },
                            contentAlignment = Alignment.Center
                        ) { if (vm.themeIndex == i) Icon(Icons.Default.Check, t.name, tint = Color.White) }
                    }
                }
                Toggle(Icons.Default.Animation, tr("Animations", "Animaciones"), vm.animations) { vm.updateAnimations(it) }
            }

            Card(tr("Gallery layout", "Diseño de la galería")) {
                val modes = listOf(MODE_CINE, MODE_GRID, MODE_MOSAIC, MODE_LIST)
                Choices(listOf(tr("Cinema", "Cine"), tr("Grid", "Cuadrícula"), tr("Mosaic", "Mosaico"), tr("List", "Lista")), modes.indexOf(vm.viewMode)) { vm.updateViewMode(modes[it]) }
                Toggle(Icons.Default.Wallpaper, tr("Big photo on top", "Foto grande arriba"), vm.hero) { vm.updateHero(it) }
                Sub(tr("Photos per row", "Fotos por fila"))
                Choices((2..6).map { "$it" }, vm.columns - 2) { vm.updateColumns(it + 2) }
                Sub(tr("Videos per row", "Videos por fila"))
                Choices(listOf("1", "2", "3"), vm.videoColumns - 1) { vm.updateVideoColumns(it + 1) }
                Sub(tr("Albums per row", "Álbumes por fila"))
                Choices((2..5).map { "$it" }, vm.albumColumns - 2) { vm.updateAlbumColumns(it + 2) }
                Sub(tr("Thumbnail corners", "Esquinas de las miniaturas"))
                Choices(listOf(tr("Square", "Rectas"), tr("Soft", "Suaves"), tr("Round", "Redondas")), vm.corner) { vm.updateCorner(it) }
                Sub(tr("Space between photos", "Espacio entre fotos"))
                Choices(listOf(tr("None", "Nada"), tr("Thin", "Fino"), tr("Wide", "Amplio")), vm.gap) { vm.updateGap(it) }
                Toggle(Icons.Default.Folder, tr("Most used folders on top", "Carpetas más usadas arriba"), vm.topFolders) { vm.updateTopFolders(it) }
                Sub(tr("Open the app on", "Abrir la app en"))
                Choices((0 until TAB_COUNT - 1).map { tabName(it) }, vm.startTab) { vm.updateStartTab(it) }
                Spacer(Modifier.height(10.dp))
            }

            Card(tr("Playback", "Reproducción")) {
                Toggle(Icons.Default.Headphones, tr("Keep playing with the screen off", "Seguir sonando con pantalla apagada"), vm.bgPlay) { vm.updateBgPlay(it) }
            }

            Card(tr("Privacy and cleanup", "Privacidad y limpieza")) {
                Item(Icons.Default.Lock, tr("Vault PIN", "PIN de la bóveda"), if (vm.pinSet) tr("On · tap to change", "Activado · toca para cambiar") else tr("Off · tap to create", "Sin PIN · toca para crear")) { pinDialog = true }
                if (vm.pinSet) Item(Icons.Default.LockOpen, tr("Remove PIN", "Quitar PIN"), null) { vm.setPin(null) }
                Item(Icons.Default.Delete, tr("Trash", "Papelera"), "${vm.trash.size} " + tr("files · deleted after 30 days", "archivos · se borran a los 30 días")) { vm.push(Screen.Trash) }
            }

            Card(tr("Permissions", "Permisos")) {
                val all = hasFullAccess(ctx)
                Item(Icons.Default.VerifiedUser, tr("Access to your files", "Acceso a tus archivos"), if (all) tr("Allowed", "Concedido") else tr("Missing · tap to allow", "Falta · toca para conceder")) {
                    val action = if (!all && android.os.Build.VERSION.SDK_INT >= 30) android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
                    else android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                    ctx.startActivity(Intent(action, Uri.parse("package:" + ctx.packageName)))
                }
            }

            // pie de página
            Column(Modifier.fillMaxWidth().padding(top = 36.dp, bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Pro Gallery", fontSize = 22.sp, fontWeight = FontWeight.Black)
                Text("Atlas Company", Modifier.padding(top = 4.dp), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(tr("Version ", "Versión ") + version, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (pinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pinDialog = false },
            title = { Text(tr("New PIN (4 to 8 digits)", "Nuevo PIN (4 a 8 dígitos)")) },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
            },
            confirmButton = { TextButton(enabled = pin.length >= 4, onClick = { vm.setPin(pin); pinDialog = false }) { Text(tr("Save", "Guardar")) } },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text(tr("Cancel", "Cancelar")) } }
        )
    }
}

@Composable
private fun Card(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 8.dp, top = 22.dp, bottom = 8.dp), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant), content = content)
}

@Composable
private fun Sub(text: String) = Text(text, Modifier.padding(start = 16.dp, top = 6.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Choices(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    FlowRow(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label -> FilterChip(selected = selected == i, onClick = { onPick(i) }, label = { Text(label) }) }
    }
}

@Composable
private fun Toggle(icon: ImageVector, title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Item(icon, title, null, { Switch(value, onChange) }) { onChange(!value) }
}

@Composable
private fun Item(icon: ImageVector, title: String, sub: String?, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, fontSize = 15.sp)
            if (sub != null) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) trailing() else Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
