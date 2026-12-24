package com.localmind.departmentai.domain.model

enum class DocumentType(val extension: String, val displayLabel: String) {
    PDF("pdf", "PDF"),
    TXT("txt", "TXT"),
    DOCX("docx", "DOCX");

    companion object {
        fun fromFileName(fileName: String): DocumentType? {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { it.extension == ext }
        }
    }
}

enum class DocumentStatus {
    READY,
    SCANNED_UNSUPPORTED,
    EMPTY,
    ERROR
}

data class DepartmentDocument(
    val id: Long = 0L,
    val name: String,
    val storedPath: String,
    val type: DocumentType,
    val sizeBytes: Long,
    val sha256: String,
    val pageCount: Int,
    val chunkCount: Int,
    val status: DocumentStatus,
    val statusMessage: String? = null,
    val importedAt: Long = System.currentTimeMillis()
)

data class DocumentChunk(
    val id: Long = 0L,
    val documentId: Long,
    val documentName: String,
    val documentType: DocumentType,
    val chunkIndex: Int,
    val pageNumber: Int?,
    val sectionLabel: String?,
    val content: String,
    val tokenEstimate: Int
) {
    fun formatCitationLabel(): String = when (documentType) {
        DocumentType.PDF -> if (pageNumber != null && pageNumber > 0) {
            "$documentName, p. $pageNumber"
        } else {
            "$documentName, Chunk ${chunkIndex + 1}"
        }
        DocumentType.TXT, DocumentType.DOCX -> if (!sectionLabel.isNullOrBlank()) {
            "$documentName, $sectionLabel"
        } else {
            "$documentName, Chunk ${chunkIndex + 1}"
        }
    }
}

data class Citation(
    val documentName: String,
    val documentType: DocumentType,
    val pageNumber: Int?,
    val chunkIndex: Int,
    val excerpt: String,
    val score: Double = 0.0
) {
    fun displayTag(): String = when (documentType) {
        DocumentType.PDF -> if (pageNumber != null && pageNumber > 0) {
            "[$documentName, p. $pageNumber]"
        } else {
            "[$documentName, Chunk ${chunkIndex + 1}]"
        }
        DocumentType.TXT, DocumentType.DOCX -> "[$documentName, Chunk ${chunkIndex + 1}]"
    }
}

enum class MessageRole {
    USER,
    ASSISTANT
}

data class ChatMessage(
    val id: Long = 0L,
    val conversationId: Long,
    val role: MessageRole,
    val content: String,
    val citations: List<Citation> = emptyList(),
    val hasConflict: Boolean = false,
    val isUnsupported: Boolean = false,
    val isGeneralLocalAnswer: Boolean = false,
    val isAdminVerified: Boolean = false,
    val isStreaming: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class Conversation(
    val id: Long = 0L,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ModelInfo(
    val id: String,
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val isActive: Boolean,
    val importedAt: Long
)

sealed interface ModelConnectionStatus {
    data object None : ModelConnectionStatus
    data class DownloadedUnloaded(val model: ModelInfo) : ModelConnectionStatus
    data class Loading(val fileName: String) : ModelConnectionStatus
    data class Ready(val model: ModelInfo) : ModelConnectionStatus
    data class Error(val message: String, val model: ModelInfo?) : ModelConnectionStatus
}

enum class AppColorTheme(val displayName: String, val isDark: Boolean) {
    OBSIDIAN("Obsidian", true),
    PURE_WHITE("White", false),
    MIDNIGHT_BLACK("Black", true),
    SLATE_COBALT("Slate", false),
    FOREST_EMERALD("Emerald", true),
    WARM_PAPER("Paper", false),
    GRAPHITE_ORANGE("Graphite", true),
    OCEAN_NAVY("Navy", true)
}

data class AppSettings(
    val departmentName: String = "Department Knowledge Base",
    val contextSize: Int = 2048,
    val maxTokens: Int = 320,
    val temperature: Float = 0.1f,
    val topKChunks: Int = 4,
    val threadCount: Int = defaultThreadCount(),
    val darkModePreference: DarkModePreference = DarkModePreference.DARK,
    val colorTheme: AppColorTheme = AppColorTheme.OBSIDIAN,
    val activeModelPath: String? = null
) {
    companion object {
        fun defaultThreadCount(): Int {
            val cpus = Runtime.getRuntime().availableProcessors()
            return (cpus - 1).coerceIn(1, 4)
        }
    }
}

enum class DarkModePreference {
    SYSTEM,
    LIGHT,
    DARK
}

data class RetrievedChunk(
    val chunk: DocumentChunk,
    val score: Double,
    val matchedTerms: Set<String>
)

data class ExtractedPage(
    val pageNumber: Int?,
    val sectionLabel: String?,
    val text: String
)

data class ExtractionResult(
    val pages: List<ExtractedPage>,
    val status: DocumentStatus,
    val statusMessage: String? = null
)

data class ConflictPair(
    val topic: String,
    val first: DocumentChunk,
    val second: DocumentChunk,
    val reason: String
)
