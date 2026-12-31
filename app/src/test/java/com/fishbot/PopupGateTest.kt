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
        // «تم» alone is what the sheet looks like when the game draws its question: one node, no words
        // to read. It used to be a candidate on the strength of being the only clickable thing, which is
        // the rule a dialog with a readable question gets - and on this sheet that rule is a spend.
        val alone = listOf(node("تم"))
        assertNull("a tree with only that button is not a dialog the app can read", PopupGate.find(alone, w, h))
        assertEquals("the refusal says which word it would not take", "تم", PopupGate.blockedConfirm)
        assertTrue("and that it was alone, which is what the run stops on", PopupGate.blockedConfirmAlone)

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
    fun aConfirmWithAReadableQuestionBesideItIsStillDismissed() {
        // The two shapes side by side: a label node beside «تم» means the question is readable and the
        // dialog is the ordinary reward alert, so it is still pressed. A tree with nothing but the
        // button is the drawn sheet, and it is not.
        val confirm = node("تم")
        assertTrue(PopupGate.find(listOf(confirm, node("مكافأتك جاهزة", clickable = false)), w, h) === confirm)
        assertNull(PopupGate.find(listOf(confirm), w, h))
    }

    @Test
    fun aConfirmBesideOtherButtonsIsALogLineAndAConfirmAloneIsAStop() {
        // The same field, two opposite meanings: a confirm with other buttons is a choice the app declines
        // to make and only says so; a confirm alone is a screen nobody can read, and the run stops with its
        // own reason instead of timing out on a step behind the dialog and blaming the row.
        PopupGate.find(listOf(node("تم"), node("إلغاء")), w, h)
        assertEquals("تم", PopupGate.blockedConfirm)
        assertFalse("other buttons were on the screen", PopupGate.blockedConfirmAlone)
        PopupGate.find(listOf(node("تم")), w, h)
        assertTrue("nothing else on the screen", PopupGate.blockedConfirmAlone)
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
    fun aRewardDialogIsStillDismissed() {
        // The regression case: «تم» on a reward alert is the one dialog the gate exists for, and it
        // has to keep being dismissed now that the words are read first. «جواهر» is not a notice
        // word on purpose - reward dialogs say it constantly.
        val alert = listOf(node("مكافأتك جاهزة - وصلت 50 جوهرة", clickable = false), node("تم", top = 1000))
        assertNull("a reward is not a question", PopupGate.notice(alert))
        assertFalse(PopupGate.isNoticeWord("وصلت 50 جوهرة"))
        val found = PopupGate.find(alert, w, h)
        assertTrue("the reward alert is still dismissed", found?.text == "تم")
    }

    @Test
    fun aChallengeDialogIsNeverAnswered() {
        // The gate alone would press this: one small clickable «تم» and nothing else clickable. The
        // words are what tells it apart from the reward above, and a run that answers it and keeps
        // farming is the one behaviour that reads as contempt.
        val dialog = listOf(
            node("لاحظنا نشاط غير طبيعي على حسابك", clickable = false),
            node("تم", top = 1000)
        )
        assertEquals("the dialog's own words are what it stops on", "لاحظنا نشاط غير طبيعي على حسابك", PopupGate.notice(dialog))
        assertTrue("the gate on its own would have pressed it", PopupGate.find(dialog, w, h)?.text == "تم")
        assertTrue(PopupGate.isNoticeWord("أكّد التحقق من حسابك"))
        assertTrue(PopupGate.isNoticeWord("Your account has been suspended"))
        assertNull(PopupGate.notice(emptyList()))
    }

    @Test
    fun aPurchaseQuestionIsNotANoticeButIsStillAStop() {
        // Money is the other half of the same problem, and it keeps its own sentence: "you decide
        // whether to pay" is a different thing to be told than "the account is being questioned".
        val sheet = listOf(node("شراء 5 دخولات بـ100 جوهرة؟", clickable = false), node("تم", top = 1000))
        assertNull("a purchase question is not a challenge", PopupGate.notice(sheet))
        assertTrue("and it is still refused", PopupGate.purchaseOffered(sheet))
        assertNull(PopupGate.find(sheet, w, h))
        // The spellings the notice list used to carry live here now, so nothing slipped through the
        // move: «تشتري» and the stem «اشتر» as well as «شراء».
        assertTrue(PopupGate.isPurchaseWord("تشتري 5 دخولات؟"))
        assertTrue(PopupGate.isPurchaseWord("اشترى دلوقتي"))
        assertTrue(PopupGate.isPurchaseWord("Confirm purchase"))
        assertFalse("a plain close is not a purchase", PopupGate.isPurchaseWord("إغلاق"))
        assertFalse("a challenge is not a purchase", PopupGate.isPurchaseWord("لاحظنا نشاط غير طبيعي"))
    }

    @Test
    fun aNoticeIsSeenAfterTwentyDismissals() {
        // A challenge that arrives as the twenty-first dialog is the one that matters most. The
        // notice check presses nothing, so it is not rationed with the dismissals: the runner asks
        // it before the budget is even looked at, and this pins that the gate itself never consults
        // the budget.
        PopupGate.reset()
        repeat(PopupGate.MAX_DISMISSALS) { PopupGate.landed(it.toLong()) }
        assertFalse("precondition: the dismissals are spent", PopupGate.canDismiss())
        val dialog = listOf(node("تم التحقق من حسابك", clickable = false), node("تم", top = 1000))
        assertEquals("تم التحقق من حسابك", PopupGate.notice(dialog))
        PopupGate.reset()
    }

    @Test
    fun aPhraseSplitAcrossTwoLabelsIsStillRead() {
        // The question and the button are separate nodes, and a phrase can be split the same way:
        // the screen is read as one line before the answer is no.
        val split = listOf(
            node("لاحظنا نشاط", clickable = false),
            node("غير طبيعي على حسابك", clickable = false, top = 200),
            node("تم", top = 1000)
        )
        assertTrue("a split phrase is still a notice", PopupGate.notice(split) != null)
    }

    @Test
    fun aCloseWordStillWinsOverAConfirmOnTheSameScreen() {
        // The close is unambiguous, so it is taken even when a confirm is beside it.
        val close = node("إغلاق", left = 400)
        val confirm = node("تم", left = 600)
        assertTrue(PopupGate.find(listOf(close, confirm), w, h) === close)
    }

    @Test
    fun aConfirmBesideADrawnButtonIsAChoiceAndIsRefused() {
        // The tree counted two clickables; only the one carrying words was stored. The rule asks whether the
        // confirm is the only clickable thing on the screen, and it was answered from the stored list - so a
        // dialog with a written «تم» and a drawn cancel read as "one clickable" and the gate pressed confirm.
        val nodes = listOf(node("تم"))
        assertNull(
            "the confirm was taken on a screen with a second, drawn button",
            PopupGate.find(nodes, w, h, clickables = 2)
        )
        assertEquals("and it says which confirm it refused", "تم", PopupGate.blockedConfirm)
        assertFalse(PopupGate.blockedConfirmAlone)
    }

    @Test
    fun aTreeWithOneClickableIsStillOneClickable() {
        // The other side: the count agrees with the stored list, so the confirm stands.
        assertEquals("تم", PopupGate.find(listOf(node("تم")), w, h, clickables = 1)?.text)
        assertEquals("", PopupGate.blockedConfirm)
    }
}
