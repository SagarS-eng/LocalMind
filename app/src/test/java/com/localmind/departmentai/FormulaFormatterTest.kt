package com.localmind.departmentai

import com.localmind.departmentai.ui.components.FormulaFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormulaFormatterTest {

    @Test
    fun parseSegments_extractsDisplayFormulaBlock() {
        val raw = "Kinetic energy is given by:\n\$\$E = \\frac{1}{2} m v^2\$\$\nwhere m is mass."
        val segments = FormulaFormatter.parseSegments(raw)
        assertEquals(3, segments.size)
        assertTrue(segments[0] is FormulaFormatter.MessageSegment.Text)
        assertTrue(segments[1] is FormulaFormatter.MessageSegment.FormulaBlock)
        val block = segments[1] as FormulaFormatter.MessageSegment.FormulaBlock
        assertEquals("E = 1 / 2 m v²", block.expression)
        assertTrue(segments[2] is FormulaFormatter.MessageSegment.Text)
    }

    @Test
    fun toUnicodeMath_convertsGreekSqrtAndSubscripts() {
        val expr = "\\sqrt{a^2 + b^2} \\leq \\theta_0 + \\pi"
        val formatted = FormulaFormatter.toUnicodeMath(expr)
        assertTrue(formatted.contains("√(a² + b²)"))
        assertTrue(formatted.contains("≤"))
        assertTrue(formatted.contains("θ₀"))
        assertTrue(formatted.contains("π"))
    }
}
