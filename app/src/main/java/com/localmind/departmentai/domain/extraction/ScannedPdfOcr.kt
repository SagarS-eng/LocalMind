package com.localmind.departmentai.domain.extraction

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * On-device OCR helper for scanned/image-only PDF pages using the unbundled
 * Google Play Services ML Kit Text Recognition client (100% local, zero cloud API cost).
 * Gracefully returns null if Play Services or the on-device model is unavailable.
 */
object ScannedPdfOcr {
    private const val TAG = "ScannedPdfOcr"
    private const val MAX_RENDER_WIDTH = 1400
    private const val PAGE_TIMEOUT_SECONDS = 12L

    fun extractPageText(pdfFile: File, oneBasedPageNumber: Int): String? {
        if (!pdfFile.exists() || oneBasedPageNumber <= 0) return null
        return try {
            var bitmap: Bitmap? = null
            try {
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val pageIdx = oneBasedPageNumber - 1
                        if (pageIdx !in 0 until renderer.pageCount) return null
                        renderer.openPage(pageIdx).use { page ->
                            val scaleWidth = MAX_RENDER_WIDTH.coerceAtLeast(page.width)
                                .coerceAtMost(MAX_RENDER_WIDTH)
                            val scaleHeight = ((scaleWidth.toFloat() / page.width.coerceAtLeast(1)) * page.height)
                                .toInt()
                                .coerceIn(200, 2200)
                            val bmp = Bitmap.createBitmap(scaleWidth, scaleHeight, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap = bmp
                        }
                    }
                }

                val targetBmp = bitmap ?: return null
                val image = InputImage.fromBitmap(targetBmp, 0)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

                val latch = CountDownLatch(1)
                val resultRef = AtomicReference<String?>(null)

                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        resultRef.set(visionText.text?.trim()?.takeIf { it.isNotEmpty() })
                        latch.countDown()
                    }
                    .addOnFailureListener { err ->
                        Log.w(TAG, "On-device OCR failed for page $oneBasedPageNumber: ${err.message}")
                        latch.countDown()
                    }

                latch.await(PAGE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                runCatching { recognizer.close() }
                resultRef.get()
            } finally {
                bitmap?.recycle()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "OCR unavailable: ${t.message}")
            null
        }
    }
}
