package com.localmind.departmentai

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import com.localmind.departmentai.data.db.LocalMindDatabase
import com.localmind.departmentai.data.preferences.PreferencesStore
import com.localmind.departmentai.data.repository.ChatRepository
import com.localmind.departmentai.data.repository.DocumentRepository
import com.localmind.departmentai.domain.admin.AdminAuthManager
import com.localmind.departmentai.domain.admin.AdminPackSync
import com.localmind.departmentai.domain.admin.AdminRepository
import com.localmind.departmentai.domain.admin.SupabaseUserClient
import com.localmind.departmentai.domain.auth.UserAuthManager
import com.localmind.departmentai.domain.inference.LlamaNativeBridge
import com.localmind.departmentai.domain.inference.ModelDownloader
import com.localmind.departmentai.domain.inference.ModelManager
import com.localmind.departmentai.domain.model.ModelConnectionStatus
import com.localmind.departmentai.domain.rag.RagPipeline
import com.localmind.departmentai.domain.retrieval.Fts5Retriever
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class LocalMindApp : Application() {

    lateinit var database: LocalMindDatabase
        private set
    lateinit var preferencesStore: PreferencesStore
        private set
    lateinit var adminAuthManager: AdminAuthManager
        private set
    lateinit var userAuthManager: UserAuthManager
        private set
    lateinit var adminRepository: AdminRepository
        private set
    lateinit var adminPackSync: AdminPackSync
        private set
    lateinit var supabaseUserClient: SupabaseUserClient
        private set
    lateinit var documentRepository: DocumentRepository
        private set
    lateinit var chatRepository: ChatRepository
        private set
    lateinit var modelManager: ModelManager
        private set
    lateinit var modelDownloader: ModelDownloader
        private set
    lateinit var retriever: Fts5Retriever
        private set
    lateinit var ragPipeline: RagPipeline
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val modelLoadMutex = Mutex()

    private val _modelStatus = MutableStateFlow<ModelConnectionStatus>(ModelConnectionStatus.None)
    val modelStatus: StateFlow<ModelConnectionStatus> = _modelStatus.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        database = LocalMindDatabase(this)
        preferencesStore = PreferencesStore(this)
        adminAuthManager = AdminAuthManager(this)
        userAuthManager = UserAuthManager(this)
        adminRepository = AdminRepository(database)
        supabaseUserClient = SupabaseUserClient(this)
        retriever = Fts5Retriever(database)
        documentRepository = DocumentRepository(
            context = this,
            database = database,
            onIndexChanged = { retriever.invalidateIndex() }
        )
        adminPackSync = AdminPackSync(
            context = this,
            adminAuthManager = adminAuthManager,
            userAuthManager = userAuthManager,
            adminRepository = adminRepository,
            preferencesStore = preferencesStore,
            documentRepository = documentRepository
        )
        chatRepository = ChatRepository(database)
        modelManager = ModelManager(this)
        modelDownloader = ModelDownloader(this)
        ragPipeline = RagPipeline(retriever, LlamaNativeBridge)

        appScope.launch {
            documentRepository.refresh()
        }
        appScope.launch {
            adminRepository.refreshAll()
        }
        appScope.launch {
            if (supabaseUserClient.isConfigured()) {
                supabaseUserClient.pullAllAndApply(
                    adminRepository = adminRepository,
                    adminAuthManager = adminAuthManager,
                    userAuthManager = userAuthManager,
                    preferencesStore = preferencesStore
                )
            }
        }
        // Auto-reconnect previously downloaded model on app startup
        appScope.launch {
            refreshModelStatusAndAutoLoad()
        }
    }

    /**
     * Synchronizes UI status with disk + native state and automatically reloads the
     * user's downloaded model if it was unloaded or after an app restart.
     */
    suspend fun ensureModelLoaded(preferredPath: String? = null): Boolean = modelLoadMutex.withLock {
        val settings = preferencesStore.loadSettings()
        val storedModels = modelManager.listModels(preferredPath ?: settings.activeModelPath)

        if (storedModels.isEmpty()) {
            preferencesStore.setActiveModelPath(null)
            _modelStatus.value = ModelConnectionStatus.None
            return@withLock false
        }

        // If already loaded natively, verify the path still exists and keep Ready state
        val currentLoaded = LlamaNativeBridge.currentModelPath()
        if (LlamaNativeBridge.isModelLoaded() && currentLoaded != null && preferredPath == null) {
            val activeModel = storedModels.firstOrNull { it.filePath == currentLoaded }
                ?: storedModels.first()
            _modelStatus.value = ModelConnectionStatus.Ready(activeModel.copy(isActive = true))
            return@withLock true
        }

        // Pick target: explicit path > saved activeModelPath > most recent downloaded model
        val target = (preferredPath?.let { p -> storedModels.firstOrNull { it.filePath == p } })
            ?: (settings.activeModelPath?.let { p -> storedModels.firstOrNull { it.filePath == p } })
            ?: storedModels.first()

        val file = File(target.filePath)
        if (!file.exists() || file.length() < 1024L * 1024L) {
            _modelStatus.value = ModelConnectionStatus.Error(
                message = "Model file is incomplete or missing. Please re-download.",
                model = target
            )
            return@withLock false
        }

        if (!LlamaNativeBridge.isNativeLibraryAvailable()) {
            _modelStatus.value = ModelConnectionStatus.Error(
                message = "Native inference library unavailable (requires ARM64-v8a device).",
                model = target
            )
            return@withLock false
        }

        // Pre-flight RAM check so low-memory phones get a clear warning instead of an abrupt OOM kill
        val availBytes = availableRamBytes()
        val requiredBytes = (file.length() * 1.15).toLong()
        if (availBytes in 1 until requiredBytes) {
            val availMb = availBytes / (1024L * 1024L)
            val needMb = requiredBytes / (1024L * 1024L)
            Log.w(TAG, "Low available RAM ($availMb MB < $needMb MB recommended) for ${target.fileName}")
        }

        _modelStatus.value = ModelConnectionStatus.Loading(target.fileName)
        val ok = LlamaNativeBridge.loadModel(target.filePath, settings.contextSize, settings.threadCount)
        if (ok) {
            preferencesStore.setActiveModelPath(target.filePath)
            _modelStatus.value = ModelConnectionStatus.Ready(target.copy(isActive = true))
            Log.i(TAG, "Model auto-loaded and ready: ${target.fileName}")
        } else {
            _modelStatus.value = ModelConnectionStatus.Error(
                message = "Could not load ${target.fileName}. Free some device RAM and tap Retry.",
                model = target
            )
            Log.e(TAG, "Failed to load model: ${target.fileName}")
        }
        return@withLock ok
    }

    fun availableRamBytes(): Long {
        return try {
            val am = getSystemService(android.app.ActivityManager::class.java) ?: return -1L
            val info = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.availMem
        } catch (_: Exception) {
            -1L
        }
    }

    suspend fun unloadModelManually() = modelLoadMutex.withLock {
        LlamaNativeBridge.unloadModel()
        val settings = preferencesStore.loadSettings()
        val storedModels = modelManager.listModels(settings.activeModelPath)
        val target = settings.activeModelPath?.let { p -> storedModels.firstOrNull { it.filePath == p } }
            ?: storedModels.firstOrNull()
        _modelStatus.value = if (target != null) {
            ModelConnectionStatus.DownloadedUnloaded(target)
        } else {
            ModelConnectionStatus.None
        }
    }

    fun refreshModelStatusAndAutoLoad() {
        appScope.launch {
            ensureModelLoaded()
        }
    }

    fun syncModelStatusFromDisk() {
        val settings = preferencesStore.loadSettings()
        val loadedPath = LlamaNativeBridge.currentModelPath()
        val storedModels = modelManager.listModels(loadedPath ?: settings.activeModelPath)
        if (storedModels.isEmpty()) {
            _modelStatus.value = ModelConnectionStatus.None
        } else if (LlamaNativeBridge.isModelLoaded() && loadedPath != null) {
            val active = storedModels.firstOrNull { it.filePath == loadedPath } ?: storedModels.first()
            _modelStatus.value = ModelConnectionStatus.Ready(active.copy(isActive = true))
        } else {
            val target = settings.activeModelPath?.let { p -> storedModels.firstOrNull { it.filePath == p } }
                ?: storedModels.first()
            _modelStatus.value = ModelConnectionStatus.DownloadedUnloaded(target)
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // BUG FIX: Previously checked `level >= TRIM_MEMORY_RUNNING_CRITICAL` (15), which also
        // matched TRIM_MEMORY_UI_HIDDEN (20) and TRIM_MEMORY_BACKGROUND (40) whenever the user
        // switched apps or locked the screen — causing sudden "disconnected" errors!
        // Now only unload under genuine critical OS memory exhaustion.
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            Log.w(TAG, "Critical memory pressure ($level); temporarily unloading native LLM")
            appScope.launch {
                modelLoadMutex.withLock {
                    LlamaNativeBridge.unloadModel()
                    syncModelStatusFromDisk()
                }
            }
        }
    }

    companion object {
        private const val TAG = "LocalMindApp"
    }
}
