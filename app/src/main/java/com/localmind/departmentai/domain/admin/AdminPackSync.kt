package com.localmind.departmentai.domain.admin

import android.content.Context
import android.net.Uri
import com.localmind.departmentai.data.preferences.PreferencesStore
import com.localmind.departmentai.data.repository.DocumentRepository
import com.localmind.departmentai.domain.auth.ManagedUser
import com.localmind.departmentai.domain.auth.UserAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.ZipInputStream

data class AdminSyncResult(
    val departmentName: String?,
    val noticesCount: Int,
    val verifiedQaCount: Int,
    val libraryLocked: Boolean,
    val allowGeneralAiFallback: Boolean,
    val signatureVerified: Boolean,
    val documentsImported: Int
)

/**
 * Pure cryptographic + JSON helpers for verifying and parsing bundles exported by the
 * standalone open-source LocalMind Admin Dashboard (ECDSA P-256 / SHA256withECDSA).
 */
object AdminPackCrypto {

    fun verifyEcdsaSignature(
        payloadBytes: ByteArray,
        signatureB64: String,
        publicKeySpkiB64: String
    ): Boolean {
        return runCatching {
            val cleanKey = publicKeySpkiB64
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replace("\\s".toRegex(), "")
            val keyBytes = Base64.getDecoder().decode(cleanKey)
            val sigBytes = Base64.getDecoder().decode(signatureB64.trim())
            val keySpec = X509EncodedKeySpec(keyBytes)
            val publicKey = KeyFactory.getInstance("EC").generatePublic(keySpec)
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(publicKey)
            verifier.update(payloadBytes)
            verifier.verify(sigBytes)
        }.getOrDefault(false)
    }

    /**
     * Converts raw IEEE P1363 (r||s, 64 bytes — output of Web Crypto API ECDSA P-256)
     * into ASN.1 DER format if needed, since Java's SHA256withECDSA expects DER.
     */
    fun verifyWebCryptoOrDerSignature(
        payloadBytes: ByteArray,
        signatureB64: String,
        publicKeySpkiB64: String
    ): Boolean {
        if (verifyEcdsaSignature(payloadBytes, signatureB64, publicKeySpkiB64)) {
            return true
        }
        return runCatching {
            val raw = Base64.getDecoder().decode(signatureB64.trim())
            if (raw.size != 64) return@runCatching false
            val der = p1363ToDer(raw)
            val derB64 = Base64.getEncoder().encodeToString(der)
            verifyEcdsaSignature(payloadBytes, derB64, publicKeySpkiB64)
        }.getOrDefault(false)
    }

    internal fun p1363ToDer(raw64: ByteArray): ByteArray {
        require(raw64.size == 64)
        val r = toDerInt(raw64.copyOfRange(0, 32))
        val s = toDerInt(raw64.copyOfRange(32, 64))
        val seqLen = r.size + s.size
        val out = ByteArrayOutputStream(2 + seqLen)
        out.write(0x30)
        out.write(seqLen)
        out.write(r)
        out.write(s)
        return out.toByteArray()
    }

    private fun toDerInt(unsigned: ByteArray): ByteArray {
        var offset = 0
        while (offset < unsigned.size - 1 && unsigned[offset] == 0.toByte()) {
            offset++
        }
        val needsLeadingZero = (unsigned[offset].toInt() and 0x80) != 0
        val len = (unsigned.size - offset) + if (needsLeadingZero) 1 else 0
        val out = ByteArrayOutputStream(2 + len)
        out.write(0x02)
        out.write(len)
        if (needsLeadingZero) out.write(0x00)
        out.write(unsigned, offset, unsigned.size - offset)
        return out.toByteArray()
    }
}

data class ParsedAdminConfig(
    val schemaVersion: Int,
    val departmentName: String?,
    val libraryLocked: Boolean,
    val allowGeneralAiFallback: Boolean,
    val publicKeySpkiB64: String?,
    val githubRepo: String? = null,
    val githubBranch: String? = null,
    val notices: List<AdminNotice>,
    val verifiedQas: List<VerifiedQa>,
    val users: List<ManagedUser> = emptyList(),
    val deniedUsernames: Set<String> = emptySet()
)

object AdminPackParser {
    fun parse(jsonText: String): ParsedAdminConfig {
        val root = JSONObject(jsonText)
        val schema = root.optInt("schemaVersion", 1)
        val dept = root.optString("departmentName", "").takeIf { it.isNotBlank() }
        val policy = root.optJSONObject("policy")
        val libraryLocked = policy?.optBoolean("libraryLocked", false) ?: root.optBoolean("libraryLocked", false)
        val allowGeneralAi = policy?.optBoolean("allowGeneralAiFallback", true)
            ?: root.optBoolean("allowGeneralAiFallback", true)
        val pubKey = root.optString("publicKey", "").takeIf { it.isNotBlank() }
        val gh = root.optJSONObject("githubSync")
        val ghRepo = gh?.optString("repo", "")?.takeIf { it.isNotBlank() }
        val ghBranch = gh?.optString("branch", "main")?.takeIf { it.isNotBlank() }

        val notices = mutableListOf<AdminNotice>()
        val noticesArr = root.optJSONArray("notices")
        if (noticesArr != null) {
            for (i in 0 until noticesArr.length()) {
                val obj = noticesArr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                val body = obj.optString("body", "").trim()
                if (title.isBlank() || body.isBlank()) continue
                notices.add(
                    AdminNotice(
                        title = title,
                        body = body,
                        category = obj.optString("category", "GENERAL").uppercase().ifBlank { "GENERAL" },
                        isPinned = obj.optBoolean("isPinned", false),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }

        val qas = mutableListOf<VerifiedQa>()
        val qasArr = root.optJSONArray("verifiedQas")
        if (qasArr != null) {
            for (i in 0 until qasArr.length()) {
                val obj = qasArr.optJSONObject(i) ?: continue
                val q = obj.optString("question", "").trim()
                val a = obj.optString("answer", "").trim()
                if (q.isBlank() || a.isBlank()) continue
                qas.add(
                    VerifiedQa(
                        question = q,
                        keywords = obj.optString("keywords", "").trim(),
                        answer = a,
                        sourceLabel = obj.optString("sourceLabel", "").takeIf { it.isNotBlank() },
                        hitCount = 0,
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
            }
        }

        val users = mutableListOf<ManagedUser>()
        val usersArr = root.optJSONArray("users")
        if (usersArr != null) {
            for (i in 0 until usersArr.length()) {
                val obj = usersArr.optJSONObject(i) ?: continue
                val uname = obj.optString("username", "").trim().lowercase()
                val salt = obj.optString("passwordSalt", "")
                val hash = obj.optString("passwordHash", "")
                if (uname.isBlank() || salt.isBlank() || hash.isBlank()) continue
                users.add(
                    ManagedUser(
                        username = uname,
                        displayName = obj.optString("displayName", uname).ifBlank { uname },
                        passwordSaltB64 = salt,
                        passwordHashB64 = hash,
                        department = obj.optString("department", dept ?: "Department Knowledge Base"),
                        isActive = obj.optBoolean("isActive", true),
                        canModifyDocs = obj.optBoolean("canModifyDocs", false),
                        allowGeneralAi = obj.optBoolean("allowGeneralAi", true)
                    )
                )
            }
        }

        val deniedSet = mutableSetOf<String>()
        val deniedArr = root.optJSONArray("deniedUsernames")
        if (deniedArr != null) {
            for (i in 0 until deniedArr.length()) {
                val uname = deniedArr.optString(i, "").trim().lowercase()
                if (uname.isNotBlank()) deniedSet.add(uname)
            }
        }

        return ParsedAdminConfig(
            schemaVersion = schema,
            departmentName = dept,
            libraryLocked = libraryLocked,
            allowGeneralAiFallback = allowGeneralAi,
            publicKeySpkiB64 = pubKey,
            githubRepo = ghRepo,
            githubBranch = ghBranch,
            notices = notices,
            verifiedQas = qas,
            users = users,
            deniedUsernames = deniedSet
        )
    }
}

class AdminPackSync(
    private val context: Context,
    private val adminAuthManager: AdminAuthManager,
    private val userAuthManager: UserAuthManager,
    private val adminRepository: AdminRepository,
    private val preferencesStore: PreferencesStore,
    private val documentRepository: DocumentRepository
) {

    suspend fun syncFromGitHub(ownerRepo: String, branch: String = "main"): Result<AdminSyncResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanRepo = ownerRepo.trim()
                    .removePrefix("https://github.com/")
                    .removeSuffix(".git")
                    .trim('/')
                require(cleanRepo.contains("/") && !cleanRepo.contains("..")) {
                    "Enter a valid GitHub repo in owner/repo format."
                }
                val cleanBranch = branch.trim().ifBlank { "main" }
                val url = URL("https://raw.githubusercontent.com/$cleanRepo/$cleanBranch/localmind-admin-pack.json")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    requestMethod = "GET"
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        error("GitHub returned HTTP $code for $cleanRepo/$cleanBranch/localmind-admin-pack.json")
                    }
                    val bytes = conn.inputStream.use { it.readBytes() }
                    userAuthManager.setGitHubSyncTarget(cleanRepo, cleanBranch)
                    applyRawBytes(bytes, isZip = false, zipUri = null)
                } finally {
                    conn.disconnect()
                }
            }
        }

    suspend fun importSyncPack(uri: Uri): Result<AdminSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read selected sync file.")
            val isZip = rawBytes.size >= 4 &&
                rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte()
            applyRawBytes(rawBytes, isZip = isZip, zipUri = uri)
        }
    }

    private suspend fun applyRawBytes(rawBytes: ByteArray, isZip: Boolean, zipUri: Uri?): AdminSyncResult {
        var configBytes: ByteArray? = null
        var sigText: String? = null
        var docsImported = 0

        if (isZip) {
            ZipInputStream(rawBytes.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory && !name.contains("..")) {
                        when {
                            name.equals("admin_config.json", ignoreCase = true) ||
                                name.endsWith("/admin_config.json", ignoreCase = true) -> {
                                configBytes = zis.readBytes()
                            }
                            name.equals("admin_config.sig", ignoreCase = true) ||
                                name.endsWith("/admin_config.sig", ignoreCase = true) -> {
                                sigText = zis.readBytes().toString(Charsets.UTF_8).trim()
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } else {
            val text = rawBytes.toString(Charsets.UTF_8)
            val maybeEnv = runCatching { JSONObject(text) }.getOrNull()
            if (maybeEnv != null && maybeEnv.has("payload") && maybeEnv.has("signature")) {
                val payloadStr = maybeEnv.getString("payload")
                configBytes = payloadStr.toByteArray(Charsets.UTF_8)
                sigText = maybeEnv.getString("signature").trim()
            } else {
                configBytes = rawBytes
            }
        }

        val payload = configBytes ?: error("No admin_config.json found in selected pack.")
        val configText = payload.toString(Charsets.UTF_8)
        val parsed = AdminPackParser.parse(configText)

        val pinnedKey = adminAuthManager.getTrustedPublicKey()
        var signatureVerified = false

        if (!pinnedKey.isNullOrBlank()) {
            val sig = sigText ?: error("Unsigned pack rejected: this device trusts an Admin signing key.")
            signatureVerified = AdminPackCrypto.verifyWebCryptoOrDerSignature(payload, sig, pinnedKey)
            if (!signatureVerified) {
                error("Signature verification failed: pack was altered or not signed by your Admin app.")
            }
        } else if (!sigText.isNullOrBlank() && !parsed.publicKeySpkiB64.isNullOrBlank()) {
            val ok = AdminPackCrypto.verifyWebCryptoOrDerSignature(payload, sigText!!, parsed.publicKeySpkiB64)
            if (!ok) {
                error("Invalid cryptographic signature in Admin pack.")
            }
            adminAuthManager.setTrustedPublicKey(parsed.publicKeySpkiB64)
            signatureVerified = true
        }

        adminRepository.replaceSyncedContent(parsed.notices, parsed.verifiedQas)
        adminAuthManager.setLibraryLocked(parsed.libraryLocked)
        adminAuthManager.setAllowGeneralAiFallback(parsed.allowGeneralAiFallback)
        userAuthManager.applyDeniedUsernames(parsed.deniedUsernames)
        if (parsed.users.isNotEmpty()) {
            userAuthManager.replaceUserDirectory(parsed.users)
        }
        if (!parsed.githubRepo.isNullOrBlank()) {
            userAuthManager.setGitHubSyncTarget(parsed.githubRepo, parsed.githubBranch ?: "main")
        }
        parsed.departmentName?.let { dept ->
            val cur = preferencesStore.loadSettings()
            preferencesStore.saveSettings(cur.copy(departmentName = dept))
        }

        if (isZip && zipUri != null) {
            val summary = documentRepository.importDepartmentPack(zipUri).getOrNull()
            docsImported = summary?.importedCount ?: 0
        }

        return AdminSyncResult(
            departmentName = parsed.departmentName,
            noticesCount = parsed.notices.size,
            verifiedQaCount = parsed.verifiedQas.size,
            libraryLocked = parsed.libraryLocked,
            allowGeneralAiFallback = parsed.allowGeneralAiFallback,
            signatureVerified = signatureVerified,
            documentsImported = docsImported
        )
    }

    suspend fun exportUsageReport(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            adminRepository.refreshAll()
            val stats = adminRepository.analytics.value
            val dept = preferencesStore.loadSettings().departmentName
            val root = JSONObject().apply {
                put("schemaVersion", 1)
                put("exportedAt", System.currentTimeMillis())
                put("departmentName", dept)
                put("totalQueries", stats.totalQueries)
                put("verifiedHits", stats.verifiedHits)
                put("ragHits", stats.ragHits)
                put("localAiHits", stats.localAiHits)
                put("unsupportedCount", stats.unsupportedCount)
                put("avgLatencyMs", stats.avgLatencyMs)
                val usersList = userAuthManager.users.value
                put("registeredUsersCount", usersList.size)
                val accArr = JSONArray()
                usersList.forEach { u ->
                    accArr.put(
                        JSONObject().apply {
                            put("username", u.username)
                            put("displayName", u.displayName)
                            put("isActive", u.isActive)
                        }
                    )
                }
                put("accounts", accArr)
                val logsArr = JSONArray()
                stats.recentLogs.forEach { log ->
                    logsArr.put(
                        JSONObject().apply {
                            put("query", log.query)
                            put("route", log.route)
                            put("latencyMs", log.latencyMs)
                            put("createdAt", log.createdAt)
                        }
                    )
                }
                put("recentLogs", logsArr)
            }
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: error("Could not write usage report.")
            stats.totalQueries
        }
    }
}
