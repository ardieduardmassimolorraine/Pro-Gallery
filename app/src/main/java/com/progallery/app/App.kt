package com.progallery.app

import android.app.Application
import com.bumptech.glide.Glide
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // más sitio para miniaturas: lo ya visto no se vuelve a calcular
        Glide.init(this, GlideBuilder().setDiskCache(InternalCacheDiskCacheFactory(this, "thumbs", 700L * 1024 * 1024)))
    }
}
