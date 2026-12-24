package com.localmind.departmentai.domain.inference

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.localmind.departmentai.domain.model.ModelInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ModelManager(private val context: Context) {

    private val modelsDir: File by lazy {
        File(context.filesDir, "models").apply { mkdirs() }
    }

    fun listModels(activeModelPath: String?): List<ModelInfo> {
        return modelsDir.listFiles()
            ?.filter { it.isFile && it.name.lowercase().endsWith(".gguf") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                ModelInfo(
                    id = file.absolutePath,
                    fileName = file.name,
                    filePath = file.absolutePath,
                    sizeBytes = file.length(),
                    isActive = file.absolutePath == activeModelPath,
                    importedAt = file.lastModified()
                )
            } ?: emptyList()
    }

    suspend fun importModel(uri: Uri): Result<ModelInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = resolveDisplayName(uri) ?: "model_${System.currentTimeMillis()}.gguf"
            val sanitizedName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            require(sanitizedName.lowercase().endsWith(".gguf")) {
                "Only .gguf model files are supported."
            }

            val dest = File(modelsDir, sanitizedName)
            val temp = File(modelsDir, "$sanitizedName.tmp")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(1024 * 64)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: error("Unable to open selected model file.")

            // Validate GGUF magic header ("GGUF")
            val header = ByteArray(4)
            temp.inputStream().use { it.read(header) }
            val magic = String(header, Charsets.US_ASCII)
            if (magic != "GGUF") {
                temp.delete()
                error("Selected file is not a valid GGUF model (invalid header).")
            }

            if (dest.exists()) dest.delete()
            if (!temp.renameTo(dest)) {
                temp.copyTo(dest, overwrite = true)
                temp.delete()
            }

            ModelInfo(
                id = dest.absolutePath,
                fileName = dest.name,
                filePath = dest.absolutePath,
                sizeBytes = dest.length(),
                isActive = false,
                importedAt = dest.lastModified()
            )
        }
    }

    fun deleteModel(filePath: String): Boolean {
        val file = File(filePath)
        return if (file.exists() && file.parentFile?.absolutePath == modelsDir.absolutePath) {
            file.delete()
        } else {
            false
        }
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
