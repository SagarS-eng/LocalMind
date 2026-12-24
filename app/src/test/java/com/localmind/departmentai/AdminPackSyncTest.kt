package com.localmind.departmentai

import com.localmind.departmentai.domain.admin.AdminPackCrypto
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class AdminPackSyncTest {

    @Test
    fun verifiesValidAndRejectsTamperedEcdsaSignature() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(256)
        val kp = kpg.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)

        val payload = """{"schemaVersion":1,"departmentName":"CS Dept"}""".toByteArray(Charsets.UTF_8)
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(kp.private)
        signer.update(payload)
        val sigB64 = Base64.getEncoder().encodeToString(signer.sign())

        assertTrue(AdminPackCrypto.verifyWebCryptoOrDerSignature(payload, sigB64, pubB64))

        val tampered = """{"schemaVersion":1,"departmentName":"Hacked"}""".toByteArray(Charsets.UTF_8)
        assertFalse(AdminPackCrypto.verifyWebCryptoOrDerSignature(tampered, sigB64, pubB64))
    }

    @Test
    fun convertsP1363WebCryptoSignatureToValidDer() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(256)
        val kp = kpg.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)

        val payload = """{"schemaVersion":1,"departmentName":"ECE Dept"}""".toByteArray(Charsets.UTF_8)
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(kp.private)
        signer.update(payload)
        val der = signer.sign()

        // Extract raw 64-byte IEEE P1363 (r || s) as Web Crypto API emits
        val raw64 = derToP1363(der)
        val rawB64 = Base64.getEncoder().encodeToString(raw64)

        assertTrue(AdminPackCrypto.verifyWebCryptoOrDerSignature(payload, rawB64, pubB64))
    }

    private fun derToP1363(der: ByteArray): ByteArray {
        val out = ByteArray(64)
        var idx = 2
        val rLen = der[idx + 1].toInt() and 0xFF
        val rBytes = der.copyOfRange(idx + 2, idx + 2 + rLen)
        idx += 2 + rLen
        val sLen = der[idx + 1].toInt() and 0xFF
        val sBytes = der.copyOfRange(idx + 2, idx + 2 + sLen)

        copyRightAligned(rBytes, out, 0)
        copyRightAligned(sBytes, out, 32)
        return out
    }

    private fun copyRightAligned(src: ByteArray, dst: ByteArray, dstOffset: Int) {
        val start = if (src.size > 32) src.size - 32 else 0
        val copyLen = src.size - start
        System.arraycopy(src, start, dst, dstOffset + (32 - copyLen), copyLen)
    }
}
