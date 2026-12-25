package com.localmind.departmentai.ui.components

/**
 * Zero-dependency, instant (sub-millisecond) graph & visualization builder.
 * Transforms every (question, answer) pair into a structured Mind Map, Flowchart,
 * and quantitative/conceptual Visualization ready for native Compose rendering.
 */
object VisualGraphBuilder {

    data class MindMapLeaf(val label: String)

    data class MindMapBranch(
        val title: String,
        val leaves: List<MindMapLeaf>
    )

    data class MindMapData(
        val rootTitle: String,
        val branches: List<MindMapBranch>
    )

    enum class FlowNodeType {
        START,
        PROCESS,
        DECISION,
        FORMULA,
        END
    }

    data class FlowNode(
        val id: Int,
        val label: String,
        val detail: String? = null,
        val type: FlowNodeType
    )

    data class FlowchartData(
        val title: String,
        val nodes: List<FlowNode>
    )

    data class BarMetric(
        val label: String,
        val value: Float,
        val displayValue: String
    )

    data class VisualizationData(
        val title: String,
        val subtitle: String,
        val bars: List<BarMetric>,
        val topicCount: Int,
        val pointCount: Int,
        val formulaCount: Int,
        val wordCount: Int
    )

    data class VisualBundle(
        val mindMap: MindMapData,
        val flowchart: FlowchartData,
        val visualization: VisualizationData
    )

    private val NUMERIC_LABEL_REGEX = Regex(
        """([A-Za-z][A-Za-z0-9\s\-]{1,22})[:\-–]\s*(\d+(?:\.\d+)?)\s*(%|days?|hours?|mins?|minutes?|weeks?|months?|years?|pts?|points?|marks?|credits?|kg|g|m|cm|km|s|sec|ms|mb|gb|kb)?""",
        RegexOption.IGNORE_CASE
    )
    private val PERCENT_INLINE_REGEX = Regex(
        """(\d+(?:\.\d+)?)\s*%"""
    )

    private val VISUAL_REQUEST_REGEX = Regex(
        """\b(mind\s*-?\s*maps?|flow\s*-?\s*charts?|diagrams?|visuals?|visuali[sz]e|visuali[sz]ations?|bar\s+charts?|charts?|graphs?|plots?)\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Returns true ONLY when the user explicitly asks for a mind map, flowchart,
     * diagram, chart, graph, or visual in their prompt.
     */
    fun shouldShowVisual(question: String): Boolean {
        if (question.isBlank()) return false
        return VISUAL_REQUEST_REGEX.containsMatchIn(question)
    }

    fun build(question: String, answer: String): VisualBundle {
        val blocks = RichMessageParser.parse(answer)
        val cleanQuestion = question.trim().ifBlank { "Question" }

        val mindMap = buildMindMap(cleanQuestion, blocks, answer)
        val flowchart = buildFlowchart(cleanQuestion, blocks, answer)
        val visualization = buildVisualization(cleanQuestion, blocks, answer, mindMap)

        return VisualBundle(
            mindMap = mindMap,
            flowchart = flowchart,
            visualization = visualization
        )
    }

    private fun buildMindMap(
        question: String,
        blocks: List<RichMessageParser.Block>,
        rawAnswer: String
    ): MindMapData {
        val firstTopic = blocks.firstOrNull { it is RichMessageParser.Block.Topic } as? RichMessageParser.Block.Topic
        val rootTitle = compactLabel(firstTopic?.text ?: stripQuestionLead(question), maxChars = 28)

        val branches = mutableListOf<MindMapBranch>()
        var currentTitle: String? = null
        var currentLeaves = mutableListOf<MindMapLeaf>()

        fun flushBranch() {
            val t = currentTitle
            if (!t.isNullOrBlank()) {
                branches.add(
                    MindMapBranch(
                        title = compactLabel(t, 26),
                        leaves = currentLeaves.take(4)
                    )
                )
            }
            currentLeaves = mutableListOf()
        }

        for (block in blocks) {
            when (block) {
                is RichMessageParser.Block.Topic -> {
                    if (currentTitle != null) flushBranch()
                    // Avoid repeating the root node title as the very first branch
                    if (block.text.equals(firstTopic?.text, ignoreCase = true) && branches.isEmpty()) {
                        currentTitle = null
                    } else {
                        currentTitle = block.text
                    }
                }
                is RichMessageParser.Block.Subtopic -> {
                    if (currentTitle != null && currentLeaves.isNotEmpty()) {
                        flushBranch()
                    }
                    currentTitle = block.text.trimEnd(':')
                }
                is RichMessageParser.Block.Bullet -> {
                    val label = compactLabel(stripMarkdown(block.text), 30)
                    if (currentTitle == null) currentTitle = "Key Points"
                    currentLeaves.add(MindMapLeaf(label))
                }
                is RichMessageParser.Block.NumberedItem -> {
                    val label = compactLabel(stripMarkdown(block.text), 30)
                    if (currentTitle == null) currentTitle = "Steps"
                    currentLeaves.add(MindMapLeaf("${block.number}. $label"))
                }
                is RichMessageParser.Block.FormulaBlock -> {
                    if (currentTitle == null) currentTitle = "Formula"
                    currentLeaves.add(MindMapLeaf(compactLabel(block.expression, 32)))
                }
                is RichMessageParser.Block.Paragraph -> {
                    val sentences = splitSentences(stripMarkdown(block.text))
                    if (currentTitle == null) {
                        sentences.take(4).forEachIndexed { i, s ->
                            val short = compactLabel(s, 28)
                            val branchName = extractKeyPhrase(s).ifBlank { "Concept ${i + 1}" }
                            branches.add(
                                MindMapBranch(
                                    title = compactLabel(branchName, 22),
                                    leaves = listOf(MindMapLeaf(short))
                                )
                            )
                        }
                    } else if (currentLeaves.size < 4 && sentences.isNotEmpty()) {
                        currentLeaves.add(MindMapLeaf(compactLabel(sentences.first(), 30)))
                    }
                }
                RichMessageParser.Block.Divider -> Unit
            }
        }
        flushBranch()

        // Guarantee at least 2 meaningful branches for every answer
        if (branches.isEmpty()) {
            val sentences = splitSentences(stripMarkdown(rawAnswer)).ifEmpty { listOf(rawAnswer.trim()) }
            sentences.take(4).forEachIndexed { i, sentence ->
                branches.add(
                    MindMapBranch(
                        title = compactLabel(extractKeyPhrase(sentence).ifBlank { "Point ${i + 1}" }, 22),
                        leaves = listOf(MindMapLeaf(compactLabel(sentence, 30)))
                    )
                )
            }
        }

        return MindMapData(
            rootTitle = rootTitle,
            branches = branches.take(6)
        )
    }

    private fun buildFlowchart(
        question: String,
        blocks: List<RichMessageParser.Block>,
        rawAnswer: String
    ): FlowchartData {
        val nodes = mutableListOf<FlowNode>()
        var nextId = 1

        nodes.add(
            FlowNode(
                id = nextId++,
                label = compactLabel(stripQuestionLead(question), 34),
                detail = "Input question",
                type = FlowNodeType.START
            )
        )

        val stepsAdded = mutableListOf<Pair<String, FlowNodeType>>()

        for (block in blocks) {
            val isSpecial = block is RichMessageParser.Block.FormulaBlock ||
                (block is RichMessageParser.Block.NumberedItem && looksLikeDecision(stripMarkdown(block.text))) ||
                (block is RichMessageParser.Block.Bullet && looksLikeDecision(stripMarkdown(block.text)))
            if (stepsAdded.size >= 6 && !isSpecial) continue
            if (stepsAdded.size >= 10) break
            when (block) {
                is RichMessageParser.Block.Topic -> {
                    stepsAdded.add(compactLabel(block.text, 36) to FlowNodeType.PROCESS)
                }
                is RichMessageParser.Block.Subtopic -> {
                    stepsAdded.add(compactLabel(block.text.trimEnd(':'), 36) to FlowNodeType.PROCESS)
                }
                is RichMessageParser.Block.FormulaBlock -> {
                    stepsAdded.add(compactLabel(block.expression, 40) to FlowNodeType.FORMULA)
                }
                is RichMessageParser.Block.NumberedItem -> {
                    val clean = stripMarkdown(block.text)
                    val type = if (looksLikeDecision(clean)) FlowNodeType.DECISION else FlowNodeType.PROCESS
                    stepsAdded.add("${block.number}. ${compactLabel(clean, 36)}" to type)
                }
                is RichMessageParser.Block.Bullet -> {
                    val clean = stripMarkdown(block.text)
                    val type = if (looksLikeDecision(clean)) FlowNodeType.DECISION else FlowNodeType.PROCESS
                    stepsAdded.add(compactLabel(clean, 36) to type)
                }
                is RichMessageParser.Block.Paragraph -> {
                    if (stepsAdded.size < 3) {
                        splitSentences(stripMarkdown(block.text)).take(2).forEach { s ->
                            val type = if (looksLikeDecision(s)) FlowNodeType.DECISION else FlowNodeType.PROCESS
                            stepsAdded.add(compactLabel(s, 36) to type)
                        }
                    }
                }
                RichMessageParser.Block.Divider -> Unit
            }
        }

        if (stepsAdded.isEmpty()) {
            splitSentences(stripMarkdown(rawAnswer)).take(4).forEach { s ->
                val type = if (looksLikeDecision(s)) FlowNodeType.DECISION else FlowNodeType.PROCESS
                stepsAdded.add(compactLabel(s, 36) to type)
            }
        }

        stepsAdded.distinctBy { it.first.lowercase() }.take(10).forEach { (label, type) ->
            val detail = when (type) {
                FlowNodeType.DECISION -> "Condition / check"
                FlowNodeType.FORMULA -> "Equation / rule"
                else -> "Key step"
            }
            nodes.add(FlowNode(id = nextId++, label = label, detail = detail, type = type))
        }

        nodes.add(
            FlowNode(
                id = nextId,
                label = "Summary / Answer Complete",
                detail = "${nodes.size - 1} steps mapped",
                type = FlowNodeType.END
            )
        )

        return FlowchartData(
            title = "Process Flow",
            nodes = nodes
        )
    }

    private fun buildVisualization(
        question: String,
        blocks: List<RichMessageParser.Block>,
        rawAnswer: String,
        mindMap: MindMapData
    ): VisualizationData {
        val topicCount = blocks.count {
            it is RichMessageParser.Block.Topic || it is RichMessageParser.Block.Subtopic
        }.coerceAtLeast(mindMap.branches.size)
        val pointCount = blocks.count {
            it is RichMessageParser.Block.Bullet || it is RichMessageParser.Block.NumberedItem
        }
        val formulaCount = blocks.count { it is RichMessageParser.Block.FormulaBlock }
        val wordCount = rawAnswer.trim().split(Regex("""\s+""")).count { it.isNotBlank() }

        // 1) Prefer real extracted numeric metrics from the answer
        val numericBars = mutableListOf<BarMetric>()
        val seenLabels = mutableSetOf<String>()
        for (match in NUMERIC_LABEL_REGEX.findAll(rawAnswer)) {
            val rawLabel = match.groupValues[1].trim().replaceFirstChar { it.uppercase() }
            val value = match.groupValues[2].toFloatOrNull() ?: continue
            val unit = match.groupValues[3].trim()
            val key = rawLabel.lowercase()
            if (key in seenLabels || value <= 0f) continue
            seenLabels.add(key)
            val display = if (unit.isNotEmpty()) "${match.groupValues[2]} $unit" else match.groupValues[2]
            numericBars.add(BarMetric(compactLabel(rawLabel, 20), value, display))
            if (numericBars.size >= 6) break
        }

        if (numericBars.size >= 2) {
            return VisualizationData(
                title = "Numeric Breakdown",
                subtitle = "Extracted directly from answer values",
                bars = numericBars,
                topicCount = topicCount,
                pointCount = pointCount,
                formulaCount = formulaCount,
                wordCount = wordCount
            )
        }

        // 2) Fallback: inline percentage mentions if multiple exist
        val pctMatches = PERCENT_INLINE_REGEX.findAll(rawAnswer).take(5).toList()
        if (pctMatches.size >= 2) {
            val pctBars = pctMatches.mapIndexed { idx, m ->
                val v = (m.groupValues[1].toFloatOrNull() ?: 0f).coerceIn(0f, 100f)
                BarMetric("Metric ${idx + 1}", v, "${m.groupValues[1]}%")
            }
            return VisualizationData(
                title = "Percentage Overview",
                subtitle = "Comparison of percentages mentioned",
                bars = pctBars,
                topicCount = topicCount,
                pointCount = pointCount,
                formulaCount = formulaCount,
                wordCount = wordCount
            )
        }

        // 3) Concept weight chart based on Mind Map branches (guarantees meaningful visuals for every question!)
        val branchBars = mindMap.branches.map { branch ->
            val weight = (1 + branch.leaves.size).toFloat()
            val pointsLabel = if (branch.leaves.size == 1) "1 detail" else "${branch.leaves.size} details"
            BarMetric(
                label = compactLabel(branch.title, 20),
                value = weight,
                displayValue = pointsLabel
            )
        }

        return VisualizationData(
            title = "Concept Coverage",
            subtitle = "Breakdown of topics for \"${compactLabel(stripQuestionLead(question), 24)}\"",
            bars = branchBars,
            topicCount = topicCount,
            pointCount = pointCount,
            formulaCount = formulaCount,
            wordCount = wordCount
        )
    }

    private fun looksLikeDecision(text: String): Boolean {
        val lower = text.lowercase()
        return lower.startsWith("if ") ||
            lower.contains("whether ") ||
            lower.contains("when ") ||
            lower.contains("check ") ||
            lower.contains("compare ") ||
            lower.contains("otherwise") ||
            lower.contains("condition")
    }

    private fun stripQuestionLead(q: String): String {
        return q
            .replace(Regex("""^(what is|what are|explain|describe|define|how does|how do|how to|tell me about|why is|why are|give me|list)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
            .trimEnd('?', '.', '!')
            .replaceFirstChar { it.uppercase() }
            .ifBlank { q }
    }

    private fun stripMarkdown(text: String): String {
        return text
            .replace("**", "")
            .replace("`", "")
            .replace(Regex("""\[[^\]]+]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun splitSentences(text: String): List<String> {
        return text.split(Regex("""(?<=[.!?])\s+"""))
            .map { it.trim().trimEnd('.') }
            .filter { it.length >= 8 }
    }

    private fun extractKeyPhrase(sentence: String): String {
        val words = sentence.split(Regex("""\s+"""))
            .filter { it.length > 2 }
        return words.take(3).joinToString(" ").trimEnd(',', ':', ';')
    }

    private fun compactLabel(text: String, maxChars: Int): String {
        val clean = text.replace(Regex("""\s+"""), " ").trim()
        return if (clean.length <= maxChars) clean else clean.take(maxChars - 1).trimEnd() + "…"
    }
}
