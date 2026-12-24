package com.localmind.departmentai.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.localmind.departmentai.LocalMindApp
import com.localmind.departmentai.domain.inference.DownloadProgress
import com.localmind.departmentai.domain.inference.DownloadableModel
import com.localmind.departmentai.domain.inference.LlamaNativeBridge
import com.localmind.departmentai.domain.inference.ModelCatalog
import com.localmind.departmentai.domain.model.AppColorTheme
import com.localmind.departmentai.domain.model.AppSettings
import com.localmind.departmentai.domain.model.ModelConnectionStatus
import com.localmind.departmentai.domain.model.ModelInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val catalog: List<DownloadableModel> = ModelCatalog.models,
    val models: List<ModelInfo> = emptyList(),
    val modelStatus: ModelConnectionStatus = ModelConnectionStatus.None,
    val downloadProgress: DownloadProgress? = null,
    val isDownloading: Boolean = false,
    val isImportingModel: Boolean = false,
    val nativeAvailable: Boolean = LlamaNativeBridge.isNativeLibraryAvailable(),
    val statusMessage: String? = null,
    val isError: Boolean = false,
    val showLicensesDialog: Boolean = false
)

class SettingsViewModel(
    private val app: LocalMindApp,
    private val onThemeChanged: (AppColorTheme) -> Unit
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState(modelStatus = app.modelStatus.value))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private var downloadJob: Job? = null

    init {
        viewModelScope.launch {
            app.modelStatus.collect { status ->
                val settings = app.preferencesStore.loadSettings()
                val activePath = when (status) {
                    is ModelConnectionStatus.Ready -> status.model.filePath
                    else -> LlamaNativeBridge.currentModelPath() ?: settings.activeModelPath
                }
                _uiState.update {
                    it.copy(
                        modelStatus = status,
                        models = app.modelManager.listModels(activePath),
                        nativeAvailable = LlamaNativeBridge.isNativeLibraryAvailable()
                    )
                }
            }
        }
        refresh()
    }

    fun refresh() {
        val settings = app.preferencesStore.loadSettings()
        val active = LlamaNativeBridge.currentModelPath() ?: settings.activeModelPath
        val models = app.modelManager.listModels(active)
        _uiState.update {
            it.copy(
                settings = settings,
                models = models,
                modelStatus = app.modelStatus.value,
                nativeAvailable = LlamaNativeBridge.isNativeLibraryAvailable()
            )
        }
    }

    fun downloadAndLoadModel(model: DownloadableModel) {
        if (_uiState.value.isDownloading) return
        downloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = DownloadProgress(model.id, 0L, model.sizeBytes, 0),
                    statusMessage = "Downloading ${model.displayName}…",
                    isError = false
                )
            }
            val result = app.modelDownloader.download(model) { progress ->
                _uiState.update { it.copy(downloadProgress = progress) }
            }
            result.onSuccess { downloaded ->
                _uiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        models = app.modelManager.listModels(downloaded.filePath),
                        statusMessage = "Downloaded ${downloaded.fileName}. Activating…",
                        isError = false
                    )
                }
                val ok = app.ensureModelLoaded(downloaded.filePath)
                _uiState.update {
                    it.copy(
                        statusMessage = if (ok) {
                            "${downloaded.fileName} is loaded and ready offline."
                        } else {
                            "Downloaded ${downloaded.fileName}, but loading failed. Tap Load to retry."
                        },
                        isError = !ok
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        statusMessage = err.message ?: "Download failed.",
                        isError = true
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        app.modelDownloader.cancel()
        downloadJob?.cancel()
        _uiState.update {
            it.copy(
                isDownloading = false,
                downloadProgress = null,
                statusMessage = "Download cancelled.",
                isError = false
            )
        }
    }

    fun updateDepartmentName(name: String) {
        val updated = _uiState.value.settings.copy(departmentName = name)
        app.preferencesStore.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateContextSize(nCtx: Int) {
        val updated = _uiState.value.settings.copy(contextSize = nCtx)
        app.preferencesStore.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateTemperature(temp: Float) {
        val updated = _uiState.value.settings.copy(temperature = temp)
        app.preferencesStore.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateThreadCount(threads: Int) {
        val updated = _uiState.value.settings.copy(threadCount = threads.coerceIn(1, 6))
        app.preferencesStore.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateMaxTokens(maxTokens: Int) {
        val updated = _uiState.value.settings.copy(maxTokens = maxTokens.coerceIn(128, 768))
        app.preferencesStore.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun selectColorTheme(theme: AppColorTheme) {
        val updated = _uiState.value.settings.copy(colorTheme = theme)
        app.preferencesStore.saveSettings(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                statusMessage = "Theme changed to ${theme.displayName}.",
                isError = false
            )
        }
        onThemeChanged(theme)
    }

    fun importModel(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingModel = true, statusMessage = null, isError = false) }
            val result = app.modelManager.importModel(uri)
            result.onSuccess { model ->
                _uiState.update {
                    it.copy(
                        isImportingModel = false,
                        models = app.modelManager.listModels(model.filePath),
                        statusMessage = "Imported ${model.fileName}. Activating…",
                        isError = false
                    )
                }
                val ok = app.ensureModelLoaded(model.filePath)
                _uiState.update {
                    it.copy(
                        statusMessage = if (ok) {
                            "${model.fileName} is loaded and ready offline."
                        } else {
                            "Imported ${model.fileName}. Tap Load to retry."
                        },
                        isError = !ok
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImportingModel = false,
                        statusMessage = err.message ?: "Failed to import GGUF model.",
                        isError = true
                    )
                }
            }
        }
    }

    fun loadModel(model: ModelInfo) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusMessage = "Loading ${model.fileName}…", isError = false) }
            val ok = app.ensureModelLoaded(model.filePath)
            _uiState.update {
                it.copy(
                    statusMessage = if (ok) {
                        "${model.fileName} loaded locally (${it.settings.threadCount} threads)."
                    } else {
                        "Failed to load ${model.fileName}. Free RAM and tap Load to retry."
                    },
                    isError = !ok
                )
            }
        }
    }

    fun unloadModel() {
        viewModelScope.launch {
            app.unloadModelManually()
            _uiState.update {
                it.copy(
                    statusMessage = "Model unloaded from RAM (file remains saved on device).",
                    isError = false
                )
            }
        }
    }

    fun deleteModel(model: ModelInfo) {
        viewModelScope.launch {
            if (LlamaNativeBridge.currentModelPath() == model.filePath) {
                app.unloadModelManually()
            }
            if (app.preferencesStore.loadSettings().activeModelPath == model.filePath) {
                app.preferencesStore.setActiveModelPath(null)
            }
            app.modelManager.deleteModel(model.filePath)
            app.syncModelStatusFromDisk()
            _uiState.update {
                it.copy(
                    statusMessage = "Deleted ${model.fileName}.",
                    isError = false
                )
            }
        }
    }

    fun clearAllChats() {
        viewModelScope.launch {
            app.chatRepository.clearAllConversations()
            _uiState.update { it.copy(statusMessage = "All conversations cleared.", isError = false) }
        }
    }

    fun importAdminPack(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusMessage = "Verifying & applying department pack…", isError = false) }
            app.adminPackSync.importSyncPack(uri)
                .onSuccess { res ->
                    refresh()
                    val sigText = if (res.signatureVerified) " · Signature verified" else ""
                    val docsText = if (res.documentsImported > 0) ", ${res.documentsImported} docs" else ""
                    _uiState.update {
                        it.copy(
                            statusMessage = "Synced ${res.noticesCount} notices, ${res.verifiedQaCount} verified Q&As$docsText$sigText.",
                            isError = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            statusMessage = err.message ?: "Failed to import department pack.",
                            isError = true
                        )
                    }
                }
        }
    }

    fun exportUsageReport(uri: Uri) {
        viewModelScope.launch {
            app.adminPackSync.exportUsageReport(uri)
                .onSuccess { count ->
                    _uiState.update {
                        it.copy(
                            statusMessage = "Exported anonymized usage report ($count queries) for your Admin Dashboard.",
                            isError = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            statusMessage = err.message ?: "Failed to export usage report.",
                            isError = true
                        )
                    }
                }
        }
    }

    fun syncFromGitHub(ownerRepo: String, branch: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(statusMessage = "Syncing from GitHub $ownerRepo…", isError = false) }
            app.adminPackSync.syncFromGitHub(ownerRepo, branch)
                .onSuccess { res ->
                    refresh()
                    val sigText = if (res.signatureVerified) " · Signature verified" else ""
                    _uiState.update {
                        it.copy(
                            statusMessage = "GitHub synced: ${res.noticesCount} notices, ${res.verifiedQaCount} Q&As$sigText.",
                            isError = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            statusMessage = err.message ?: "GitHub sync failed.",
                            isError = true
                        )
                    }
                }
        }
    }

    fun currentUsername(): String? = app.userAuthManager.currentUser.value?.displayName
    fun savedGitHubRepo(): String = app.userAuthManager.githubRepo.value
    fun savedGitHubBranch(): String = app.userAuthManager.githubBranch.value
    fun signOutUser() = app.userAuthManager.signOut()

    fun setShowLicensesDialog(show: Boolean) {
        _uiState.update { it.copy(showLicensesDialog = show) }
    }
}
