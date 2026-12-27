package com.progallery.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.MediaStore
import android.util.Size
import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.bumptech.glide.signature.ObjectKey
import java.io.File

/** Tamaño de las miniaturas. */
const val THUMB = 360

/** La portada de un video: el archivo y por dónde pedirle a Android su miniatura. */
data class VideoThumb(val uri: Uri, val id: Long, val path: String)

/**
 * Las fotos se leen del propio archivo: las miniaturas que guarda Android a veces salen en negro o viejas.
 * De los videos se usa la miniatura que Android ya tiene hecha: sacar un cuadro del video es diez veces más lento.
 */
fun modelOf(m: Media): Any = if (m.isVideo) VideoThumb(m.uri, m.id, m.path) else File(m.path)

/** Enseña a Glide a mostrar un [VideoThumb]. Se registra al arrancar la app. */
class VideoThumbLoader(private val ctx: Context) : ModelLoader<VideoThumb, Bitmap> {
    override fun handles(model: VideoThumb) = true

    override fun buildLoadData(model: VideoThumb, width: Int, height: Int, options: Options) =
        ModelLoader.LoadData(ObjectKey(model), Fetcher(ctx, model, width.coerceIn(64, 1440), height.coerceIn(64, 1440)))

    class Factory(private val ctx: Context) : ModelLoaderFactory<VideoThumb, Bitmap> {
        override fun build(multiFactory: MultiModelLoaderFactory): ModelLoader<VideoThumb, Bitmap> = VideoThumbLoader(ctx.applicationContext)
        override fun teardown() {}
    }

    private class Fetcher(val ctx: Context, val m: VideoThumb, val w: Int, val h: Int) : DataFetcher<Bitmap> {
        private val signal = CancellationSignal()

        override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in Bitmap>) {
            try {
                callback.onDataReady(system() ?: frame() ?: throw IllegalStateException("sin miniatura"))
            } catch (e: Exception) {
                callback.onLoadFailed(e)
            }
        }

        /** la miniatura guardada por Android (la bóveda y la papelera no están en su índice) */
        private fun system(): Bitmap? {
            if (m.uri.scheme != "content") return null
            return try {
                if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(m.uri, Size(w, h), signal)
                else @Suppress("DEPRECATION") MediaStore.Video.Thumbnails.getThumbnail(ctx.contentResolver, m.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
            } catch (e: Exception) {
                null
            }
        }

        private fun frame(): Bitmap? {
            val r = MediaMetadataRetriever()
            return try {
                r.setDataSource(m.path)
                fun num(key: Int) = r.extractMetadata(key)?.toIntOrNull() ?: 0
                var vw = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                var vh = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                if (num(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0) vw = vh.also { vh = vw }
                if (vw <= 0 || vh <= 0) r.getFrameAtTime(1_000_000)
                else {
                    val s = maxOf(w / vw.toFloat(), h / vh.toFloat()).coerceAtMost(1f)
                    r.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, (vw * s).toInt().coerceAtLeast(1), (vh * s).toInt().coerceAtLeast(1))
                }
            } finally {
                r.release()
            }
        }

        override fun cleanup() {}
        override fun cancel() = signal.cancel()
        override fun getDataClass() = Bitmap::class.java
        override fun getDataSource() = DataSource.LOCAL
    }
}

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
                        .override(if (m.isVideo) 1280 else 2200)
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
