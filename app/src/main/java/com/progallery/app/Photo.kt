package com.progallery.app

import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.signature.ObjectKey

/** Tamaño de miniatura: hasta 384 px Android entrega la miniatura que ya tiene guardada (rapidísimo, también en video). */
const val THUMB = 360

fun ImageView.loadThumb(m: Media, w: Int = THUMB, h: Int = THUMB) {
    Glide.with(this).load(m.uri)
        .override(w, h)
        .format(DecodeFormat.PREFER_RGB_565)
        .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
        .signature(ObjectKey("${m.path}:${m.size}:${m.date}"))
        .centerCrop()
        .into(this)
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
                    Glide.with(v).load(m.uri)
                        .signature(ObjectKey("${m.path}:${m.size}:${m.date}"))
                        .thumbnail(Glide.with(v).load(m.uri).override(THUMB, THUMB))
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
