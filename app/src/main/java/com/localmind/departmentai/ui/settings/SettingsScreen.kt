package com.localmind.departmentai.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.localmind.departmentai.domain.model.ModelConnectionStatus
import com.localmind.departmentai.ui.components.BannerTone
import com.localmind.departmentai.ui.components.ModelStatusPill
import com.localmind.departmentai.ui.components.StatusBanner
import com.localmind.departmentai.ui.theme.LinearTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tokens = LinearTheme.tokens
    val isLoading = state.modelStatus is ModelConnectionStatus.Loading
    val activeLoadedPath = (state.modelStatus as? ModelConnectionStatus.Ready)?.model?.filePath

    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importModel(uri)
        }
    }

    val syncPackPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAdminPack(uri)
        }
    }

    val reportExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportUsageReport(uri)
        }
    }

    Scaffold(
        containerColor = tokens.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = tokens.background,
                        titleContentColor = tokens.text
                    ),
                    title = {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.titleLarge,
                            color = tokens.text
                        )
                    }
                )
                HorizontalDivider(thickness = 1.dp, color = tokens.border)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.background)
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.statusMessage?.let { msg ->
                StatusBanner(
                    text = msg,
                    tone = if (state.isError) BannerTone.DANGER else BannerTone.SUCCESS
                )
            }

            // Department Sync (connects to separate LocalMindAdmin app or free GitHub repo)
            val currentUserName = viewModel.currentUsername()
            if (currentUserName != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tokens.surface,
                    border = BorderStroke(1.dp, tokens.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentUserName,
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.text
                            )
                            Text(
                                text = "Authenticated User Account",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.signOutUser() },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, tokens.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.danger)
                        ) {
                            Text("Sign Out")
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
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Department Sync",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.text
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Sync signed users, notices, verified Q&As & policies from your separate LocalMindAdmin app or a free open-source GitHub repo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    val savedRepo = viewModel.savedGitHubRepo()
                    if (savedRepo.isNotBlank()) {
                        OutlinedButton(
                            onClick = { viewModel.syncFromGitHub(savedRepo, viewModel.savedGitHubBranch()) },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, tokens.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.accent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sync GitHub ($savedRepo)")
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                syncPackPicker.launch(
                                    arrayOf("application/zip", "application/x-zip-compressed", "application/json", "*/*")
                                )
                            },
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.accent,
                                contentColor = tokens.accentText
                            )
                        ) {
                            Text("Import Pack")
                        }
                        OutlinedButton(
                            onClick = { reportExporter.launch("localmind-usage-report.json") },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, tokens.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.text)
                        ) {
                            Text("Export Report")
                        }
                    }
                }
            }

            // Models Section
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tokens.surface,
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Local AI Models",
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.text
                        )
                        when (state.modelStatus) {
                            is ModelConnectionStatus.Ready ->
                                ModelStatusPill(label = "Loaded", dotColor = tokens.success)
                            is ModelConnectionStatus.Loading ->
                                ModelStatusPill(label = "Loading", dotColor = tokens.info)
                            is ModelConnectionStatus.DownloadedUnloaded ->
                                ModelStatusPill(label = "Standby", dotColor = tokens.warning)
                            is ModelConnectionStatus.Error ->
                                ModelStatusPill(label = "Error", dotColor = tokens.danger)
                            ModelConnectionStatus.None ->
                                ModelStatusPill(label = "None", dotColor = tokens.textMuted)
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Downloaded models persist permanently on device and auto-load on startup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    state.catalog.forEachIndexed { index, item ->
                        val existing = state.models.firstOrNull {
                            it.fileName.equals(item.fileName, ignoreCase = true)
                        }
                        val isLoaded = existing != null && existing.filePath == activeLoadedPath
                        val progress = state.downloadProgress?.takeIf { it.modelId == item.id }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = tokens.text
                                )
                                Text(
                                    text = "${item.sizeMb} MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textMuted
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${item.license} · ${item.description}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textMuted
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress.percent / 100f },
                                    color = tokens.accent,
                                    trackColor = tokens.interactive,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val downMb = progress.bytesDownloaded / (1024L * 1024L)
                                    val totMb = progress.totalBytes / (1024L * 1024L)
                                    Text(
                                        text = "$downMb / $totMb MB (${progress.percent}%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textMuted
                                    )
                                    TextButton(onClick = { viewModel.cancelDownload() }) {
                                        Text("Cancel", color = tokens.danger)
                                    }
                                }
                            } else if (existing != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (isLoaded) {
                                        OutlinedButton(
                                            onClick = { viewModel.unloadModel() },
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(1.dp, tokens.border),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.text)
                                        ) {
                                            Text("Unload")
                                        }
                                    } else {
                                        Button(
                                            onClick = { viewModel.loadModel(existing) },
                                            enabled = !isLoading && state.nativeAvailable,
                                            shape = RoundedCornerShape(6.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = tokens.accent,
                                                contentColor = tokens.accentText
                                            )
                                        ) {
                                            Text(if (isLoading) "Loading…" else "Load")
                                        }
                                    }
                                }
                            } else {
                                Button(
                                    onClick = { viewModel.downloadAndLoadModel(item) },
                                    enabled = !state.isDownloading && !isLoading,
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.accent,
                                        contentColor = tokens.accentText
                                    )
                                ) {
                                    Icon(
                                        Icons.Outlined.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Download (${item.sizeMb} MB)")
                                }
                            }
                        }

                        if (index < state.catalog.lastIndex) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = tokens.border,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { modelPicker.launch(arrayOf("*/*")) },
                        enabled = !state.isImportingModel,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, tokens.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.text)
                    ) {
                        if (state.isImportingModel) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text("Import local .gguf")
                    }

                    if (state.models.isNotEmpty()) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = tokens.border,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        Text(
                            text = "ON-DEVICE STORAGE",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        state.models.forEach { model ->
                            val sizeMb = model.sizeBytes / (1024L * 1024L)
                            val isLoaded = model.filePath == activeLoadedPath
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = model.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = tokens.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$sizeMb MB · ${if (isLoaded) "Active in RAM" else "Saved on disk"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isLoaded) tokens.success else tokens.textMuted
                                    )
                                }
                                if (!isLoaded) {
                                    TextButton(
                                        onClick = { viewModel.loadModel(model) },
                                        enabled = !isLoading && state.nativeAvailable
                                    ) {
                                        Text("Load", color = tokens.accent)
                                    }
                                }
                                IconButton(onClick = { viewModel.deleteModel(model) }) {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = "Delete model",
                                        tint = tokens.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Inference & Workspace
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tokens.surface,
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Workspace & Inference",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.text
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = state.settings.departmentName,
                        onValueChange = viewModel::updateDepartmentName,
                        label = { Text("Department Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(6.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = tokens.accent,
                            unfocusedBorderColor = tokens.border,
                            focusedTextColor = tokens.text,
                            unfocusedTextColor = tokens.text,
                            focusedLabelColor = tokens.textMuted,
                            unfocusedLabelColor = tokens.textMuted,
                            focusedContainerColor = tokens.background,
                            unfocusedContainerColor = tokens.background
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Context window",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.text
                        )
                        Text(
                            text = "${state.settings.contextSize} tokens",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1024, 2048).forEach { ctx ->
                            FilterChip(
                                selected = state.settings.contextSize == ctx,
                                onClick = { viewModel.updateContextSize(ctx) },
                                label = { Text("$ctx", style = MaterialTheme.typography.labelSmall) },
                                shape = RoundedCornerShape(6.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.interactive,
                                    selectedLabelColor = tokens.text,
                                    labelColor = tokens.textMuted
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = state.settings.contextSize == ctx,
                                    borderColor = tokens.border,
                                    selectedBorderColor = tokens.accent
                                )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Temperature",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.text
                        )
                        Text(
                            text = "%.2f".format(state.settings.temperature),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted
                        )
                    }
                    Slider(
                        value = state.settings.temperature,
                        onValueChange = viewModel::updateTemperature,
                        valueRange = 0f..0.7f,
                        colors = SliderDefaults.colors(
                            thumbColor = tokens.accent,
                            activeTrackColor = tokens.accent,
                            inactiveTrackColor = tokens.interactive
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "CPU threads",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.text
                        )
                        Text(
                            text = "${state.settings.threadCount} threads",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 3, 4, 6).forEach { count ->
                            FilterChip(
                                selected = state.settings.threadCount == count,
                                onClick = { viewModel.updateThreadCount(count) },
                                label = { Text("$count", style = MaterialTheme.typography.labelSmall) },
                                shape = RoundedCornerShape(6.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.interactive,
                                    selectedLabelColor = tokens.text,
                                    labelColor = tokens.textMuted
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = state.settings.threadCount == count,
                                    borderColor = tokens.border,
                                    selectedBorderColor = tokens.accent
                                )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Max reply length",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.text
                        )
                        Text(
                            text = "${state.settings.maxTokens} tokens",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(192, 320, 512, 768).forEach { maxTok ->
                            FilterChip(
                                selected = state.settings.maxTokens == maxTok,
                                onClick = { viewModel.updateMaxTokens(maxTok) },
                                label = { Text("$maxTok", style = MaterialTheme.typography.labelSmall) },
                                shape = RoundedCornerShape(6.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.interactive,
                                    selectedLabelColor = tokens.text,
                                    labelColor = tokens.textMuted
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = state.settings.maxTokens == maxTok,
                                    borderColor = tokens.border,
                                    selectedBorderColor = tokens.accent
                                )
                            )
                        }
                    }
                }
            }

            // Appearance & Color Themes
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tokens.surface,
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Color Theme",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.text
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Select a theme manually from white, black, and studio palettes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    val rows = com.localmind.departmentai.domain.model.AppColorTheme.entries.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { themeOption ->
                                    val preview = com.localmind.departmentai.ui.theme.tokensForTheme(themeOption)
                                    val selected = state.settings.colorTheme == themeOption
                                    Surface(
                                        onClick = { viewModel.selectColorTheme(themeOption) },
                                        shape = RoundedCornerShape(8.dp),
                                        color = preview.background,
                                        border = BorderStroke(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) tokens.accent else tokens.border
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            com.localmind.departmentai.ui.components.StatusDot(
                                                color = preview.accent
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = themeOption.displayName,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = preview.text,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = if (themeOption.isDark) "Dark" else "Light",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = preview.textMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Privacy & Licenses
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tokens.surface,
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Privacy & Architecture",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.text
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Network access is used strictly for explicit GGUF downloads. Documents, DSA indexes (LRU cache, Trie, Min-Heap BM25), chats, and LLM inference stay on-device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.clearAllChats() },
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, tokens.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.text)
                        ) {
                            Text("Clear chats")
                        }
                        TextButton(onClick = { viewModel.setShowLicensesDialog(true) }) {
                            Text("Licenses", color = tokens.accent)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (state.showLicensesDialog) {
        AlertDialog(
            containerColor = tokens.surfaceElevated,
            titleContentColor = tokens.text,
            textContentColor = tokens.textMuted,
            shape = RoundedCornerShape(8.dp),
            onDismissRequest = { viewModel.setShowLicensesDialog(false) },
            title = { Text("Open-Source Licenses", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = buildString {
                        appendLine("LocalMind — Apache License 2.0")
                        appendLine()
                        appendLine("• llama.cpp (b5999) — MIT License")
                        appendLine("• PdfBox-Android (2.0.27.0) — Apache License 2.0")
                        appendLine("• AndroidX / Jetpack Compose — Apache License 2.0")
                        appendLine("• Kotlin Coroutines — Apache License 2.0")
                        appendLine()
                        appendLine("Downloaded GGUF models carry their own separate licenses (SmolLM2-360M-Instruct and Qwen2.5-0.5B-Instruct are Apache-2.0).")
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.setShowLicensesDialog(false) }) {
                    Text("Close", color = tokens.accent)
                }
            }
        )
    }
}
