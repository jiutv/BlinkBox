package com.github.tvbox.osc.glide

import androidx.annotation.NonNull
import androidx.annotation.Nullable

import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.HttpException
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.data.DataFetcher.DataCallback
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.util.ContentLengthInputStream
import com.bumptech.glide.util.Preconditions

import java.io.IOException
import java.io.InputStream

import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody

class OkHttpStreamFetcher(private val client: Call.Factory, private val url: GlideUrl) : DataFetcher<InputStream>, Callback {
    private var stream: InputStream? = null
    private var responseBody: ResponseBody? = null
    private var callback: DataCallback<in InputStream>? = null

    @Nullable
    @Volatile
    private var call: Call? = null

    override fun loadData(@NonNull priority: Priority, @NonNull callback: DataCallback<in InputStream>) {
        val requestBuilder = Request.Builder().url(url.toStringUrl())
        for ((key, value) in url.headers.entries) {
            if (key != null && value != null) requestBuilder.addHeader(key, value)
        }
        val request = requestBuilder.build()
        this.callback = callback
        call = client.newCall(request)
        call!!.enqueue(this)
    }

    override fun onFailure(@NonNull call: Call, @NonNull e: IOException) {
        val local = callback
        if (local != null) local.onLoadFailed(e)
    }

    override fun onResponse(@NonNull call: Call, @NonNull response: Response) {
        responseBody = response.body()
        val local = callback
        if (local == null) return
        if (response.isSuccessful) {
            val contentLength = Preconditions.checkNotNull(responseBody).contentLength()
            stream = ContentLengthInputStream.obtain(responseBody!!.byteStream(), contentLength)
            local.onDataReady(stream)
        } else {
            local.onLoadFailed(HttpException(response.message(), response.code()))
        }
    }

    override fun cleanup() {
        try {
            stream?.close()
        } catch (ignored: IOException) {
        }
        responseBody?.close()
        callback = null
    }

    override fun cancel() {
        val local = call
        local?.cancel()
    }

    @NonNull
    override fun getDataClass(): Class<InputStream> = InputStream::class.java

    @NonNull
    override fun getDataSource(): DataSource = DataSource.REMOTE
}
