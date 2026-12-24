package com.localmind.departmentai.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Parses assistant responses into structured blocks (topics, subtopics, bullet lists,
 * numbered lists, formula cards, dividers, and paragraphs) with clean visual spacing.
 */
object RichMessageParser {

    sealed interface Block {
        data class Topic(val text: String) : Block
        data class Subtopic(val text: String) : Block
        data class Bullet(val text: String) : Block
        data class NumberedItem(val number: String, val text: String) : Block
        data class FormulaBlock(val expression: String) : Block
        data class Paragraph(val text: String) : Block
        data object Divider : Block
    }

    private val BULLET_REGEX = Regex("""^\s*[-*•]\s+(.+)$""")
    private val NUMBERED_REGEX = Regex("""^\s*(\d+)[.)]\s+(.+)$""")
    private val STANDALONE_BOLD_REGEX = Regex("""^\*\*(.{2,80})\*\*$""")
    private val INLINE_SPAN_REGEX = Regex("""\*\*(.+?)\*\*|`([^`]+)`""")

    fun parse(raw: String): List<Block> {
        if (raw.isBlank()) return emptyList()

        val blocks = mutableListOf<Block>()
        val segments = FormulaFormatter.parseSegments(raw)

        for (segment in segments) {
            when (segment) {
                is FormulaFormatter.MessageSegment.FormulaBlock -> {
                    blocks.add(Block.FormulaBlock(segment.expression))
                }
                is FormulaFormatter.MessageSegment.Text -> {
                    parseTextSegment(segment.content, blocks)
                }
            }
        }
        return blocks
    }

    private fun parseTextSegment(text: String, out: MutableList<Block>) {
        val lines = text.replace("\r\n", "\n").split("\n")
        val paragraphBuf = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphBuf.isNotEmpty()) {
                val joined = paragraphBuf.joinToString(" ").trim()
                if (joined.isNotEmpty()) {
                    out.add(Block.Paragraph(joined))
                }
                paragraphBuf.clear()
            }
        }

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                flushParagraph()
                continue
            }

            // Horizontal divider
            if (line == "---" || line == "***" || line == "___") {
                flushParagraph()
                out.add(Block.Divider)
                continue
            }

            // Markdown Topic: # or ##
            if (line.startsWith("# ") || line.startsWith("## ")) {
                flushParagraph()
                val title = line.removePrefix("## ").removePrefix("# ").trim().trim('*')
                if (title.isNotEmpty()) out.add(Block.Topic(title))
                continue
            }

            // Markdown Subtopic: ### or ####
            if (line.startsWith("### ") || line.startsWith("#### ")) {
                flushParagraph()
                val title = line.removePrefix("#### ").removePrefix("### ").trim().trim('*')
                if (title.isNotEmpty()) out.add(Block.Subtopic(title))
                continue
            }

            // Standalone bold line acts as a clean Topic heading
            val boldMatch = STANDALONE_BOLD_REGEX.matchEntire(line)
            if (boldMatch != null) {
                flushParagraph()
                out.add(Block.Topic(boldMatch.groupValues[1].trim().trimEnd(':')))
                continue
            }

            // Short line ending in ':' acts as a Subtopic label (e.g., "Key Formula:", "Steps:")
            if (line.length in 3..58 && line.endsWith(":") && !line.contains(". ") &&
                !line.startsWith("-") && !line.startsWith("•") && !line.first().isDigit()
            ) {
                flushParagraph()
                out.add(Block.Subtopic(line.trim('*').trim()))
                continue
            }

            // Bullet list item
            val bulletMatch = BULLET_REGEX.matchEntire(rawLine)
            if (bulletMatch != null) {
                flushParagraph()
                out.add(Block.Bullet(bulletMatch.groupValues[1].trim()))
                continue
            }

            // Numbered list item
            val numberedMatch = NUMBERED_REGEX.matchEntire(rawLine)
            if (numberedMatch != null) {
                flushParagraph()
                out.add(Block.NumberedItem(numberedMatch.groupValues[1], numberedMatch.groupValues[2].trim()))
                continue
            }

            paragraphBuf.add(line)
        }

        flushParagraph()
    }

    /**
     * Converts inline **bold** and `code` spans into a clean AnnotatedString.
     */
    fun buildStyledInlineText(
        text: String,
        boldColor: Color,
        codeColor: Color,
        codeBackground: Color
    ): AnnotatedString = buildAnnotatedString {
        var lastIndex = 0
        for (match in INLINE_SPAN_REGEX.findAll(text)) {
            if (match.range.first > lastIndex) {
                append(text.substring(lastIndex, match.range.first))
            }
            val boldText = match.groups[1]?.value
            val codeText = match.groups[2]?.value
            when {
                boldText != null -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = boldColor)) {
                        append(boldText)
                    }
                }
                codeText != null -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            color = codeColor,
                            background = codeBackground
                        )
                    ) {
                        append(" $codeText ")
                    }
                }
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < text.length) {
            append(text.substring(lastIndex))
        }
    }
}
