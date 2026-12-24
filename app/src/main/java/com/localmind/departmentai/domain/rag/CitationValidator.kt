package com.localmind.departmentai.domain.rag

import com.localmind.departmentai.domain.model.Citation
import com.localmind.departmentai.domain.model.RetrievedChunk

object CitationValidator {

    private val BRACKET_CITATION = Regex("\\[([^\\]]{2,120})]")

    fun buildCitationsFromRetrieved(
        answerText: String,
        retrieved: List<RetrievedChunk>
    ): List<Citation> {
        if (answerText.trim().equals(PromptBuilder.UNSUPPORTED_RESPONSE, ignoreCase = true)) {
            return emptyList()
        }

        val citedLabels = BRACKET_CITATION.findAll(answerText)
            .map { it.groupValues[1].trim().lowercase() }
            .toList()

        // Prefer chunks explicitly cited in the generated answer; otherwise keep top grounded sources
        val matched = retrieved.filter { item ->
            val docLower = item.chunk.documentName.lowercase()
            val fullLabel = item.chunk.formatCitationLabel().lowercase()
            citedLabels.any { cited ->
                cited == fullLabel || cited.contains(docLower) || (item.chunk.pageNumber != null && cited.contains("p. ${item.chunk.pageNumber}") && cited.contains(docLower))
            }
        }

        val selected = if (matched.isNotEmpty()) matched else retrieved.take(2)
        return selected.map { item ->
            val c = item.chunk
            Citation(
                documentName = c.documentName,
                documentType = c.documentType,
                pageNumber = c.pageNumber,
                chunkIndex = c.chunkIndex,
                excerpt = c.content.take(220).trim(),
                score = item.score
            )
        }
    }

    fun isUnsupportedAnswer(text: String): Boolean {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return true
        return cleaned.contains(PromptBuilder.UNSUPPORTED_RESPONSE, ignoreCase = true) ||
            cleaned.contains("couldn't find this information in the department documents", ignoreCase = true) ||
            cleaned.contains("not mentioned in the provided", ignoreCase = true) ||
            cleaned.contains("not found in the provided", ignoreCase = true)
    }
}
