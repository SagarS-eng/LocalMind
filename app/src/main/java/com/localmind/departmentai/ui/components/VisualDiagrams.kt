package com.localmind.departmentai.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmind.departmentai.ui.theme.LinearTheme

enum class VisualTab(val label: String) {
    MIND_MAP("Mind Map"),
    FLOWCHART("Flowchart"),
    VISUALS("Visuals")
}

@Composable
fun MessageVisualPanel(
    question: String,
    answer: String,
    modifier: Modifier = Modifier
) {
    val tokens = LinearTheme.tokens
    val context = LocalContext.current
    val bundle = remember(question, answer) { VisualGraphBuilder.build(question, answer) }
    var selectedTab by remember(question, answer) { mutableStateOf<VisualTab?>(null) }
    var fullscreenTab by remember { mutableStateOf<VisualTab?>(null) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VisualTab.entries.forEach { tab ->
                val isSelected = selectedTab == tab
                val icon = when (tab) {
                    VisualTab.MIND_MAP -> Icons.Outlined.Hub
                    VisualTab.FLOWCHART -> Icons.Outlined.AccountTree
                    VisualTab.VISUALS -> Icons.Outlined.BarChart
                }
                Surface(
                    onClick = { selectedTab = if (isSelected) null else tab },
                    shape = RoundedCornerShape(6.dp),
                    color = if (isSelected) tokens.accent else tokens.interactive,
                    border = BorderStroke(1.dp, if (isSelected) tokens.accent else tokens.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (isSelected) tokens.accentText else tokens.textMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) tokens.accentText else tokens.text
                        )
                    }
                }
            }
        }

        selectedTab?.let { activeTab ->
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tokens.background,
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeTab.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = { saveDiagramSummaryPng(context, activeTab, bundle) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = "Save PNG",
                                    tint = tokens.textMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(
                                onClick = { fullscreenTab = activeTab },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.OpenInFull,
                                    contentDescription = "Expand ${activeTab.label}",
                                    tint = tokens.textMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    when (activeTab) {
                        VisualTab.MIND_MAP -> MindMapView(bundle.mindMap)
                        VisualTab.FLOWCHART -> FlowchartView(bundle.flowchart)
                        VisualTab.VISUALS -> VisualizationChartView(bundle.visualization)
                    }
                }
            }
        }
    }

    // Fullscreen modal with pinch-to-zoom, pan, reset, and local PNG export
    fullscreenTab?.let { tab ->
        var scale by remember { mutableFloatStateOf(1f) }
        var offsetX by remember { mutableFloatStateOf(0f) }
        var offsetY by remember { mutableFloatStateOf(0f) }

        AlertDialog(
            onDismissRequest = { fullscreenTab = null },
            containerColor = tokens.surfaceElevated,
            titleContentColor = tokens.text,
            shape = RoundedCornerShape(8.dp),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${tab.label} · ${bundle.mindMap.rootTitle}",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row {
                        IconButton(
                            onClick = {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = "Reset zoom",
                                tint = tokens.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { saveDiagramSummaryPng(context, tab, bundle) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "Save PNG to gallery",
                                tint = tokens.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 440.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(tokens.background)
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(0.8f, 3f)
                                scale = newScale
                                if (newScale > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        }
                        .padding(8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    ) {
                        when (tab) {
                            VisualTab.MIND_MAP -> MindMapView(bundle.mindMap)
                            VisualTab.FLOWCHART -> FlowchartView(bundle.flowchart)
                            VisualTab.VISUALS -> VisualizationChartView(bundle.visualization)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { fullscreenTab = null }) {
                    Text("Close", color = tokens.accent)
                }
            }
        )
    }
}

/**
 * Pure local Android Canvas PNG exporter saving diagrams to Pictures/LocalMind/ via MediaStore.
 * Zero network calls, zero extra permissions on Android 10+.
 */
private fun saveDiagramSummaryPng(
    context: Context,
    tab: VisualTab,
    bundle: VisualGraphBuilder.VisualBundle
) {
    runCatching {
        val width = 1080
        val lines = mutableListOf<String>()
        when (tab) {
            VisualTab.MIND_MAP -> {
                lines.add("MIND MAP: ${bundle.mindMap.rootTitle}")
                lines.add("")
                bundle.mindMap.branches.forEach { b ->
                    lines.add("• ${b.title}")
                    b.leaves.forEach { leaf -> lines.add("    - ${leaf.label}") }
                    lines.add("")
                }
            }
            VisualTab.FLOWCHART -> {
                lines.add("FLOWCHART: ${bundle.mindMap.rootTitle}")
                lines.add("")
                bundle.flowchart.nodes.forEachIndexed { i, n ->
                    lines.add("[${n.type.name}] ${n.label}")
                    if (i < bundle.flowchart.nodes.lastIndex) lines.add("        ↓")
                }
            }
            VisualTab.VISUALS -> {
                lines.add("VISUALIZATION: ${bundle.visualization.title}")
                lines.add(bundle.visualization.subtitle)
                lines.add("")
                bundle.visualization.bars.forEach { bar ->
                    lines.add("${bar.label}: ${bar.displayValue}")
                }
                lines.add("")
                lines.add(
                    "Topics: ${bundle.visualization.topicCount}   Points: ${bundle.visualization.pointCount}   " +
                        "Formulas: ${bundle.visualization.formulaCount}   Words: ${bundle.visualization.wordCount}"
                )
            }
        }

        val height = (180 + lines.size * 52).coerceIn(600, 2600)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(android.graphics.Color.parseColor("#08090A"))

        val accentPaint = Paint().apply {
            color = android.graphics.Color.parseColor("#5E6AD2")
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, width.toFloat(), 10f, accentPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#F7F8F8")
            textSize = 40f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#D4D8E0")
            textSize = 30f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }

        var y = 90f
        lines.forEachIndexed { idx, line ->
            val paint = if (idx == 0) titlePaint else bodyPaint
            canvas.drawText(line.take(56), 56f, y, paint)
            y += if (idx == 0) 64f else 48f
        }

        val fileName = "LocalMind_${tab.name.lowercase()}_${System.currentTimeMillis()}.png"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LocalMind")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create MediaStore image entry")
        resolver.openOutputStream(uri)?.use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        bmp.recycle()
        Toast.makeText(context, "Saved to Pictures/LocalMind/$fileName", Toast.LENGTH_SHORT).show()
    }.onFailure { err ->
        Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun MindMapView(data: VisualGraphBuilder.MindMapData) {
    val tokens = LinearTheme.tokens
    val branchColors = listOf(tokens.accent, tokens.info, tokens.success, tokens.warning)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = tokens.accent,
            border = BorderStroke(1.dp, tokens.accent)
        ) {
            Text(
                text = data.rootTitle,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.accentText,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                maxLines = 2
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            data.branches.forEachIndexed { idx, branch ->
                val color = branchColors[idx % branchColors.size]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(modifier = Modifier.size(width = 24.dp, height = 24.dp)) {
                        val path = Path().apply {
                            moveTo(0f, size.height / 2f)
                            cubicTo(
                                size.width * 0.5f, size.height / 2f,
                                size.width * 0.5f, size.height / 2f,
                                size.width, size.height / 2f
                            )
                        }
                        drawPath(
                            path = path,
                            color = color,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = tokens.surfaceElevated,
                        border = BorderStroke(1.dp, color.copy(alpha = 0.7f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(color)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = branch.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.text,
                                maxLines = 1
                            )
                        }
                    }

                    if (branch.leaves.isNotEmpty()) {
                        Canvas(modifier = Modifier.size(width = 16.dp, height = 20.dp)) {
                            drawLine(
                                color = tokens.border,
                                start = Offset(0f, size.height / 2f),
                                end = Offset(size.width, size.height / 2f),
                                strokeWidth = 1.5.dp.toPx()
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            branch.leaves.forEach { leaf ->
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = tokens.surface,
                                    border = BorderStroke(1.dp, tokens.border)
                                ) {
                                    Text(
                                        text = leaf.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.5.sp),
                                        color = tokens.textMuted,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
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

@Composable
fun FlowchartView(data: VisualGraphBuilder.FlowchartData) {
    val tokens = LinearTheme.tokens
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        data.nodes.forEachIndexed { idx, node ->
            val accentColor = when (node.type) {
                VisualGraphBuilder.FlowNodeType.START -> tokens.accent
                VisualGraphBuilder.FlowNodeType.PROCESS -> tokens.info
                VisualGraphBuilder.FlowNodeType.DECISION -> tokens.warning
                VisualGraphBuilder.FlowNodeType.FORMULA -> tokens.success
                VisualGraphBuilder.FlowNodeType.END -> tokens.success
            }
            val shape = when (node.type) {
                VisualGraphBuilder.FlowNodeType.START,
                VisualGraphBuilder.FlowNodeType.END -> RoundedCornerShape(9999.dp)
                else -> RoundedCornerShape(6.dp)
            }

            Surface(
                shape = shape,
                color = if (node.type == VisualGraphBuilder.FlowNodeType.START) tokens.accent else tokens.surfaceElevated,
                border = BorderStroke(1.dp, if (node.type == VisualGraphBuilder.FlowNodeType.START) tokens.accent else accentColor.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (node.type != VisualGraphBuilder.FlowNodeType.START) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(22.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(accentColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = node.label,
                            style = if (node.type == VisualGraphBuilder.FlowNodeType.FORMULA) {
                                MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace)
                            } else {
                                MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            },
                            color = if (node.type == VisualGraphBuilder.FlowNodeType.START) tokens.accentText else tokens.text,
                            maxLines = 2
                        )
                        node.detail?.let { detail ->
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                                color = if (node.type == VisualGraphBuilder.FlowNodeType.START) {
                                    tokens.accentText.copy(alpha = 0.8f)
                                } else {
                                    tokens.textMuted
                                }
                            )
                        }
                    }
                }
            }

            if (idx < data.nodes.lastIndex) {
                Canvas(modifier = Modifier.size(width = 16.dp, height = 18.dp)) {
                    val cx = size.width / 2f
                    drawLine(
                        color = tokens.textMuted,
                        start = Offset(cx, 0f),
                        end = Offset(cx, size.height - 3.dp.toPx()),
                        strokeWidth = 1.5.dp.toPx()
                    )
                    val arrow = Path().apply {
                        moveTo(cx - 4.dp.toPx(), size.height - 6.dp.toPx())
                        lineTo(cx, size.height)
                        lineTo(cx + 4.dp.toPx(), size.height - 6.dp.toPx())
                    }
                    drawPath(arrow, color = tokens.textMuted, style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
    }
}

@Composable
fun VisualizationChartView(data: VisualGraphBuilder.VisualizationData) {
    val tokens = LinearTheme.tokens
    val maxVal = (data.bars.maxOfOrNull { it.value } ?: 1f).coerceAtLeast(1f)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(
                text = data.title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.text
            )
            Text(
                text = data.subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                color = tokens.textMuted
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            data.bars.forEachIndexed { idx, bar ->
                val ratio = (bar.value / maxVal).coerceIn(0.08f, 1f)
                val barColor = when (idx % 4) {
                    0 -> tokens.accent
                    1 -> tokens.info
                    2 -> tokens.success
                    else -> tokens.warning
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = bar.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = bar.displayValue,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(tokens.interactive)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ratio)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(barColor)
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = tokens.border)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricChip("TOPICS", data.topicCount.toString())
            MetricChip("POINTS", data.pointCount.toString())
            MetricChip("FORMULAS", data.formulaCount.toString())
            MetricChip("WORDS", data.wordCount.toString())
        }
    }
}

@Composable
private fun MetricChip(label: String, value: String) {
    val tokens = LinearTheme.tokens
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = tokens.text
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = tokens.textMuted
        )
    }
}
