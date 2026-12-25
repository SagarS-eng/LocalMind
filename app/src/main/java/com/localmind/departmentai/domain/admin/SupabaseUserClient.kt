package com.localmind.departmentai.domain.admin

import android.content.Context
import com.localmind.departmentai.data.preferences.PreferencesStore
import com.localmind.departmentai.domain.auth.ManagedUser
import com.localmind.departmentai.domain.auth.UserAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CloudUserStatus(
    val username: String,
    val displayName: String,
    val status: String, // PENDING, ACTIVE, DISABLED, DENIED
    val passwordSaltB64: String,
    val passwordHashB64: String,
    val canModifyDocs: Boolean,
    val allowGeneralAi: Boolean
)

/**
 * Zero-dependency REST client for free open-source Supabase (PostgreSQL).
 * Handles automatic user registration requests (status = PENDING), automatic approval polling,
 * and automatic pull of notices, verified Q&As, policy, and denied-account blocklists.
 */
class SupabaseUserClient(context: Context) {

    private val prefs = context.getSharedPreferences("localmind_supabase_user", Context.MODE_PRIVATE)

    fun getUrl(): String = (prefs.getString(KEY_URL, "") ?: "").trim().trimEnd('/')
    fun getAnonKey(): String = (prefs.getString(KEY_ANON_KEY, "") ?: "").trim()
    fun getPendingUsername(): String? = prefs.getString(KEY_PENDING_USER, null)?.takeIf { it.isNotBlank() }

    fun isConfigured(): Boolean = getUrl().startsWith("http") && getAnonKey().isNotBlank()

    fun saveConfig(url: String, anonKey: String) {
        prefs.edit()
            .putString(KEY_URL, url.trim().trimEnd('/'))
            .putString(KEY_ANON_KEY, anonKey.trim())
            .apply()
    }

    fun setPendingUsername(username: String?) {
        val e = prefs.edit()
        if (username.isNullOrBlank()) e.remove(KEY_PENDING_USER) else e.putString(KEY_PENDING_USER, username.trim().lowercase())
        e.apply()
    }

    suspend fun submitRegistration(
        username: String,
        displayName: String,
        saltB64: String,
        hashB64: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isConfigured()) { "Configure Supabase Project URL & anon key first." }
            val clean = username.trim().lowercase()

            // First check if username already exists (especially DENIED!)
            val existing = fetchUserInternal(clean)
            if (existing != null) {
                when (existing.status.uppercase()) {
                    "DENIED" -> error("Access for \"$clean\" was permanently denied by Admin.")
                    "DISABLED" -> error("Account \"$clean\" is disabled by Admin.")
                    "ACTIVE" -> error("Account \"$clean\" is already approved. Please Sign In.")
                    else -> {
                        setPendingUsername(clean)
                        return@runCatching "PENDING"
                    }
                }
            }

            val body = JSONObject().apply {
                put("username", clean)
                put("display_name", displayName.trim().ifBlank { clean.substringBefore("@") })
                put("password_salt", saltB64)
                put("password_hash", hashB64)
                put("status", "PENDING")
                put("can_modify_docs", false)
                put("allow_general_ai", true)
                put("created_at", System.currentTimeMillis())
            }.toString()

            val resp = request("POST", "/rest/v1/localmind_users", body)
            if (resp.first !in 200..299) {
                error("Could not send registration (${resp.first}): ${resp.second.take(140)}")
            }
            setPendingUsername(clean)
            "PENDING"
        }
    }

    suspend fun checkUserStatus(username: String): Result<CloudUserStatus?> = withContext(Dispatchers.IO) {
        runCatching {
            require(isConfigured()) { "Cloud sync not configured." }
            fetchUserInternal(username.trim().lowercase())
        }
    }

    private fun fetchUserInternal(username: String): CloudUserStatus? {
        val enc = URLEncoder.encode(username, "UTF-8")
        val (code, text) = request(
            "GET",
            "/rest/v1/localmind_users?username=eq.$enc&select=username,display_name,status,password_salt,password_hash,can_modify_docs,allow_general_ai"
        )
        if (code !in 200..299) return null
        val arr = JSONArray(text)
        if (arr.length() == 0) return null
        val o = arr.getJSONObject(0)
        return CloudUserStatus(
            username = o.optString("username"),
            displayName = o.optString("display_name", username),
            status = o.optString("status", "PENDING").uppercase(),
            passwordSaltB64 = o.optString("password_salt"),
            passwordHashB64 = o.optString("password_hash"),
            canModifyDocs = o.optBoolean("can_modify_docs", false),
            allowGeneralAi = o.optBoolean("allow_general_ai", true)
        )
    }

    suspend fun pullAllAndApply(
        adminRepository: AdminRepository,
        adminAuthManager: AdminAuthManager,
        userAuthManager: UserAuthManager,
        preferencesStore: PreferencesStore
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(isConfigured()) { "Cloud sync not configured." }

            // 1. Policy
            val (pCode, pBody) = request("GET", "/rest/v1/localmind_policy?id=eq.1")
            if (pCode in 200..299) {
                val arr = JSONArray(pBody)
                if (arr.length() > 0) {
                    val p = arr.getJSONObject(0)
                    adminAuthManager.setLibraryLocked(p.optBoolean("library_locked", false))
                    adminAuthManager.setAllowGeneralAiFallback(p.optBoolean("allow_general_ai_fallback", true))
                    val dept = p.optString("department_name", "").takeIf { it.isNotBlank() }
                    if (dept != null) {
                        val cur = preferencesStore.loadSettings()
                        preferencesStore.saveSettings(cur.copy(departmentName = dept))
                    }
                }
            }

            // 2. Notices
            val notices = mutableListOf<AdminNotice>()
            val (nCode, nBody) = request("GET", "/rest/v1/localmind_notices?order=is_pinned.desc,created_at.desc")
            if (nCode in 200..299) {
                val arr = JSONArray(nBody)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    notices.add(
                        AdminNotice(
                            id = o.optLong("id", i.toLong()),
                            title = o.optString("title"),
                            body = o.optString("body"),
                            category = o.optString("category", "GENERAL"),
                            isPinned = o.optBoolean("is_pinned", true),
                            createdAt = o.optLong("created_at", System.currentTimeMillis())
                        )
                    )
                }
            }

            // 3. Verified Q&A
            val qas = mutableListOf<VerifiedQa>()
            val (qCode, qBody) = request("GET", "/rest/v1/localmind_verified_qa?order=updated_at.desc")
            if (qCode in 200..299) {
                val arr = JSONArray(qBody)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    qas.add(
                        VerifiedQa(
                            id = o.optLong("id", i.toLong()),
                            question = o.optString("question"),
                            keywords = o.optString("keywords", ""),
                            answer = o.optString("answer"),
                            sourceLabel = o.optString("source_label", "").takeIf { it.isNotBlank() },
                            updatedAt = o.optLong("updated_at", System.currentTimeMillis())
                        )
                    )
                }
            }
            adminRepository.replaceSyncedContent(notices, qas)

            // 4. Users + Denied list
            val (uCode, uBody) = request("GET", "/rest/v1/localmind_users")
            if (uCode in 200..299) {
                val arr = JSONArray(uBody)
                val denied = mutableSetOf<String>()
                val syncedUsers = mutableListOf<ManagedUser>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val uname = o.optString("username", "").trim().lowercase()
                    val status = o.optString("status", "PENDING").uppercase()
                    if (uname.isBlank()) continue
                    if (status == "DENIED") denied.add(uname)
                    val salt = o.optString("password_salt", "")
                    val hash = o.optString("password_hash", "")
                    if (status == "ACTIVE" && salt.isNotBlank() && hash.isNotBlank()) {
                        syncedUsers.add(
                            ManagedUser(
                                username = uname,
                                displayName = o.optString("display_name", uname),
                                passwordSaltB64 = salt,
                                passwordHashB64 = hash,
                                department = o.optString("department", "Department Knowledge Base"),
                                isActive = true,
                                canModifyDocs = o.optBoolean("can_modify_docs", false),
                                allowGeneralAi = o.optBoolean("allow_general_ai", true)
                            )
                        )
                    }
                }
                userAuthManager.applyDeniedUsernames(denied)
                userAuthManager.replaceUserDirectory(syncedUsers)
            }
            "Synced ${notices.size} notices, ${qas.size} verified Q&As."
        }
    }

    private fun request(method: String, path: String, jsonBody: String? = null): Pair<Int, String> {
        val url = URL(getUrl() + path)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("apikey", getAnonKey())
            setRequestProperty("Authorization", "Bearer ${getAnonKey()}")
            setRequestProperty("Accept", "application/json")
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Prefer", "return=minimal")
            }
        }
        return try {
            if (jsonBody != null) {
                conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            code to text
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val KEY_URL = "supabase_url"
        private const val KEY_ANON_KEY = "supabase_anon_key"
        private const val KEY_PENDING_USER = "pending_username"
    }
}
