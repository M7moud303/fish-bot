package com.fishbot

import com.fishbot.capture.TreeSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The label a taught step carries: the words on the control under his finger.
 *
 * Read from the tree the accessibility service already keeps, at teach time, with no pixels touched.
 * What matters is which node answers - the smallest one that covers the point, because a button sits
 * inside the row that contains it - and that a tree too old to describe the screen answers nothing at
 * all rather than sending a later run to a place the control is no longer in.
 */
class TreeSnapshotLabelTest {

    private fun node(text: String, left: Int, top: Int, w: Int, h: Int, clickable: Boolean = true) =
        TreeSnapshot.Node(text, "$left,$top ${w}x$h", clickable, "Button", left, top, w, h)

    @After
    fun tearDown() = TreeSnapshot.clear()

    @Test
    fun theSmallestNodeUnderThePointIsTheLabel() {
        TreeSnapshot.seedForTest(
            "game",
            listOf(
                node("Row", 0, 0, 1080, 400, clickable = false),
                node("Start", 100, 200, 200, 80)
            )
        )
        assertEquals("Start", TreeSnapshot.labelAt(150f, 240f))
    }

    @Test
    fun aPointWithNoControlSaysNothing() {
        TreeSnapshot.seedForTest("game", listOf(node("Start", 100, 200, 200, 80)))
        assertEquals("", TreeSnapshot.labelAt(900f, 900f))
    }

    @Test
    fun aStaleTreeSaysNothing() {
        TreeSnapshot.seedForTest(
            "game",
            listOf(node("Start", 100, 200, 200, 80)),
            // Relative to now: this test is about a tree being too old to speak for the screen, so
            // its age is the subject. A pinned instant made it a tree from the future instead. Both
            // clocks are seeded: the age is read off the monotonic one, and a seed that set only the
            // wall clock was a tree that was always fresh.
            at = System.currentTimeMillis() - 60_000L,
            atUp = android.os.SystemClock.elapsedRealtime() - 60_000L
        )
        assertEquals(
            "a tree from before the screen changed must not name a control",
            "",
            TreeSnapshot.labelAt(150f, 240f)
        )
    }

    @Test
    fun aBlankNodeIsNotALabel() {
        TreeSnapshot.seedForTest("game", listOf(node("", 0, 0, 1080, 900)))
        assertEquals("", TreeSnapshot.labelAt(10f, 10f))
    }
}
