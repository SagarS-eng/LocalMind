package com.localmind.departmentai

import com.localmind.departmentai.domain.documents.DepartmentPackManager
import com.localmind.departmentai.domain.model.DepartmentDocument
import com.localmind.departmentai.domain.model.DocumentStatus
import com.localmind.departmentai.domain.model.DocumentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DepartmentPackTest {

    @Test
    fun exportAndExtract_roundTripsSupportedDocumentsAndManifest() {
        val tempSrc = File.createTempFile("dept_syllabus", ".txt").apply {
            writeText("CS101 Syllabus: Algorithms and Data Structures.")
            deleteOnExit()
        }
        val doc = DepartmentDocument(
            id = 1L,
            name = "CS101_Syllabus.txt",
            storedPath = tempSrc.absolutePath,
            type = DocumentType.TXT,
            sizeBytes = tempSrc.length(),
            sha256 = "abc123",
            pageCount = 1,
            chunkCount = 1,
            status = DocumentStatus.READY
        )

        val baos = ByteArrayOutputStream()
        val exported = DepartmentPackManager.exportPack("CS Dept", listOf(doc), baos)
        assertEquals(1, exported)

        val extractDir = createTempDir("localmind_pack_test")
        try {
            val entries = DepartmentPackManager.extractPackEntries(
                ByteArrayInputStream(baos.toByteArray()),
                extractDir
            )
            assertEquals(1, entries.size)
            assertEquals("CS101_Syllabus.txt", entries.first().displayName)
            assertTrue(entries.first().file.readText().contains("Algorithms"))
        } finally {
            extractDir.deleteRecursively()
        }
    }

    @Test
    fun extractPackEntries_blocksZipSlipAndUnsupportedFiles() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("../../evil.txt"))
            zip.write("malicious".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("script.exe"))
            zip.write("binary".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Valid_Notice.txt"))
            zip.write("Exam starts Monday.".toByteArray())
            zip.closeEntry()
        }

        assertFalse(DepartmentPackManager.isSafeFileName("../escape.txt"))
        val extractDir = createTempDir("localmind_pack_sec")
        try {
            val entries = DepartmentPackManager.extractPackEntries(
                ByteArrayInputStream(baos.toByteArray()),
                extractDir
            )
            // evil.txt is stripped to basename (no directory escape) and script.exe is rejected
            assertTrue(entries.all { it.file.canonicalPath.startsWith(extractDir.canonicalPath) })
            assertTrue(entries.none { it.displayName.endsWith(".exe") })
            assertTrue(entries.any { it.displayName == "Valid_Notice.txt" })
        } finally {
            extractDir.deleteRecursively()
        }
    }
}
