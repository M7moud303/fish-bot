package com.fishbot

import com.fishbot.capture.TreeSnapshot
import com.fishbot.record.PopupGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The popup gate, tested where it decides: on the node list.
 *
 * The narrowness is the point. A gate that guesses is worse than a run that stops, so what is pinned
 * here is exactly when it refuses: no candidates, two candidates, a big button, a word that is not a
 * dismiss word, and a node that is not clickable.
 */
class PopupGateTest {

    private fun node(
        text: String,
        clickable: Boolean = true,
        left: Int = 900,
        top: Int = 120,
        w: Int = 60,
        h: Int = 60
    ) = TreeSnapshot.Node(
        text = text,
        bounds = "[$left,$top][${left + w},${top + h}]",
        clickable = clickable,
        kind = "android.widget.ImageButton",
        left = left, top = top, width = w, height = h
    )

    private val w = 1080
    private val h = 1920

    @Test
    fun oneSmallCloseIsFoundAndTappedInItsMiddle() {
        val close = node("إغلاق")
        val found = PopupGate.find(listOf(close, node("ابدأ")), w, h)
        assertEquals("the close button is the only candidate", close, found)
        val (x, y) = PopupGate.centreOf(close)
        assertEquals(930f, x, 0.01f)
        assertEquals(150f, y, 0.01f)
    }

    @Test
    fun twoCandidatesAreNotGuessedAt() {
        assertNull(
            "two close buttons is an ambiguous screen",
            PopupGate.find(listOf(node("إغلاق"), node("تخطي", top = 400)), w, h)
        )
    }

    @Test
    fun aBigButtonIsNotAPopup() {
        assertNull(
            "a quarter of the screen and up is a real button",
            PopupGate.find(listOf(node("إغلاق", w = 400, h = 600)), w, h)
        )
    }

    @Test
    fun onlyClickableDismissWordsCount() {
        assertNull(PopupGate.find(listOf(node("إغلاق", clickable = false)), w, h))
        assertNull(PopupGate.find(listOf(node("متابعة")), w, h))
        assertNull(PopupGate.find(listOf(node("")), w, h))
        assertTrue(PopupGate.isDismissWord("  SKIP "))
        assertTrue(PopupGate.isDismissWord("×"))
        assertFalse(PopupGate.isDismissWord("متابعة"))
    }

    @Test
    fun aRunStopsDismissingAfterTwenty() {
        PopupGate.reset()
        repeat(PopupGate.MAX_DISMISSALS) { PopupGate.landed(it.toLong()) }
        assertFalse("past the cap the screen is the popup, not a step", PopupGate.canDismiss())
        assertEquals(PopupGate.MAX_DISMISSALS, PopupGate.dismissals)
        PopupGate.reset()
        assertTrue(PopupGate.canDismiss())
        assertEquals(0, PopupGate.dismissals)
    }
}
