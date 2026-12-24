package com.localmind.departmentai

import com.localmind.departmentai.domain.dsa.InMemoryInvertedIndex
import com.localmind.departmentai.domain.dsa.LruQueryCache
import com.localmind.departmentai.domain.dsa.PrefixTrie
import com.localmind.departmentai.domain.dsa.TopKHeap
import com.localmind.departmentai.domain.model.DocumentChunk
import com.localmind.departmentai.domain.model.DocumentType
import com.localmind.departmentai.domain.rag.PromptBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DsaAndFallbackTest {

    @Test
    fun lruCache_evictsLeastRecentlyUsedEntry() {
        val cache = LruQueryCache<String, Int>(maxEntries = 2)
        cache.put("a", 1)
        cache.put("b", 2)
        assertEquals(1, cache.get("a")) // marks "a" as most recently used
        cache.put("c", 3) // should evict "b"
        assertNull(cache.get("b"))
        assertEquals(1, cache.get("a"))
        assertEquals(3, cache.get("c"))
    }

    @Test
    fun topKHeap_returnsHighestScoringItemsDescending() {
        val scores = listOf(0.2, 1.9, 0.7, 3.5, 1.1, 2.8, 0.1)
        val top3 = TopKHeap.selectTopK(scores, 3) { it }
        assertEquals(listOf(3.5, 2.8, 1.9), top3)
    }

    @Test
    fun prefixTrie_findsMatchingPrefixTerms() {
        val trie = PrefixTrie()
        trie.insert("attendance")
        trie.insert("attention")
        trie.insert("attire")
        trie.insert("exam")

        assertTrue(trie.contains("attendance"))
        assertFalse(trie.contains("attend"))

        val matches = trie.findWithPrefix("att", limit = 5)
        assertEquals(3, matches.size)
        assertTrue("attendance" in matches)
    }

    @Test
    fun invertedIndex_ranksRelevantChunkFirstWithTrieExpansion() {
        val chunks = listOf(
            DocumentChunk(
                id = 1L, documentId = 1L, documentName = "Sports.pdf",
                documentType = DocumentType.PDF, chunkIndex = 0, pageNumber = 1,
                sectionLabel = "p. 1",
                content = "Annual basketball tournament starts next Friday in the main arena.",
                tokenEstimate = 15
            ),
            DocumentChunk(
                id = 2L, documentId = 2L, documentName = "Academics.pdf",
                documentType = DocumentType.PDF, chunkIndex = 0, pageNumber = 4,
                sectionLabel = "p. 4",
                content = "Minimum attendance requirement for final examinations is 75 percent.",
                tokenEstimate = 15
            )
        )

        val index = InMemoryInvertedIndex()
        index.rebuild(chunks)
        val hits = index.search("attend final exam", topK = 2)
        assertTrue(hits.isNotEmpty())
        assertEquals("Academics.pdf", hits.first().chunk.documentName)
    }

    @Test
    fun generalLocalPrompt_formatsChatMlWithoutDocumentRestriction() {
        val prompt = PromptBuilder.buildGeneralLocalPrompt("Explain binary search in one sentence.")
        assertTrue(prompt.contains("<|im_start|>system"))
        assertTrue(prompt.contains("Explain binary search in one sentence."))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n"))
    }
}
