package com.localmind.departmentai.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.localmind.departmentai.domain.model.Citation
import com.localmind.departmentai.domain.model.DocumentType
import com.localmind.departmentai.ui.theme.LinearTheme
import java.io.File

/**
 * In-app offline citation preview dialog.
 * Renders the actual PDF page image via Android's built-in PdfRenderer when available,
 * alongside the cited text excerpt. Zero external libraries or network calls.
 */
@Composable
fun CitationPreviewDialog(
    citation: Citation,
    documentPath: String?,
    onDismiss: () -> Unit
) {
    val tokens = LinearTheme.tokens
    var pageBitmap by remember(citation, documentPath) { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(citation, documentPath) {
        var rendered: Bitmap? = null
        if (citation.documentType == DocumentType.PDF &&
            citation.pageNumber != null &&
            citation.pageNumber > 0 &&
            !documentPath.isNullOrBlank()
        ) {
            val file = File(documentPath)
            if (file.exists()) {
                runCatching {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            val idx = (citation.pageNumber - 1).coerceIn(0, renderer.pageCount - 1)
                            renderer.openPage(idx).use { page ->
                                val width = 1080
                                val height = ((width.toFloat() / page.width.coerceAtLeast(1)) * page.height)
                                    .toInt()
                                    .coerceIn(200, 1800)
                                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                rendered = bmp
                            }
                        }
                    }
                }
            }
        }
        pageBitmap = rendered
        onDispose {
            pageBitmap?.recycle()
        }
    }

    AlertDialog(
        containerColor = tokens.surfaceElevated,
        titleContentColor = tokens.text,
        textContentColor = tokens.text,
        shape = RoundedCornerShape(8.dp),
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = citation.displayTag().removeSurrounding("[", "]"),
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pageBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "PDF Page ${citation.pageNumber}",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White)
                    )
                }
                Text(
                    text = "EXCERPT",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted
                )
                Text(
                    text = citation.excerpt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.text
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = tokens.accent)
            }
        }
    )
}
