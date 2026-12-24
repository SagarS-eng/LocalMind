package com.localmind.departmentai.domain.admin

import android.content.ContentValues
import com.localmind.departmentai.data.db.LocalMindDatabase
import com.localmind.departmentai.domain.retrieval.QueryTokenizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class AdminNotice(
    val id: Long = 0L,
    val title: String,
    val body: String,
    val category: String = "GENERAL",
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class VerifiedQa(
    val id: Long = 0L,
    val question: String,
    val keywords: String,
    val answer: String,
    val sourceLabel: String? = null,
    val hitCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

data class QueryLogEntry(
    val id: Long,
    val query: String,
    val route: String,
    val latencyMs: Long,
    val createdAt: Long
)

data class AdminAnalytics(
    val totalQueries: Int = 0,
    val verifiedHits: Int = 0,
    val ragHits: Int = 0,
    val localAiHits: Int = 0,
    val unsupportedCount: Int = 0,
    val avgLatencyMs: Long = 0L,
    val recentLogs: List<QueryLogEntry> = emptyList()
)

/**
 * Pure matching logic shared between AdminRepository and unit tests.
 */
object VerifiedQaMatcher {
    fun findBestMatch(query: String, items: List<VerifiedQa>): VerifiedQa? {
        val qNorm = query.trim().lowercase()
        if (qNorm.isBlank() || items.isEmpty()) return null
        val qTokens = QueryTokenizer.tokenize(query).toSet()

        var best: VerifiedQa? = null
        var bestScore = 0.0

        for (item in items) {
            val itemQNorm = item.question.trim().lowercase()
            if (itemQNorm == qNorm) return item

            val itemTokens = (
                QueryTokenizer.tokenize(item.question) +
                    item.keywords.split(",").map { it.trim().lowercase() }.filter { it.length >= 2 }
                ).toSet()
            if (itemTokens.isEmpty() || qTokens.isEmpty()) continue

            val overlap = qTokens.intersect(itemTokens).size.toDouble()
            val recall = overlap / qTokens.size.toDouble()
            val precision = overlap / itemTokens.size.toDouble()
            val score = (recall * 0.65) + (precision * 0.35)

            if (score >= 0.58 && score > bestScore) {
                bestScore = score
                best = item
            }
        }
        return best
    }
}

class AdminRepository(private val database: LocalMindDatabase) {

    private val _notices = MutableStateFlow<List<AdminNotice>>(emptyList())
    val notices: StateFlow<List<AdminNotice>> = _notices.asStateFlow()

    private val _verifiedQas = MutableStateFlow<List<VerifiedQa>>(emptyList())
    val verifiedQas: StateFlow<List<VerifiedQa>> = _verifiedQas.asStateFlow()

    private val _analytics = MutableStateFlow(AdminAnalytics())
    val analytics: StateFlow<AdminAnalytics> = _analytics.asStateFlow()

    suspend fun refreshAll() = withContext(Dispatchers.IO) {
        _notices.value = loadNotices()
        _verifiedQas.value = loadVerifiedQas()
        _analytics.value = loadAnalytics()
    }

    // --- Notices (Admin publishes -> Live on User Chat) ---
    suspend fun addNotice(title: String, body: String, category: String, isPinned: Boolean): Long =
        withContext(Dispatchers.IO) {
            val values = ContentValues().apply {
                put("title", title.trim())
                put("body", body.trim())
                put("category", category.uppercase().ifBlank { "GENERAL" })
                put("is_pinned", if (isPinned) 1 else 0)
                put("created_at", System.currentTimeMillis())
            }
            val id = database.writableDatabase.insertOrThrow("admin_notices", null, values)
            _notices.value = loadNotices()
            id
        }

    suspend fun togglePinNotice(notice: AdminNotice) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("is_pinned", if (notice.isPinned) 0 else 1)
        }
        database.writableDatabase.update("admin_notices", values, "id = ?", arrayOf(notice.id.toString()))
        _notices.value = loadNotices()
    }

    suspend fun deleteNotice(id: Long) = withContext(Dispatchers.IO) {
        database.writableDatabase.delete("admin_notices", "id = ?", arrayOf(id.toString()))
        _notices.value = loadNotices()
    }

    // --- Verified Q&A (Admin overrides -> 0 ms priority in User Chat) ---
    suspend fun addVerifiedQa(
        question: String,
        keywords: String,
        answer: String,
        sourceLabel: String?
    ): Long = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("question", question.trim())
            put("keywords", keywords.trim())
            put("answer", answer.trim())
            if (!sourceLabel.isNullOrBlank()) put("source_label", sourceLabel.trim()) else putNull("source_label")
            put("hit_count", 0)
            put("updated_at", System.currentTimeMillis())
        }
        val id = database.writableDatabase.insertOrThrow("verified_qa", null, values)
        _verifiedQas.value = loadVerifiedQas()
        id
    }

    suspend fun deleteVerifiedQa(id: Long) = withContext(Dispatchers.IO) {
        database.writableDatabase.delete("verified_qa", "id = ?", arrayOf(id.toString()))
        _verifiedQas.value = loadVerifiedQas()
    }

    suspend fun replaceSyncedContent(
        notices: List<AdminNotice>,
        verifiedQas: List<VerifiedQa>
    ) = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            db.delete("admin_notices", null, null)
            notices.forEach { n ->
                val values = ContentValues().apply {
                    put("title", n.title.trim())
                    put("body", n.body.trim())
                    put("category", n.category.uppercase().ifBlank { "GENERAL" })
                    put("is_pinned", if (n.isPinned) 1 else 0)
                    put("created_at", n.createdAt)
                }
                db.insertOrThrow("admin_notices", null, values)
            }
            db.delete("verified_qa", null, null)
            verifiedQas.forEach { q ->
                val values = ContentValues().apply {
                    put("question", q.question.trim())
                    put("keywords", q.keywords.trim())
                    put("answer", q.answer.trim())
                    if (!q.sourceLabel.isNullOrBlank()) put("source_label", q.sourceLabel.trim()) else putNull("source_label")
                    put("hit_count", 0)
                    put("updated_at", q.updatedAt)
                }
                db.insertOrThrow("verified_qa", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        _notices.value = loadNotices()
        _verifiedQas.value = loadVerifiedQas()
    }

    suspend fun findVerifiedMatch(query: String): VerifiedQa? = withContext(Dispatchers.IO) {
        val list = _verifiedQas.value.ifEmpty { loadVerifiedQas() }
        val match = VerifiedQaMatcher.findBestMatch(query, list)
        if (match != null) {
            database.writableDatabase.execSQL(
                "UPDATE verified_qa SET hit_count = hit_count + 1 WHERE id = ?",
                arrayOf(match.id.toString())
            )
            _verifiedQas.value = loadVerifiedQas()
        }
        match
    }

    // --- Real Query Analytics ---
    suspend fun logQuery(query: String, route: String, latencyMs: Long) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("query", query.trim().take(200))
            put("route", route)
            put("latency_ms", latencyMs.coerceAtLeast(0L))
            put("created_at", System.currentTimeMillis())
        }
        database.writableDatabase.insert("query_logs", null, values)
        _analytics.value = loadAnalytics()
    }

    suspend fun clearAnalytics() = withContext(Dispatchers.IO) {
        database.writableDatabase.delete("query_logs", null, null)
        _analytics.value = loadAnalytics()
    }

    private fun loadNotices(): List<AdminNotice> {
        val list = mutableListOf<AdminNotice>()
        database.readableDatabase.rawQuery(
            "SELECT id, title, body, category, is_pinned, created_at FROM admin_notices ORDER BY is_pinned DESC, created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    AdminNotice(
                        id = c.getLong(0),
                        title = c.getString(1),
                        body = c.getString(2),
                        category = c.getString(3),
                        isPinned = c.getInt(4) == 1,
                        createdAt = c.getLong(5)
                    )
                )
            }
        }
        return list
    }

    private fun loadVerifiedQas(): List<VerifiedQa> {
        val list = mutableListOf<VerifiedQa>()
        database.readableDatabase.rawQuery(
            "SELECT id, question, keywords, answer, source_label, hit_count, updated_at FROM verified_qa ORDER BY hit_count DESC, updated_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    VerifiedQa(
                        id = c.getLong(0),
                        question = c.getString(1),
                        keywords = c.getString(2),
                        answer = c.getString(3),
                        sourceLabel = if (c.isNull(4)) null else c.getString(4),
                        hitCount = c.getInt(5),
                        updatedAt = c.getLong(6)
                    )
                )
            }
        }
        return list
    }

    private fun loadAnalytics(): AdminAnalytics {
        var total = 0
        var verified = 0
        var rag = 0
        var localAi = 0
        var unsupported = 0
        var avgLatency = 0L

        database.readableDatabase.rawQuery(
            """
            SELECT
                COUNT(*),
                SUM(CASE WHEN route = 'VERIFIED_ADMIN' THEN 1 ELSE 0 END),
                SUM(CASE WHEN route = 'DOCUMENT_RAG' THEN 1 ELSE 0 END),
                SUM(CASE WHEN route = 'LOCAL_AI' THEN 1 ELSE 0 END),
                SUM(CASE WHEN route = 'UNSUPPORTED' THEN 1 ELSE 0 END),
                AVG(latency_ms)
            FROM query_logs
            """.trimIndent(),
            null
        ).use { c ->
            if (c.moveToFirst()) {
                total = c.getInt(0)
                verified = c.getInt(1)
                rag = c.getInt(2)
                localAi = c.getInt(3)
                unsupported = c.getInt(4)
                avgLatency = c.getLong(5)
            }
        }

        val logs = mutableListOf<QueryLogEntry>()
        database.readableDatabase.rawQuery(
            "SELECT id, query, route, latency_ms, created_at FROM query_logs ORDER BY id DESC LIMIT 20",
            null
        ).use { c ->
            while (c.moveToNext()) {
                logs.add(
                    QueryLogEntry(
                        id = c.getLong(0),
                        query = c.getString(1),
                        route = c.getString(2),
                        latencyMs = c.getLong(3),
                        createdAt = c.getLong(4)
                    )
                )
            }
        }

        return AdminAnalytics(
            totalQueries = total,
            verifiedHits = verified,
            ragHits = rag,
            localAiHits = localAi,
            unsupportedCount = unsupported,
            avgLatencyMs = avgLatency,
            recentLogs = logs
        )
    }
}
