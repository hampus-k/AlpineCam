package com.alpinecam.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomScaleTest {
    @Test
    fun factorIsInverseOfDoublings() {
        assertEquals(2f, ZoomScale.doublings(1f, 4f), 0.001f)
        assertEquals(-1f, ZoomScale.doublings(1f, 0.5f), 0.001f)
        assertEquals(5f, 1f * ZoomScale.factor(ZoomScale.doublings(1f, 5f)), 0.001f)
    }

    @Test
    fun ticksStayWithinRangeAndMarkWholeSteps() {
        val ticks = ZoomScale.ticks(0.5f, 20f)
        assertEquals(0.5f, ticks.first().ratio, 0f)
        assertEquals(20f, ticks.last().ratio, 0f)
        assertEquals(listOf(0.5f, 1f, 2f, 5f, 10f, 20f), ticks.filter { it.major }.map { it.ratio })
        assertTrue(ZoomScale.ticks(1f, 8f).all { it.ratio in 1f..8f })
    }

    @Test
    fun labels() {
        assertEquals("1x", ZoomScale.label(1f))
        assertEquals("0,5x", ZoomScale.label(0.5f))
        assertEquals("1,4x", ZoomScale.label(1.43f))
        assertEquals("2x", ZoomScale.label(1.98f))
        assertEquals("13x", ZoomScale.label(12.6f))
    }
}
