package com.fishbot

import com.fishbot.capture.TreeSnapshot
import com.fishbot.record.PopupGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A dialog that asks him to spend is not a popup, and the confirm on it is the spend.
 *
 * The confirm rule is narrow on purpose - one small «تم», and only when it is the only clickable thing on
 * the screen - but it is satisfied by a dialog whose cancel is drawn as an image or as text the game never
 * marks clickable. On a dialog asking to use five elements, «تم» is the spend, and it is exactly the
 * decision the app exists to keep away from him.
 *
 * The other half is the trap in the opposite direction: this game's reward popup says «+50 جوهرة» and is the
 * most common popup there is, so a currency word must never be what refuses a screen.
 */
class PopupGateSpendTest {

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
        kind = "android.widget.Button",
        left = left, top = top, width = w, height = h
    )

    private val w = 1080
    private val h = 1920

    @Test
    fun aDialogThatAsksToSpendIsNotDismissed() {
        // The question on its own label, the confirm as the only clickable thing: without the spend scan this
        // screen is dismissed by pressing «تم», which spends five of his elements.
        val nodes = listOf(
            node("استخدام 5 عناصر؟", clickable = false, left = 200, top = 600, w = 500, h = 80),
            node("تم")
        )
        assertNotNull("the spend question was not read at all", PopupGate.spendAsked(nodes))
        assertTrue("the screen was not read as a spend", PopupGate.spendOffered(nodes))
        assertNull("a dialog that spends was treated as a popup", PopupGate.find(nodes, w, h))
    }

    @Test
    fun aRewardPopupIsStillDismissed() {
        // The same shape, and it must keep working: a reward that mentions gems is telling him something.
        val confirm = node("تم")
        val nodes = listOf(
            node("وصلت 50 جوهرة", clickable = false, left = 200, top = 600, w = 500, h = 80),
            confirm
        )
        assertNull("a currency word refused a reward", PopupGate.spendAsked(nodes))
        assertFalse("a reward was read as a spend", PopupGate.spendOffered(nodes))
        assertEquals("the reward claim is no longer dismissed", confirm, PopupGate.find(nodes, w, h))
    }

    @Test
    fun aConfirmWordInsideALongerLabelIsNeitherACloseNorAConfirm() {
        assertFalse(PopupGate.isCloseWord("تم الشراء"))
        assertFalse("«تم الشراء» must never be read as the word «تم»", PopupGate.isConfirmWord("تم الشراء"))
        assertNull(
            "a label is not a button",
            PopupGate.find(listOf(node("تم الشراء")), w, h)
        )
    }

    @Test
    fun aPageThatMerelyListsElementsIsStillDismissed() {
        // The spend words are nouns as often as they are questions. A listing with a close button is not a
        // spend, and refusing it would stop a run on a screen that is telling him something.
        val close = node("إغلاق")
        val nodes = listOf(
            node("عناصر", clickable = false, left = 200, top = 600, w = 500, h = 80),
            close
        )
        assertFalse("a listing was read as a spend", PopupGate.spendOffered(nodes))
        assertEquals("the listing is no longer dismissable", close, PopupGate.find(nodes, w, h))
    }

    @Test
    fun aSpendDialogWithTwoClickablesIsStillNotPressed() {
        val nodes = listOf(
            node("استخدام 5 عناصر؟", clickable = false, left = 200, top = 600, w = 500, h = 80),
            node("تم"),
            node("إلغاء", top = 400)
        )
        assertNull(PopupGate.find(nodes, w, h))
    }
}
