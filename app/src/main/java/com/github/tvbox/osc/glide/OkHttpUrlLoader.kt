package com.github.tvbox.osc.glide

import androidx.annotation.NonNull
import androidx.annotation.Nullable

import com.bumptech.glide.load.Options
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.ModelLoader.LoadData
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory

import java.io.InputStream

import okhttp3.Call

class OkHttpUrlLoader(private val client: Call.Factory) : ModelLoader<GlideUrl, InputStream> {

    override fun handles(@NonNull url: GlideUrl): Boolean = true

    @Nullable
    override fun buildLoadData(@NonNull model: GlideUrl, width: Int, height: Int, @NonNull options: Options): LoadData<InputStream> {
        return LoadData(model, OkHttpStreamFetcher(client, model))
    }

    class Factory(private val client: Call.Factory) : ModelLoaderFactory<GlideUrl, InputStream> {

        @NonNull
        override fun build(@NonNull multiFactory: MultiModelLoaderFactory): ModelLoader<GlideUrl, InputStream> = OkHttpUrlLoader(client)

        override fun teardown() {
        }
    }
}
