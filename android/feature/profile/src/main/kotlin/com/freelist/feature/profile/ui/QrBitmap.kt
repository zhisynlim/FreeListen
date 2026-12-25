package com.freelist.feature.profile.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/** 用 ZXing 在本地把文本生成二维码位图 */
internal fun generateQrBitmap(content: String, sizePx: Int = 560): Bitmap? = try {
    val hints = mapOf(
        EncodeHintType.MARGIN to 1,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val pixels = IntArray(sizePx * sizePx)
    for (y in 0 until sizePx) {
        val offset = y * sizePx
        for (x in 0 until sizePx) {
            pixels[offset + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
} catch (t: Throwable) {
    null
}

/** 解码平台直接返回的 Base64 PNG 二维码（喜马拉雅） */
internal fun decodeBase64Bitmap(base64: String, sizePx: Int = 480): Bitmap? = try {
    val clean = base64.substringAfter("base64,", base64).trim()
    val bytes = Base64.decode(clean, Base64.DEFAULT)
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    if (bmp == null) null else Bitmap.createScaledBitmap(bmp, sizePx, sizePx, true)
} catch (t: Throwable) {
    null
}