package com.localmind.departmentai.ui.components

/**
 * Zero-dependency, offline-safe formatter that converts LaTeX/ASCII math expressions
 * into clean Unicode math and splits assistant messages into prose and display formula blocks.
 */
object FormulaFormatter {

    sealed interface MessageSegment {
        data class Text(val content: String) : MessageSegment
        data class FormulaBlock(val expression: String) : MessageSegment
    }

    private val DISPLAY_MATH_REGEX = Regex(
        """\$\$([\s\S]+?)\$\$|\\\[([\s\S]+?)\\\]"""
    )
    private val INLINE_MATH_REGEX = Regex(
        """\\\(([\s\S]+?)\\\)|\$([^\n$]{1,120})\$"""
    )
    private val FRAC_REGEX = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
    private val SQRT_REGEX = Regex("""\\sqrt\{([^{}]+)\}""")
    private val TEXT_CMD_REGEX = Regex("""\\(?:text|mathrm|mathbf|mathit)\{([^{}]+)\}""")
    private val SUP_BRACE_REGEX = Regex("""\^\{([^{}]+)\}""")
    private val SUB_BRACE_REGEX = Regex("""_\{([^{}]+)\}""")
    private val SUP_SINGLE_REGEX = Regex("""\^([0-9a-zA-Z+\-])""")
    private val SUB_SINGLE_REGEX = Regex("""_([0-9a-zA-Z+\-])""")

    private val LATEX_SYMBOLS = listOf(
        "\\leftrightarrow" to "↔",
        "\\Leftrightarrow" to "⇔",
        "\\rightarrow" to "→",
        "\\Rightarrow" to "⇒",
        "\\leftarrow" to "←",
        "\\Leftarrow" to "⇐",
        "\\infty" to "∞",
        "\\approx" to "≈",
        "\\equiv" to "≡",
        "\\propto" to "∝",
        "\\times" to "×",
        "\\cdot" to "·",
        "\\div" to "÷",
        "\\pm" to "±",
        "\\mp" to "∓",
        "\\neq" to "≠",
        "\\ne" to "≠",
        "\\leq" to "≤",
        "\\le" to "≤",
        "\\geq" to "≥",
        "\\ge" to "≥",
        "\\sum" to "∑",
        "\\prod" to "∏",
        "\\int" to "∫",
        "\\partial" to "∂",
        "\\nabla" to "∇",
        "\\forall" to "∀",
        "\\exists" to "∃",
        "\\notin" to "∉",
        "\\in" to "∈",
        "\\subseteq" to "⊆",
        "\\subset" to "⊂",
        "\\cup" to "∪",
        "\\cap" to "∩",
        "\\emptyset" to "∅",
        "\\degree" to "°",
        "\\circ" to "°",
        "\\alpha" to "α",
        "\\beta" to "β",
        "\\gamma" to "γ",
        "\\delta" to "δ",
        "\\Delta" to "Δ",
        "\\epsilon" to "ε",
        "\\varepsilon" to "ε",
        "\\theta" to "θ",
        "\\Theta" to "Θ",
        "\\lambda" to "λ",
        "\\Lambda" to "Λ",
        "\\mu" to "μ",
        "\\nu" to "ν",
        "\\pi" to "π",
        "\\Pi" to "Π",
        "\\rho" to "ρ",
        "\\sigma" to "σ",
        "\\Sigma" to "Σ",
        "\\tau" to "τ",
        "\\phi" to "φ",
        "\\Phi" to "Φ",
        "\\omega" to "ω",
        "\\Omega" to "Ω",
        "\\%" to "%"
    )

    private val SUPERSCRIPTS = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ', 'y' to 'ʸ'
    )

    private val SUBSCRIPTS = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'a' to 'ₐ', 'e' to 'ₑ', 'i' to 'ᵢ', 'n' to 'ₙ', 'o' to 'ₒ',
        'r' to 'ᵣ', 's' to 'ₛ', 't' to 'ₜ', 'x' to 'ₓ'
    )

    fun parseSegments(raw: String): List<MessageSegment> {
        if (raw.isBlank()) return listOf(MessageSegment.Text(raw))

        val segments = mutableListOf<MessageSegment>()
        var lastEnd = 0

        for (match in DISPLAY_MATH_REGEX.findAll(raw)) {
            if (match.range.first > lastEnd) {
                val prose = raw.substring(lastEnd, match.range.first).trim('\n')
                if (prose.isNotBlank()) {
                    segments.add(MessageSegment.Text(formatInlineMath(prose)))
                }
            }
            val expr = (match.groupValues[1].ifEmpty { match.groupValues[2] }).trim()
            if (expr.isNotEmpty()) {
                segments.add(MessageSegment.FormulaBlock(toUnicodeMath(expr)))
            }
            lastEnd = match.range.last + 1
        }

        if (lastEnd < raw.length) {
            val tail = raw.substring(lastEnd).trim('\n')
            if (tail.isNotBlank()) {
                segments.add(MessageSegment.Text(formatInlineMath(tail)))
            }
        }

        return if (segments.isEmpty()) listOf(MessageSegment.Text(formatInlineMath(raw))) else segments
    }

    fun formatInlineMath(text: String): String {
        val replaced = INLINE_MATH_REGEX.replace(text) { match ->
            val expr = match.groupValues[1].ifEmpty { match.groupValues[2] }
            toUnicodeMath(expr)
        }
        return replaceCommonLatexMacros(replaced)
    }

    fun toUnicodeMath(expression: String): String {
        var result = expression.trim()
        result = TEXT_CMD_REGEX.replace(result) { it.groupValues[1] }

        // Resolve nested \frac{a}{b} and \sqrt{x} cleanly
        repeat(3) {
            result = FRAC_REGEX.replace(result) { m ->
                val num = m.groupValues[1].trim()
                val den = m.groupValues[2].trim()
                val nStr = if (num.length > 1 && num.contains(' ')) "($num)" else num
                val dStr = if (den.length > 1 && den.contains(' ')) "($den)" else den
                "$nStr / $dStr"
            }
            result = SQRT_REGEX.replace(result) { m ->
                "√(${m.groupValues[1].trim()})"
            }
        }

        result = replaceCommonLatexMacros(result)

        result = SUP_BRACE_REGEX.replace(result) { m ->
            toSuperscript(m.groupValues[1]) ?: "^(${m.groupValues[1]})"
        }
        result = SUB_BRACE_REGEX.replace(result) { m ->
            toSubscript(m.groupValues[1]) ?: "_(${m.groupValues[1]})"
        }
        result = SUP_SINGLE_REGEX.replace(result) { m ->
            toSuperscript(m.groupValues[1]) ?: m.value
        }
        result = SUB_SINGLE_REGEX.replace(result) { m ->
            toSubscript(m.groupValues[1]) ?: m.value
        }

        return result.replace("\\left", "").replace("\\right", "").trim()
    }

    private fun replaceCommonLatexMacros(input: String): String {
        var out = input
        for ((latex, unicode) in LATEX_SYMBOLS) {
            if (out.contains(latex)) {
                out = out.replace(latex, unicode)
            }
        }
        return out
    }

    private fun toSuperscript(raw: String): String? {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val mapped = SUPERSCRIPTS[ch] ?: return null
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun toSubscript(raw: String): String? {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val mapped = SUBSCRIPTS[ch] ?: return null
            sb.append(mapped)
        }
        return sb.toString()
    }
}
