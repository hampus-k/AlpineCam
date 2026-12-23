package com.alpinecam.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisTest {
    @Test
    fun penCollectsPointsWhileOtherToolsKeepStartAndEnd() {
        val a = ImagePoint(0f, 0f)
        val b = ImagePoint(0.5f, 0.5f)
        val c = ImagePoint(1f, 0f)
        assertEquals(listOf(a, b, c), Drawing(DrawTool.PEN, 0, listOf(a)).extendTo(b).extendTo(c).points)
        assertEquals(listOf(a, c), Drawing(DrawTool.LINE, 0, listOf(a)).extendTo(b).extendTo(c).points)
    }

    @Test
    fun tapIsNotAVisibleDrawing() {
        val start = Drawing(DrawTool.ARROW, 0, listOf(ImagePoint(0.5f, 0.5f)))
        assertFalse(start.isVisible)
        assertFalse(start.extendTo(ImagePoint(0.501f, 0.5f)).isVisible)
        assertTrue(start.extendTo(ImagePoint(0.6f, 0.5f)).isVisible)
    }

    @Test
    fun arrowHeadPointsBackFromTheTip() {
        val (a, b) = DrawGeometry.arrowHead(ImagePoint(0f, 10f), ImagePoint(100f, 10f), 10f)
        assertTrue(a.x < 100f && b.x < 100f)
        assertEquals(a.x, b.x, 0.001f)
        assertEquals(20f, a.y + b.y, 0.001f)
    }

    @Test
    fun zoomKeepsThePointUnderTheFingers() {
        val v = Viewport().transform(0.75f, 0.25f, 0f, 0f, 2f).transform(0.5f, 0.5f, 0f, 0f, 1.5f)
        assertEquals(3f, v.scale, 0.001f)
        // Efter första zoomen syns 0,375..0,875 i x-led, så mitten är 0,625 och ska ligga kvar.
        assertEquals(0.625f, v.left + 0.5f / v.scale, 0.001f)
    }

    @Test
    fun panMovesTheImageWithTheFingersAndStopsAtTheEdge() {
        val v = Viewport(2f, 0.25f, 0.25f)
        assertEquals(0.2f, v.transform(0.5f, 0.5f, 0.1f, 0f, 1f).left, 0.001f)
        assertEquals(0f, v.transform(0.5f, 0.5f, 5f, 0f, 1f).left, 0f)
        assertEquals(0.5f, v.transform(0.5f, 0.5f, -5f, 0f, 1f).left, 0f)
        assertEquals(Viewport(), v.transform(0.3f, 0.3f, 0f, 0f, 0.1f))
    }

    @Test
    fun cropStaysInsideTheImage() {
        assertEquals(PixelRect(0, 0, 1920, 1080), Viewport().crop(1920, 1080))
        assertEquals(PixelRect(960, 540, 960, 540), Viewport(2f, 0.5f, 0.5f).crop(1920, 1080))
        val r = Viewport(3f, 2f / 3f, 2f / 3f).crop(1919, 1079)
        assertTrue(r.left + r.width <= 1919 && r.top + r.height <= 1079)
    }

    @Test
    fun steppingVisitsEveryFrame() {
        val fps = 59.94f
        var position = 0L
        repeat(300) { position = FrameStep.target(position, fps, 1, 60_000) }
        assertEquals((300 * 1000 / fps).toLong(), position)
        repeat(300) { position = FrameStep.target(position, fps, -1, 60_000) }
        assertEquals(0L, position)
    }

    @Test
    fun steppingStopsAtTheEnds() {
        assertEquals(0L, FrameStep.target(0, 60f, -1, 1000))
        assertEquals(983L, FrameStep.target(990, 60f, 1, 1000))
        assertEquals(0L, FrameStep.clamp(500, 0f, 0))
    }
}
