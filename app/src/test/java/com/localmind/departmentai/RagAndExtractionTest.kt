package com.localmind.departmentai

import com.localmind.departmentai.domain.chunking.PageAwareChunker
import com.localmind.departmentai.domain.extraction.TextExtractor
import com.localmind.departmentai.domain.model.DocumentChunk
import com.localmind.departmentai.domain.model.DocumentStatus
import com.localmind.departmentai.domain.model.DocumentType
import com.localmind.departmentai.domain.model.ExtractedPage
import com.localmind.departmentai.domain.model.RetrievedChunk
import com.localmind.departmentai.domain.rag.CitationValidator
import com.localmind.departmentai.domain.rag.ConflictDetector
import com.localmind.departmentai.domain.rag.PromptBuilder
import com.localmind.departmentai.domain.retrieval.QueryTokenizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class RagAndExtractionTest {

    @Test
    fun textExtractor_stripsBomAndDetectsEmpty() {
        val extractor = TextExtractor()
        val withBom = "\uFEFF# Leave Policy\n\nEmployees receive 15 days of annual leave."
        val res = extractor.extractFromStream(ByteArrayInputStream(withBom.toByteArray(Charsets.UTF_8)))
        assertEquals(DocumentStatus.READY, res.status)
        assertTrue(res.pages.first().text.startsWith("# Leave Policy"))
        assertFalse(res.pages.first().text.contains("\uFEFF"))

        val emptyRes = extractor.extractFromStream(ByteArrayInputStream("   \n  ".toByteArray(Charsets.UTF_8)))
        assertEquals(DocumentStatus.EMPTY, emptyRes.status)
    }

    @Test
    fun pageAwareChunker_preservesExactPdfPageNumbers() {
        val chunker = PageAwareChunker(targetChunkChars = 120, overlapChars = 20)
        val pages = listOf(
            ExtractedPage(pageNumber = 1, sectionLabel = "p. 1", text = "Page one discusses admission deadlines. ".repeat(5)),
            ExtractedPage(pageNumber = 2, sectionLabel = "p. 2", text = "Page two discusses scholarship eligibility and GPA requirements.")
        )
        val chunks = chunker.chunk(1L, "Handbook.pdf", DocumentType.PDF, pages)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.any { it.pageNumber == 1 })
        assertTrue(chunks.any { it.pageNumber == 2 })
        val p2 = chunks.first { it.pageNumber == 2 }
        assertEquals("Handbook.pdf, p. 2", p2.formatCitationLabel())
    }

    @Test
    fun queryTokenizer_removesStopWordsAndBuildsSafeFtsQuery() {
        val tokens = QueryTokenizer.tokenize("What is the exam attendance policy in our department?")
        assertFalse("what" in tokens)
        assertFalse("the" in tokens)
        assertTrue("exam" in tokens)
        assertTrue("attendance" in tokens)
        assertTrue("policy" in tokens)

        val fts = QueryTokenizer.toFtsQuery(tokens)
        assertTrue(fts.contains("\"exam\"*"))
        assertTrue(fts.contains(" OR "))
    }

    @Test
    fun conflictDetector_flagsNumericDisagreementAcrossDocuments() {
        val c1 = DocumentChunk(
            id = 1L, documentId = 10L, documentName = "Policy2024.pdf",
            documentType = DocumentType.PDF, chunkIndex = 0, pageNumber = 3,
            sectionLabel = "p. 3",
            content = "Students must submit leave applications at least 7 days before the exam date for approval.",
            tokenEstimate = 20
        )
        val c2 = DocumentChunk(
            id = 2L, documentId = 20L, documentName = "Policy2025.pdf",
            documentType = DocumentType.PDF, chunkIndex = 0, pageNumber = 5,
            sectionLabel = "p. 5",
            content = "Students must submit leave applications at least 14 days before the exam date for approval.",
            tokenEstimate = 20
        )
        val conflicts = ConflictDetector.detectConflicts(listOf(c1, c2))
        assertEquals(1, conflicts.size)
        assertTrue(conflicts.first().reason.contains("days"))
    }

    @Test
    fun promptBuilder_and_citationValidator_enforceStrictRules() {
        val chunk = DocumentChunk(
            id = 1L, documentId = 1L, documentName = "Circular.pdf",
            documentType = DocumentType.PDF, chunkIndex = 0, pageNumber = 2,
            sectionLabel = "p. 2",
            content = "Lab hours are 9:00 AM to 5:00 PM Monday through Friday.",
            tokenEstimate = 15
        )
        val retrieved = listOf(RetrievedChunk(chunk = chunk, score = 1.2, matchedTerms = setOf("lab", "hours")))
        val prompt = PromptBuilder.buildChatMlPrompt("CS Dept", "What are lab hours?", retrieved, emptyList())
        assertTrue(prompt.contains("<|im_start|>system"))
        assertTrue(prompt.contains(PromptBuilder.UNSUPPORTED_RESPONSE))
        assertTrue(prompt.contains("[Circular.pdf, p. 2]"))

        val citations = CitationValidator.buildCitationsFromRetrieved(
            "Lab hours are 9:00 AM to 5:00 PM [Circular.pdf, p. 2].",
            retrieved
        )
        assertEquals(1, citations.size)
        assertEquals("[Circular.pdf, p. 2]", citations.first().displayTag())

        assertTrue(CitationValidator.isUnsupportedAnswer(PromptBuilder.UNSUPPORTED_RESPONSE))
        assertTrue(CitationValidator.buildCitationsFromRetrieved(PromptBuilder.UNSUPPORTED_RESPONSE, retrieved).isEmpty())
    }
}
