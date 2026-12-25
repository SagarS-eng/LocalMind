package com.localmind.departmentai.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmind.departmentai.domain.model.ChatMessage
import com.localmind.departmentai.domain.model.Citation
import com.localmind.departmentai.domain.model.DepartmentDocument
import com.localmind.departmentai.domain.model.DocumentStatus
import com.localmind.departmentai.domain.model.MessageRole
import com.localmind.departmentai.ui.theme.LinearTheme

enum class BannerTone {
    NEUTRAL,
    SUCCESS,
    WARNING,
    DANGER,
    INFO
}

@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun ModelStatusPill(
    label: String,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    val tokens = LinearTheme.tokens
    Surface(
        modifier = modifier,
        color = tokens.surfaceElevated,
        shape = RoundedCornerShape(9999.dp),
        border = BorderStroke(1.dp, tokens.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatusDot(color = dotColor)
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun StatusBanner(
    text: String,
    tone: BannerTone = BannerTone.NEUTRAL,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LinearTheme.tokens
    val accentColor = when (tone) {
        BannerTone.SUCCESS -> tokens.success
        BannerTone.WARNING -> tokens.warning
        BannerTone.DANGER -> tokens.danger
        BannerTone.INFO -> tokens.info
        BannerTone.NEUTRAL -> tokens.textMuted
    }
    val icon = when (tone) {
        BannerTone.WARNING, BannerTone.DANGER -> Icons.Outlined.WarningAmber
        BannerTone.INFO -> Icons.Outlined.Info
        BannerTone.SUCCESS, BannerTone.NEUTRAL -> Icons.Outlined.Lock
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, tokens.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.text,
                modifier = Modifier.weight(1f)
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(onClick = onAction) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.accent
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageBubble(
    message: ChatMessage,
    questionContext: String = "",
    onCitationClick: (Citation) -> Unit,
    onCopy: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onRegenerate: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LinearTheme.tokens
    val isUser = message.role == MessageRole.USER

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 312.dp),
            shape = RoundedCornerShape(8.dp),
            color = when {
                isUser -> tokens.accent
                message.isUnsupported -> tokens.surface
                else -> tokens.surfaceElevated
            },
            border = if (!isUser) BorderStroke(1.dp, tokens.border) else null
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (!isUser && message.isAdminVerified) {
                    Row(
                        modifier = Modifier.padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusDot(color = tokens.success)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Verified by Admin",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.success
                        )
                    }
                }

                if (!isUser && message.hasConflict) {
                    Row(
                        modifier = Modifier.padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusDot(color = tokens.warning)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Source conflict detected",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.warning
                        )
                    }
                }

                if (!isUser && message.isGeneralLocalAnswer) {
                    Row(
                        modifier = Modifier.padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusDot(color = tokens.info)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Local AI • not from documents",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.info
                        )
                    }
                }

                val displayContent = message.content.ifEmpty { if (message.isStreaming) "Thinking…" else "" }
                if (isUser) {
                    Text(
                        text = displayContent,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                        color = tokens.accentText
                    )
                } else {
                    val blocks = RichMessageParser.parse(displayContent)
                    Column(modifier = Modifier.padding(vertical = 2.dp)) {
                        blocks.forEachIndexed { idx, block ->
                            when (block) {
                                is RichMessageParser.Block.Topic -> {
                                    if (idx > 0) Spacer(modifier = Modifier.height(16.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(21.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(tokens.accent)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = block.text,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                lineHeight = 24.sp
                                            ),
                                            color = tokens.text
                                        )
                                    }
                                }
                                is RichMessageParser.Block.Subtopic -> {
                                    if (idx > 0) Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = block.text,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.1.sp,
                                            lineHeight = 22.sp
                                        ),
                                        color = tokens.info,
                                        modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)
                                    )
                                }
                                is RichMessageParser.Block.Bullet -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 8.dp, top = 3.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 10.dp)
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(tokens.accent)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = RichMessageParser.buildStyledInlineText(
                                                text = block.text,
                                                boldColor = tokens.text,
                                                codeColor = tokens.info,
                                                codeBackground = tokens.interactive
                                            ),
                                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                                            color = tokens.text.copy(alpha = 0.94f),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                is RichMessageParser.Block.NumberedItem -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 6.dp, top = 3.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "${block.number}.",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = tokens.accent,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .width(24.dp)
                                        )
                                        Text(
                                            text = RichMessageParser.buildStyledInlineText(
                                                text = block.text,
                                                boldColor = tokens.text,
                                                codeColor = tokens.info,
                                                codeBackground = tokens.interactive
                                            ),
                                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                                            color = tokens.text.copy(alpha = 0.94f),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                is RichMessageParser.Block.FormulaBlock -> {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = tokens.background,
                                        border = BorderStroke(1.dp, tokens.border),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = block.expression,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 15.5.sp,
                                                lineHeight = 23.sp
                                            ),
                                            color = tokens.text,
                                            modifier = Modifier
                                                .horizontalScroll(rememberScrollState())
                                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                                is RichMessageParser.Block.Paragraph -> {
                                    if (idx > 0 && blocks[idx - 1] is RichMessageParser.Block.Paragraph) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                    }
                                    Text(
                                        text = RichMessageParser.buildStyledInlineText(
                                            text = block.text,
                                            boldColor = tokens.text,
                                            codeColor = tokens.info,
                                            codeBackground = tokens.interactive
                                        ),
                                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                                        color = tokens.text.copy(alpha = 0.96f),
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    )
                                }
                                RichMessageParser.Block.Divider -> {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = tokens.border,
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isUser && message.citations.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        message.citations.forEach { citation ->
                            CitationChip(
                                citation = citation,
                                onClick = { onCitationClick(citation) }
                            )
                        }
                    }
                }

                if (!isUser && !message.isStreaming && message.content.isNotBlank() &&
                    !message.isUnsupported && VisualGraphBuilder.shouldShowVisual(questionContext)
                ) {
                    Spacer(modifier = Modifier.height(10.dp))
                    MessageVisualPanel(
                        question = questionContext,
                        answer = message.content
                    )
                }

                if (!isUser && !message.isStreaming && message.content.isNotBlank() &&
                    (onCopy != null || onShare != null || onRegenerate != null)
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        onCopy?.let { action ->
                            TextButton(onClick = action) {
                                Text("Copy", style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
                            }
                        }
                        onShare?.let { action ->
                            TextButton(onClick = action) {
                                Text("Share", style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
                            }
                        }
                        onRegenerate?.let { action ->
                            TextButton(onClick = action) {
                                Text("Regenerate", style = MaterialTheme.typography.labelSmall, color = tokens.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CitationChip(
    citation: Citation,
    onClick: () -> Unit
) {
    val tokens = LinearTheme.tokens
    Surface(
        onClick = onClick,
        color = tokens.interactive,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, tokens.border)
    ) {
        Text(
            text = citation.displayTag().removeSurrounding("[", "]"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun DocumentCard(
    document: DepartmentDocument,
    onDelete: () -> Unit,
    canDelete: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tokens = LinearTheme.tokens
    val isReady = document.status == DocumentStatus.READY

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = tokens.surface,
        border = BorderStroke(1.dp, tokens.border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = tokens.surfaceElevated,
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (isReady) Icons.Outlined.Description else Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = if (isReady) tokens.info else tokens.warning,
                    modifier = Modifier.padding(8.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val sizeKb = (document.sizeBytes / 1024L).coerceAtLeast(1L)
                val meta = when (document.status) {
                    DocumentStatus.READY ->
                        "${document.type.displayLabel} · ${document.pageCount} ${if (document.type.name == "PDF") "pages" else "sections"} · ${document.chunkCount} chunks · $sizeKb KB"
                    DocumentStatus.SCANNED_UNSUPPORTED ->
                        "Scanned PDF · OCR not included"
                    DocumentStatus.EMPTY -> "No readable text found"
                    DocumentStatus.ERROR -> "Import error"
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isReady) tokens.textMuted else tokens.danger
                )
                if (!document.statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = document.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Remove document",
                        tint = tokens.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
