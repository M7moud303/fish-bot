package com.fishbot

import com.fishbot.store.AccountMatch
import com.fishbot.store.AccountPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which account the frame shows, when more than one crop scores.
 *
 * The reader took the first account over the bar, so two similar accounts meant the run was labelled with
 * whichever number came first. A close call is refused now, and the refusal names both.
 */
class AccountPickTest {

    private val threshold = AccountMatch.RUN_FRAME
    private val margin = AccountMatch.RUN_FRAME_MARGIN

    @Test
    fun oneAccountOverTheBarIsChosen() {
        val pick = AccountPick.choose(listOf("acc1" to 0.94), threshold, margin)
        assertTrue(pick is AccountPick.Result.Chosen)
        assertEquals("acc1", (pick as AccountPick.Result.Chosen).id)
    }

    @Test
    fun theBetterOfTwoClearAccountsIsChosen() {
        // 0.94 against 0.88: both are matches, and the gap is wider than the margin, so the better one wins.
        val pick = AccountPick.choose(listOf("acc1" to 0.88, "acc2" to 0.94), threshold, margin)
        assertEquals("acc2", (pick as AccountPick.Result.Chosen).id)
    }

    @Test
    fun twoAccountsInsideTheMarginAreNotChosen() {
        // The case the reader used to get wrong: both are matches, and it confirmed the first one.
        val pick = AccountPick.choose(listOf("acc1" to 0.941, "acc2" to 0.930), threshold, margin)
        assertTrue(pick is AccountPick.Result.Ambiguous)
        pick as AccountPick.Result.Ambiguous
        assertEquals("acc1", pick.best)
        assertEquals("acc2", pick.other)
    }

    @Test
    fun anAccountUnderTheBarCannotMakeAMatchAmbiguous() {
        // A runner-up that is not a match is not a contender: 0.87 is below the 0.88 bar, so the one real
        // match stands even though the two scores are close.
        val pick = AccountPick.choose(listOf("acc1" to 0.905, "acc2" to 0.874), threshold, margin)
        assertEquals("acc1", (pick as AccountPick.Result.Chosen).id)
    }

    @Test
    fun nothingOverTheBarChoosesNothing() {
        val pick = AccountPick.choose(listOf("acc1" to 0.80, "acc2" to 0.87), threshold, margin)
        assertTrue(pick is AccountPick.Result.None)
    }

    @Test
    fun theMarginIsTheRunFrameOneNotTheScreenshotOne() {
        // Pinned: the reader that writes the account is stricter than the reader that only looks.
        assertEquals(0.05, AccountMatch.RUN_FRAME_MARGIN, 0.0)
        assertTrue(AccountMatch.RUN_FRAME_MARGIN > AccountMatch.SCREENSHOT_MARGIN)
    }
}
