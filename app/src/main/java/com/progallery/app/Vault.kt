package com.progallery.app

import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

/** Mientras esto está en pantalla no se pueden hacer capturas ni se ve en la lista de apps recientes. */
@Composable
fun SecureWindow() {
    val window = LocalContext.current.findActivity()?.window ?: return
    DisposableEffect(Unit) {
        SecureCount.value++
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (--SecureCount.value == 0) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

private object SecureCount { var value = 0 }

private object Attempts { var failed = 0; var waitUntil = 0L }

/** Comprueba el PIN y frena a quien prueba muchas veces. Devuelve null si es correcto, o el aviso. */
private fun tryPin(vm: GalleryVM, pin: String): String? {
    val wait = (Attempts.waitUntil - System.currentTimeMillis()) / 1000
    if (wait > 0) return tr("Too many tries. Wait $wait s.", "Demasiados intentos. Espera $wait s.")
    if (vm.checkPin(pin)) { Attempts.failed = 0; return null }
    if (++Attempts.failed >= 5) { Attempts.failed = 0; Attempts.waitUntil = System.currentTimeMillis() + 30_000 }
    return tr("Wrong PIN", "PIN incorrecto")
}

@Composable
private fun PinField(value: String, label: String, error: String?, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() }.take(8)) },
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { e -> { Text(e) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
    )
}

/** Entrada a la bóveda: pide el PIN o, la primera vez, obliga a crearlo. */
@Composable
fun PinGate(vm: GalleryVM) {
    val activity = LocalContext.current.findActivity()
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val create = !vm.pinSet

    fun fingerprint() {
        val act = activity ?: return
        try {
            val main = ContextCompat.getMainExecutor(act)
            BiometricPrompt.Builder(act)
                .setTitle(tr("Private vault", "Bóveda privada"))
                .setNegativeButton(tr("Use PIN", "Usar PIN"), main) { _, _ -> }
                .build()
                .authenticate(CancellationSignal(), main, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { vm.vaultUnlocked = true }
                })
        } catch (e: Exception) {
            error = tr("Fingerprint not available", "Huella no disponible")
        }
    }
    LaunchedEffect(Unit) { if (!create && vm.fingerprint) fingerprint() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(40.dp))
        Icon(Icons.Default.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            if (create) tr("Create your vault PIN", "Crea el PIN de tu bóveda") else tr("Private vault", "Bóveda privada"),
            Modifier.padding(16.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
        PinField(pin, if (create) tr("New PIN (4 to 8 digits)", "Nuevo PIN (4 a 8 dígitos)") else "PIN", error) { pin = it; error = null }
        if (create) PinField(again, tr("Repeat the PIN", "Repite el PIN"), null) { again = it; error = null }
        Button(
            enabled = pin.length >= 4,
            modifier = Modifier.padding(top = 8.dp),
            onClick = {
                if (create) {
                    if (pin != again) error = tr("The two PINs don't match", "Los dos PIN no coinciden")
                    else { vm.setPin(pin); vm.vaultUnlocked = true }
                } else {
                    error = tryPin(vm, pin)
                    if (error == null) vm.vaultUnlocked = true else pin = ""
                }
            }
        ) { Text(if (create) tr("Create and enter", "Crear y entrar") else tr("Unlock", "Entrar")) }
        if (!create && vm.fingerprint) TextButton(onClick = { fingerprint() }) {
            Icon(Icons.Default.Fingerprint, null)
            Text(tr("Use fingerprint", "Usar huella"), Modifier.padding(start = 8.dp))
        }
    }
}

/** Pide el PIN actual antes de tocar la seguridad de la bóveda. */
@Composable
fun AskPinDialog(vm: GalleryVM, title: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { PinField(pin, tr("Current PIN", "PIN actual"), error) { pin = it; error = null } },
        confirmButton = {
            TextButton(enabled = pin.length >= 4, onClick = {
                error = tryPin(vm, pin)
                if (error == null) onOk() else pin = ""
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Cancelar")) } }
    )
}

@Composable
fun NewPinDialog(vm: GalleryVM, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("New vault PIN", "Nuevo PIN de la bóveda")) },
        text = {
            Column {
                PinField(pin, tr("4 to 8 digits", "4 a 8 dígitos"), error) { pin = it; error = null }
                PinField(again, tr("Repeat the PIN", "Repite el PIN"), null) { again = it; error = null }
            }
        },
        confirmButton = {
            TextButton(enabled = pin.length >= 4, onClick = {
                if (pin != again) error = tr("They don't match", "No coinciden") else { vm.setPin(pin); onSaved() }
            }) { Text(tr("Save", "Guardar")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Cancelar")) } }
    )
}
