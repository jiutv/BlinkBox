package com.github.tvbox.osc.ui.theme

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.request.RequestOptions
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.util.ImgUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object PosterPalette {
    private const val SAMPLE_SIZE = 64
    private const val CACHE_SIZE = 48
    private val cache = LruCache<String, Color>(CACHE_SIZE)

    suspend fun accent(url: String?): Color? {
        if (url.isNullOrBlank()) return null
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            val future = Glide.with(App.getInstance())
                .asBitmap()
                .load(ImgUtil.getImageModel(url))
                .apply(
                    RequestOptions()
                        .format(DecodeFormat.PREFER_RGB_565)
                        .override(SAMPLE_SIZE, SAMPLE_SIZE)
                        .centerCrop()
                )
                .submit()
            try {
                val color = extract(future.get())
                if (color != null) cache.put(url, color)
                color
            } catch (_: Throwable) {
                null
            } finally {
                Glide.with(App.getInstance()).clear(future)
            }
        }
    }

    private fun extract(bitmap: Bitmap): Color? {
        val buckets = HashMap<Int, PaletteBucket>()
        val hsv = FloatArray(3)
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                AndroidColor.colorToHSV(pixel, hsv)
                if (hsv[1] >= 0.25f && hsv[2] >= 0.25f && hsv[2] <= 0.95f) {
                    val key = ((AndroidColor.red(pixel) / 32) shl 8) or
                        ((AndroidColor.green(pixel) / 32) shl 4) or
                        (AndroidColor.blue(pixel) / 32)
                    val bucket = buckets.getOrPut(key) { PaletteBucket() }
                    bucket.count++
                    bucket.red += AndroidColor.red(pixel)
                    bucket.green += AndroidColor.green(pixel)
                    bucket.blue += AndroidColor.blue(pixel)
                    bucket.score += hsv[1] * hsv[2]
                }
                x += 2
            }
            y += 2
        }
        val best = buckets.values.maxByOrNull { it.score * it.count } ?: return null
        return Color(
            red = (best.red / best.count) / 255f,
            green = (best.green / best.count) / 255f,
            blue = (best.blue / best.count) / 255f
        )
    }

    /** 页面底色 = 基色与海报主色线性混合，让海报和下方内容处在同一色系 */
    fun pageTint(seed: Color, base: Color, ratio: Float = 0.24f): Color {
        val rest = 1f - ratio
        return Color(
            red = base.red * rest + seed.red * ratio,
            green = base.green * rest + seed.green * ratio,
            blue = base.blue * rest + seed.blue * ratio,
            alpha = 1f
        )
    }

    private class PaletteBucket {
        var count = 0
        var red = 0
        var green = 0
        var blue = 0
        var score = 0f
    }
}
