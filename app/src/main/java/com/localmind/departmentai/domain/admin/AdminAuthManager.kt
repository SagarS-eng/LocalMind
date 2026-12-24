package com.localmind.departmentai.domain.admin

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Local Role-Based Access Control (Admin vs User) backed by a salted SHA-256 PIN hash.
 * Controls:
 * - Admin Console access (PIN-gated)
 * - Document Library Read-Only Lock (when locked, only Admin can import/delete documents)
 * - General AI Fallback Policy (Admin can restrict answers strictly to verified/document sources)
 */
class AdminAuthManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _isAdminUnlocked = MutableStateFlow(false)
    val isAdminUnlocked: StateFlow<Boolean> = _isAdminUnlocked.asStateFlow()

    private val _isPinConfigured = MutableStateFlow(hasPin())
    val isPinConfigured: StateFlow<Boolean> = _isPinConfigured.asStateFlow()

    private val _isLibraryLocked = MutableStateFlow(prefs.getBoolean(KEY_LIBRARY_LOCKED, false))
    val isLibraryLocked: StateFlow<Boolean> = _isLibraryLocked.asStateFlow()

    private val _allowGeneralAiFallback = MutableStateFlow(prefs.getBoolean(KEY_ALLOW_GENERAL_AI, true))
    val allowGeneralAiFallback: StateFlow<Boolean> = _allowGeneralAiFallback.asStateFlow()

    fun hasPin(): Boolean {
        return !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank() &&
            !prefs.getString(KEY_PIN_SALT, null).isNullOrBlank()
    }

    fun setupPin(pin: String): Result<Unit> = runCatching {
        val clean = pin.trim()
        require(clean.length in 4..8 && clean.all { it.isDigit() }) {
            "Admin PIN must be 4 to 8 digits."
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(clean, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.getEncoder().encodeToString(salt))
            .putString(KEY_PIN_HASH, Base64.getEncoder().encodeToString(hash))
            .apply()
        _isPinConfigured.value = true
        _isAdminUnlocked.value = true
    }

    fun verifyAndUnlock(pin: String): Boolean {
        val saltB64 = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val expectedB64 = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val salt = runCatching { Base64.getDecoder().decode(saltB64) }.getOrNull() ?: return false
        val expected = runCatching { Base64.getDecoder().decode(expectedB64) }.getOrNull() ?: return false
        val actual = hashPin(pin.trim(), salt)
        val ok = MessageDigest.isEqual(actual, expected)
        if (ok) {
            _isAdminUnlocked.value = true
        }
        return ok
    }

    fun changePin(currentPin: String, newPin: String): Result<Unit> = runCatching {
        require(verifyAndUnlock(currentPin)) { "Current PIN is incorrect." }
        setupPin(newPin).getOrThrow()
    }

    fun lockAdminSession() {
        _isAdminUnlocked.value = false
    }

    fun setLibraryLocked(locked: Boolean) {
        prefs.edit().putBoolean(KEY_LIBRARY_LOCKED, locked).apply()
        _isLibraryLocked.value = locked
    }

    fun setAllowGeneralAiFallback(allowed: Boolean) {
        prefs.edit().putBoolean(KEY_ALLOW_GENERAL_AI, allowed).apply()
        _allowGeneralAiFallback.value = allowed
    }

    fun canModifyDocuments(): Boolean {
        return !_isLibraryLocked.value || _isAdminUnlocked.value
    }

    fun getTrustedPublicKey(): String? {
        return prefs.getString(KEY_TRUSTED_PUBKEY, null)?.takeIf { it.isNotBlank() }
    }

    fun setTrustedPublicKey(spkiBase64: String?) {
        val edit = prefs.edit()
        if (spkiBase64.isNullOrBlank()) edit.remove(KEY_TRUSTED_PUBKEY) else edit.putString(KEY_TRUSTED_PUBKEY, spkiBase64.trim())
        edit.apply()
    }

    companion object {
        private const val PREFS_NAME = "localmind_admin_auth"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_LIBRARY_LOCKED = "library_locked"
        private const val KEY_ALLOW_GENERAL_AI = "allow_general_ai"
        private const val KEY_TRUSTED_PUBKEY = "trusted_admin_pubkey"

        fun hashPin(pin: String, salt: ByteArray): ByteArray {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(salt)
            digest.update(pin.toByteArray(Charsets.UTF_8))
            return digest.digest()
        }
    }
}
