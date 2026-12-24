package com.localmind.departmentai.ui.documents

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.localmind.departmentai.LocalMindApp
import com.localmind.departmentai.domain.model.DepartmentDocument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DocumentsUiState(
    val documents: List<DepartmentDocument> = emptyList(),
    val isImporting: Boolean = false,
    val bannerMessage: String? = null,
    val isBannerError: Boolean = false,
    val searchIndexLabel: String = "SQLite FTS5 (BM25)",
    val isLibraryLocked: Boolean = false,
    val canModifyDocuments: Boolean = true
)

class DocumentsViewModel(private val app: LocalMindApp) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DocumentsUiState(
            searchIndexLabel = app.database.getSearchModeLabel(),
            isLibraryLocked = app.adminAuthManager.isLibraryLocked.value,
            canModifyDocuments = app.adminAuthManager.canModifyDocuments()
        )
    )
    val uiState: StateFlow<DocumentsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            app.documentRepository.documents.collect { docs ->
                _uiState.update {
                    it.copy(
                        documents = docs,
                        searchIndexLabel = app.database.getSearchModeLabel()
                    )
                }
            }
        }
        viewModelScope.launch {
            app.adminAuthManager.isLibraryLocked.collect { locked ->
                _uiState.update {
                    it.copy(
                        isLibraryLocked = locked,
                        canModifyDocuments = app.adminAuthManager.canModifyDocuments()
                    )
                }
            }
        }
        viewModelScope.launch {
            app.adminAuthManager.isAdminUnlocked.collect {
                _uiState.update {
                    it.copy(
                        isLibraryLocked = app.adminAuthManager.isLibraryLocked.value,
                        canModifyDocuments = app.adminAuthManager.canModifyDocuments()
                    )
                }
            }
        }
    }

    fun importDocument(uri: Uri) {
        if (!app.adminAuthManager.canModifyDocuments()) {
            _uiState.update {
                it.copy(
                    bannerMessage = "Document library is locked by Admin (read-only mode).",
                    isBannerError = true
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, bannerMessage = null, isBannerError = false) }
            val result = app.documentRepository.importDocument(uri)
            result.onSuccess { doc ->
                val isProblem = doc.status != com.localmind.departmentai.domain.model.DocumentStatus.READY
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        bannerMessage = if (isProblem) {
                            doc.statusMessage ?: "Document imported with warnings."
                        } else {
                            "Imported \"${doc.name}\" (${doc.chunkCount} chunks indexed)."
                        },
                        isBannerError = isProblem
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        bannerMessage = err.message ?: "Failed to import document.",
                        isBannerError = true
                    )
                }
            }
        }
    }

    fun deleteDocument(doc: DepartmentDocument) {
        if (!app.adminAuthManager.canModifyDocuments()) {
            _uiState.update {
                it.copy(
                    bannerMessage = "Document library is locked by Admin (read-only mode).",
                    isBannerError = true
                )
            }
            return
        }
        viewModelScope.launch {
            app.documentRepository.deleteDocument(doc)
            _uiState.update {
                it.copy(
                    bannerMessage = "Removed \"${doc.name}\".",
                    isBannerError = false
                )
            }
        }
    }

    fun importPack(uri: Uri) {
        if (!app.adminAuthManager.canModifyDocuments()) {
            _uiState.update {
                it.copy(
                    bannerMessage = "Document library is locked by Admin (read-only mode).",
                    isBannerError = true
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, bannerMessage = "Importing department pack…", isBannerError = false) }
            app.documentRepository.importDepartmentPack(uri)
                .onSuccess { summary ->
                    val msg = buildString {
                        append("Pack imported: ${summary.importedCount} added")
                        if (summary.skippedDuplicates > 0) append(", ${summary.skippedDuplicates} duplicates skipped")
                        if (summary.failedCount > 0) append(", ${summary.failedCount} failed")
                    }
                    _uiState.update {
                        it.copy(
                            isImporting = false,
                            bannerMessage = msg,
                            isBannerError = summary.importedCount == 0 && summary.failedCount > 0
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isImporting = false,
                            bannerMessage = err.message ?: "Failed to import pack.",
                            isBannerError = true
                        )
                    }
                }
        }
    }

    fun exportPack(uri: Uri) {
        viewModelScope.launch {
            val deptName = app.preferencesStore.loadSettings().departmentName
            app.documentRepository.exportDepartmentPack(uri, deptName)
                .onSuccess { count ->
                    _uiState.update {
                        it.copy(
                            bannerMessage = "Exported $count document${if (count == 1) "" else "s"} to shareable .zip pack.",
                            isBannerError = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            bannerMessage = err.message ?: "Failed to export pack.",
                            isBannerError = true
                        )
                    }
                }
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }
}
