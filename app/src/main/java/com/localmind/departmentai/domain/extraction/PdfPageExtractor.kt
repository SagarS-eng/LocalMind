package com.localmind.departmentai.domain.extraction

import android.content.Context
import com.localmind.departmentai.domain.model.DocumentStatus
import com.localmind.departmentai.domain.model.ExtractedPage
import com.localmind.departmentai.domain.model.ExtractionResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class PdfPageExtractor(context: Context) {
    private val appContext = context.applicationContext

    init {
        ensurePdfBoxInitialized(appContext)
    }

    fun extract(file: File): ExtractionResult {
        return try {
            PDDocument.load(file).use { document ->
                val totalPages = document.numberOfPages
                if (totalPages <= 0) {
                    return ExtractionResult(
                        pages = emptyList(),
                        status = DocumentStatus.EMPTY,
                        statusMessage = "This PDF has zero pages."
                    )
                }

                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                }
                val pages = mutableListOf<ExtractedPage>()
                var totalChars = 0
                var pagesWithImages = 0

                for (pageIndex in 1..totalPages) {
                    stripper.startPage = pageIndex
                    stripper.endPage = pageIndex
                    val rawText = stripper.getText(document) ?: ""
                    val cleaned = normalizePdfText(rawText)
                    totalChars += cleaned.length

                    var usedOcr = false
                    if (cleaned.length < MIN_TEXT_CHARS_PER_PAGE && pageHasEmbeddedImages(document, pageIndex - 1)) {
                        pagesWithImages++
                        if (pageIndex <= MAX_OCR_PAGES) {
                            val ocrRaw = ScannedPdfOcr.extractPageText(file, pageIndex)
                            val ocrCleaned = ocrRaw?.let { normalizePdfText(it) }.orEmpty()
                            if (ocrCleaned.length >= MIN_TEXT_CHARS_PER_PAGE) {
                                totalChars += ocrCleaned.length
                                pages.add(
                                    ExtractedPage(
                                        pageNumber = pageIndex,
                                        sectionLabel = "p. $pageIndex (OCR)",
                                        text = ocrCleaned
                                    )
                                )
                                usedOcr = true
                            }
                        }
                    }

                    if (!usedOcr && cleaned.isNotEmpty()) {
                        pages.add(
                            ExtractedPage(
                                pageNumber = pageIndex,
                                sectionLabel = "p. $pageIndex",
                                text = cleaned
                            )
                        )
                    }
                }

                val avgCharsPerPage = totalChars.toFloat() / totalPages.toFloat()
                if (pages.isEmpty() || (avgCharsPerPage < MIN_TEXT_CHARS_PER_PAGE && pagesWithImages > 0 && pages.none { it.text.length >= MIN_TEXT_CHARS_PER_PAGE })) {
                    if (pagesWithImages > 0) {
                        return ExtractionResult(
                            pages = pages,
                            status = DocumentStatus.SCANNED_UNSUPPORTED,
                            statusMessage = "Scanned PDF detected. On-device OCR could not extract text (ensure Google Play Services ML Kit OCR model is available)."
                        )
                    }
                    return ExtractionResult(
                        pages = emptyList(),
                        status = DocumentStatus.EMPTY,
                        statusMessage = "No selectable text was found in this PDF."
                    )
                }

                ExtractionResult(pages = pages, status = DocumentStatus.READY)
            }
        } catch (e: Exception) {
            ExtractionResult(
                pages = emptyList(),
                status = DocumentStatus.ERROR,
                statusMessage = "Failed to extract PDF: ${e.message ?: "corrupted or encrypted PDF"}"
            )
        }
    }

    private fun pageHasEmbeddedImages(document: PDDocument, zeroBasedIndex: Int): Boolean {
        return try {
            val page = document.getPage(zeroBasedIndex)
            val resources = page.resources ?: return false
            val xObjects: Iterable<COSName> = resources.xObjectNames ?: return false
            for (name in xObjects) {
                val obj = resources.getXObject(name)
                if (obj is PDImageXObject) {
                    return true
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun normalizePdfText(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    companion object {
        private const val MIN_TEXT_CHARS_PER_PAGE = 25
        private const val MAX_OCR_PAGES = 15
        private val initialized = AtomicBoolean(false)

        fun ensurePdfBoxInitialized(context: Context) {
            if (initialized.compareAndSet(false, true)) {
                PDFBoxResourceLoader.init(context.applicationContext)
            }
        }
    }
}
