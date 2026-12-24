package com.localmind.departmentai

import com.localmind.departmentai.domain.admin.AdminAuthManager
import com.localmind.departmentai.domain.admin.VerifiedQa
import com.localmind.departmentai.domain.admin.VerifiedQaMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class AdminLogicTest {

    @Test
    fun pinHashIsDeterministicForSameSaltAndPin() {
        val salt = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        val h1 = AdminAuthManager.hashPin("2468", salt)
        val h2 = AdminAuthManager.hashPin("2468", salt)
        assertTrue(MessageDigest.isEqual(h1, h2))
    }

    @Test
    fun pinHashDiffersForDifferentSaltOrPin() {
        val saltA = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        val saltB = byteArrayOf(16, 15, 14, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1)
        val hA = AdminAuthManager.hashPin("1234", saltA)
        val hB = AdminAuthManager.hashPin("1234", saltB)
        val hWrong = AdminAuthManager.hashPin("1235", saltA)
        assertFalse(MessageDigest.isEqual(hA, hB))
        assertFalse(MessageDigest.isEqual(hA, hWrong))
    }

    @Test
    fun verifiedQaMatcherFindsExactAndKeywordMatches() {
        val items = listOf(
            VerifiedQa(
                id = 1,
                question = "What is the minimum attendance required?",
                keywords = "attendance, shortage, condonation, 75",
                answer = "Minimum 75% attendance is mandatory.",
                sourceLabel = "Academic Rules 2026"
            ),
            VerifiedQa(
                id = 2,
                question = "When do semester exams start?",
                keywords = "exam date, timetable, schedule",
                answer = "Semester exams begin on May 12.",
                sourceLabel = "Exam Circular"
            )
        )

        val exact = VerifiedQaMatcher.findBestMatch("What is the minimum attendance required?", items)
        assertNotNull(exact)
        assertEquals(1L, exact?.id)

        val fuzzy = VerifiedQaMatcher.findBestMatch("minimum attendance required", items)
        assertNotNull(fuzzy)
        assertEquals(1L, fuzzy?.id)

        val miss = VerifiedQaMatcher.findBestMatch("How to bake sourdough bread", items)
        assertNull(miss)
    }
}
