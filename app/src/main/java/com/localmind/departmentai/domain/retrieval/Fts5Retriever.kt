package com.localmind.departmentai.domain.retrieval

import com.localmind.departmentai.data.db.LocalMindDatabase
import com.localmind.departmentai.domain.dsa.InMemoryInvertedIndex
import com.localmind.departmentai.domain.dsa.LruQueryCache
import com.localmind.departmentai.domain.dsa.TopKHeap
import com.localmind.departmentai.domain.model.DocumentChunk
import com.localmind.departmentai.domain.model.DocumentType
import com.localmind.departmentai.domain.model.RetrievedChunk

/**
 * High-speed hybrid local retriever combining:
 * 1. O(1) [LruQueryCache] for instant repeated queries
 * 2. [InMemoryInvertedIndex] with BM25 + [PrefixTrie] expansion + [TopKHeap] O(N log K) ranking
 * 3. SQLite FTS5/FTS4/LIKE fallback backed by durable local storage
 */
class Fts5Retriever(private val database: LocalMindDatabase) {

    private val queryCache = LruQueryCache<String, List<RetrievedChunk>>(maxEntries = 64)
    private val invertedIndex = InMemoryInvertedIndex()

    @Volatile
    private var indexDirty = true

    fun invalidateIndex() {
        indexDirty = true
        queryCache.clear()
    }

    fun retrieve(query: String, topK: Int = 4): List<RetrievedChunk> {
        val normalizedKey = "${query.trim().lowercase()}::$topK"
        queryCache.get(normalizedKey)?.let { cached ->
            return cached
        }

        ensureIndexHydrated()

        val fastResults = if (!invertedIndex.isEmpty()) {
            invertedIndex.search(query, topK)
        } else {
            emptyList()
        }

        val finalResults = if (fastResults.isNotEmpty()) {
            fastResults
        } else {
            retrieveFromSqlite(query, topK)
        }

        queryCache.put(normalizedKey, finalResults)
        return finalResults
    }

    @Synchronized
    private fun ensureIndexHydrated() {
        if (!indexDirty) return
        val allChunks = mutableListOf<DocumentChunk>()
        database.readableDatabase.rawQuery(
            """
            SELECT id, document_id, document_name, document_type, chunk_index, page_number, section_label, content, token_estimate
            FROM chunks
            ORDER BY id ASC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                allChunks.add(readChunk(cursor))
            }
        }
        invertedIndex.rebuild(allChunks)
        indexDirty = false
    }

    private fun retrieveFromSqlite(query: String, topK: Int): List<RetrievedChunk> {
        val tokens = QueryTokenizer.tokenize(query)
        if (tokens.isEmpty()) return emptyList()

        val db = database.readableDatabase
        val candidateIdsWithScore: List<Pair<Long, Double>> = when (database.searchMode) {
            LocalMindDatabase.SearchMode.FTS5 -> queryFts5(db, tokens, topK * 3)
            LocalMindDatabase.SearchMode.FTS4 -> queryFts4(db, tokens, topK * 3)
            LocalMindDatabase.SearchMode.LIKE_FALLBACK -> emptyList()
        }

        val candidates: List<Pair<DocumentChunk, Double>> = if (candidateIdsWithScore.isNotEmpty()) {
            val scoreMap = candidateIdsWithScore.toMap()
            fetchChunksByIds(db, candidateIdsWithScore.map { it.first })
                .map { chunk -> chunk to (scoreMap[chunk.id] ?: 0.0) }
        } else {
            fetchFallbackCandidates(db, tokens, topK * 4)
        }

        if (candidates.isEmpty()) return emptyList()

        val lowerQuery = query.trim().lowercase()
        val scored = candidates.mapNotNull { (chunk, bm25Raw) ->
            val lowered = chunk.content.lowercase()
            val matched = tokens.filter { token -> lowered.contains(token) }.toSet()
            if (matched.isEmpty()) return@mapNotNull null
            val coverage = matched.size.toDouble() / tokens.size.toDouble()
            val lexicalBoost = if (bm25Raw < 0.0) (-bm25Raw).coerceAtMost(20.0) * 0.1 else bm25Raw * 0.1
            val exactPhraseBonus = if (lowerQuery.length > 8 && lowered.contains(lowerQuery)) 0.5 else 0.0
            RetrievedChunk(chunk = chunk, score = coverage + (lexicalBoost * 0.35) + exactPhraseBonus, matchedTerms = matched)
        }

        return TopKHeap.selectTopK(scored, topK) { it.score }
    }

    private fun queryFts5(
        db: android.database.sqlite.SQLiteDatabase,
        tokens: List<String>,
        limit: Int
    ): List<Pair<Long, Double>> {
        val ftsQuery = QueryTokenizer.toFtsQuery(tokens)
        if (ftsQuery.isBlank()) return emptyList()
        return try {
            val results = mutableListOf<Pair<Long, Double>>()
            db.rawQuery(
                """
                SELECT CAST(chunk_id AS INTEGER), bm25(chunks_fts) AS rank
                FROM chunks_fts
                WHERE chunks_fts MATCH ?
                ORDER BY rank ASC
                LIMIT ?
                """.trimIndent(),
                arrayOf(ftsQuery, limit.toString())
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    results.add(cursor.getLong(0) to cursor.getDouble(1))
                }
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun queryFts4(
        db: android.database.sqlite.SQLiteDatabase,
        tokens: List<String>,
        limit: Int
    ): List<Pair<Long, Double>> {
        val ftsQuery = QueryTokenizer.toFtsQuery(tokens)
        if (ftsQuery.isBlank()) return emptyList()
        return try {
            val results = mutableListOf<Pair<Long, Double>>()
            db.rawQuery(
                """
                SELECT CAST(chunk_id AS INTEGER), 1.0
                FROM chunks_fts4
                WHERE chunks_fts4 MATCH ?
                LIMIT ?
                """.trimIndent(),
                arrayOf(ftsQuery, limit.toString())
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    results.add(cursor.getLong(0) to cursor.getDouble(1))
                }
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchFallbackCandidates(
        db: android.database.sqlite.SQLiteDatabase,
        tokens: List<String>,
        limit: Int
    ): List<Pair<DocumentChunk, Double>> {
        val clauses = tokens.take(6).joinToString(" OR ") { "LOWER(content) LIKE ?" }
        val args = tokens.take(6).map { "%$it%" }.toTypedArray()
        val sql = """
            SELECT id, document_id, document_name, document_type, chunk_index, page_number, section_label, content, token_estimate
            FROM chunks
            WHERE $clauses
            LIMIT $limit
        """.trimIndent()

        val list = mutableListOf<Pair<DocumentChunk, Double>>()
        db.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                val chunk = readChunk(cursor)
                val lowered = chunk.content.lowercase()
                val hitCount = tokens.count { lowered.contains(it) }.toDouble()
                list.add(chunk to hitCount)
            }
        }
        return list
    }

    private fun fetchChunksByIds(
        db: android.database.sqlite.SQLiteDatabase,
        ids: List<Long>
    ): List<DocumentChunk> {
        if (ids.isEmpty()) return emptyList()
        val placeholders = ids.joinToString(",") { "?" }
        val args = ids.map { it.toString() }.toTypedArray()
        val list = mutableListOf<DocumentChunk>()
        db.rawQuery(
            """
            SELECT id, document_id, document_name, document_type, chunk_index, page_number, section_label, content, token_estimate
            FROM chunks
            WHERE id IN ($placeholders)
            """.trimIndent(),
            args
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(readChunk(cursor))
            }
        }
        return list
    }

    private fun readChunk(cursor: android.database.Cursor): DocumentChunk {
        val typeName = cursor.getString(3)
        val docType = runCatching { DocumentType.valueOf(typeName) }.getOrDefault(DocumentType.TXT)
        val pageNum = if (cursor.isNull(5)) null else cursor.getInt(5)
        val sectionLabel = if (cursor.isNull(6)) null else cursor.getString(6)
        return DocumentChunk(
            id = cursor.getLong(0),
            documentId = cursor.getLong(1),
            documentName = cursor.getString(2),
            documentType = docType,
            chunkIndex = cursor.getInt(4),
            pageNumber = pageNum,
            sectionLabel = sectionLabel,
            content = cursor.getString(7),
            tokenEstimate = cursor.getInt(8)
        )
    }
}
