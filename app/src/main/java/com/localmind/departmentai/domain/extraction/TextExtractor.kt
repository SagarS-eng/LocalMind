package com.localmind.departmentai.domain.extraction

import com.localmind.departmentai.domain.model.DocumentStatus
import com.localmind.departmentai.domain.model.ExtractedPage
import com.localmind.departmentai.domain.model.ExtractionResult
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class TextExtractor {

    fun extract(file: File): ExtractionResult {
        return try {
            FileInputStream(file).use { input ->
                extractFromStream(input)
            }
        } catch (e: Exception) {
            ExtractionResult(
                pages = emptyList(),
                status = DocumentStatus.ERROR,
                statusMessage = "Failed to read TXT file: ${e.message ?: "unknown error"}"
            )
        }
    }

    fun extractFromStream(inputStream: InputStream): ExtractionResult {
        val sections = mutableListOf<ExtractedPage>()
        val currentParagraphs = StringBuilder()
        var sectionIndex = 1
        var currentHeading: String? = null

        BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
            var lineNumber = 0
            while (true) {
                var line = reader.readLine() ?: break
                if (lineNumber == 0 && line.startsWith("\uFEFF")) {
                    line = line.removePrefix("\uFEFF")
                }
                lineNumber++

                val trimmed = line.trim()
                val looksLikeHeading = trimmed.startsWith("#") ||
                    (trimmed.length in 3..80 &&
                        trimmed.endsWith(":") &&
                        trimmed.count { it.isLetter() } >= 3) ||
                    (trimmed.length in 4..60 &&
                        trimmed.all { it.isUpperCase() || it.isDigit() || it.isWhitespace() || it in "-_/&:" } &&
                        trimmed.any { it.isLetter() })

                if (looksLikeHeading && currentParagraphs.isNotEmpty() && currentParagraphs.length > 180) {
                    val label = currentHeading?.let { "Section $sectionIndex: $it" } ?: "Section $sectionIndex"
                    sections.add(ExtractedPage(pageNumber = null, sectionLabel = label, text = currentParagraphs.toString().trim()))
                    currentParagraphs.clear()
                    sectionIndex++
                }

                if (looksLikeHeading) {
                    currentHeading = trimmed.removePrefix("#").trim().take(50)
                }

                if (trimmed.isEmpty()) {
                    if (currentParagraphs.isNotEmpty() && !currentParagraphs.endsWith("\n\n")) {
                        currentParagraphs.append("\n\n")
                    }
                } else {
                    if (currentParagraphs.isNotEmpty() && !currentParagraphs.endsWith("\n\n")) {
                        currentParagraphs.append("\n")
                    }
                    currentParagraphs.append(trimmed)
                }
            }
        }

        val remainder = currentParagraphs.toString().trim()
        if (remainder.isNotEmpty()) {
            val label = currentHeading?.let { "Section $sectionIndex: $it" } ?: "Section $sectionIndex"
            sections.add(ExtractedPage(pageNumber = null, sectionLabel = label, text = remainder))
        }

        val totalChars = sections.sumOf { it.text.trim().length }
        return if (totalChars == 0) {
            ExtractionResult(
                pages = emptyList(),
                status = DocumentStatus.EMPTY,
                statusMessage = "The text file contains no readable content."
            )
        } else {
            ExtractionResult(pages = sections, status = DocumentStatus.READY)
        }
    }
}
