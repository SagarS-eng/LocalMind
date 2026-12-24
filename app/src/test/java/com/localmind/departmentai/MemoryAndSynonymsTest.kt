package com.localmind.departmentai

import com.localmind.departmentai.domain.model.ChatMessage
import com.localmind.departmentai.domain.model.MessageRole
import com.localmind.departmentai.domain.rag.PromptBuilder
import com.localmind.departmentai.domain.retrieval.QueryTokenizer
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryAndSynonymsTest {

    @Test
    fun queryTokenizer_expandsDepartmentSynonymsLocally() {
        val expanded = QueryTokenizer.expandWithSynonyms(listOf("leave", "exam"))
        assertTrue("leave" in expanded)
        assertTrue("absence" in expanded || "vacation" in expanded)
        assertTrue("exam" in expanded)
        assertTrue("examination" in expanded || "test" in expanded)
    }

    @Test
    fun promptBuilder_includesRecentMultiTurnHistory() {
        val history = listOf(
            ChatMessage(id = 1L, conversationId = 1L, role = MessageRole.USER, content = "What is Newton's second law?"),
            ChatMessage(id = 2L, conversationId = 1L, role = MessageRole.ASSISTANT, content = "Force equals mass times acceleration (F = ma).")
        )
        val prompt = PromptBuilder.buildGeneralLocalPrompt("Give one example of that formula.", history)
        assertTrue(prompt.contains("What is Newton's second law?"))
        assertTrue(prompt.contains("Force equals mass times acceleration"))
        assertTrue(prompt.contains("Give one example of that formula."))
    }
}
