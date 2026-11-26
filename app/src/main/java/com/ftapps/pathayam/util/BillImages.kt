package com.ftapps.pathayam.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.ftapps.pathayam.log.AppLog
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object BillImages {
    private const val TAG = "BillImages"
    const val MAX_BYTES = 100 * 1024
    private const val MAX_PIXELS = 1_600_000.0
    private const val MAX_EDGE = 2400
    private const val START_QUALITY = 60
    private const val MIN_QUALITY = 20
    private const val QUALITY_STEP = 10
    private const val SHRINK_STEP = 0.8f
    private const val MAX_SHRINKS = 6

    suspend fun compress(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val orientation = resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return@runCatching null
            val upright = Thumbnails.rotate(decoded, orientation)
            encode(grayscale(fit(upright)))
        }.onFailure { AppLog.w(TAG, "Bill image could not be compressed", it) }.getOrNull()
    }

    fun decode(bytes: ByteArray): Bitmap? = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()

    private fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        while ((width / (sample * 2)).toLong() * (height / (sample * 2)) >= MAX_PIXELS &&
            max(width, height) / (sample * 2) >= MAX_EDGE / 2
        ) {
            sample *= 2
        }
        return sample
    }

    private fun fit(bitmap: Bitmap): Bitmap {
        val byArea = sqrt(MAX_PIXELS / (bitmap.width.toDouble() * bitmap.height))
        val byEdge = MAX_EDGE.toDouble() / max(bitmap.width, bitmap.height)
        val scale = minOf(1.0, byArea, byEdge)
        if (scale >= 1.0) return bitmap
        return scaled(bitmap, scale.toFloat())
    }

    private fun scaled(bitmap: Bitmap, scale: Float): Bitmap {
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun grayscale(bitmap: Bitmap): Bitmap {
        val gray = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }
        Canvas(gray).drawBitmap(bitmap, 0f, 0f, paint)
        return gray
    }

    @Suppress("DEPRECATION")
    private fun encode(start: Bitmap): ByteArray {
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        var bitmap = start
        var bytes = ByteArray(0)
        repeat(MAX_SHRINKS + 1) {
            var quality = START_QUALITY
            while (quality >= MIN_QUALITY) {
                val out = ByteArrayOutputStream()
                bitmap.compress(format, quality, out)
                bytes = out.toByteArray()
                if (bytes.size <= MAX_BYTES) return bytes
                quality -= QUALITY_STEP
            }
            bitmap = scaled(bitmap, SHRINK_STEP)
        }
        return bytes.takeIf { it.size <= MAX_BYTES } ?: throw IllegalStateException("Bill image stays above the size limit")
    }
}
