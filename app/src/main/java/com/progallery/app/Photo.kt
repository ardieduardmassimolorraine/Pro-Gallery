package com.progallery.app

import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.signature.ObjectKey
import java.io.File

/** Tamaño de las miniaturas. */
const val THUMB = 360

/**
 * Las fotos se leen del propio archivo: las miniaturas que guarda Android a veces salen en negro o viejas.
 * De los videos se usa la miniatura de Android, que es mucho más rápida.
 */
fun modelOf(m: Media): Any = if (m.isVideo) m.uri else File(m.path)

/** Una sola receta para mostrar, adelantar y preparar miniaturas: así comparten la misma copia guardada. */
fun thumbRequest(rm: RequestManager, m: Media, w: Int, h: Int): RequestBuilder<Drawable> =
    rm.load(modelOf(m))
        .override(w, h)
        .format(DecodeFormat.PREFER_RGB_565)
        .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
        .signature(ObjectKey("${m.path}:${m.size}:${m.date}"))
        .centerCrop()

fun ImageView.loadThumb(m: Media, w: Int = THUMB, h: Int = THUMB) {
    thumbRequest(Glide.with(this), m, w, h).into(this)
}

/** full = false: miniatura recortada. full = true: imagen completa en buena calidad. */
@Composable
fun Photo(m: Media, modifier: Modifier = Modifier, full: Boolean = false) {
    AndroidView(
        modifier = modifier,
        factory = { ImageView(it) },
        update = { v ->
            val key = "${m.path}:${m.size}:$full"
            if (v.tag != key) {
                v.tag = key
                if (full) {
                    v.scaleType = ImageView.ScaleType.FIT_CENTER
                    Glide.with(v).load(modelOf(m))
                        .signature(ObjectKey("${m.path}:${m.size}:${m.date}"))
                        .thumbnail(thumbRequest(Glide.with(v), m, THUMB, THUMB))
                        .override(2200, 2200)
                        .fitCenter()
                        .into(v)
                } else {
                    v.scaleType = ImageView.ScaleType.CENTER_CROP
                    v.loadThumb(m)
                }
            }
        },
        onReset = { it.tag = null; Glide.with(it).clear(it) },
        onRelease = { Glide.with(it.context.applicationContext).clear(it) }
    )
}
