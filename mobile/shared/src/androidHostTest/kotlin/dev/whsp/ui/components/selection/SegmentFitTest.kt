package dev.whsp.ui.components.selection

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SegmentFitTest {
    @Test
    fun `names that fit share the box equally at full size`() {
        val fit = segmentFit(listOf(20f, 40f), padding = 5f, room = 100f)

        assertEquals(listOf(1f, 1f), fit.weights)
        assertEquals(1f, fit.scale)
    }

    @Test
    fun `a long name takes room from a short one before anything shrinks`() {
        val fit = segmentFit(listOf(20f, 60f), padding = 5f, room = 100f)

        assertEquals(listOf(25f, 65f), fit.weights)
        assertEquals(1f, fit.scale)
    }

    @Test
    fun `names too wide together are all set smaller until they fit`() {
        val fit = segmentFit(listOf(50f, 60f), padding = 5f, room = 100f)

        assertTrue(fit.scale < 1f)
        assertEquals(100f, fit.weights.sum(), absoluteTolerance = 0.01f)
    }
}
