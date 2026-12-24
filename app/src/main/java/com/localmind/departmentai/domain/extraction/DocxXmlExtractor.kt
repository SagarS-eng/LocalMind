package com.localmind.departmentai.domain.extraction

import com.localmind.departmentai.domain.model.DocumentStatus
import com.localmind.departmentai.domain.model.ExtractedPage
import com.localmind.departmentai.domain.model.ExtractionResult
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Lightweight zero-POI DOCX extractor reading word/document.xml directly via ZipFile + XmlPullParser.
 * Handles headings, paragraphs, tabs, line breaks, and tables cleanly on low-RAM devices.
 */
class DocxXmlExtractor {

    fun extract(file: File): ExtractionResult {
        return try {
            ZipFile(file).use { zip ->
                val docEntry = zip.getEntry("word/document.xml")
                    ?: return ExtractionResult(
                        pages = emptyList(),
                        status = DocumentStatus.ERROR,
                        statusMessage = "Invalid DOCX file: missing word/document.xml."
                    )
                zip.getInputStream(docEntry).use { xmlStream ->
                    extractFromDocumentXml(xmlStream)
                }
            }
        } catch (e: Exception) {
            ExtractionResult(
                pages = emptyList(),
                status = DocumentStatus.ERROR,
                statusMessage = "Failed to extract DOCX: ${e.message ?: "unknown error"}"
            )
        }
    }

    fun extractFromDocumentXml(xmlStream: InputStream): ExtractionResult {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(xmlStream, "UTF-8")

        val blocks = mutableListOf<String>()
        val currentParagraph = StringBuilder()
        val currentRowCells = mutableListOf<String>()
        var inTableRow = false
        var inText = false
        var isHeadingParagraph = false
        var eventType = parser.eventType

        while (eventType != XmlPullParser.END_DOCUMENT) {
            val tag = localTagName(parser.name)
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "tr" -> {
                            inTableRow = true
                            currentRowCells.clear()
                        }
                        "p" -> {
                            currentParagraph.clear()
                            isHeadingParagraph = false
                        }
                        "pStyle" -> {
                            val styleVal = parser.getAttributeValue(null, "w:val")
                                ?: parser.getAttributeValue(null, "val")
                                ?: ""
                            if (styleVal.contains("Heading", ignoreCase = true) ||
                                styleVal.equals("Title", ignoreCase = true)
                            ) {
                                isHeadingParagraph = true
                            }
                        }
                        "t" -> inText = true
                        "tab" -> currentParagraph.append('\t')
                        "br" -> currentParagraph.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) {
                        currentParagraph.append(parser.text)
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "t" -> inText = false
                        "p" -> {
                            val text = currentParagraph.toString().trim()
                            if (text.isNotEmpty()) {
                                if (inTableRow) {
                                    currentRowCells.add(text)
                                } else {
                                    blocks.add(if (isHeadingParagraph) "# $text" else text)
                                }
                            }
                            currentParagraph.clear()
                        }
                        "tr" -> {
                            if (currentRowCells.isNotEmpty()) {
                                blocks.add(currentRowCells.joinToString(" | "))
                            }
                            currentRowCells.clear()
                            inTableRow = false
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        if (blocks.isEmpty()) {
            return ExtractionResult(
                pages = emptyList(),
                status = DocumentStatus.EMPTY,
                statusMessage = "The DOCX document contains no readable text."
            )
        }

        // Group blocks into logical sections separated by headings
        val pages = mutableListOf<ExtractedPage>()
        val sectionBuf = StringBuilder()
        var sectionIndex = 1
        var headingTitle: String? = null

        for (block in blocks) {
            if (block.startsWith("# ")) {
                if (sectionBuf.isNotEmpty()) {
                    val label = headingTitle?.let { "Section $sectionIndex: $it" } ?: "Section $sectionIndex"
                    pages.add(ExtractedPage(pageNumber = null, sectionLabel = label, text = sectionBuf.toString().trim()))
                    sectionBuf.clear()
                    sectionIndex++
                }
                headingTitle = block.removePrefix("# ").trim().take(50)
                sectionBuf.append(block.removePrefix("# ").trim()).append('\n')
            } else {
                if (sectionBuf.isNotEmpty()) sectionBuf.append("\n\n")
                sectionBuf.append(block)
            }
        }
        if (sectionBuf.isNotEmpty()) {
            val label = headingTitle?.let { "Section $sectionIndex: $it" } ?: "Section $sectionIndex"
            pages.add(ExtractedPage(pageNumber = null, sectionLabel = label, text = sectionBuf.toString().trim()))
        }

        return ExtractionResult(pages = pages, status = DocumentStatus.READY)
    }

    private fun localTagName(raw: String?): String {
        if (raw == null) return ""
        val idx = raw.indexOf(':')
        return if (idx >= 0) raw.substring(idx + 1) else raw
    }
}
