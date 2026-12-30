package com.progallery.app

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

class MainActivity : ComponentActivity() {
    private val vm: GalleryVM by viewModels()

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        checkAccess()
        if (Build.VERSION.SDK_INT >= 30 && hasMedia() && !hasFullAccess(this)) openAllFiles()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Gpu.init(this)
        Ai.init(this)
        Fonts.init(this)
        lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP && !vm.bgPlay && !isInPictureInPictureMode) vm.onBackground?.invoke()
        })
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            GalleryTheme(vm.themeIndex) {
                SystemBars()
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(vm) { requestAccess() }
                }
            }
        }
    }

    /** Iconos de las barras del teléfono según el fondo: oscuros en los temas claros, blancos sobre foto. */
    @Composable
    private fun SystemBars() {
        val theme = themeAt(vm.themeIndex)
        val overPhoto = vm.screen is Screen.Viewer || vm.screen is Screen.Wallpaper
        SideEffect {
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            bars.isAppearanceLightStatusBars = !theme.dark && !overPhoto
            bars.isAppearanceLightNavigationBars = !theme.dark && !overPhoto
            window.decorView.setBackgroundColor(if (overPhoto) Color.BLACK else theme.bg.toArgb())
        }
    }

    /** Compose usa "atrás" para soltar el foco (p. ej. el del reproductor): aquí va directo a navegar. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        checkAccess()
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun hasMedia(): Boolean =
        if (Build.VERSION.SDK_INT >= 33) granted(Manifest.permission.READ_MEDIA_IMAGES) && granted(Manifest.permission.READ_MEDIA_VIDEO)
        else granted(Manifest.permission.READ_EXTERNAL_STORAGE)

    private fun checkAccess() {
        val ok = hasMedia() && hasFullAccess(this)
        vm.permission = ok
        if (ok) vm.refresh()
    }

    private fun openAllFiles() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }

    private fun requestAccess() {
        if (!hasMedia() || (Build.VERSION.SDK_INT < 30 && !hasFullAccess(this))) {
            val perms = if (Build.VERSION.SDK_INT >= 33) {
                arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS)
            } else {
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            permLauncher.launch(perms)
        } else if (Build.VERSION.SDK_INT >= 30 && !hasFullAccess(this)) {
            openAllFiles()
        }
    }

    fun enterPip() {
        try {
            // Android solo acepta proporciones entre 1:2.39 y 2.39:1
            val aspect = vm.pipAspect.coerceIn(0.42f, 2.38f)
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational((aspect * 1000).toInt(), 1000)).build())
        } catch (e: Exception) { }
    }

    override fun onStop() {
        super.onStop()
        // la bóveda se cierra del todo al salir de la app o apagar la pantalla
        vm.lockVault()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (vm.pipEligible && vm.screen is Screen.Viewer) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        vm.inPip = isInPictureInPictureMode
    }
}
