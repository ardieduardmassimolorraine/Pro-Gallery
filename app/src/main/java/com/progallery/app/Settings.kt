package com.progallery.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsScreen(vm: GalleryVM) {
    val ctx = LocalContext.current
    /** qué se quiere hacer después de confirmar el PIN */
    var ask by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf(false) }
    val total = remember(vm.all) { vm.all.sumOf { it.size } }
    val version = remember { try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Header(tr("Settings", "Ajustes"), "${countLabel(vm.all.size)}  ·  ${fmtSize(total)}", back = { vm.pop() }) {}
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).navigationBarsPadding()) {
            Spacer(Modifier.height(6.dp))
            Group {
                Item(Icons.Outlined.AutoAwesome, tr("Everything Pro Gallery does", "Todo lo que hace Pro Gallery"), tr("A one-minute tour", "Un recorrido de un minuto")) { vm.showTour() }
            }

            Section(tr("Theme", "Tema"))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppThemes.forEachIndexed { i, t -> ThemeCard(t, vm.themeIndex == i) { vm.updateTheme(i) } }
            }

            Section(tr("Language", "Idioma"))
            Segments(choices("English" to "English", "Español" to "Español"), if (Lang.es) 1 else 0, { vm.updateSpanish(it == 1) })

            Section(tr("Photos", "Fotos"))
            Group {
                Label(tr("Corners", "Esquinas"))
                Segments(choices("Square" to "Rectas", "Soft" to "Suaves", "Round" to "Redondas"), vm.corner, { vm.updateCorner(it) }, Modifier.padding(horizontal = 12.dp))
                Label(tr("Space between photos", "Espacio entre fotos"))
                Segments(choices("None" to "Nada", "Thin" to "Fino", "Wide" to "Amplio"), vm.gap, { vm.updateGap(it) }, Modifier.padding(horizontal = 12.dp))
                Label(tr("Open the app on", "Abrir la app en"))
                Segments((0 until TAB_COUNT).map { LayoutOption(it, tabName(it), tabName(it), null) }, vm.startTab, { vm.updateStartTab(it) }, Modifier.padding(horizontal = 12.dp))
                Spacer(Modifier.height(6.dp))
                Toggle(Icons.Outlined.ViewQuilt, tr("Layout buttons in every section", "Botones de diseño en todas las secciones"), vm.hiddenBars.isEmpty()) { vm.updateAllBars(it) }
                Toggle(Icons.Outlined.Wallpaper, tr("Big photo on top", "Foto grande arriba"), vm.hero) { vm.updateHero(it) }
                Toggle(Icons.Outlined.Animation, tr("Animations", "Animaciones"), vm.animations) { vm.updateAnimations(it) }
                Toggle(Icons.Outlined.ViewCarousel, tr("Thumbnails under photos", "Miniaturas debajo de las fotos"), vm.filmstrip) { vm.updateFilmstrip(it) }
                Toggle(Icons.Outlined.Headphones, tr("Videos keep sounding with screen off", "Videos suenan con pantalla apagada"), vm.bgPlay) { vm.updateBgPlay(it) }
            }

            Section(tr("Library", "Biblioteca"))
            Group {
                Item(Icons.Outlined.Computer, tr("Connect to computer", "Conectar con la computadora"), tr("Over your Wi-Fi, no cables", "Por tu Wi-Fi, sin cables")) { vm.push(Screen.Connect) }
                Item(Icons.Outlined.PieChart, tr("Storage", "Almacenamiento"), fmtSize(total) + "  ·  " + tr("biggest files", "archivos más pesados")) { vm.push(Screen.Storage) }
                Item(Icons.Outlined.ContentCopy, tr("Duplicates and look-alikes", "Duplicados y parecidas"), tr("Compare before deleting", "Compara antes de borrar")) { vm.push(Screen.Duplicates) }
                Item(Icons.Outlined.Delete, tr("Trash", "Papelera"), "${vm.trash.size} " + tr("files · deleted after 30 days", "archivos · se borran a los 30 días")) { vm.push(Screen.Trash) }
            }

            Section(tr("Privacy", "Privacidad"))
            Group {
                Item(Icons.Outlined.Lock, tr("Private vault", "Bóveda privada"), tr("Also: hold the “Pro Gallery” title", "También: mantén presionado el título «Pro Gallery»")) { vm.openVault() }
                if (vm.pinSet) {
                    Item(Icons.Outlined.Password, tr("Change PIN", "Cambiar PIN"), tr("Asks for the current one", "Pide el actual")) { ask = "change" }
                    Toggle(Icons.Outlined.Fingerprint, tr("Open the vault with fingerprint", "Abrir la bóveda con huella"), vm.fingerprint) { ask = "finger" }
                }
                val all = hasFullAccess(ctx)
                Item(Icons.Outlined.VerifiedUser, tr("Access to your files", "Acceso a tus archivos"), if (all) tr("Allowed", "Concedido") else tr("Missing · tap to allow", "Falta · toca para conceder")) {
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

    if (ask.isNotEmpty()) AskPinDialog(vm, tr("Confirm it's you", "Confirma que eres tú"), { ask = "" }) {
        if (ask == "change") newPin = true else vm.updateFingerprint(!vm.fingerprint)
        ask = ""
    }
    if (newPin) NewPinDialog(vm, { newPin = false }) { newPin = false; vm.toast = tr("PIN changed", "PIN cambiado") }
}

/** Muestra cómo se ve el tema antes de elegirlo. */
@Composable
private fun ThemeCard(t: AppTheme, on: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "theme " + t.name }.clickable { onClick() }) {
        Column(
            Modifier.size(width = 82.dp, height = 116.dp).clip(RoundedCornerShape(20.dp)).background(t.bg)
                .border(if (on) 3.dp else 1.dp, if (on) t.accent else Color(0x40808088), RoundedCornerShape(20.dp)).padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(t.surface))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(3) { Box(Modifier.size(18.dp).clip(RoundedCornerShape(6.dp)).background(t.surface)) }
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.align(Alignment.CenterHorizontally).width(50.dp).height(13.dp).clip(CircleShape).background(t.accent))
        }
        Text(t.name, Modifier.padding(top = 6.dp), fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun Section(title: String) =
    Text(title, Modifier.padding(start = 6.dp, top = 24.dp, bottom = 10.dp), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(vertical = 4.dp), content = content)
}

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Toggle(icon: ImageVector, title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Item(icon, title, null, { Switch(value, onChange) }) { onChange(!value) }
}

@Composable
private fun Item(icon: ImageVector, title: String, sub: String?, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(23.dp), tint = MaterialTheme.colorScheme.onSurface)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, fontSize = 15.sp)
            if (sub != null) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}
