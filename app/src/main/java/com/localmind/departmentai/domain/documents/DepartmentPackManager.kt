package com.localmind.departmentai.domain.documents

import com.localmind.departmentai.domain.model.DepartmentDocument
import com.localmind.departmentai.domain.model.DocumentStatus
import com.localmind.departmentai.domain.model.DocumentType
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Institutional Department Pack (.zip) exporter & safe extractor.
 * Faculty can export all department PDF/TXT/DOCX files into one shareable `.zip` pack
 * (via WhatsApp, LMS, or USB) and students import the entire semester library in one tap.
 */
object DepartmentPackManager {

    const val MANIFEST_NAME = "localmind-pack.json"

    data class ExtractedEntry(
        val displayName: String,
        val file: File
    )

    data class PackImportSummary(
        val importedCount: Int,
        val skippedDuplicates: Int,
        val failedCount: Int
    )

    fun exportPack(
        departmentName: String,
        documents: List<DepartmentDocument>,
        outputStream: OutputStream
    ): Int {
        val readyDocs = documents.filter { it.status == DocumentStatus.READY && File(it.storedPath).exists() }
        val usedNames = HashSet<String>()
        var exportedCount = 0

        ZipOutputStream(outputStream).use { zip ->
            val manifestEntries = mutableListOf<String>()

            for (doc in readyDocs) {
                val srcFile = File(doc.storedPath)
                if (!srcFile.isFile) continue

                val entryName = uniqueSafeEntryName(doc.name, usedNames)
                usedNames.add(entryName.lowercase())

                zip.putNextEntry(ZipEntry(entryName))
                FileInputStream(srcFile).use { input ->
                    input.copyTo(zip, bufferSize = 32 * 1024)
                }
                zip.closeEntry()

                manifestEntries.add(
                    """{"name":"${escapeJson(entryName)}","type":"${doc.type.name}","sha256":"${doc.sha256}"}"""
                )
                exportedCount++
            }

            val manifestJson = buildString {
                append("{")
                append("\"format\":\"localmind-pack\",")
                append("\"version\":1,")
                append("\"departmentName\":\"${escapeJson(departmentName)}\",")
                append("\"exportedAt\":${System.currentTimeMillis()},")
                append("\"documentCount\":$exportedCount,")
                append("\"documents\":[${manifestEntries.joinToString(",")}]")
                append("}")
            }
            zip.putNextEntry(ZipEntry(MANIFEST_NAME))
            zip.write(manifestJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        return exportedCount
    }

    /**
     * Safely extracts supported PDF/TXT/DOCX entries from a `.zip` pack into [tempDir].
     * Protects against zip-slip path traversal and ignores unsupported/hidden files.
     */
    fun extractPackEntries(
        inputStream: InputStream,
        tempDir: File,
        maxEntries: Int = 100
    ): List<ExtractedEntry> {
        tempDir.mkdirs()
        val canonicalRoot = tempDir.canonicalPath
        val extracted = mutableListOf<ExtractedEntry>()

        ZipInputStream(inputStream).use { zip ->
            while (extracted.size < maxEntries) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                val rawName = entry.name.substringAfterLast('/').substringAfterLast('\\').trim()
                if (rawName.isBlank() ||
                    rawName.startsWith(".") ||
                    rawName.equals(MANIFEST_NAME, ignoreCase = true) ||
                    !isSafeFileName(rawName)
                ) {
                    zip.closeEntry()
                    continue
                }
                if (DocumentType.fromFileName(rawName) == null) {
                    zip.closeEntry()
                    continue
                }

                val safeName = "${System.currentTimeMillis()}_${extracted.size}_${sanitizeFileName(rawName)}"
                val outFile = File(tempDir, safeName)
                if (!outFile.canonicalPath.startsWith(canonicalRoot + File.separator)) {
                    zip.closeEntry()
                    continue
                }

                FileOutputStream(outFile).use { out ->
                    zip.copyTo(out, bufferSize = 32 * 1024)
                }
                zip.closeEntry()

                if (outFile.length() > 0L) {
                    extracted.add(ExtractedEntry(displayName = rawName, file = outFile))
                } else {
                    outFile.delete()
                }
            }
        }
        return extracted
    }

    fun isSafeFileName(name: String): Boolean {
        return !name.contains("..") && !name.contains('/') && !name.contains('\\') && !name.contains('\u0000')
    }

    fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }

    private fun uniqueSafeEntryName(original: String, usedLower: Set<String>): String {
        val base = sanitizeFileName(original.substringAfterLast('/').substringAfterLast('\\'))
        if (base.lowercase() !in usedLower) return base
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        val ext = if (dot > 0) base.substring(dot) else ""
        var counter = 2
        while ("${stem}_$counter$ext".lowercase() in usedLower) {
            counter++
        }
        return "${stem}_$counter$ext"
    }

    private fun escapeJson(raw: String): String {
        return raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ")
    }
}
