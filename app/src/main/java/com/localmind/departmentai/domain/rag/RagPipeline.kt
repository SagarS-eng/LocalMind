package com.localmind.departmentai.domain.rag

import com.localmind.departmentai.domain.admin.AdminRepository
import com.localmind.departmentai.domain.inference.InferenceEngine
import com.localmind.departmentai.domain.model.AppSettings
import com.localmind.departmentai.domain.model.Citation
import com.localmind.departmentai.domain.model.ConflictPair
import com.localmind.departmentai.domain.model.RetrievedChunk
import com.localmind.departmentai.domain.retrieval.Fts5Retriever

data class RagAnswerResult(
    val text: String,
    val citations: List<Citation>,
    val hasConflict: Boolean,
    val isUnsupported: Boolean,
    val isGeneralLocalAnswer: Boolean = false,
    val isAdminVerified: Boolean = false
)

class RagPipeline(
    private val retriever: Fts5Retriever,
    private val inferenceEngine: InferenceEngine
) {

    suspend fun answer(
        question: String,
        settings: AppSettings,
        history: List<com.localmind.departmentai.domain.model.ChatMessage> = emptyList(),
        adminRepository: AdminRepository? = null,
        allowGeneralAiFallback: Boolean = true,
        onPartialToken: (String) -> Unit
    ): RagAnswerResult {
        val startedAt = System.currentTimeMillis()

        // Priority 0: Admin-verified golden Q&A override (0 ms, zero hallucination)
        val verifiedMatch = adminRepository?.findVerifiedMatch(question)
        if (verifiedMatch != null) {
            onPartialToken(verifiedMatch.answer)
            val citations = if (!verifiedMatch.sourceLabel.isNullOrBlank()) {
                val inferredType = com.localmind.departmentai.domain.model.DocumentType.fromFileName(verifiedMatch.sourceLabel)
                    ?: com.localmind.departmentai.domain.model.DocumentType.TXT
                listOf(
                    Citation(
                        documentName = verifiedMatch.sourceLabel,
                        documentType = inferredType,
                        pageNumber = null,
                        chunkIndex = 0,
                        excerpt = verifiedMatch.answer.take(200)
                    )
                )
            } else {
                emptyList()
            }
            adminRepository.logQuery(
                query = question,
                route = "VERIFIED_ADMIN",
                latencyMs = System.currentTimeMillis() - startedAt
            )
            return RagAnswerResult(
                text = verifiedMatch.answer,
                citations = citations,
                hasConflict = false,
                isUnsupported = false,
                isGeneralLocalAnswer = false,
                isAdminVerified = true
            )
        }

        val retrieved = retriever.retrieve(question, topK = settings.topKChunks)
        val hasEvidence = hasSufficientEvidence(retrieved)

        // Case 1: Question not found in documents -> respect Admin general AI fallback policy
        if (!hasEvidence) {
            if (allowGeneralAiFallback && inferenceEngine.isModelLoaded()) {
                val res = answerWithLocalModel(question, settings, history, onPartialToken)
                adminRepository?.logQuery(
                    query = question,
                    route = "LOCAL_AI",
                    latencyMs = System.currentTimeMillis() - startedAt
                )
                return res
            }
            val msg = if (!allowGeneralAiFallback) {
                PromptBuilder.UNSUPPORTED_RESPONSE
            } else {
                "This wasn't found in your imported documents. Download and load a local AI model in Settings (or tap the banner above) to answer general questions offline."
            }
            onPartialToken(msg)
            adminRepository?.logQuery(
                query = question,
                route = "UNSUPPORTED",
                latencyMs = System.currentTimeMillis() - startedAt
            )
            return RagAnswerResult(
                text = msg,
                citations = emptyList(),
                hasConflict = false,
                isUnsupported = true,
                isGeneralLocalAnswer = false
            )
        }

        // Case 2: Relevant document evidence found -> grounded RAG with citations + memory
        val conflicts = ConflictDetector.detectConflicts(retrieved.map { it.chunk })
        val prompt = PromptBuilder.buildChatMlPrompt(
            departmentName = settings.departmentName,
            question = question,
            retrieved = retrieved,
            conflicts = conflicts,
            history = history
        )

        val responseText: String
        if (inferenceEngine.isModelLoaded()) {
            val raw = generateThrottled(prompt, settings, onPartialToken)
            responseText = raw.trim()
        } else {
            responseText = buildExtractiveFallbackAnswer(retrieved, conflicts)
            onPartialToken(responseText)
        }

        if (CitationValidator.isUnsupportedAnswer(responseText)) {
            if (allowGeneralAiFallback && inferenceEngine.isModelLoaded()) {
                val res = answerWithLocalModel(question, settings, history, onPartialToken)
                adminRepository?.logQuery(
                    query = question,
                    route = "LOCAL_AI",
                    latencyMs = System.currentTimeMillis() - startedAt
                )
                return res
            }
            adminRepository?.logQuery(
                query = question,
                route = "UNSUPPORTED",
                latencyMs = System.currentTimeMillis() - startedAt
            )
            return RagAnswerResult(
                text = PromptBuilder.UNSUPPORTED_RESPONSE,
                citations = emptyList(),
                hasConflict = false,
                isUnsupported = true
            )
        }

        val citations = CitationValidator.buildCitationsFromRetrieved(responseText, retrieved)
        adminRepository?.logQuery(
            query = question,
            route = "DOCUMENT_RAG",
            latencyMs = System.currentTimeMillis() - startedAt
        )
        return RagAnswerResult(
            text = responseText,
            citations = citations,
            hasConflict = conflicts.isNotEmpty(),
            isUnsupported = false,
            isGeneralLocalAnswer = false
        )
    }

    private suspend fun answerWithLocalModel(
        question: String,
        settings: AppSettings,
        history: List<com.localmind.departmentai.domain.model.ChatMessage>,
        onPartialToken: (String) -> Unit
    ): RagAnswerResult {
        val generalPrompt = PromptBuilder.buildGeneralLocalPrompt(question, history)
        val raw = generateThrottled(generalPrompt, settings, onPartialToken)
        val finalAnswer = raw.trim().ifBlank { PromptBuilder.UNSUPPORTED_RESPONSE }
        return RagAnswerResult(
            text = finalAnswer,
            citations = emptyList(),
            hasConflict = false,
            isUnsupported = false,
            isGeneralLocalAnswer = true
        )
    }

    /**
     * Buffers streaming tokens for ~40ms to minimize Jetpack Compose recompositions
     * and keep scrolling/UI silky-smooth during fast CPU generation.
     */
    private suspend fun generateThrottled(
        prompt: String,
        settings: AppSettings,
        onPartialToken: (String) -> Unit
    ): String {
        val sb = StringBuilder()
        var lastEmitMs = 0L
        val raw = inferenceEngine.generate(
            prompt = prompt,
            maxTokens = settings.maxTokens,
            temperature = settings.temperature,
            topP = 0.9f,
            repeatPenalty = 1.1f,
            onToken = { token ->
                sb.append(token)
                val now = System.currentTimeMillis()
                if (now - lastEmitMs >= 40L) {
                    lastEmitMs = now
                    onPartialToken(sb.toString())
                }
            }
        )
        val final = raw.trim().ifBlank { sb.toString().trim() }
        onPartialToken(final)
        return final
    }

    private fun hasSufficientEvidence(retrieved: List<RetrievedChunk>): Boolean {
        if (retrieved.isEmpty()) return false
        val best = retrieved.first()
        return best.matchedTerms.isNotEmpty() && best.score >= MIN_EVIDENCE_SCORE
    }

    private fun buildExtractiveFallbackAnswer(
        retrieved: List<RetrievedChunk>,
        conflicts: List<ConflictPair>
    ): String {
        return buildString {
            appendLine("Directly stated from your documents (download a model in Settings for AI synthesis):")
            appendLine()
            retrieved.take(3).forEach { item ->
                val tag = "[${item.chunk.formatCitationLabel()}]"
                val snippet = item.chunk.content.trim().take(320).let {
                    if (item.chunk.content.length > 320) "$it…" else it
                }
                appendLine("• $snippet $tag")
                appendLine()
            }
            if (conflicts.isNotEmpty()) {
                appendLine("Possible conflict detected:")
                conflicts.forEach { c ->
                    appendLine("• [${c.first.formatCitationLabel()}] vs [${c.second.formatCitationLabel()}]: ${c.reason}")
                }
            }
        }.trim()
    }

    companion object {
        const val MIN_EVIDENCE_SCORE = 0.25
    }
}
