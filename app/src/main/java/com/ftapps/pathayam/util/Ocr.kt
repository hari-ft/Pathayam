package com.ftapps.pathayam.util

import android.content.Context
import android.net.Uri
import com.ftapps.pathayam.domain.bill.OcrLine
import com.ftapps.pathayam.log.AppLog
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

object Ocr {
    suspend fun lines(context: Context, uri: Uri, page: Int = 0): List<OcrLine>? {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val image = InputImage.fromFilePath(context, uri)
            val result = recognizer.process(image).await()
            result.textBlocks.flatMap { block ->
                block.lines.mapNotNull { line ->
                    val box = line.boundingBox ?: return@mapNotNull null
                    OcrLine(line.text, box.left, box.top, box.right, box.bottom, page)
                }
            }
        } catch (error: Exception) {
            AppLog.w(TAG, "Text recognition failed for photo ${page + 1}", error)
            null
        } finally {
            recognizer.close()
        }
    }

    suspend fun words(context: Context, uri: Uri): List<String> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val result = recognizer.process(InputImage.fromFilePath(context, uri)).await()
            result.textBlocks.flatMap { block -> block.lines.flatMap { line -> line.elements.map { it.text } } }
        } catch (error: Exception) {
            AppLog.w(TAG, "Text recognition failed", error)
            emptyList()
        } finally {
            recognizer.close()
        }
    }

    private const val TAG = "Ocr"
}
