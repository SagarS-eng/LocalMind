package com.localmind.departmentai

import com.localmind.departmentai.ui.components.RichMessageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RichMessageParserTest {

    @Test
    fun parse_distinguishesTopicsSubtopicsBulletsNumberedAndFormulas() {
        val raw = """
            ## Newton's Laws
            ### Second Law
            Force equals mass times acceleration:
            ${'$'}${'$'}F = m \cdot a${'$'}${'$'}
            Key terms:
            - **Force (F):** measured in Newtons
            1. Identify mass
            2. Measure acceleration
        """.trimIndent()

        val blocks = RichMessageParser.parse(raw)
        assertTrue(blocks[0] is RichMessageParser.Block.Topic)
        assertEquals("Newton's Laws", (blocks[0] as RichMessageParser.Block.Topic).text)

        assertTrue(blocks[1] is RichMessageParser.Block.Subtopic)
        assertEquals("Second Law", (blocks[1] as RichMessageParser.Block.Subtopic).text)

        assertTrue(blocks.any { it is RichMessageParser.Block.FormulaBlock })
        assertTrue(blocks.any { it is RichMessageParser.Block.Subtopic && it.text == "Key terms:" })
        assertTrue(blocks.any { it is RichMessageParser.Block.Bullet })
        assertTrue(blocks.any { it is RichMessageParser.Block.NumberedItem && it.number == "1" })
    }
}
