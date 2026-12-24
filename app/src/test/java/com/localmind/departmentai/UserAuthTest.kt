package com.localmind.departmentai

import com.localmind.departmentai.domain.auth.UserPasswordHasher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class UserAuthTest {

    @Test
    fun verifiesValidAndRejectsInvalidSaltedUserPassword() {
        val salt = byteArrayOf(10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 110, 120, 1, 2, 3, 4)
        val saltB64 = Base64.getEncoder().encodeToString(salt)
        val hashB64 = Base64.getEncoder().encodeToString(UserPasswordHasher.hashPassword("user1pass", salt))

        assertTrue(UserPasswordHasher.verify("user1pass", saltB64, hashB64))
        assertFalse(UserPasswordHasher.verify("wrongpass", saltB64, hashB64))
    }
}
