package com.localmind.departmentai.domain.dsa

import com.localmind.departmentai.domain.model.DocumentChunk
import com.localmind.departmentai.domain.model.RetrievedChunk
import com.localmind.departmentai.domain.retrieval.QueryTokenizer
import kotlin.math.ln

/**
 * In-memory BM25 inverted index paired with a [PrefixTrie] for vocabulary expansion
 * and a [TopKHeap] for O(N log K) ranking. Eliminates repeated disk scans during chat.
 */
class InMemoryInvertedIndex(
    private val k1: Double = 1.5,
    private val b: Double = 0.75
) {
    private data class Posting(val docIdx: Int, val termFreq: Int)

    private var chunks: List<DocumentChunk> = emptyList()
    private var docLengths: IntArray = IntArray(0)
    private var avgDocLength: Double = 1.0
    private val postings: HashMap<String, MutableList<Posting>> = HashMap()
    private val trie = PrefixTrie()

    @Synchronized
    fun rebuild(allChunks: List<DocumentChunk>) {
        chunks = allChunks
        docLengths = IntArray(allChunks.size)
        postings.clear()
        trie.clear()

        if (allChunks.isEmpty()) {
            avgDocLength = 1.0
            return
        }

        var totalTokens = 0L
        for (docIdx in allChunks.indices) {
            val content = allChunks[docIdx].content
            val tokens = tokenizeRaw(content)
            docLengths[docIdx] = tokens.size
            totalTokens += tokens.size

            val tfMap = HashMap<String, Int>()
            for (token in tokens) {
                tfMap[token] = (tfMap[token] ?: 0) + 1
            }

            for ((term, tf) in tfMap) {
                postings.getOrPut(term) { ArrayList() }.add(Posting(docIdx, tf))
                trie.insert(term)
            }
        }

        avgDocLength = (totalTokens.toDouble() / allChunks.size.toDouble()).coerceAtLeast(1.0)
    }

    @Synchronized
    fun isEmpty(): Boolean = chunks.isEmpty()

    @Synchronized
    fun search(query: String, topK: Int = 4): List<RetrievedChunk> {
        if (chunks.isEmpty() || topK <= 0) return emptyList()
        val queryTokens = QueryTokenizer.tokenize(query)
        if (queryTokens.isEmpty()) return emptyList()

        // Expand query tokens via offline synonyms + Trie prefix matching
        val expandedWeights = LinkedHashMap<String, Double>()
        for (qt in queryTokens) {
            expandedWeights[qt] = 1.0
            for (syn in QueryTokenizer.expandWithSynonyms(listOf(qt), maxPerToken = 2)) {
                if (syn != qt && !expandedWeights.containsKey(syn)) {
                    expandedWeights[syn] = 0.55
                }
            }
            if (qt.length >= 4) {
                for (match in trie.findWithPrefix(qt, limit = 3)) {
                    if (match != qt && !expandedWeights.containsKey(match)) {
                        expandedWeights[match] = 0.65
                    }
                }
            }
        }

        val numDocs = chunks.size.toDouble()
        val scoreMap = HashMap<Int, Double>()
        val matchedMap = HashMap<Int, MutableSet<String>>()

        for ((term, weight) in expandedWeights) {
            val list = postings[term] ?: continue
            val df = list.size.toDouble()
            val idf = ln(1.0 + (numDocs - df + 0.5) / (df + 0.5))

            for (posting in list) {
                val dl = docLengths[posting.docIdx].toDouble()
                val tf = posting.termFreq.toDouble()
                val denom = tf + k1 * (1.0 - b + b * (dl / avgDocLength))
                val bm25 = idf * ((tf * (k1 + 1.0)) / denom) * weight
                scoreMap[posting.docIdx] = (scoreMap[posting.docIdx] ?: 0.0) + bm25
                matchedMap.getOrPut(posting.docIdx) { HashSet() }.add(term)
            }
        }

        if (scoreMap.isEmpty()) return emptyList()

        val lowerQuery = query.trim().lowercase()
        val candidates = scoreMap.entries.map { (idx, rawScore) ->
            val chunk = chunks[idx]
            val matched = matchedMap[idx].orEmpty()
            val coverage = matched.size.toDouble() / queryTokens.size.toDouble()
            val exactBonus = if (lowerQuery.length > 8 && chunk.content.lowercase().contains(lowerQuery)) 0.6 else 0.0
            RetrievedChunk(
                chunk = chunk,
                score = (rawScore * 0.25) + coverage + exactBonus,
                matchedTerms = matched
            )
        }

        return TopKHeap.selectTopK(candidates, topK) { it.score }
    }

    private fun tokenizeRaw(text: String): List<String> {
        return text.lowercase()
            .replace(Regex("[^a-z0-9\\s_-]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim('-', '_') }
            .filter { it.length >= 2 }
    }
}
