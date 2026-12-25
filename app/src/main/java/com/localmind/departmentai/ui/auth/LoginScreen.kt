package com.localmind.departmentai.ui.auth

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.localmind.departmentai.LocalMindApp
import com.localmind.departmentai.domain.auth.UserPasswordHasher
import com.localmind.departmentai.ui.components.BannerTone
import com.localmind.departmentai.ui.components.ModelStatusPill
import com.localmind.departmentai.ui.components.StatusBanner
import com.localmind.departmentai.ui.theme.LinearTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.util.Base64

@Composable
fun UserLoginScreen(
    app: LocalMindApp
) {
    val tokens = LinearTheme.tokens
    val scope = rememberCoroutineScope()
    val users by app.userAuthManager.users.collectAsStateWithLifecycle()

    var mode by remember { mutableIntStateOf(if (users.isEmpty()) 1 else 0) }
    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }

    // Supabase auto-sync config (free open-source PostgreSQL)
    var sbUrl by remember { mutableStateOf(app.supabaseUserClient.getUrl()) }
    var sbKey by remember { mutableStateOf(app.supabaseUserClient.getAnonKey()) }
    var showServerConfig by remember { mutableStateOf(!app.supabaseUserClient.isConfigured()) }
    var pendingUsername by remember { mutableStateOf(app.supabaseUserClient.getPendingUsername()) }

    // Automatic approval polling every 6 seconds while waiting for Admin approval
    LaunchedEffect(pendingUsername, sbUrl, sbKey) {
        val pending = pendingUsername ?: return@LaunchedEffect
        if (!app.supabaseUserClient.isConfigured()) return@LaunchedEffect
        while (pendingUsername == pending) {
            app.supabaseUserClient.checkUserStatus(pending).onSuccess { remote ->
                if (remote != null) {
                    when (remote.status) {
                        "ACTIVE" -> {
                            app.supabaseUserClient.setPendingUsername(null)
                            pendingUsername = null
                            app.supabaseUserClient.pullAllAndApply(
                                app.adminRepository,
                                app.adminAuthManager,
                                app.userAuthManager,
                                app.preferencesStore
                            )
                            statusMsg = "Approved by Admin! Please sign in with your password."
                            isError = false
                            mode = 0
                            username = pending
                        }
                        "DENIED" -> {
                            app.supabaseUserClient.setPendingUsername(null)
                            pendingUsername = null
                            app.userAuthManager.applyDeniedUsernames(setOf(pending))
                            statusMsg = "Access for \"$pending\" was permanently denied by Admin."
                            isError = true
                        }
                        "DISABLED" -> {
                            app.supabaseUserClient.setPendingUsername(null)
                            pendingUsername = null
                            statusMsg = "Account \"$pending\" is disabled by Admin."
                            isError = true
                        }
                    }
                }
            }
            delay(6000L)
        }
    }

    val packPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isBusy = true
                app.adminPackSync.importSyncPack(uri)
                    .onSuccess { res ->
                        statusMsg = "Synced ${res.noticesCount} notices, ${res.verifiedQaCount} Q&As. Sign in now."
                        isError = false
                        mode = 0
                    }
                    .onFailure { err ->
                        statusMsg = err.message ?: "Pack import failed."
                        isError = true
                    }
                isBusy = false
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = tokens.text,
        unfocusedTextColor = tokens.text,
        focusedBorderColor = tokens.accent,
        unfocusedBorderColor = tokens.border,
        focusedLabelColor = tokens.accent,
        unfocusedLabelColor = tokens.textMuted,
        cursorColor = tokens.accent
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("LocalMind", style = MaterialTheme.typography.titleLarge, color = tokens.text)
                ModelStatusPill(
                    label = when {
                        pendingUsername != null -> "PENDING APPROVAL"
                        mode == 0 -> "SIGN IN"
                        else -> "REGISTER"
                    },
                    dotColor = when {
                        pendingUsername != null -> tokens.warning
                        else -> tokens.info
                    }
                )
            }

            statusMsg?.let { msg ->
                StatusBanner(
                    text = msg,
                    tone = if (isError) BannerTone.DANGER else BannerTone.SUCCESS
                )
            }

            if (pendingUsername != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tokens.surface,
                    border = BorderStroke(1.dp, tokens.warning),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Waiting for Admin Approval", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                        Text(
                            "Your registration request for \"$pendingUsername\" was sent automatically. This screen checks every 6 seconds and unlocks automatically once Admin approves.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        isBusy = true
                                        app.supabaseUserClient.checkUserStatus(pendingUsername!!)
                                            .onSuccess { remote ->
                                                when (remote?.status) {
                                                    "ACTIVE" -> {
                                                        val p = pendingUsername!!
                                                        app.supabaseUserClient.setPendingUsername(null)
                                                        pendingUsername = null
                                                        app.supabaseUserClient.pullAllAndApply(
                                                            app.adminRepository,
                                                            app.adminAuthManager,
                                                            app.userAuthManager,
                                                            app.preferencesStore
                                                        )
                                                        statusMsg = "Approved! Sign in now."
                                                        isError = false
                                                        username = p
                                                        mode = 0
                                                    }
                                                    "DENIED" -> {
                                                        val p = pendingUsername!!
                                                        app.supabaseUserClient.setPendingUsername(null)
                                                        pendingUsername = null
                                                        app.userAuthManager.applyDeniedUsernames(setOf(p))
                                                        statusMsg = "Access denied by Admin."
                                                        isError = true
                                                    }
                                                    else -> {
                                                        statusMsg = "Still pending Admin approval."
                                                        isError = false
                                                    }
                                                }
                                            }
                                            .onFailure {
                                                statusMsg = it.message ?: "Check failed."
                                                isError = true
                                            }
                                        isBusy = false
                                    }
                                },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.accentText)
                            ) { Text("Check Now") }
                            TextButton(onClick = {
                                app.supabaseUserClient.setPendingUsername(null)
                                pendingUsername = null
                                mode = 0
                            }) { Text("Back to Sign In", color = tokens.textMuted) }
                        }
                    }
                }
                return@Column
            }

            // Segmented Sign In / Create Account tabs
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Sign In", "Create Account").forEachIndexed { idx, label ->
                    val active = mode == idx
                    Surface(
                        onClick = {
                            mode = idx
                            statusMsg = null
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(6.dp),
                        color = if (active) tokens.interactive else tokens.background,
                        border = BorderStroke(1.dp, if (active) tokens.accent else tokens.border)
                    ) {
                        Box(modifier = Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (active) tokens.text else tokens.textMuted
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tokens.surface,
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (mode == 1) {
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Full Name") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Email or Username") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(if (mode == 0) "Password" else "Password (min 6 characters)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (mode == 1) {
                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it },
                            label = { Text("Confirm Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Button(
                        onClick = {
                            if (mode == 0) {
                                scope.launch {
                                    isBusy = true
                                    if (app.supabaseUserClient.isConfigured()) {
                                        app.supabaseUserClient.pullAllAndApply(
                                            app.adminRepository,
                                            app.adminAuthManager,
                                            app.userAuthManager,
                                            app.preferencesStore
                                        )
                                    }
                                    app.userAuthManager.signIn(username, password)
                                        .onFailure { err ->
                                            statusMsg = err.message ?: "Sign in failed."
                                            isError = true
                                        }
                                    isBusy = false
                                }
                            } else {
                                if (password != confirmPassword) {
                                    statusMsg = "Passwords do not match."
                                    isError = true
                                } else if (password.length < 6) {
                                    statusMsg = "Password must be at least 6 characters."
                                    isError = true
                                } else if (app.supabaseUserClient.isConfigured()) {
                                    scope.launch {
                                        isBusy = true
                                        val clean = username.trim().lowercase()
                                        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
                                        val hash = UserPasswordHasher.hashPassword(password, salt)
                                        app.supabaseUserClient.submitRegistration(
                                            username = clean,
                                            displayName = displayName,
                                            saltB64 = Base64.getEncoder().encodeToString(salt),
                                            hashB64 = Base64.getEncoder().encodeToString(hash)
                                        ).onSuccess {
                                            pendingUsername = clean
                                            statusMsg = "Request sent to Admin automatically! Waiting for approval."
                                            isError = false
                                        }.onFailure { err ->
                                            statusMsg = err.message ?: "Could not submit request."
                                            isError = true
                                        }
                                        isBusy = false
                                    }
                                } else {
                                    app.userAuthManager.registerUser(username, displayName, password)
                                        .onFailure { err ->
                                            statusMsg = err.message ?: "Registration failed."
                                            isError = true
                                        }
                                }
                            }
                        },
                        enabled = !isBusy && username.isNotBlank() && password.isNotBlank() &&
                            (mode == 0 || confirmPassword.isNotBlank()),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.accentText),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                isBusy -> "Please wait…"
                                mode == 0 -> "Sign In"
                                app.supabaseUserClient.isConfigured() -> "Request Access (Send to Admin)"
                                else -> "Create Local Account"
                            }
                        )
                    }
                    Text(
                        text = if (app.supabaseUserClient.isConfigured()) {
                            "Auto-sync connected · $sbUrl"
                        } else {
                            "${users.size} local account${if (users.size == 1) "" else "s"} · Connect Supabase below for automatic Admin approval."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = tokens.border, modifier = Modifier.padding(vertical = 4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Auto-Sync Server (Supabase Free)", style = MaterialTheme.typography.labelMedium, color = tokens.textMuted)
                TextButton(onClick = { showServerConfig = !showServerConfig }) {
                    Text(if (showServerConfig) "Hide" else "Configure", color = tokens.accent)
                }
            }

            if (showServerConfig) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tokens.surface,
                    border = BorderStroke(1.dp, tokens.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sbUrl,
                            onValueChange = { sbUrl = it },
                            label = { Text("Supabase Project URL") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = sbKey,
                            onValueChange = { sbKey = it },
                            label = { Text("Supabase anon public key") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    app.supabaseUserClient.saveConfig(sbUrl, sbKey)
                                    scope.launch {
                                        isBusy = true
                                        app.supabaseUserClient.pullAllAndApply(
                                            app.adminRepository,
                                            app.adminAuthManager,
                                            app.userAuthManager,
                                            app.preferencesStore
                                        ).onSuccess {
                                            statusMsg = "Connected & synced! $it"
                                            isError = false
                                            showServerConfig = false
                                        }.onFailure {
                                            statusMsg = it.message ?: "Connection failed."
                                            isError = true
                                        }
                                        isBusy = false
                                    }
                                },
                                enabled = !isBusy && sbUrl.startsWith("http") && sbKey.isNotBlank(),
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.accentText)
                            ) { Text("Save & Sync") }
                            OutlinedButton(
                                onClick = {
                                    packPicker.launch(
                                        arrayOf("application/zip", "application/x-zip-compressed", "application/json", "*/*")
                                    )
                                },
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, tokens.border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.text)
                            ) { Text("Offline Pack") }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
