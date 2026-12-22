@file:OptIn(ExperimentalMaterial3Api::class)

package com.progallery.app

import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(vm: GalleryVM) {
    val ctx = LocalContext.current
    var pinDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = { IconButton(onClick = { vm.pop() }) { Icon(Icons.Default.ArrowBack, "Atrás") } },
                title = { Text("Ajustes") }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Title("Tema")
            AppThemes.chunked(4).forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    row.forEachIndexed { c, t ->
                        val idx = r * 4 + c
                        val on = vm.themeIndex == idx
                        Column(Modifier.weight(1f).clickable { vm.updateTheme(idx) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(46.dp).clip(CircleShape).background(t.accent)
                                    .border(if (on) 3.dp else 1.dp, if (on) Color.White else Color(0xFF444444), CircleShape)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(t.name, fontSize = 11.sp, color = if (on) t.accent else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            Title("Miniaturas por fila: ${vm.columns}")
            Slider(value = vm.columns.toFloat(), onValueChange = { vm.updateColumns(it.roundToInt()) }, valueRange = 1f..6f, steps = 4)
            Text("También puedes pellizcar la cuadrícula para cambiar el tamaño.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Title("Videos")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Seguir reproduciendo con la pantalla apagada")
                    Text("Si lo apagas, el video se pausa al salir de la app.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = vm.bgPlay, onCheckedChange = { vm.updateBgPlay(it) })
            }

            Title("Bóveda")
            Text(
                "Los archivos ocultos se mueven a la carpeta .ProGalleryVault de tu almacenamiento (con .nomedia). " +
                    "Si desinstalas la app NO se borran, y desde la bóveda los puedes mostrar de nuevo en su carpeta original.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (vm.pinSet) "PIN activado" else "Sin PIN", Modifier.weight(1f))
                if (vm.pinSet) TextButton(onClick = { vm.setPin(null) }) { Text("Quitar PIN") }
                TextButton(onClick = { pinDialog = true }) { Text(if (vm.pinSet) "Cambiar" else "Crear PIN") }
            }

            Title("Papelera")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Lo que elimines se guarda 30 días antes de borrarse (${vm.trash.size} archivos ahora).", Modifier.weight(1f))
                TextButton(onClick = { vm.push(Screen.Trash) }) { Text("Abrir") }
            }

            Title("Permisos")
            val all = Environment.isExternalStorageManager()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (all) "Acceso a todos los archivos: concedido" else "Acceso a todos los archivos: falta", Modifier.weight(1f))
                if (!all) TextButton(onClick = {
                    ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName)))
                }) { Text("Conceder") }
            }
            Spacer(Modifier.height(24.dp))
            Text("Pro Gallery 1.0", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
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
            confirmButton = {
                TextButton(enabled = pin.length >= 4, onClick = { vm.setPin(pin); pinDialog = false }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun Title(text: String) {
    Text(text, Modifier.padding(top = 22.dp, bottom = 8.dp), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
}
