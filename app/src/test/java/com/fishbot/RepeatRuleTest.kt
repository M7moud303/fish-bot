package com.fishbot

import com.fishbot.record.Repeat
import com.fishbot.record.RepeatRule
import com.fishbot.record.RunsRule
import com.fishbot.record.StopWhy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When a farm repeats and when it stops.
 *
 * The endings are ranked, and the ranking is the whole point: a farm that stops for the wrong reason
 * sends him looking for a bug in a number that behaved, and a farm that does not stop for the purchase
 * reason spends his gems. So what is pinned here is the order, that only the used-up picture he
 * confirmed ends a loop as finished, that an entry picture which is merely gone is its own answer and
 * not a claim about his attempts, and that every one of these stops leaves the event unblamed.
 */
class RepeatRuleTest {

    /** A budget of an hour, five seconds between runs, and the default safety ceiling. */
    private val rule = RunsRule(budgetMs = 3_600_000L, settleMs = 5_000L)

    @Test
    fun theGameBeingOutOfAttemptsEndsTheLoopWithoutAnyCount() {
        // The entry picture stopped matching and the used-up picture started: the game is done for
        // today. No number is involved, which is the point - the wiki numbers were wrong.
        val next = RepeatRule.next(
            runsDone = 3, rule = rule, stillOffered = false, usedUpSeen = true,
            purchaseSeen = false, elapsedMs = 60_000L, timedOut = false
        )
        assertEquals(Repeat.Stop(StopWhy.ATTEMPTS_GONE), next)
        assertFalse("a farm that ran out of attempts did not fail", StopWhy.ATTEMPTS_GONE.blamesTheEvent)
    }

    @Test
    fun theUsedUpPictureAloneEndsTheLoop() {
        // The one signal that really means "the game says no more": the state he confirmed as «خلصت».
        assertEquals(
            Repeat.Stop(StopWhy.ATTEMPTS_GONE),
            RepeatRule.next(0, rule, stillOffered = true, usedUpSeen = true, purchaseSeen = false,
                elapsedMs = 0L, timedOut = false)
        )
    }

    @Test
    fun theEntryPictureBeingGoneIsNotTheGameBeingOutOfAttempts() {
        // The defect this rule was rebuilt for. "The entry picture is not there" is true on a reward
        // screen, a level-up, a results page, and on a picture that never loaded - none of which is a
        // fact about his attempts. It is its own answer, and it names the screen rather than his game.
        val onARewardScreen = RepeatRule.next(
            1, rule, stillOffered = false, usedUpSeen = false, purchaseSeen = false,
            elapsedMs = 60_000L, timedOut = false
        )
        assertEquals(Repeat.Stop(StopWhy.END_UNKNOWN), onARewardScreen)
        assertFalse("and it does not tell him his attempts are gone", onARewardScreen == Repeat.Stop(StopWhy.ATTEMPTS_GONE))
    }

    @Test
    fun aSettleThatRanOutWithNoEntryPictureIsTheSameAnswer() {
        assertEquals(
            Repeat.Stop(StopWhy.END_UNKNOWN),
            RepeatRule.next(0, rule, stillOffered = false, usedUpSeen = false, purchaseSeen = false,
                elapsedMs = 0L, timedOut = true)
        )
        assertFalse("which still does not bench the row", StopWhy.END_UNKNOWN.blamesTheEvent)
        assertTrue(
            "and it tells him to open the mode himself",
            StopWhy.END_UNKNOWN.next.contains("بإيدك")
        )
    }

    @Test
    fun theLoopNeverSpinsOnAScreenItCannotRead() {
        // Only an entry picture that is really there buys another run. Every other combination stops,
        // so a screen the loop cannot read costs one stop and not a night of pressing.
        for (usedUp in listOf(false, true)) {
            for (timedOut in listOf(false, true)) {
                val next = RepeatRule.next(
                    1, rule, stillOffered = false, usedUpSeen = usedUp, purchaseSeen = false,
                    elapsedMs = 60_000L, timedOut = timedOut
                )
                assertFalse("no entry picture, no another-run (usedUp=$usedUp timedOut=$timedOut)", next is Repeat.Again)
            }
        }
    }

    @Test
    fun noFarmEndingBlamesTheEvent() {
        val endings = listOf(
            StopWhy.ATTEMPTS_GONE, StopWhy.SAFETY_CEILING, StopWhy.FARM_BUDGET, StopWhy.PURCHASE_OFFER,
            StopWhy.END_UNKNOWN
        )
        endings.forEach { why -> assertFalse("$why must not bench the row", why.blamesTheEvent) }
        assertFalse("and no ending is a step timeout in disguise", endings.contains(StopWhy.STEP_TIMEOUT))
    }

    @Test
    fun aPurchaseSheetBeatsEveryOtherReason() {
        // Every other check would also fire here: no budget left, the ceiling reached, and nothing
        // left on the game's screen. The money question is the one he has to answer himself.
        val broke = RunsRule(ceiling = 1, budgetMs = 0L, settleMs = 0L)
        val next = RepeatRule.next(
            runsDone = 99, rule = broke, stillOffered = false, usedUpSeen = true,
            purchaseSeen = true, elapsedMs = 10_000_000L, timedOut = true
        )
        assertEquals(Repeat.Stop(StopWhy.PURCHASE_OFFER), next)
    }

    @Test
    fun theCeilingIsSaidWhenBothCloseOnTheSameRound() {
        // Both can close on one round, and only one of the two sentences is true of the next press:
        // «وقت اللفة خلص — شغّل تاني» invites a press that the ceiling then refuses. 292ebb5e asked the
        // ceiling first for that reason, and this test kept the old order and the old name.
        val next = RepeatRule.next(
            runsDone = 40, rule = rule, stillOffered = true, usedUpSeen = false,
            purchaseSeen = false, elapsedMs = rule.budgetMs, timedOut = false
        )
        assertEquals(
            "the ceiling is the fact the next press meets, so it is the one said",
            Repeat.Stop(StopWhy.SAFETY_CEILING), next
        )
    }

    @Test
    fun theBudgetStopsAFarmThatIsUnderItsCeiling() {
        // The other half: time alone still stops it, and the line is the budget's.
        val next = RepeatRule.next(
            runsDone = 3, rule = rule, stillOffered = true, usedUpSeen = false,
            purchaseSeen = false, elapsedMs = rule.budgetMs, timedOut = false
        )
        assertEquals(Repeat.Stop(StopWhy.FARM_BUDGET), next)
    }

    @Test
    fun theCeilingBeatsTheGameStillOfferingAttempts() {
        // The game still offers attempts and the budget has time left: he asked for the default
        // ceiling and got it. The line never calls it the game's cap - it is his own number.
        val next = RepeatRule.next(
            runsDone = RunsRule.DEFAULT_CEILING, rule = rule, stillOffered = true,
            usedUpSeen = false, purchaseSeen = false, elapsedMs = 60_000L, timedOut = false
        )
        assertEquals(Repeat.Stop(StopWhy.SAFETY_CEILING), next)
        assertTrue("the ceiling line must offer to raise it", StopWhy.SAFETY_CEILING.next.contains("السقف"))
    }

    @Test
    fun aRunWithAttemptsStillOfferedIsAnotherRun() {
        val next = RepeatRule.next(
            runsDone = 0, rule = rule, stillOffered = true, usedUpSeen = false,
            purchaseSeen = false, elapsedMs = 0L, timedOut = false
        )
        assertEquals("the first run is run one, not run zero", Repeat.Again(1), next)
        assertEquals(
            Repeat.Again(21),
            RepeatRule.next(20, rule, stillOffered = true, usedUpSeen = false, purchaseSeen = false,
                elapsedMs = 1_000L, timedOut = false)
        )
    }

    @Test
    fun theCeilingIsClampedAndIsNotTheGamesNumber() {
        // A hand-edited zero or a huge number is not a decision he made: the rule clamps it, so a
        // farm cannot be made to run for ever by editing a file.
        assertEquals(1, RunsRule(ceiling = 0, budgetMs = 60_000L, settleMs = 0L).ceilingUsed())
        assertEquals(100, RunsRule(ceiling = 5_000, budgetMs = 60_000L, settleMs = 0L).ceilingUsed())
        assertEquals(30, RunsRule(budgetMs = 60_000L, settleMs = 0L).ceilingUsed())
        assertEquals(
            Repeat.Stop(StopWhy.SAFETY_CEILING),
            RepeatRule.next(1, RunsRule(ceiling = 0, budgetMs = 60_000L, settleMs = 0L),
                stillOffered = true, usedUpSeen = false, purchaseSeen = false, elapsedMs = 0L, timedOut = false)
        )
    }

    @Test
    fun aFarmNobodyGaveATimeLimitToStopsAtOnceAndSaysSo() {
        // A zero budget is not "unlimited": a farm with no numbers would otherwise loop all night on
        // his battery. It stops with the reason that names the number he can change.
        assertEquals(
            Repeat.Stop(StopWhy.FARM_BUDGET),
            RepeatRule.next(0, RunsRule(budgetMs = 0L, settleMs = 0L),
                stillOffered = true, usedUpSeen = false, purchaseSeen = false, elapsedMs = 0L, timedOut = false)
        )
    }

    @Test
    fun theGamesWordsForNothingLeftAreReadInBothLanguages() {
        assertTrue(StopWhy.saysNothingLeft("لا يوجد محاولات"))
        assertTrue(StopWhy.saysNothingLeft("استنفدت محاولاتك"))
        assertTrue(StopWhy.saysNothingLeft("No attempts left"))
        assertTrue(StopWhy.saysNothingLeft("Not enough energy"))
        assertFalse("a normal button is not a refusal", StopWhy.saysNothingLeft("ابدأ"))
        assertFalse("and the middle of a longer word is not a phrase", StopWhy.saysNothingLeft("without"))
    }
}
