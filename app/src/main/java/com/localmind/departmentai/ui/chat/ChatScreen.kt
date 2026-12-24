package com.localmind.departmentai.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.localmind.departmentai.domain.model.ModelConnectionStatus
import com.localmind.departmentai.ui.components.BannerTone
import com.localmind.departmentai.ui.components.MessageBubble
import com.localmind.departmentai.ui.components.ModelStatusPill
import com.localmind.departmentai.ui.components.StatusBanner
import com.localmind.departmentai.ui.theme.LinearTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onNavigateToSettings: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tokens = LinearTheme.tokens
    val listState = rememberLazyListState()
    var showNoticeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshState()
    }

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.content?.length) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "LocalMind",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = tokens.text
                                )
                                when (state.modelStatus) {
                                    is ModelConnectionStatus.Ready ->
                                        ModelStatusPill(label = "Ready", dotColor = tokens.success)
                                    is ModelConnectionStatus.Loading ->
                                        ModelStatusPill(label = "Loading", dotColor = tokens.info)
                                    is ModelConnectionStatus.DownloadedUnloaded ->
                                        ModelStatusPill(label = "Standby", dotColor = tokens.warning)
                                    is ModelConnectionStatus.Error ->
                                        ModelStatusPill(label = "Offline", dotColor = tokens.danger)
                                    ModelConnectionStatus.None ->
                                        ModelStatusPill(label = "No model", dotColor = tokens.textMuted)
                                }
                            }
                            Text(
                                text = "${state.departmentName} · ${state.documentCount} docs",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.setShowHistorySheet(true) }) {
                            Icon(Icons.Outlined.History, contentDescription = "Chat history")
                        }
                        IconButton(onClick = { viewModel.startNewChat() }) {
                            Icon(Icons.Default.Add, contentDescription = "New conversation")
                        }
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
                .imePadding()
        ) {
            when (val status = state.modelStatus) {
                ModelConnectionStatus.None -> {
                    StatusBanner(
                        text = "No local model installed yet. Download once to chat offline.",
                        tone = BannerTone.INFO,
                        actionLabel = "Download",
                        onAction = onNavigateToSettings,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                is ModelConnectionStatus.Loading -> {
                    StatusBanner(
                        text = "Loading ${status.fileName} into memory…",
                        tone = BannerTone.INFO,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                is ModelConnectionStatus.DownloadedUnloaded -> {
                    StatusBanner(
                        text = "${status.model.fileName} is installed on device.",
                        tone = BannerTone.WARNING,
                        actionLabel = "Load",
                        onAction = { viewModel.reconnectModel() },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                is ModelConnectionStatus.Error -> {
                    StatusBanner(
                        text = status.message,
                        tone = BannerTone.DANGER,
                        actionLabel = if (status.model != null) "Retry" else "Settings",
                        onAction = {
                            if (status.model != null) viewModel.reconnectModel() else onNavigateToSettings()
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                is ModelConnectionStatus.Ready -> Unit
            }

            state.pinnedNotice?.let { notice ->
                StatusBanner(
                    text = "${notice.category} · ${notice.title}",
                    tone = BannerTone.INFO,
                    actionLabel = "Read",
                    onAction = { showNoticeDialog = true },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (showNoticeDialog && state.pinnedNotice != null) {
                val notice = state.pinnedNotice!!
                AlertDialog(
                    onDismissRequest = { showNoticeDialog = false },
                    containerColor = tokens.surface,
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = notice.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.info
                            )
                            Text(
                                text = notice.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.text
                            )
                        }
                    },
                    text = {
                        Text(
                            text = notice.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.text
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { showNoticeDialog = false }) {
                            Text("Close", color = tokens.accent)
                        }
                    }
                )
            }

            if (state.messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Ask your local workspace",
                            style = MaterialTheme.typography.titleLarge,
                            color = tokens.text
                        )
                        Text(
                            text = "Questions matching your imported PDF, TXT, or DOCX files return cited answers. General questions fall back to the local model on device.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = tokens.textMuted
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = tokens.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, tokens.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "ENGINE STATUS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textMuted
                                )
                                val engineLine = when (val ms = state.modelStatus) {
                                    is ModelConnectionStatus.Ready -> ms.model.fileName
                                    is ModelConnectionStatus.DownloadedUnloaded -> "${ms.model.fileName} (standby)"
                                    is ModelConnectionStatus.Loading -> "Loading ${ms.fileName}…"
                                    is ModelConnectionStatus.Error -> "Load failed — tap Retry"
                                    ModelConnectionStatus.None -> "No model downloaded"
                                }
                                Text(
                                    text = engineLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tokens.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${state.documentCount} indexed document${if (state.documentCount == 1) "" else "s"} · LRU + Trie + Min-Heap BM25",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textMuted
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        count = state.messages.size,
                        key = { idx -> state.messages[idx].id }
                    ) { idx ->
                        val msg = state.messages[idx]
                        val prevQuestion = if (msg.role == com.localmind.departmentai.domain.model.MessageRole.ASSISTANT) {
                            state.messages.take(idx).lastOrNull {
                                it.role == com.localmind.departmentai.domain.model.MessageRole.USER
                            }?.content.orEmpty()
                        } else ""
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                        MessageBubble(
                            message = msg,
                            questionContext = prevQuestion,
                            onCitationClick = { viewModel.selectCitation(it) },
                            onCopy = {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(msg.content))
                                android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            onShare = {
                                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(android.content.Intent.EXTRA_TEXT, msg.content)
                                }
                                context.startActivity(android.content.Intent.createChooser(send, "Share answer"))
                            },
                            onRegenerate = if (prevQuestion.isNotBlank()) {
                                { viewModel.regenerateQuestion(prevQuestion) }
                            } else null
                        )
                    }
                }
            }

            // Input bar ALWAYS stays cleanly anchored directly above the soft keyboard via imePadding()
            HorizontalDivider(thickness = 1.dp, color = tokens.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = state.inputText,
                    onValueChange = viewModel::onInputChanged,
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            text = "Type your question…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textMuted
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = tokens.text),
                    maxLines = 4,
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = tokens.accent,
                        unfocusedBorderColor = tokens.border,
                        focusedTextColor = tokens.text,
                        unfocusedTextColor = tokens.text,
                        focusedContainerColor = tokens.background,
                        unfocusedContainerColor = tokens.background,
                        cursorColor = tokens.accent
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (state.isGenerating) {
                    FilledIconButton(
                        onClick = { viewModel.stopGeneration() },
                        shape = RoundedCornerShape(8.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = tokens.danger,
                            contentColor = tokens.accentText
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop generating")
                    }
                } else {
                    FilledIconButton(
                        onClick = { viewModel.sendMessage() },
                        enabled = state.inputText.isNotBlank(),
                        shape = RoundedCornerShape(8.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.accentText,
                            disabledContainerColor = tokens.interactive,
                            disabledContentColor = tokens.textMuted
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message")
                    }
                }
            }
        }
    }

    state.selectedCitation?.let { citation ->
        com.localmind.departmentai.ui.components.CitationPreviewDialog(
            citation = citation,
            documentPath = viewModel.resolveDocumentPath(citation.documentName),
            onDismiss = { viewModel.selectCitation(null) }
        )
    }

    if (state.showHistorySheet) {
        ModalBottomSheet(
            containerColor = tokens.surfaceElevated,
            contentColor = tokens.text,
            shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
            onDismissRequest = { viewModel.setShowHistorySheet(false) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Conversations",
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.text,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                if (state.conversations.isEmpty()) {
                    Text(
                        text = "No saved conversations yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    state.conversations.forEachIndexed { idx, conv ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.selectConversation(conv.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = conv.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = tokens.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.deleteConversation(conv.id) }) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = "Delete conversation",
                                    tint = tokens.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (idx < state.conversations.lastIndex) {
                            HorizontalDivider(thickness = 1.dp, color = tokens.border)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
