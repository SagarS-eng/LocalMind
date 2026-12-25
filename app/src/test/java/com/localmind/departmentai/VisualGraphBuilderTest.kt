package com.localmind.departmentai

import com.localmind.departmentai.ui.components.VisualGraphBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualGraphBuilderTest {

    @Test
    fun shouldShowVisual_onlyWhenExplicitlyRequested() {
        assertFalse(VisualGraphBuilder.shouldShowVisual("What is the attendance policy?"))
        assertFalse(VisualGraphBuilder.shouldShowVisual("Explain CPU scheduling"))
        assertFalse(VisualGraphBuilder.shouldShowVisual("Hi"))

        assertTrue(VisualGraphBuilder.shouldShowVisual("Show a mind map of CPU scheduling"))
        assertTrue(VisualGraphBuilder.shouldShowVisual("Draw a mindmap for exam rules"))
        assertTrue(VisualGraphBuilder.shouldShowVisual("Give me a flowchart of leave approval"))
        assertTrue(VisualGraphBuilder.shouldShowVisual("Explain with a flow chart"))
        assertTrue(VisualGraphBuilder.shouldShowVisual("Show a visual diagram of this process"))
        assertTrue(VisualGraphBuilder.shouldShowVisual("Visualize attendance percentages in a chart"))
        assertTrue(VisualGraphBuilder.shouldShowVisual("Plot a graph of the metrics"))
    }

    @Test
    fun build_createsMindMapFlowchartAndVisualsForStructuredAnswer() {
        val question = "Explain CPU scheduling metrics"
        val answer = """
            ## Scheduling Metrics
            ### Key Targets
            - Turnaround Time: 12 ms
            - Waiting Time: 4 ms
            - Response Time: 2 ms
            ### Steps
            1. Check ready queue
            2. If process arrives, compare priority
            ${'$'}${'$'}TAT = CT - AT${'$'}${'$'}
        """.trimIndent()

        val bundle = VisualGraphBuilder.build(question, answer)

        assertTrue(bundle.mindMap.branches.isNotEmpty())
        assertTrue(bundle.flowchart.nodes.size >= 4)
        assertEquals(VisualGraphBuilder.FlowNodeType.START, bundle.flowchart.nodes.first().type)
        assertEquals(VisualGraphBuilder.FlowNodeType.END, bundle.flowchart.nodes.last().type)
        assertTrue(bundle.flowchart.nodes.any { it.type == VisualGraphBuilder.FlowNodeType.DECISION })
        assertTrue(bundle.flowchart.nodes.any { it.type == VisualGraphBuilder.FlowNodeType.FORMULA })
        assertEquals("Numeric Breakdown", bundle.visualization.title)
        assertTrue(bundle.visualization.bars.size >= 3)
        assertEquals(1, bundle.visualization.formulaCount)
    }

    @Test
    fun build_handlesShortPlainAnswerGracefully() {
        val bundle = VisualGraphBuilder.build("Hi", "Hello! How can I help you today?")
        assertTrue(bundle.mindMap.branches.isNotEmpty())
        assertTrue(bundle.flowchart.nodes.size >= 3)
        assertTrue(bundle.visualization.bars.isNotEmpty())
    }
}
