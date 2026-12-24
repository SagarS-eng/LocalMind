package com.localmind.departmentai.domain.inference

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface LlamaTokenCallback {
    fun onToken(token: String)
}

interface InferenceEngine {
    suspend fun loadModel(path: String, nCtx: Int, nThreads: Int): Boolean
    suspend fun unloadModel()
    fun isModelLoaded(): Boolean
    fun stopGeneration()
    suspend fun generate(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float = 0.9f,
        repeatPenalty: Float = 1.1f,
        onToken: (String) -> Unit
    ): String
}

object LlamaNativeBridge : InferenceEngine {
    private const val TAG = "LlamaNativeBridge"

    @Volatile
    private var libraryLoaded = false

    @Volatile
    private var loadedModelPath: String? = null

    init {
        try {
            System.loadLibrary("localmind_llama")
            libraryLoaded = true
            Log.i(TAG, "liblocalmind_llama.so loaded")
        } catch (t: Throwable) {
            libraryLoaded = false
            Log.e(TAG, "Failed to load liblocalmind_llama.so: ${t.message}")
        }
    }

    fun isNativeLibraryAvailable(): Boolean = libraryLoaded

    fun currentModelPath(): String? = loadedModelPath

    override suspend fun loadModel(path: String, nCtx: Int, nThreads: Int): Boolean =
        withContext(Dispatchers.IO) {
            if (!libraryLoaded) return@withContext false
            val ok = nativeLoadModel(path, nCtx, nThreads)
            loadedModelPath = if (ok) path else null
            ok
        }

    override suspend fun unloadModel() = withContext(Dispatchers.IO) {
        if (!libraryLoaded) return@withContext
        nativeUnloadModel()
        loadedModelPath = null
    }

    override fun isModelLoaded(): Boolean {
        if (!libraryLoaded) return false
        return nativeIsModelLoaded()
    }

    override fun stopGeneration() {
        if (!libraryLoaded) return
        nativeStopGeneration()
    }

    override suspend fun generate(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        repeatPenalty: Float,
        onToken: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        if (!libraryLoaded) return@withContext ""
        val callback = object : LlamaTokenCallback {
            override fun onToken(token: String) {
                onToken(token)
            }
        }
        nativeGenerate(prompt, maxTokens, temperature, topP, repeatPenalty, callback)
    }

    private external fun nativeLoadModel(modelPath: String, nCtx: Int, nThreads: Int): Boolean
    private external fun nativeUnloadModel()
    private external fun nativeIsModelLoaded(): Boolean
    private external fun nativeStopGeneration()
    private external fun nativeGenerate(
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        repeatPenalty: Float,
        callback: LlamaTokenCallback?
    ): String
}
