package com.localmind.departmentai.domain.rag

import com.localmind.departmentai.domain.model.ChatMessage
import com.localmind.departmentai.domain.model.ConflictPair
import com.localmind.departmentai.domain.model.MessageRole
import com.localmind.departmentai.domain.model.RetrievedChunk

object PromptBuilder {

    const val UNSUPPORTED_RESPONSE =
        "I couldn't find this information in the department documents provided."

    private const val MAX_HISTORY_MESSAGES = 6
    private const val MAX_HISTORY_CHARS = 1200

    fun buildChatMlPrompt(
        departmentName: String,
        question: String,
        retrieved: List<RetrievedChunk>,
        conflicts: List<ConflictPair>,
        history: List<ChatMessage> = emptyList()
    ): String {
        val systemPrompt = buildString {
            appendLine("You are LocalMind, a fast on-device assistant for \"$departmentName\".")
            appendLine("RULES:")
            appendLine("1. Answer clearly and concisely using the EXCERPTS provided below.")
            appendLine("2. If the excerpts do not contain enough evidence to answer, reply with EXACTLY:")
            appendLine("   $UNSUPPORTED_RESPONSE")
            appendLine("3. Cite factual claims using the exact bracket tag shown for each excerpt (e.g., [Policy.pdf, p. 3] or [Handbook.docx, Chunk 2]).")
            appendLine("4. Never fabricate document names, quotes, or page numbers.")
            if (conflicts.isNotEmpty()) {
                appendLine("5. POSSIBLE CONFLICT DETECTED between sources. Mention both sources clearly.")
            }
        }.trim()

        val contextBlock = buildString {
            appendLine("EXCERPTS:")
            retrieved.forEachIndexed { idx, item ->
                val chunk = item.chunk
                val tag = "[${chunk.formatCitationLabel()}]"
                appendLine("--- Source ${idx + 1} $tag ---")
                appendLine(chunk.content.trim())
                appendLine()
            }
            if (conflicts.isNotEmpty()) {
                appendLine("CONFLICT HINTS:")
                conflicts.forEach { c ->
                    appendLine("- [${c.first.formatCitationLabel()}] vs [${c.second.formatCitationLabel()}]: ${c.reason}")
                }
            }
        }.trim()

        return buildString {
            append("<|im_start|>system\n")
            append(systemPrompt)
            append("<|im_end|>\n")
            append(formatHistoryTurns(history))
            append("<|im_start|>user\n")
            append(contextBlock)
            append("\n\nQuestion: ")
            append(question.trim())
            append("<|im_end|>\n")
            append("<|im_start|>assistant\n")
        }
    }

    /**
     * Used when the user's question is not covered by imported department documents.
     * Answers strictly locally using the on-device GGUF model with multi-turn memory.
     */
    fun buildGeneralLocalPrompt(
        question: String,
        history: List<ChatMessage> = emptyList()
    ): String {
        val systemPrompt =
            "You are LocalMind, a helpful offline AI assistant running locally on the user's device. Structure answers clearly with ## Topic headings, ### Subtopic headings, short paragraphs, and bullet points for easy reading. Format mathematical formulas cleanly using $$...$$ for display equations and $...$ for inline expressions."

        return buildString {
            append("<|im_start|>system\n")
            append(systemPrompt)
            append("<|im_end|>\n")
            append(formatHistoryTurns(history))
            append("<|im_start|>user\n")
            append(question.trim())
            append("<|im_end|>\n")
            append("<|im_start|>assistant\n")
        }
    }

    private fun formatHistoryTurns(history: List<ChatMessage>): String {
        if (history.isEmpty()) return ""
        val trimmed = history
            .filter { !it.isStreaming && it.content.isNotBlank() && !it.isUnsupported }
            .takeLast(MAX_HISTORY_MESSAGES)

        var usedChars = 0
        val selected = mutableListOf<ChatMessage>()
        for (msg in trimmed.asReversed()) {
            val snippetLen = msg.content.length.coerceAtMost(360)
            if (usedChars + snippetLen > MAX_HISTORY_CHARS) break
            usedChars += snippetLen
            selected.add(msg)
        }
        selected.reverse()

        return buildString {
            for (msg in selected) {
                val role = if (msg.role == MessageRole.USER) "user" else "assistant"
                val content = msg.content.trim().take(360)
                append("<|im_start|>$role\n")
                append(content)
                append("<|im_end|>\n")
            }
        }
    }
}
