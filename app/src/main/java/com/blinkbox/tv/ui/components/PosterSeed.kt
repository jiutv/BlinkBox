package com.blinkbox.tv.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.blinkbox.tv.ui.theme.BlinkInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 海报主色提取（参考 TVBox 首页的 heroSeed 做法）：
 * 取一张 32x32 缩略图，按 4bit 色桶统计，偏向有彩度的色块，避免整张图偏灰/偏黑。
 */
private val seedCache = LruCache<String, Int>(64)

@Composable
fun rememberPosterSeed(url: String?): Color? {
    val context = LocalContext.current
    var seed by remember(url) { mutableStateOf<Color?>(null) }
    LaunchedEffect(url) {
        if (url.isNullOrBlank()) {
            seed = null
            return@LaunchedEffect
        }
        seed = withContext(Dispatchers.IO) { loadSeed(context, url) }
    }
    return seed
}

/** 页面底色 = 页面基色与海报主色混合，保证海报和下方内容处在同一色系。 */
fun pageTintOf(seed: Color, ratio: Float = 0.24f): Color {
    val rest = 1f - ratio
    return Color(
        red = BlinkInk.red * rest + seed.red * ratio,
        green = BlinkInk.green * rest + seed.green * ratio,
        blue = BlinkInk.blue * rest + seed.blue * ratio,
        alpha = 1f,
    )
}

private suspend fun loadSeed(context: Context, url: String): Color? {
    return try {
        seedCache.get(url)?.let { return Color(it) }
        val spec = parseImageSpec(url)
        val request = ImageRequest.Builder(context)
            .data(spec.url)
            .apply { spec.headers.forEach { (name, value) -> setHeader(name, value) } }
            .size(32)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request)
        val bitmap = (result as? SuccessResult)?.drawable?.toBitmap() ?: return null
        val argb = dominantColor(bitmap) ?: return null
        seedCache.put(url, argb)
        Color(argb)
    } catch (_: Throwable) {
        null
    }
}

private fun dominantColor(bitmap: Bitmap): Int? {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return null
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

    val bucketCount = 1 shl 12
    val counts = IntArray(bucketCount)
    val sumR = LongArray(bucketCount)
    val sumG = LongArray(bucketCount)
    val sumB = LongArray(bucketCount)
    for (pixel in pixels) {
        if (((pixel ushr 24) and 0xFF) < 128) continue
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val index = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
        counts[index]++
        sumR[index] += r.toLong()
        sumG[index] += g.toLong()
        sumB[index] += b.toLong()
    }

    var bestR = -1
    var bestG = -1
    var bestB = -1
    var bestScore = 0.0
    for (i in 0 until bucketCount) {
        val c = counts[i]
        if (c == 0) continue
        val r = (sumR[i] / c).toInt()
        val g = (sumG[i] / c).toInt()
        val b = (sumB[i] / c).toInt()
        val chroma = maxOf(r, g, b) - minOf(r, g, b)
        val score = c * (32.0 + chroma)
        if (score > bestScore) {
            bestScore = score
            bestR = r
            bestG = g
            bestB = b
        }
    }
    if (bestR < 0) return null
    return (0xFF shl 24) or (bestR shl 16) or (bestG shl 8) or bestB
}
