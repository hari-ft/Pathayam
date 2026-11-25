package com.ftapps.pathayam.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.tasks.await

object Qr {
    private const val PREFIX = "pathayam:join:"

    fun payload(code: String): String = PREFIX + code

    fun codeFrom(raw: String): String = raw.trim().removePrefix(PREFIX)

    fun bitmap(text: String, size: Int = 512, dark: Int = Color.BLACK, light: Int = Color.WHITE): Bitmap {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
        val pixels = IntArray(size * size) { index ->
            if (matrix[index % size, index / size]) dark else light
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    suspend fun scan(context: Context): String? {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        val barcode = GmsBarcodeScanning.getClient(context, options).startScan().await()
        return barcode.rawValue?.let(::codeFrom)
    }
}
