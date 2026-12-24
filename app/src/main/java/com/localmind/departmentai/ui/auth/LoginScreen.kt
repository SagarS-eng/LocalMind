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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.localmind.departmentai.LocalMindApp
import com.localmind.departmentai.ui.components.BannerTone
import com.localmind.departmentai.ui.components.ModelStatusPill
import com.localmind.departmentai.ui.components.StatusBanner
import com.localmind.departmentai.ui.theme.LinearTheme
import kotlinx.coroutines.launch

@Composable
fun UserLoginScreen(
    app: LocalMindApp
) {
    val tokens = LinearTheme.tokens
    val scope = rememberCoroutineScope()
    val users by app.userAuthManager.users.collectAsStateWithLifecycle()
    val savedRepo by app.userAuthManager.githubRepo.collectAsStateWithLifecycle()
    val savedBranch by app.userAuthManager.githubBranch.collectAsStateWithLifecycle()

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repoInput by remember(savedRepo) { mutableStateOf(savedRepo) }
    var branchInput by remember(savedBranch) { mutableStateOf(savedBranch.ifBlank { "main" }) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }

    val packPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isSyncing = true
                app.adminPackSync.importSyncPack(uri)
                    .onSuccess { res ->
                        statusMsg = "Synced ${res.noticesCount} notices, ${res.verifiedQaCount} Q&As. Sign in now."
                        isError = false
                    }
                    .onFailure { err ->
                        statusMsg = err.message ?: "Pack import failed."
                        isError = true
                    }
                isSyncing = false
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
            .padding(horizontal = 24.dp, vertical = 48.dp),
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
                Text(
                    text = "LocalMind",
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.text
                )
                ModelStatusPill(label = "USER LOGIN", dotColor = tokens.info)
            }
            Text(
                text = "Sign in with the username and password assigned by your Department Admin (e.g. user1, user2, user3).",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textMuted
            )

            statusMsg?.let { msg ->
                StatusBanner(
                    text = msg,
                    tone = if (isError) BannerTone.DANGER else BannerTone.SUCCESS
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tokens.surface,
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username (e.g. user1)") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            app.userAuthManager.signIn(username, password)
                                .onFailure { err ->
                                    statusMsg = err.message ?: "Sign in failed."
                                    isError = true
                                }
                        },
                        enabled = username.isNotBlank() && password.isNotBlank(),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.accentText
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Sign In")
                    }
                    Text(
                        text = "${users.size} user account${if (users.size == 1) "" else "s"} synced on this device.",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = tokens.border, modifier = Modifier.padding(vertical = 4.dp))

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tokens.surface,
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Sync Users from Open-Source GitHub Repo",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.text
                    )
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        label = { Text("GitHub repo (owner/repo)") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = branchInput,
                        onValueChange = { branchInput = it },
                        label = { Text("Branch (default: main)") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    isSyncing = true
                                    app.adminPackSync.syncFromGitHub(repoInput, branchInput)
                                        .onSuccess { res ->
                                            statusMsg = "Synced from GitHub (${res.noticesCount} notices, ${res.verifiedQaCount} Q&As)."
                                            isError = false
                                        }
                                        .onFailure { err ->
                                            statusMsg = err.message ?: "GitHub sync failed."
                                            isError = true
                                        }
                                    isSyncing = false
                                }
                            },
                            enabled = !isSyncing && repoInput.contains("/"),
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.accent,
                                contentColor = tokens.accentText
                            )
                        ) {
                            Text(if (isSyncing) "Syncing…" else "Sync GitHub")
                        }
                        OutlinedButton(
                            onClick = {
                                packPicker.launch(
                                    arrayOf("application/zip", "application/x-zip-compressed", "application/json", "*/*")
                                )
                            },
                            enabled = !isSyncing,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, tokens.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.text)
                        ) {
                            Text("Import Pack")
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
