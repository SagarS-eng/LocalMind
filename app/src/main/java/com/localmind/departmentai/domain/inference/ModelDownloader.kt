package com.localmind.departmentai.domain.inference

import android.content.Context
import com.localmind.departmentai.domain.model.ModelInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

data class DownloadProgress(
    val modelId: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val percent: Int,
    val resumed: Boolean = false
)

/**
 * Resumable, offline-verifying GGUF model downloader.
 * Supports HTTP Range resume from existing `.part` files so interrupted mobile downloads
 * never waste data, followed by GGUF header validation and optional SHA-256 verification.
 */
class ModelDownloader(private val context: Context) {

    private val modelsDir: File by lazy {
        File(context.filesDir, "models").apply { mkdirs() }
    }

    private val cancelRequested = AtomicBoolean(false)

    fun cancel() {
        cancelRequested.set(true)
    }

    fun partialBytesFor(model: DownloadableModel): Long {
        val temp = File(modelsDir, "${model.fileName}.part")
        return if (temp.exists()) temp.length() else 0L
    }

    suspend fun download(
        model: DownloadableModel,
        expectedSha256: String? = null,
        onProgress: (DownloadProgress) -> Unit
    ): Result<ModelInfo> = withContext(Dispatchers.IO) {
        cancelRequested.set(false)
        val dest = File(modelsDir, model.fileName)
        val temp = File(modelsDir, "${model.fileName}.part")
        var connection: HttpURLConnection? = null

        runCatching {
            val existingBytes = if (temp.exists() && temp.length() < model.sizeBytes) temp.length() else 0L
            var currentUrl = model.downloadUrl
            var redirects = 0
            var responseCode = 0

            while (redirects < 6) {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "LocalMind-Android/2.0")
                    if (existingBytes > 0L) {
                        setRequestProperty("Range", "bytes=$existingBytes-")
                    }
                }
                responseCode = connection!!.responseCode
                if (responseCode in 301..308) {
                    val location = connection!!.getHeaderField("Location")
                        ?: error("Redirect response missing Location header.")
                    connection!!.disconnect()
                    currentUrl = if (location.startsWith("http")) location else URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                if (responseCode != HttpURLConnection.HTTP_OK && responseCode != HttpURLConnection.HTTP_PARTIAL) {
                    error("Download failed with HTTP $responseCode")
                }
                break
            }

            val conn = connection ?: error("Unable to open download connection.")
            val isResumed = responseCode == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
            val contentLen = conn.contentLengthLong.takeIf { it > 0 } ?: model.sizeBytes
            val total = if (isResumed) existingBytes + contentLen else contentLen
            var downloaded = if (isResumed) existingBytes else 0L
            var lastEmit = 0L

            conn.inputStream.use { input ->
                FileOutputStream(temp, isResumed).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelRequested.get() || !coroutineContext.isActive) {
                            error("Download paused. Tap Download again to resume from ${downloaded / (1024 * 1024)} MB.")
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || downloaded >= total) {
                            lastEmit = now
                            val pct = if (total > 0) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                            onProgress(DownloadProgress(model.id, downloaded, total, pct, resumed = isResumed))
                        }
                    }
                    output.flush()
                }
            }

            // Validate GGUF magic header
            val header = ByteArray(4)
            temp.inputStream().use { it.read(header) }
            if (String(header, Charsets.US_ASCII) != "GGUF") {
                temp.delete()
                error("Downloaded file failed GGUF header validation.")
            }

            // Optional SHA-256 integrity verification (strict local computation)
            if (!expectedSha256.isNullOrBlank()) {
                val actual = computeSha256(temp)
                if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                    temp.delete()
                    error("Integrity check failed (SHA-256 mismatch).")
                }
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
        }.also {
            connection?.disconnect()
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
