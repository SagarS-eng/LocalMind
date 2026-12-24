package com.localmind.departmentai.domain.chunking

import com.localmind.departmentai.domain.model.DocumentChunk
import com.localmind.departmentai.domain.model.DocumentType
import com.localmind.departmentai.domain.model.ExtractedPage

/**
 * Splits extracted pages/sections into overlapping chunks while strictly preserving
 * 1-based PDF page numbers and section labels for verifiable citations.
 */
class PageAwareChunker(
    private val targetChunkChars: Int = 900,
    private val overlapChars: Int = 140,
    private val minChunkChars: Int = 40
) {

    fun chunk(
        documentId: Long,
        documentName: String,
        documentType: DocumentType,
        pages: List<ExtractedPage>
    ): List<DocumentChunk> {
        val result = mutableListOf<DocumentChunk>()
        var globalChunkIndex = 0

        for (page in pages) {
            val cleaned = page.text.trim()
            if (cleaned.length < minChunkChars && pages.size > 1 && cleaned.isEmpty()) continue
            if (cleaned.isEmpty()) continue

            val pageChunks = splitPreservingParagraphs(cleaned)
            for (piece in pageChunks) {
                val trimmedPiece = piece.trim()
                if (trimmedPiece.isEmpty()) continue
                result.add(
                    DocumentChunk(
                        documentId = documentId,
                        documentName = documentName,
                        documentType = documentType,
                        chunkIndex = globalChunkIndex++,
                        pageNumber = page.pageNumber,
                        sectionLabel = page.sectionLabel,
                        content = trimmedPiece,
                        tokenEstimate = estimateTokens(trimmedPiece)
                    )
                )
            }
        }

        return result
    }

    private fun splitPreservingParagraphs(text: String): List<String> {
        if (text.length <= targetChunkChars) {
            return listOf(text)
        }

        val paragraphs = text.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
        val chunks = mutableListOf<String>()
        val buffer = StringBuilder()

        for (para in paragraphs) {
            if (para.length > targetChunkChars) {
                if (buffer.isNotEmpty()) {
                    chunks.add(buffer.toString().trim())
                    buffer.clear()
                }
                chunks.addAll(splitLongText(para))
                continue
            }

            val projected = if (buffer.isEmpty()) para.length else buffer.length + 2 + para.length
            if (projected > targetChunkChars && buffer.isNotEmpty()) {
                val emitted = buffer.toString().trim()
                chunks.add(emitted)
                val overlap = emitted.takeLast(overlapChars.coerceAtMost(emitted.length))
                val boundaryOverlap = trimToWordBoundary(overlap)
                buffer.clear()
                if (boundaryOverlap.isNotEmpty()) {
                    buffer.append(boundaryOverlap).append("\n\n")
                }
            } else if (buffer.isNotEmpty()) {
                buffer.append("\n\n")
            }
            buffer.append(para)
        }

        if (buffer.isNotEmpty()) {
            chunks.add(buffer.toString().trim())
        }

        return chunks
    }

    private fun splitLongText(text: String): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            val end = (start + targetChunkChars).coerceAtMost(text.length)
            var sliceEnd = end
            if (end < text.length) {
                val lastSentence = text.lastIndexOfAny(charArrayOf('.', '?', '!', ';', '\n'), end - 1)
                if (lastSentence > start + (targetChunkChars / 2)) {
                    sliceEnd = lastSentence + 1
                } else {
                    val lastSpace = text.lastIndexOf(' ', end - 1)
                    if (lastSpace > start + (targetChunkChars / 2)) {
                        sliceEnd = lastSpace
                    }
                }
            }
            val piece = text.substring(start, sliceEnd).trim()
            if (piece.isNotEmpty()) {
                parts.add(piece)
            }
            if (sliceEnd >= text.length) break
            start = (sliceEnd - overlapChars).coerceAtLeast(start + 1)
        }
        return parts
    }

    private fun trimToWordBoundary(text: String): String {
        val spaceIdx = text.indexOf(' ')
        return if (spaceIdx in 1 until (text.length - 10)) {
            text.substring(spaceIdx + 1).trim()
        } else {
            text.trim()
        }
    }

    private fun estimateTokens(text: String): Int {
        return ((text.length + 3) / 4).coerceAtLeast(1)
    }
}
