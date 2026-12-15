package com.github.tvbox.osc.glide

import android.content.Context

import androidx.annotation.NonNull

import com.bumptech.glide.Glide
import com.bumptech.glide.Registry
import com.bumptech.glide.annotation.GlideModule
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.module.AppGlideModule

import java.io.InputStream

@GlideModule
class OkHttpAppGlideModule : AppGlideModule() {
    override fun registerComponents(@NonNull context: Context, @NonNull glide: Glide, @NonNull registry: Registry) {
        registry.replace(GlideUrl::class.java, InputStream::class.java, OkHttpUrlLoader.Factory(com.github.catvod.net.OkHttp.client()))
    }

    override fun isManifestParsingEnabled(): Boolean = false
}
