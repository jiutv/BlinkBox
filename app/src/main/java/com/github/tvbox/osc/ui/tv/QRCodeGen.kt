package com.github.tvbox.osc.ui.tv

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter

/**
 * @author pj567
 * @date :2021/1/5
 */
object QRCodeGen {

    @JvmStatic
    fun generateBitmap(content: String, width: Int, height: Int, padding: Int): Bitmap? {
        val qrCodeWriter = QRCodeWriter()
        val hints = HashMap<EncodeHintType, String>()
        hints[EncodeHintType.CHARACTER_SET] = "utf-8"
        hints[EncodeHintType.MARGIN] = padding.toString()
        try {
            val encode = qrCodeWriter.encode(content, BarcodeFormat.QR_CODE, width, height, hints)
            val pixels = IntArray(width * height)
            for (i in 0 until height) {
                for (j in 0 until width) {
                    pixels[i * width + j] = if (encode.get(j, i)) 0x00000000 else 0xffffffff.toInt()
                }
            }
            return Bitmap.createBitmap(pixels, 0, width, width, height, Bitmap.Config.RGB_565)
        } catch (e: WriterException) {
            e.printStackTrace()
        }
        return null
    }

    @JvmStatic
    fun generateBitmap(content: String, width: Int, height: Int): Bitmap? {
        return generateBitmap(content, width, height, 0)
    }
}
