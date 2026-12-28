package com.fishbot

import com.fishbot.ui.HubRect
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which hub rows may be taught, from the four things his frames showed.
 *
 * The rules are geometric, so they are tested as geometry: a clipped row is not a row, a dot lives in
 * the gutter, and a wrapped row is taller than its neighbours without being wrong.
 */
class HubRectTest {

    private fun row(top: Int, height: Int, left: Int = 120, right: Int = 700) =
        HubRect.Box(left = left, top = top, right = right, bottom = top + height)

    @Test
    fun aRowClippedAtThePanelEdgeIsNotTaught() {
        // Frame 2 ends with a sixth row drawn to its first line. Half a row reads as an entry with no
        // dot and no banner, and teaching it stores a picture of half an entry.
        val rows = listOf(row(100, 120), row(220, 120), row(340, 120), row(460, 30))
        val taught = HubRect.teachable(rows, gutter = 0)
        assertEquals(3, taught.size)
        assertEquals(listOf(100, 220, 340), taught.map { it.top })
    }

    @Test
    fun theRectangleReachesIntoTheGutterWhereTheDotIs() {
        val taught = HubRect.teachable(listOf(row(100, 120, left = 120)), gutter = 40)
        assertEquals(80, taught.single().left)
        assertEquals(700, taught.single().right)
    }

    @Test
    fun theGutterNeverPushesTheRectangleOffTheScreen() {
        val taught = HubRect.teachable(listOf(row(100, 120, left = 20)), gutter = 40)
        assertEquals(0, taught.single().left)
    }

    @Test
    fun aWrappedRowIsTallerAndStillARow() {
        // «باحث التنين» / «اللامحدود» wraps, so that row is deeper than its neighbours. Deeper is not
        // wrong: only rows that are too short are dropped.
        val rows = listOf(row(100, 120), row(220, 180), row(400, 120), row(520, 120))
        val taught = HubRect.teachable(rows, gutter = 0)
        assertEquals(listOf(100, 220, 400, 520), taught.map { it.top })
    }

    @Test
    fun anEmptyColumnTeachesNothing() {
        assertEquals(0, HubRect.teachable(emptyList(), gutter = 40).size)
        // A rectangle with no area is not a row either.
        assertEquals(0, HubRect.teachable(listOf(HubRect.Box(10, 10, 10, 40)), gutter = 40).size)
    }
}
