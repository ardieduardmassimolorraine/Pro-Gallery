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
    val photos = vm.all.filter { !it.isVideo }
    val videos = vm.all.filter { it.isVideo }
    val ps = photos.sumOf { it.size }
    val vs = videos.sumOf { it.size }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Header("Ajustes", "Galería Pro 2.0", back = { vm.pop() }) {}
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).navigationBarsPadding()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Accent).padding(20.dp)) {
                Text("Tu galería ocupa", color = Color(0xCCFFFFFF), fontSize = 13.sp)
                Text(fmtSize(ps + vs), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                val frac = if (ps + vs > 0) ps.toFloat() / (ps + vs) else 0.5f
                Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(Color(0x55000000))) {
                    Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Color.White))
                }
                Text("${photos.size} fotos (${fmtSize(ps)})  ·  ${videos.size} videos (${fmtSize(vs)})", color = Color.White, fontSize = 12.sp)
            }

            Card("Color de la app") {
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
            }

            Card("Vista") {
                Item(Icons.Default.GridView, "Estilo", listOf("Cuadrícula", "Mosaico", "Lista")[vm.viewMode.coerceIn(0, 2)]) {
                    vm.updateViewMode((vm.viewMode + 1) % 3)
                }
                Item(Icons.Default.ViewColumn, "Columnas", "${vm.columns}  ·  también puedes pellizcar") {
                    vm.updateColumns(if (vm.columns >= 6) 2 else vm.columns + 1)
                }
            }

            Card("Reproducción") {
                Item(Icons.Default.Headphones, "Seguir sonando con pantalla apagada", null, { Switch(vm.bgPlay, { vm.updateBgPlay(it) }) }) {
                    vm.updateBgPlay(!vm.bgPlay)
                }
            }

            Card("Privacidad y limpieza") {
                Item(Icons.Default.Lock, "PIN de la bóveda", if (vm.pinSet) "Activado · toca para cambiar" else "Sin PIN · toca para crear") { pinDialog = true }
                if (vm.pinSet) Item(Icons.Default.LockOpen, "Quitar PIN", null) { vm.setPin(null) }
                Item(Icons.Default.Delete, "Papelera", "${vm.trash.size} archivos · se borran a los 30 días") { vm.push(Screen.Trash) }
            }

            Card("Permisos") {
                val all = hasFullAccess(ctx)
                Item(Icons.Default.VerifiedUser, "Acceso a tus archivos", if (all) "Concedido" else "Falta · toca para conceder") {
                    val action = if (!all && android.os.Build.VERSION.SDK_INT >= 30) android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
                    else android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                    ctx.startActivity(Intent(action, Uri.parse("package:" + ctx.packageName)))
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (pinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pinDialog = false },
            title = { Text("Nuevo PIN (4 a 8 dígitos)") },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
            },
            confirmButton = { TextButton(enabled = pin.length >= 4, onClick = { vm.setPin(pin); pinDialog = false }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun Card(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 8.dp, top = 22.dp, bottom = 8.dp), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant), content = content)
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
