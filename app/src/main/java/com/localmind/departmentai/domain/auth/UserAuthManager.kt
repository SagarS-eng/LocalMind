package com.localmind.departmentai.domain.auth

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Base64

data class ManagedUser(
    val username: String,
    val displayName: String,
    val passwordSaltB64: String,
    val passwordHashB64: String,
    val department: String = "Department Knowledge Base",
    val isActive: Boolean = true,
    val canModifyDocs: Boolean = false,
    val allowGeneralAi: Boolean = true
)

/**
 * Pure crypto helper shared by UserAuthManager and JVM unit tests.
 */
object UserPasswordHasher {
    fun hashPassword(password: String, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        digest.update(password.toByteArray(Charsets.UTF_8))
        return digest.digest()
    }

    fun verify(password: String, saltB64: String, expectedHashB64: String): Boolean {
        return runCatching {
            val salt = Base64.getDecoder().decode(saltB64)
            val expected = Base64.getDecoder().decode(expectedHashB64)
            val actual = hashPassword(password, salt)
            MessageDigest.isEqual(actual, expected)
        }.getOrDefault(false)
    }
}

/**
 * Manages User-side authentication (user1, user2, user3, ...) pushed by the separate
 * LocalMindAdmin app (via signed pack or free open-source GitHub repo sync).
 * Stores ONLY salted SHA-256 hashes — zero plaintext passwords, zero Admin UI.
 */
class UserAuthManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _users = MutableStateFlow(loadUsers())
    val users: StateFlow<List<ManagedUser>> = _users.asStateFlow()

    private val _currentUser = MutableStateFlow(resolveSessionUser(_users.value))
    val currentUser: StateFlow<ManagedUser?> = _currentUser.asStateFlow()

    private val _deniedUsernames = MutableStateFlow(loadDeniedUsernames())
    val deniedUsernames: StateFlow<Set<String>> = _deniedUsernames.asStateFlow()

    private val _githubRepo = MutableStateFlow(prefs.getString(KEY_GITHUB_REPO, "") ?: "")
    val githubRepo: StateFlow<String> = _githubRepo.asStateFlow()

    private val _githubBranch = MutableStateFlow(prefs.getString(KEY_GITHUB_BRANCH, "main") ?: "main")
    val githubBranch: StateFlow<String> = _githubBranch.asStateFlow()

    fun hasManagedUsers(): Boolean = _users.value.isNotEmpty()

    fun signIn(username: String, password: String): Result<ManagedUser> {
        val cleanUser = username.trim().lowercase()
        if (_deniedUsernames.value.contains(cleanUser)) {
            return Result.failure(IllegalStateException("Access denied by Department Admin. Account \"$cleanUser\" cannot be used."))
        }
        val found = _users.value.firstOrNull { it.username.lowercase() == cleanUser }
            ?: return Result.failure(IllegalArgumentException("No account found for \"$cleanUser\". Tap Create Account to register."))
        if (!found.isActive) {
            return Result.failure(IllegalStateException("Account \"$cleanUser\" is disabled by Admin."))
        }
        if (!UserPasswordHasher.verify(password, found.passwordSaltB64, found.passwordHashB64)) {
            return Result.failure(IllegalArgumentException("Incorrect password."))
        }
        prefs.edit().putString(KEY_ACTIVE_USER, found.username).apply()
        _currentUser.value = found
        return Result.success(found)
    }

    fun registerUser(username: String, displayName: String, password: String): Result<ManagedUser> {
        val cleanUser = username.trim().lowercase()
        if (cleanUser.length < 3 || cleanUser.contains(" ")) {
            return Result.failure(IllegalArgumentException("Enter a valid email or username (at least 3 characters, no spaces)."))
        }
        if (_deniedUsernames.value.contains(cleanUser)) {
            return Result.failure(IllegalStateException("Access for \"$cleanUser\" was denied by Admin. Re-registration is blocked until Admin restores access."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
        }
        if (_users.value.any { it.username.equals(cleanUser, ignoreCase = true) }) {
            return Result.failure(IllegalArgumentException("An account for \"$cleanUser\" already exists. Please Sign In."))
        }
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val hash = UserPasswordHasher.hashPassword(password, salt)
        val newUser = ManagedUser(
            username = cleanUser,
            displayName = displayName.trim().ifBlank { cleanUser.substringBefore("@") },
            passwordSaltB64 = Base64.getEncoder().encodeToString(salt),
            passwordHashB64 = Base64.getEncoder().encodeToString(hash),
            department = "Department Knowledge Base",
            isActive = true,
            canModifyDocs = false,
            allowGeneralAi = true
        )
        val updated = _users.value + newUser
        replaceUserDirectory(updated)
        prefs.edit().putString(KEY_ACTIVE_USER, newUser.username).apply()
        _currentUser.value = newUser
        return Result.success(newUser)
    }

    fun signOut() {
        prefs.edit().remove(KEY_ACTIVE_USER).apply()
        _currentUser.value = null
    }

    fun applyDeniedUsernames(denied: Set<String>) {
        val normalized = denied.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
        prefs.edit().putStringSet(KEY_DENIED_USERS, normalized).apply()
        _deniedUsernames.value = normalized
        val active = prefs.getString(KEY_ACTIVE_USER, null)?.lowercase()
        if (active != null && normalized.contains(active)) {
            signOut()
        }
    }

    fun replaceUserDirectory(newUsers: List<ManagedUser>) {
        val arr = JSONArray()
        newUsers.forEach { u ->
            arr.put(
                JSONObject().apply {
                    put("username", u.username.trim().lowercase())
                    put("displayName", u.displayName.trim().ifBlank { u.username })
                    put("passwordSalt", u.passwordSaltB64)
                    put("passwordHash", u.passwordHashB64)
                    put("department", u.department)
                    put("isActive", u.isActive)
                    put("canModifyDocs", u.canModifyDocs)
                    put("allowGeneralAi", u.allowGeneralAi)
                }
            )
        }
        prefs.edit().putString(KEY_USERS_JSON, arr.toString()).apply()
        _users.value = newUsers

        val activeUsername = prefs.getString(KEY_ACTIVE_USER, null)?.lowercase()
        if (activeUsername != null) {
            val refreshed = newUsers.firstOrNull {
                it.username.equals(activeUsername, ignoreCase = true) &&
                    it.isActive &&
                    !_deniedUsernames.value.contains(activeUsername)
            }
            if (refreshed == null) {
                signOut()
            } else {
                _currentUser.value = refreshed
            }
        }
    }

    private fun loadDeniedUsernames(): Set<String> {
        return (prefs.getStringSet(KEY_DENIED_USERS, emptySet()) ?: emptySet())
            .map { it.trim().lowercase() }
            .toSet()
    }

    fun setGitHubSyncTarget(ownerRepo: String, branch: String) {
        val cleanRepo = ownerRepo.trim()
            .removePrefix("https://github.com/")
            .removeSuffix(".git")
            .trim('/')
        val cleanBranch = branch.trim().ifBlank { "main" }
        prefs.edit()
            .putString(KEY_GITHUB_REPO, cleanRepo)
            .putString(KEY_GITHUB_BRANCH, cleanBranch)
            .apply()
        _githubRepo.value = cleanRepo
        _githubBranch.value = cleanBranch
    }

    private fun resolveSessionUser(list: List<ManagedUser>): ManagedUser? {
        val active = prefs.getString(KEY_ACTIVE_USER, null) ?: return null
        return list.firstOrNull { it.username.equals(active, ignoreCase = true) && it.isActive }
    }

    private fun loadUsers(): List<ManagedUser> {
        val raw = prefs.getString(KEY_USERS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val uname = obj.optString("username", "").trim().lowercase()
                    val salt = obj.optString("passwordSalt", "")
                    val hash = obj.optString("passwordHash", "")
                    if (uname.isBlank() || salt.isBlank() || hash.isBlank()) continue
                    add(
                        ManagedUser(
                            username = uname,
                            displayName = obj.optString("displayName", uname).ifBlank { uname },
                            passwordSaltB64 = salt,
                            passwordHashB64 = hash,
                            department = obj.optString("department", "Department Knowledge Base"),
                            isActive = obj.optBoolean("isActive", true),
                            canModifyDocs = obj.optBoolean("canModifyDocs", false),
                            allowGeneralAi = obj.optBoolean("allowGeneralAi", true)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "localmind_user_auth"
        private const val KEY_USERS_JSON = "managed_users_json"
        private const val KEY_DENIED_USERS = "denied_usernames_set"
        private const val KEY_ACTIVE_USER = "active_username"
        private const val KEY_GITHUB_REPO = "github_sync_repo"
        private const val KEY_GITHUB_BRANCH = "github_sync_branch"
    }
}
