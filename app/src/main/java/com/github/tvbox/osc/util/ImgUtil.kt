package com.github.tvbox.osc.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.widget.ImageView
import androidx.annotation.Nullable
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.FitCenter
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.Target
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.google.gson.Gson
import com.google.gson.JsonObject
import me.jessyan.autosize.utils.AutoSizeUtils
import org.json.JSONException
import org.json.JSONObject
import java.net.URLDecoder
import java.util.HashMap

object ImgUtil {

    private const val PLACEHOLDER_GRADIENT_START = 0xFF222836.toInt()
    private const val PLACEHOLDER_GRADIENT_END = 0xFF12151C.toInt()
    private const val PLACEHOLDER_TEXT_COLOR = 0x99F5F7FA.toInt()
    private const val PLACEHOLDER_ICON_ALPHA = 96

    private val drawableCache = HashMap<String, Drawable>()

    @JvmField
    var defaultWidth = 244

    @JvmField
    var defaultHeight = 320

    class Style(ratio: Float, type: String?) {
        @JvmField
        var ratio: Float = ratio

        @JvmField
        var type: String? = type
    }

    @JvmStatic
    fun isBase64Image(picUrl: String?): Boolean {
        return picUrl != null && picUrl.startsWith("data:image")
    }

    @JvmStatic
    fun initStyle(): Style? {
        var bStyle: String? = null
        try {
            bStyle = ApiConfig.get().homeSourceBean?.style
        } catch (ignored: Throwable) {
        }
        if (!bStyle.isNullOrEmpty()) {
            try {
                val jsonObject = JSONObject(bStyle)
                return Style(jsonObject.getDouble("ratio").toFloat(), jsonObject.getString("type"))
            } catch (ignored: JSONException) {
            }
        }
        return null
    }

    @JvmStatic
    fun spanCountByStyle(style: Style?, defaultCount: Int): Int {
        var spanCount = defaultCount
        if (style == null) return spanCount
        if ("rect" == style.type) {
            if (style.ratio >= 1.7) {
                spanCount = 3
            } else if (style.ratio >= 1.3) {
                spanCount = 4
            }
        } else if ("list" == style.type) {
            spanCount = 1
        }
        return spanCount
    }

    @JvmStatic
    fun getStyleDefaultWidth(style: Style?): Int {
        var styleDefaultWidth = 280
        if (style != null) {
            if (style.ratio < 1) styleDefaultWidth = 214
            if (style.ratio > 1.7) styleDefaultWidth = 380
        }
        return styleDefaultWidth
    }

    @JvmStatic
    fun decodeBase64ToBitmap(base64Str: String): Bitmap? {
        val base64Data = base64Str.substring(base64Str.indexOf(",") + 1)
        val decodedBytes = android.util.Base64.decode(base64Data, android.util.Base64.DEFAULT)
        return BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
    }

    @JvmStatic
    fun load(url: String?, view: ImageView, roundingRadius: Int) {
        load(url, view, roundingRadius, 0, 0, null)
    }

    @JvmStatic
    fun load(url: String?, view: ImageView, roundingRadius: Int, newWidth: Int, newHeight: Int) {
        load(url, view, roundingRadius, newWidth, newHeight, null)
    }

    @JvmStatic
    fun load(url: String?, view: ImageView, roundingRadiusRaw: Int, newWidth: Int, newHeight: Int, label: String?, scaleType: ImageView.ScaleType?) {
        var roundingRadius = roundingRadiusRaw
        view.setScaleType(scaleType)
        if (roundingRadius <= 0) roundingRadius = 1
        val fallback = createTextDrawable(if (TextUtils.isEmpty(label)) "BlinkBox" else label, newWidth, newHeight, roundingRadius.toFloat())
        val placeholder = createImagePlaceholderDrawable(newWidth, newHeight, roundingRadius.toFloat())
        if (isInvalidImageUrl(url)) {
            view.setImageDrawable(fallback)
            return
        }
        var options: RequestOptions = RequestOptions()
            .format(DecodeFormat.PREFER_ARGB_8888)
            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
            .dontAnimate()
            .transform(FitCenter(), RoundedCorners(roundingRadius))
        if (newWidth > 0 && newHeight > 0) {
            options = options.override(newWidth, newHeight)
        }
        Glide.with(App.getInstance())
            .asBitmap()
            .load(getUrl(url))
            .placeholder(placeholder)
            .error(fallback)
            .listener(getListener(view, scaleType, fallback))
            .apply(options)
            .into(view)
    }

    @JvmStatic
    fun load(url: String?, view: ImageView, roundingRadiusRaw: Int, newWidth: Int, newHeight: Int, label: String?) {
        var roundingRadius = roundingRadiusRaw
        view.setScaleType(ImageView.ScaleType.CENTER_CROP)
        if (roundingRadius <= 0) roundingRadius = 1
        val fallback = createTextDrawable(if (TextUtils.isEmpty(label)) "BlinkBox" else label, newWidth, newHeight, roundingRadius.toFloat())
        val placeholder = createImagePlaceholderDrawable(newWidth, newHeight, roundingRadius.toFloat())
        if (isInvalidImageUrl(url)) {
            view.setImageDrawable(fallback)
            return
        }
        var options: RequestOptions = RequestOptions()
            .format(DecodeFormat.PREFER_RGB_565)
            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
            .dontAnimate()
            .transform(CenterCrop(), RoundedCorners(roundingRadius))
        if (newWidth > 0 && newHeight > 0) {
            options = options.override(newWidth, newHeight)
        }
        Glide.with(App.getInstance())
            .asBitmap()
            .load(getUrl(url))
            .placeholder(placeholder)
            .error(fallback)
            .listener(getListener(view, ImageView.ScaleType.CENTER_CROP, fallback))
            .apply(options)
            .into(view)
    }

    /** 高清铺满裁切加载：ARGB_8888 + 全盘缓存，用于详情页全屏封面背景 */
    @JvmStatic
    fun loadHighQuality(url: String?, view: ImageView, roundingRadiusRaw: Int, newWidth: Int, newHeight: Int, label: String?) {
        var roundingRadius = roundingRadiusRaw
        view.setScaleType(ImageView.ScaleType.CENTER_CROP)
        if (roundingRadius <= 0) roundingRadius = 1
        val fallback = createTextDrawable(if (TextUtils.isEmpty(label)) "BlinkBox" else label, newWidth, newHeight, roundingRadius.toFloat())
        val placeholder = createImagePlaceholderDrawable(newWidth, newHeight, roundingRadius.toFloat())
        if (isInvalidImageUrl(url)) {
            view.setImageDrawable(fallback)
            return
        }
        var options: RequestOptions = RequestOptions()
            .format(DecodeFormat.PREFER_ARGB_8888)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .dontAnimate()
            .transform(CenterCrop(), RoundedCorners(roundingRadius))
        if (newWidth > 0 && newHeight > 0) {
            options = options.override(newWidth, newHeight)
        }
        Glide.with(App.getInstance())
            .asBitmap()
            .load(getUrl(url))
            .placeholder(placeholder)
            .error(fallback)
            .listener(getListener(view, ImageView.ScaleType.CENTER_CROP, fallback))
            .apply(options)
            .into(view)
    }

    @JvmStatic
    fun loadUrl(url: String?, view: ImageView) {
        load(url, view, 10)
    }

    @JvmStatic
    fun loadVideoScreenshot(uri: String?, imageView: ImageView, frameTimeMicros: Long) {
        val requestOptions = RequestOptions.frameOf(frameTimeMicros * 1000)
            .transform(CenterCrop(), RoundedCorners(10))
        Glide.with(App.getInstance())
            .load(uri)
            .skipMemoryCache(true)
            .apply(requestOptions)
            .into(imageView)
    }

    @JvmStatic
    fun getRandomColor(): Int {
        val random = java.util.Random()
        return Color.argb(255, random.nextInt(256), random.nextInt(256), random.nextInt(256))
    }

    @JvmStatic
    fun createTextDrawable(textRaw: String?): Drawable {
        return createTextDrawable(textRaw, 0, 0, AutoSizeUtils.mm2px(App.getInstance(), 10f).toFloat())
    }

    private fun createTextDrawable(textRaw: String?, widthRaw: Int, heightRaw: Int, cornerRadiusRaw: Float): Drawable {
        var text = textRaw
        var width = widthRaw
        var height = heightRaw
        var cornerRadius = cornerRadiusRaw
        if (TextUtils.isEmpty(text)) text = "BlinkBox"
        if (width <= 0) width = 180
        if (height <= 0) height = 240
        if (cornerRadius <= 0) cornerRadius = 1f
        val key = text + "_" + width + "x" + height + "_" + cornerRadius.toInt()
        text = text!!.substring(0, 1)
        if (drawableCache.containsKey(key)) return drawableCache[key]!!
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.FILL
        paint.shader = placeholderGradient(width, height)
        val rectF = RectF(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rectF, cornerRadius, cornerRadius, paint)
        paint.shader = null
        paint.color = PLACEHOLDER_TEXT_COLOR
        paint.textSize = Math.min(width, height) * 0.22f
        paint.textAlign = Paint.Align.CENTER
        val fontMetrics = paint.fontMetrics
        val x = width / 2f
        val y = (height - fontMetrics.bottom - fontMetrics.top) / 2f
        canvas.drawText(text, x, y, paint)
        val drawable: Drawable = BitmapDrawable(App.getInstance().resources, bitmap)
        drawableCache[key] = drawable
        return drawable
    }

    private fun createImagePlaceholderDrawable(widthRaw: Int, heightRaw: Int, cornerRadiusRaw: Float): Drawable {
        var width = widthRaw
        var height = heightRaw
        var cornerRadius = cornerRadiusRaw
        if (width <= 0) width = 180
        if (height <= 0) height = 240
        if (cornerRadius <= 0) cornerRadius = 1f
        val key = "placeholder_" + width + "x" + height + "_" + cornerRadius.toInt()
        if (drawableCache.containsKey(key)) return drawableCache[key]!!

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = placeholderGradient(width, height)
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), cornerRadius, cornerRadius, paint)
        paint.shader = null

        val icon = BitmapFactory.decodeResource(App.getInstance().resources, com.github.tvbox.osc.R.drawable.icon_img_placeholder)
        if (icon != null) {
            paint.alpha = PLACEHOLDER_ICON_ALPHA
            val left = (width - icon.width) / 2f
            val top = (height - icon.height) / 2f
            canvas.drawBitmap(icon, left, top, paint)
        }

        val drawable: Drawable = BitmapDrawable(App.getInstance().resources, bitmap)
        drawableCache[key] = drawable
        return drawable
    }

    /** 占位统一为暗色渐变，避免空黑块 */
    private fun placeholderGradient(width: Int, height: Int): LinearGradient {
        return LinearGradient(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            intArrayOf(PLACEHOLDER_GRADIENT_START, PLACEHOLDER_GRADIENT_END),
            null,
            Shader.TileMode.CLAMP
        )
    }

    @JvmStatic
    fun clearCache() {
        drawableCache.clear()
    }

    @JvmStatic
    fun clearMemoryCache() {
        clearCache()
        try {
            Glide.get(App.getInstance()).clearMemory()
            LOG.i("echo-img-clear-memory-cache")
        } catch (th: Throwable) {
            LOG.i("echo-img-clear-memory-cache-error:" + th.message)
        }
    }

    private fun getUrl(urlRaw: String?): Any? {
        var url = urlRaw ?: return null
        if (url.startsWith("data:")) return url
        var header: String? = null
        var referer: String? = null
        var ua: String? = null
        var cookie: String? = null
        if (url.contains("@Headers=")) {
            header = url.split("@Headers=")[1].split("@")[0]
            try {
                header = URLDecoder.decode(header, "UTF-8")
            } catch (ignored: java.io.UnsupportedEncodingException) {
            }
        }
        if (url.contains("@Cookie=")) cookie = url.split("@Cookie=")[1].split("@")[0]
        if (url.contains("@User-Agent=")) ua = url.split("@User-Agent=")[1].split("@")[0]
        if (url.contains("@Referer=")) referer = url.split("@Referer=")[1].split("@")[0]
        url = url.split("@")[0]
        if (TextUtils.isEmpty(url)) return null

        val builder = LazyHeaders.Builder()
        val headers = HashMap<String, String>()
        if (!TextUtils.isEmpty(header)) {
            try {
                val jsonInfo = Gson().fromJson(header, JsonObject::class.java)
                for (key in jsonInfo.keySet()) {
                    val value = jsonInfo.get(key)
                    if (value != null) putHeader(headers, key, value.asString)
                }
            } catch (ignored: Throwable) {
            }
        }
        putHeader(headers, "Cookie", cookie)
        if (!TextUtils.isEmpty(ua)) putHeader(headers, "User-Agent", ua)
        if (!TextUtils.isEmpty(referer)) putHeader(headers, "Referer", referer)
        for ((key, value) in headers) builder.setHeader(key, value)
        return GlideUrl(url, builder.build())
    }

    @JvmStatic
    fun getImageModel(url: String?): Any? {
        return getUrl(url)
    }

    private fun isInvalidImageUrl(urlRaw: String?): Boolean {
        if (TextUtils.isEmpty(urlRaw)) return true
        val url = urlRaw!!.trim()
        if (TextUtils.isEmpty(url)) return true
        return hasEmptyProxyParam(url, "img")
    }

    private fun hasEmptyProxyParam(url: String, key: String): Boolean {
        if (!url.startsWith("proxy://") && !url.contains("/proxy?")) return false
        val queryIndex = url.indexOf('?')
        val query = if (queryIndex >= 0) url.substring(queryIndex + 1) else url.substring("proxy://".length)
        val pairs = query.split("&")
        for (pair in pairs) {
            val eqIndex = pair.indexOf('=')
            if (eqIndex < 0) continue
            if (key == pair.substring(0, eqIndex) && TextUtils.isEmpty(pair.substring(eqIndex + 1))) {
                return true
            }
        }
        return false
    }

    private fun putHeader(headers: MutableMap<String, String>, key: String?, value: String?) {
        if (TextUtils.isEmpty(key) || TextUtils.isEmpty(value)) return
        headers[key!!] = value!!.trim()
    }

    private fun getListener(view: ImageView, scaleType: ImageView.ScaleType?, fallback: Drawable): RequestListener<Bitmap> {
        return object : RequestListener<Bitmap> {
            override fun onLoadFailed(e: GlideException?, model: Any?, target: Target<Bitmap>, isFirstResource: Boolean): Boolean {
                view.setScaleType(scaleType)
                view.setImageDrawable(fallback)
                return true
            }

            override fun onResourceReady(resource: Bitmap, model: Any, target: Target<Bitmap>, dataSource: DataSource, isFirstResource: Boolean): Boolean {
                view.setScaleType(scaleType)
                return false
            }
        }
    }
}
