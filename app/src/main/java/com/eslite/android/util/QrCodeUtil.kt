package com.eslite.android.util

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** 二维码工具：生成用 ZXing，零 Android 平台依赖的部分仅位矩阵 */
object QrCodeUtil {
    /** 生成二维码 Bitmap（白底黑块，带静默区） */
    fun encode(text: String, size: Int = 640): Bitmap? = try {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
        )
        val matrix: BitMatrix = MultiFormatWriter().encode(
            text, BarcodeFormat.QR_CODE, size, size, hints
        )
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                pixels[y * w + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    } catch (e: Exception) {
        null
    }

    /** 快传二维码内容：带热点凭证与地址的 URL，供本机 App 扫码后自动连接 */
    fun buildPayload(ip: String, port: Int, ssid: String, password: String): String {
        // 用 fragment 携带 JSON，避免影响 http URL 语义；base64 由调用方处理更安全，这里用 URL 编码
        val enc = android.util.Base64.encodeToString(
            "$ssid\n$password".toByteArray(Charsets.UTF_8),
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP,
        )
        return "http://$ip:$port/?e=$enc"
    }

    /** 从扫码结果解析出地址与热点凭证；非快传二维码返回 null */
    fun parsePayload(text: String): ScannedPayload? {
        if (!text.startsWith("http://") && !text.startsWith("https://")) return null
        val e = parseQuery(text.substringAfter("?", ""))["e"] ?: return null
        return try {
            val decoded = String(
                android.util.Base64.decode(e, android.util.Base64.URL_SAFE),
                Charsets.UTF_8,
            )
            val parts = decoded.split("\n", limit = 2)
            val authority = text.substringAfter("://").substringBefore("/")
            val host = authority.substringBefore(":")
            val port = authority.substringAfter(":", "80").toIntOrNull() ?: 80
            ScannedPayload(
                url = "http://$host:$port/",
                ssid = parts.getOrNull(0).orEmpty(),
                password = parts.getOrNull(1).orEmpty(),
            )
        } catch (e: Exception) {
            null
        }
    }
}

data class ScannedPayload(
    val url: String,
    val ssid: String,
    val password: String,
)
