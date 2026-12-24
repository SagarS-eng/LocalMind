package com.localmind.departmentai.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log

class LocalMindDatabase(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    @Volatile
    var searchMode: SearchMode = SearchMode.LIKE_FALLBACK
        private set

    enum class SearchMode {
        FTS5,
        FTS4,
        LIKE_FALLBACK
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE documents (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                stored_path TEXT NOT NULL,
                type TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                sha256 TEXT NOT NULL UNIQUE,
                page_count INTEGER NOT NULL DEFAULT 0,
                chunk_count INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL,
                status_message TEXT,
                imported_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE chunks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                document_id INTEGER NOT NULL,
                document_name TEXT NOT NULL,
                document_type TEXT NOT NULL,
                chunk_index INTEGER NOT NULL,
                page_number INTEGER,
                section_label TEXT,
                content TEXT NOT NULL,
                token_estimate INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(document_id) REFERENCES documents(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX idx_chunks_document_id ON chunks(document_id)")

        db.execSQL(
            """
            CREATE TABLE conversations (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                conversation_id INTEGER NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                citations_json TEXT NOT NULL DEFAULT '[]',
                has_conflict INTEGER NOT NULL DEFAULT 0,
                is_unsupported INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                FOREIGN KEY(conversation_id) REFERENCES conversations(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX idx_messages_conversation_id ON messages(conversation_id)")

        createAdminTables(db)
        searchMode = initSearchIndex(db)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        searchMode = detectSearchMode(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        Log.i(TAG, "Database upgrade from $oldVersion to $newVersion")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_chunks_document_id ON chunks(document_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_messages_conversation_id ON messages(conversation_id)")
        createAdminTables(db)
        searchMode = initSearchIndex(db)
    }

    private fun createAdminTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS admin_notices (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                body TEXT NOT NULL,
                category TEXT NOT NULL DEFAULT 'GENERAL',
                is_pinned INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS verified_qa (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                question TEXT NOT NULL,
                keywords TEXT NOT NULL,
                answer TEXT NOT NULL,
                source_label TEXT,
                hit_count INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS query_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                query TEXT NOT NULL,
                route TEXT NOT NULL,
                latency_ms INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun initSearchIndex(db: SQLiteDatabase): SearchMode {
        try {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS chunks_fts USING fts5(
                    content,
                    document_name,
                    chunk_id UNINDEXED,
                    document_id UNINDEXED,
                    tokenize='porter unicode61'
                )
                """.trimIndent()
            )
            Log.i(TAG, "SQLite FTS5 initialized successfully")
            return SearchMode.FTS5
        } catch (e: Exception) {
            Log.w(TAG, "FTS5 unavailable (${e.message}); trying FTS4")
        }

        try {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS chunks_fts4 USING fts4(
                    content,
                    document_name,
                    chunk_id,
                    document_id,
                    notindexed=chunk_id,
                    notindexed=document_id
                )
                """.trimIndent()
            )
            Log.i(TAG, "SQLite FTS4 initialized as fallback")
            return SearchMode.FTS4
        } catch (e: Exception) {
            Log.w(TAG, "FTS4 unavailable (${e.message}); falling back to token overlap scoring")
        }

        return SearchMode.LIKE_FALLBACK
    }

    private fun detectSearchMode(db: SQLiteDatabase): SearchMode {
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('chunks_fts', 'chunks_fts4')",
            null
        ).use { cursor ->
            val tables = mutableSetOf<String>()
            while (cursor.moveToNext()) {
                tables.add(cursor.getString(0))
            }
            return when {
                "chunks_fts" in tables -> SearchMode.FTS5
                "chunks_fts4" in tables -> SearchMode.FTS4
                else -> SearchMode.LIKE_FALLBACK
            }
        }
    }

    fun getSearchModeLabel(): String = when (searchMode) {
        SearchMode.FTS5 -> "SQLite FTS5 (BM25)"
        SearchMode.FTS4 -> "SQLite FTS4 (Fallback)"
        SearchMode.LIKE_FALLBACK -> "Token Overlap (Fallback)"
    }

    companion object {
        const val DATABASE_NAME = "localmind.db"
        const val DATABASE_VERSION = 2
        private const val TAG = "LocalMindDB"
    }
}
