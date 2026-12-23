package com.fishbot

import com.fishbot.ui.SwipeBack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The interactive back: follows the finger, locks its direction, and behaves at both ends. */
class SwipeBackTest {

    private val width = 1000f
    private fun gesture() = SwipeBack(widthPx = { width }, slopPx = 24f, density = 2.75f)

    @Test
    fun thePageFollowsTheFingerOneToOne() {
        val g = gesture()
        g.onDown(100f, 500f, 0)
        assertTrue(g.onMove(300f, 505f, 16))
        assertEquals(200f, g.translation, 0.01f)
        assertTrue(g.onMove(500f, 510f, 32))
        assertEquals(400f, g.translation, 0.01f)
        assertEquals(0.4f, g.progress, 0.01f)
    }

    @Test
    fun draggingBackReversesItBeforeRelease() {
        val g = gesture()
        g.onDown(100f, 500f, 0)
        g.onMove(600f, 500f, 16)
        assertEquals(500f, g.translation, 0.01f)
        g.onMove(200f, 500f, 32)
        assertEquals(100f, g.translation, 0.01f)
        assertEquals(SwipeBack.Decision.SETTLE, g.onUp(40))
    }

    @Test
    fun aVerticalScrollIsNeverStolen() {
        val g = gesture()
        g.onDown(500f, 200f, 0)
        assertFalse(g.onMove(505f, 300f, 16))
        assertEquals(SwipeBack.Lock.VERTICAL, g.lock)
        assertFalse(g.onMove(600f, 320f, 32))
        assertEquals(0f, g.translation, 0.01f)
    }

    @Test
    fun releasingPastTheThresholdCompletes() {
        val g = gesture()
        g.onDown(100f, 500f, 0)
        g.onMove(500f, 500f, 16)
        assertEquals(SwipeBack.Decision.COMPLETE, g.onUp(32))
    }

    @Test
    fun draggingPastTheFullWidthClampsAndCompletes() {
        val g = gesture()
        g.onDown(100f, 500f, 0)
        g.onMove(1500f, 500f, 16)
        assertEquals(width, g.translation, 0.01f)
        assertTrue(g.draggedPastFullWidth())
        assertEquals(SwipeBack.Decision.COMPLETE, g.onUp(32))
    }

    @Test
    fun aFastFlickWithoutDraggingIsStillABack() {
        val g = gesture()
        g.onDown(400f, 500f, 0)
        g.onMove(410f, 500f, 2)      // under the slop: no lock yet, but very fast
        assertEquals(SwipeBack.Decision.COMPLETE, g.onUp(3))
    }

    @Test
    fun aSlowTapIsNotABack() {
        val g = gesture()
        g.onDown(400f, 500f, 0)
        g.onMove(405f, 502f, 30)
        assertEquals(SwipeBack.Decision.NONE, g.onUp(200))
    }
}
