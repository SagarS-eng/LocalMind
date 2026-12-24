package com.localmind.departmentai.data.repository

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.localmind.departmentai.data.db.LocalMindDatabase
import com.localmind.departmentai.domain.chunking.PageAwareChunker
import com.localmind.departmentai.domain.extraction.DocxXmlExtractor
import com.localmind.departmentai.domain.extraction.PdfPageExtractor
import com.localmind.departmentai.domain.extraction.TextExtractor
import com.localmind.departmentai.domain.model.DepartmentDocument
import com.localmind.departmentai.domain.model.DocumentChunk
import com.localmind.departmentai.domain.model.DocumentStatus
import com.localmind.departmentai.domain.model.DocumentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class DocumentRepository(
    private val context: Context,
    private val database: LocalMindDatabase,
    private val onIndexChanged: () -> Unit = {}
) {
    private val docsDir: File by lazy {
        File(context.filesDir, "documents").apply { mkdirs() }
    }

    private val textExtractor = TextExtractor()
    private val docxExtractor = DocxXmlExtractor()
    private val pdfExtractor by lazy { PdfPageExtractor(context) }
    private val chunker = PageAwareChunker()

    private val _documents = MutableStateFlow<List<DepartmentDocument>>(emptyList())
    val documents: StateFlow<List<DepartmentDocument>> = _documents.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _documents.value = loadAllDocuments()
    }

    suspend fun importDocument(uri: Uri): Result<DepartmentDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(uri) ?: "document_${System.currentTimeMillis()}.txt"
            val docType = DocumentType.fromFileName(displayName)
                ?: error("Unsupported file format. Please import PDF, TXT, or DOCX files.")

            val safeFileName = "${System.currentTimeMillis()}_${displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
            val destFile = File(docsDir, safeFileName)

            val sha256 = copyAndHash(uri, destFile)
            val existing = findBySha256(sha256)
            if (existing != null) {
                destFile.delete()
                error("Duplicate document: \"${existing.name}\" is already imported.")
            }

            val extraction = when (docType) {
                DocumentType.TXT -> textExtractor.extract(destFile)
                DocumentType.DOCX -> docxExtractor.extract(destFile)
                DocumentType.PDF -> pdfExtractor.extract(destFile)
            }

            val db = database.writableDatabase
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put("name", displayName)
                put("stored_path", destFile.absolutePath)
                put("type", docType.name)
                put("size_bytes", destFile.length())
                put("sha256", sha256)
                put("page_count", extraction.pages.size)
                put("chunk_count", 0)
                put("status", extraction.status.name)
                put("status_message", extraction.statusMessage)
                put("imported_at", now)
            }

            val docId = db.insertOrThrow("documents", null, values)
            var chunkCount = 0

            if (extraction.status == DocumentStatus.READY) {
                val chunks = chunker.chunk(
                    documentId = docId,
                    documentName = displayName,
                    documentType = docType,
                    pages = extraction.pages
                )
                insertChunks(chunks)
                chunkCount = chunks.size

                val update = ContentValues().apply { put("chunk_count", chunkCount) }
                db.update("documents", update, "id = ?", arrayOf(docId.toString()))
            }

            val imported = DepartmentDocument(
                id = docId,
                name = displayName,
                storedPath = destFile.absolutePath,
                type = docType,
                sizeBytes = destFile.length(),
                sha256 = sha256,
                pageCount = extraction.pages.size,
                chunkCount = chunkCount,
                status = extraction.status,
                statusMessage = extraction.statusMessage,
                importedAt = now
            )

            _documents.value = loadAllDocuments()
            onIndexChanged()
            imported
        }
    }

    suspend fun importDepartmentPack(uri: Uri): Result<com.localmind.departmentai.domain.documents.DepartmentPackManager.PackImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tempDir = File(context.cacheDir, "pack_${System.currentTimeMillis()}").apply { mkdirs() }
                try {
                    val entries = context.contentResolver.openInputStream(uri)?.use { input ->
                        com.localmind.departmentai.domain.documents.DepartmentPackManager.extractPackEntries(input, tempDir)
                    } ?: error("Cannot read selected .zip pack.")

                    var imported = 0
                    var skippedDupes = 0
                    var failed = 0

                    for (entry in entries) {
                        val res = runCatching { importFromFile(entry.file, entry.displayName) }
                        res.onSuccess { imported++ }
                            .onFailure { err ->
                                if (err.message?.startsWith("Duplicate document:") == true) {
                                    skippedDupes++
                                } else {
                                    failed++
                                }
                            }
                    }

                    _documents.value = loadAllDocuments()
                    onIndexChanged()
                    com.localmind.departmentai.domain.documents.DepartmentPackManager.PackImportSummary(
                        importedCount = imported,
                        skippedDuplicates = skippedDupes,
                        failedCount = failed
                    )
                } finally {
                    tempDir.deleteRecursively()
                }
            }
        }

    suspend fun exportDepartmentPack(uri: Uri, departmentName: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val currentDocs = loadAllDocuments()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    com.localmind.departmentai.domain.documents.DepartmentPackManager.exportPack(
                        departmentName = departmentName,
                        documents = currentDocs,
                        outputStream = out
                    )
                } ?: error("Unable to open destination file for export.")
            }
        }

    private fun importFromFile(sourceFile: File, displayName: String): DepartmentDocument {
        val docType = DocumentType.fromFileName(displayName)
            ?: error("Unsupported file format: $displayName")

        val safeFileName = "${System.currentTimeMillis()}_${displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
        val destFile = File(docsDir, safeFileName)

        val digest = MessageDigest.getInstance("SHA-256")
        sourceFile.inputStream().use { input ->
            FileOutputStream(destFile).use { output ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        val existing = findBySha256(sha256)
        if (existing != null) {
            destFile.delete()
            error("Duplicate document: \"${existing.name}\" is already imported.")
        }

        val extraction = when (docType) {
            DocumentType.TXT -> textExtractor.extract(destFile)
            DocumentType.DOCX -> docxExtractor.extract(destFile)
            DocumentType.PDF -> pdfExtractor.extract(destFile)
        }

        val db = database.writableDatabase
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("name", displayName)
            put("stored_path", destFile.absolutePath)
            put("type", docType.name)
            put("size_bytes", destFile.length())
            put("sha256", sha256)
            put("page_count", extraction.pages.size)
            put("chunk_count", 0)
            put("status", extraction.status.name)
            put("status_message", extraction.statusMessage)
            put("imported_at", now)
        }

        val docId = db.insertOrThrow("documents", null, values)
        var chunkCount = 0

        if (extraction.status == DocumentStatus.READY) {
            val chunks = chunker.chunk(
                documentId = docId,
                documentName = displayName,
                documentType = docType,
                pages = extraction.pages
            )
            insertChunks(chunks)
            chunkCount = chunks.size

            val update = ContentValues().apply { put("chunk_count", chunkCount) }
            db.update("documents", update, "id = ?", arrayOf(docId.toString()))
        }

        return DepartmentDocument(
            id = docId,
            name = displayName,
            storedPath = destFile.absolutePath,
            type = docType,
            sizeBytes = destFile.length(),
            sha256 = sha256,
            pageCount = extraction.pages.size,
            chunkCount = chunkCount,
            status = extraction.status,
            statusMessage = extraction.statusMessage,
            importedAt = now
        )
    }

    suspend fun deleteDocument(doc: DepartmentDocument) = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            when (database.searchMode) {
                LocalMindDatabase.SearchMode.FTS5 ->
                    db.execSQL("DELETE FROM chunks_fts WHERE document_id = ?", arrayOf(doc.id.toString()))
                LocalMindDatabase.SearchMode.FTS4 ->
                    db.execSQL("DELETE FROM chunks_fts4 WHERE document_id = ?", arrayOf(doc.id.toString()))
                LocalMindDatabase.SearchMode.LIKE_FALLBACK -> Unit
            }
            db.delete("documents", "id = ?", arrayOf(doc.id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        val file = File(doc.storedPath)
        if (file.exists()) file.delete()
        _documents.value = loadAllDocuments()
        onIndexChanged()
    }

    suspend fun clearAllDocuments() = withContext(Dispatchers.IO) {
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            when (database.searchMode) {
                LocalMindDatabase.SearchMode.FTS5 -> db.execSQL("DELETE FROM chunks_fts")
                LocalMindDatabase.SearchMode.FTS4 -> db.execSQL("DELETE FROM chunks_fts4")
                LocalMindDatabase.SearchMode.LIKE_FALLBACK -> Unit
            }
            db.delete("chunks", null, null)
            db.delete("documents", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        docsDir.listFiles()?.forEach { it.delete() }
        _documents.value = emptyList()
        onIndexChanged()
    }

    private fun insertChunks(chunks: List<DocumentChunk>) {
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            for (chunk in chunks) {
                val values = ContentValues().apply {
                    put("document_id", chunk.documentId)
                    put("document_name", chunk.documentName)
                    put("document_type", chunk.documentType.name)
                    put("chunk_index", chunk.chunkIndex)
                    if (chunk.pageNumber != null) put("page_number", chunk.pageNumber) else putNull("page_number")
                    if (chunk.sectionLabel != null) put("section_label", chunk.sectionLabel) else putNull("section_label")
                    put("content", chunk.content)
                    put("token_estimate", chunk.tokenEstimate)
                }
                val chunkId = db.insertOrThrow("chunks", null, values)

                when (database.searchMode) {
                    LocalMindDatabase.SearchMode.FTS5 -> {
                        val ftsValues = ContentValues().apply {
                            put("content", chunk.content)
                            put("document_name", chunk.documentName)
                            put("chunk_id", chunkId.toString())
                            put("document_id", chunk.documentId.toString())
                        }
                        db.insert("chunks_fts", null, ftsValues)
                    }
                    LocalMindDatabase.SearchMode.FTS4 -> {
                        val ftsValues = ContentValues().apply {
                            put("content", chunk.content)
                            put("document_name", chunk.documentName)
                            put("chunk_id", chunkId.toString())
                            put("document_id", chunk.documentId.toString())
                        }
                        db.insert("chunks_fts4", null, ftsValues)
                    }
                    LocalMindDatabase.SearchMode.LIKE_FALLBACK -> Unit
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun loadAllDocuments(): List<DepartmentDocument> {
        val list = mutableListOf<DepartmentDocument>()
        database.readableDatabase.rawQuery(
            """
            SELECT id, name, stored_path, type, size_bytes, sha256, page_count, chunk_count, status, status_message, imported_at
            FROM documents
            ORDER BY imported_at DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val type = runCatching { DocumentType.valueOf(cursor.getString(3)) }.getOrDefault(DocumentType.TXT)
                val status = runCatching { DocumentStatus.valueOf(cursor.getString(8)) }.getOrDefault(DocumentStatus.READY)
                list.add(
                    DepartmentDocument(
                        id = cursor.getLong(0),
                        name = cursor.getString(1),
                        storedPath = cursor.getString(2),
                        type = type,
                        sizeBytes = cursor.getLong(4),
                        sha256 = cursor.getString(5),
                        pageCount = cursor.getInt(6),
                        chunkCount = cursor.getInt(7),
                        status = status,
                        statusMessage = if (cursor.isNull(9)) null else cursor.getString(9),
                        importedAt = cursor.getLong(10)
                    )
                )
            }
        }
        return list
    }

    private fun findBySha256(sha256: String): DepartmentDocument? {
        database.readableDatabase.rawQuery(
            "SELECT id, name, stored_path, type, size_bytes, sha256, page_count, chunk_count, status, status_message, imported_at FROM documents WHERE sha256 = ? LIMIT 1",
            arrayOf(sha256)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val type = runCatching { DocumentType.valueOf(cursor.getString(3)) }.getOrDefault(DocumentType.TXT)
            val status = runCatching { DocumentStatus.valueOf(cursor.getString(8)) }.getOrDefault(DocumentStatus.READY)
            return DepartmentDocument(
                id = cursor.getLong(0),
                name = cursor.getString(1),
                storedPath = cursor.getString(2),
                type = type,
                sizeBytes = cursor.getLong(4),
                sha256 = cursor.getString(5),
                pageCount = cursor.getInt(6),
                chunkCount = cursor.getInt(7),
                status = status,
                statusMessage = if (cursor.isNull(9)) null else cursor.getString(9),
                importedAt = cursor.getLong(10)
            )
        }
    }

    private fun copyAndHash(uri: Uri, dest: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        } ?: error("Cannot read selected file.")
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }
}
