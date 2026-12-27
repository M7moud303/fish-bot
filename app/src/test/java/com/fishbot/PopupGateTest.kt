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
        assertTrue(PopupGate.isCloseWord("  SKIP "))
        assertTrue(PopupGate.isCloseWord("×"))
        assertFalse(PopupGate.isCloseWord("متابعة"))
    }

    @Test
    fun aScreenAskingForMoneyHasNoDismissableNode() {
        // «تم» is the confirm on a purchase sheet («شراء 5 دخولات بـ100 جوهرة؟ تم / إلغاء»), so a
        // run that treated it as a dismiss word bought the entries with his gems.
        val alone = listOf(node("تم"))
        assertEquals("precondition: «تم» on its own is a candidate", alone.first(), PopupGate.find(alone, w, h))

        val sheet = listOf(node("شراء 5 دخولات بـ100 جوهرة", top = 800), node("تم", top = 1000))
        assertTrue("the screen is a purchase sheet", PopupGate.purchaseOffered(sheet))
        assertNull("nothing on it may be dismissed", PopupGate.find(sheet, w, h))

        assertTrue(PopupGate.isPurchaseWord("Buy 5 entries"))
        assertTrue(PopupGate.isPurchaseWord("GET MORE"))
        assertFalse("a word that merely starts the same way is not a purchase", PopupGate.isPurchaseWord("buyback"))
        assertFalse(PopupGate.isPurchaseWord("إغلاق"))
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
    @Test
    fun aConfirmWordOnItsOwnScreenIsDismissed() {
        // One clickable thing on the whole screen and it says «تم»: a reward alert with one way out.
        val confirm = node("تم")
        val found = PopupGate.find(listOf(confirm, node("مكافأتك جاهزة", clickable = false)), w, h)
        assertTrue(found === confirm)
    }

    @Test
    fun aConfirmWordBesideAnotherButtonIsNeverPressed() {
        // A dialog with a choice is a decision, and the decision is his.
        val confirm = node("تم", left = 400)
        val other = node("إلغاء", left = 600)
        assertNull(PopupGate.find(listOf(confirm, other), w, h))
        assertEquals("تم", PopupGate.blockedConfirm)
    }

    @Test
    fun goingBackIsNotADismissal() {
        // «رجوع» leaves the screen the run is working on, and on a stage the game holds it can walk
        // out of the stage. It is not a close word and it is not a confirm word.
        assertFalse(PopupGate.isCloseWord("رجوع"))
        assertFalse(PopupGate.isConfirmWord("رجوع"))
        assertNull(PopupGate.find(listOf(node("رجوع")), w, h))
    }

    @Test
    fun aCloseWordStillWinsOverAConfirmOnTheSameScreen() {
        // The close is unambiguous, so it is taken even when a confirm is beside it.
        val close = node("إغلاق", left = 400)
        val confirm = node("تم", left = 600)
        assertTrue(PopupGate.find(listOf(close, confirm), w, h) === close)
    }
}
