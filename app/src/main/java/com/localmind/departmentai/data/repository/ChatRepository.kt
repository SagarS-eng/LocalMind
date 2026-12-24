package com.localmind.departmentai.data.repository

import android.content.ContentValues
import com.localmind.departmentai.data.db.LocalMindDatabase
import com.localmind.departmentai.domain.model.ChatMessage
import com.localmind.departmentai.domain.model.Citation
import com.localmind.departmentai.domain.model.Conversation
import com.localmind.departmentai.domain.model.DocumentType
import com.localmind.departmentai.domain.model.MessageRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class ChatRepository(private val database: LocalMindDatabase) {

    suspend fun listConversations(): List<Conversation> = withContext(Dispatchers.IO) {
        val result = mutableListOf<Conversation>()
        database.readableDatabase.rawQuery(
            "SELECT id, title, created_at, updated_at FROM conversations ORDER BY updated_at DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    Conversation(
                        id = cursor.getLong(0),
                        title = cursor.getString(1),
                        createdAt = cursor.getLong(2),
                        updatedAt = cursor.getLong(3)
                    )
                )
            }
        }
        result
    }

    suspend fun createConversation(title: String): Conversation = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("title", title.take(60).ifBlank { "New Conversation" })
            put("created_at", now)
            put("updated_at", now)
        }
        val id = database.writableDatabase.insertOrThrow("conversations", null, values)
        Conversation(id = id, title = title.take(60), createdAt = now, updatedAt = now)
    }

    suspend fun deleteConversation(conversationId: Long) = withContext(Dispatchers.IO) {
        database.writableDatabase.delete("conversations", "id = ?", arrayOf(conversationId.toString()))
    }

    suspend fun clearAllConversations() = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        db.delete("messages", null, null)
        db.delete("conversations", null, null)
    }

    suspend fun getMessages(conversationId: Long): List<ChatMessage> = withContext(Dispatchers.IO) {
        val result = mutableListOf<ChatMessage>()
        database.readableDatabase.rawQuery(
            """
            SELECT id, conversation_id, role, content, citations_json, has_conflict, is_unsupported, created_at
            FROM messages
            WHERE conversation_id = ?
            ORDER BY id ASC
            """.trimIndent(),
            arrayOf(conversationId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val role = runCatching { MessageRole.valueOf(cursor.getString(2)) }.getOrDefault(MessageRole.ASSISTANT)
                result.add(
                    ChatMessage(
                        id = cursor.getLong(0),
                        conversationId = cursor.getLong(1),
                        role = role,
                        content = cursor.getString(3),
                        citations = parseCitations(cursor.getString(4)),
                        hasConflict = cursor.getInt(5) == 1,
                        isUnsupported = cursor.getInt(6) == 1,
                        createdAt = cursor.getLong(7)
                    )
                )
            }
        }
        result
    }

    suspend fun saveMessage(message: ChatMessage): Long = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        val now = message.createdAt
        val values = ContentValues().apply {
            put("conversation_id", message.conversationId)
            put("role", message.role.name)
            put("content", message.content)
            put("citations_json", serializeCitations(message.citations))
            put("has_conflict", if (message.hasConflict) 1 else 0)
            put("is_unsupported", if (message.isUnsupported) 1 else 0)
            put("created_at", now)
        }
        val id = db.insertOrThrow("messages", null, values)

        val update = ContentValues().apply { put("updated_at", now) }
        db.update("conversations", update, "id = ?", arrayOf(message.conversationId.toString()))
        id
    }

    private fun serializeCitations(citations: List<Citation>): String {
        val arr = JSONArray()
        for (c in citations) {
            val obj = JSONObject().apply {
                put("documentName", c.documentName)
                put("documentType", c.documentType.name)
                if (c.pageNumber != null) put("pageNumber", c.pageNumber)
                put("chunkIndex", c.chunkIndex)
                put("excerpt", c.excerpt)
                put("score", c.score)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun parseCitations(raw: String?): List<Citation> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val docType = runCatching { DocumentType.valueOf(obj.getString("documentType")) }
                        .getOrDefault(DocumentType.TXT)
                    val pageNumber = if (obj.has("pageNumber") && !obj.isNull("pageNumber")) {
                        obj.getInt("pageNumber")
                    } else {
                        null
                    }
                    add(
                        Citation(
                            documentName = obj.getString("documentName"),
                            documentType = docType,
                            pageNumber = pageNumber,
                            chunkIndex = obj.getInt("chunkIndex"),
                            excerpt = obj.optString("excerpt", ""),
                            score = obj.optDouble("score", 0.0)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
