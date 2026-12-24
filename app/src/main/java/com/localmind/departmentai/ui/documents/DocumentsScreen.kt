package com.localmind.departmentai.ui.documents

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.localmind.departmentai.ui.components.BannerTone
import com.localmind.departmentai.ui.components.DocumentCard
import com.localmind.departmentai.ui.components.StatusBanner
import com.localmind.departmentai.ui.theme.LinearTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentsScreen(viewModel: DocumentsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tokens = LinearTheme.tokens

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importDocument(uri)
        }
    }

    val importPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importPack(uri)
        }
    }

    val exportPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportPack(uri)
        }
    }

    Scaffold(
        containerColor = tokens.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = tokens.background,
                        titleContentColor = tokens.text,
                        actionIconContentColor = tokens.textMuted
                    ),
                    title = {
                        Column {
                            Text(
                                text = "Documents",
                                style = MaterialTheme.typography.titleLarge,
                                color = tokens.text
                            )
                            Text(
                                text = "${state.documents.size} indexed · ${state.searchIndexLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted
                            )
                        }
                    },
                    actions = {
                        if (state.canModifyDocuments) {
                            IconButton(
                                onClick = { importPackLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed")) },
                                enabled = !state.isImporting
                            ) {
                                Icon(Icons.Outlined.Unarchive, contentDescription = "Import department .zip pack")
                            }
                        }
                        if (state.documents.isNotEmpty()) {
                            IconButton(
                                onClick = { exportPackLauncher.launch("LocalMind-Department-Pack.zip") },
                                enabled = !state.isImporting
                            ) {
                                Icon(Icons.Outlined.Archive, contentDescription = "Export department .zip pack")
                            }
                        }
                    }
                )
                HorizontalDivider(thickness = 1.dp, color = tokens.border)
            }
        },
        floatingActionButton = {
            if (state.canModifyDocuments) {
                ExtendedFloatingActionButton(
                    onClick = {
                        openDocLauncher.launch(
                            arrayOf(
                                "application/pdf",
                                "text/plain",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                            )
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    containerColor = tokens.accent,
                    contentColor = tokens.accentText,
                    icon = {
                        if (state.isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = tokens.accentText
                            )
                        } else {
                            Icon(Icons.Default.Add, contentDescription = null)
                        }
                    },
                    text = { Text(if (state.isImporting) "Importing…" else "Import") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.background)
                .padding(innerPadding)
        ) {
            if (state.isLibraryLocked && !state.canModifyDocuments) {
                StatusBanner(
                    text = "Read-only mode · Managed by Department Admin. Import a signed pack in Settings → Department Sync to update.",
                    tone = BannerTone.NEUTRAL,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            state.bannerMessage?.let { msg ->
                StatusBanner(
                    text = msg,
                    tone = if (state.isBannerError) BannerTone.WARNING else BannerTone.SUCCESS,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            if (state.documents.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "No documents indexed",
                            style = MaterialTheme.typography.titleLarge,
                            color = tokens.text
                        )
                        Text(
                            text = if (state.canModifyDocuments) {
                                "Import individual PDF, TXT, or DOCX files (with on-device OCR for scanned PDFs), or tap the unzip icon above to load a full Department Pack (.zip)."
                            } else {
                                "The library is currently locked by Admin in read-only mode."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = tokens.textMuted
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.documents, key = { it.id }) { doc ->
                        DocumentCard(
                            document = doc,
                            canDelete = state.canModifyDocuments,
                            onDelete = { viewModel.deleteDocument(doc) }
                        )
                    }
                }
            }
        }
    }
}
