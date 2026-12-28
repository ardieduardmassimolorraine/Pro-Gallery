package com.progallery.app

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.security.SecureRandom

@Composable
fun ConnectScreen(vm: GalleryVM) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val code = remember { "%06d".format(SecureRandom().nextInt(1_000_000)) }
    var address by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf("") }

    DisposableEffect(owner) {
        var server: LocalServer? = null
        val window = ctx.findActivity()?.window
        fun start() {
            if (server != null) return
            val s = LocalServer(ctx.applicationContext, { vm.all }, code) { name ->
                window?.decorView?.post { last = name; vm.refresh() }
            }
            running = s.start()
            server = s
            address = wifiAddress()
        }
        fun stop() { server?.stop(); server = null; running = false }
        // al salir de la app la puerta se cierra
        val watch = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START) start() else if (e == Lifecycle.Event.ON_STOP) stop()
        }
        owner.lifecycle.addObserver(watch)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            owner.lifecycle.removeObserver(watch)
            stop()
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Header(tr("Computer", "Computadora"), tr("Same Wi-Fi, no cables", "Mismo Wi-Fi, sin cables"), back = { vm.pop() }) {}
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Computer, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            val where = address
            if (!running || where == null) {
                Text(
                    if (where == null) tr("Connect the phone to a Wi-Fi network and open this screen again.", "Conecta el teléfono a una red Wi-Fi y vuelve a abrir esta pantalla.")
                    else tr("Could not start the connection.", "No se pudo abrir la conexión."),
                    Modifier.padding(top = 20.dp), textAlign = TextAlign.Center
                )
            } else {
                Text(tr("1. On your computer's browser, type:", "1. En el navegador de tu computadora escribe:"), Modifier.padding(top = 24.dp), textAlign = TextAlign.Center)
                Box(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text("http://$where:$SERVER_PORT", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Text(tr("2. Enter this code:", "2. Pon este código:"), Modifier.padding(top = 24.dp))
                Text(code, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 6.sp)
                if (last.isNotEmpty()) Text(tr("Received: ", "Recibido: ") + last, Modifier.padding(top = 16.dp), fontSize = 13.sp)
                Text(
                    tr(
                        "You can see and download your photos and videos, and send files to the phone. The vault is never shared. It only works while this screen is open. Use it on your own Wi-Fi, not on public networks.",
                        "Puedes ver y descargar tus fotos y videos, y enviar archivos al teléfono. La bóveda nunca se comparte. Solo funciona mientras esta pantalla está abierta. Úsalo en tu Wi-Fi, no en redes públicas."
                    ),
                    Modifier.padding(top = 28.dp), fontSize = 12.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
