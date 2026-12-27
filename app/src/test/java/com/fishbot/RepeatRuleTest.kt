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
 * The four endings are ranked, and the ranking is the whole point: a farm that stops for the wrong
 * reason sends him looking for a bug in a number that behaved, and a farm that does not stop for the
 * purchase reason spends his gems. So what is pinned here is the order, that the game's own "nothing
 * left" ends a loop without any count of its chances, and that every one of these stops leaves the
 * event unblamed.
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
            purchaseSeen = false, elapsedMs = 60_000L
        )
        assertEquals(Repeat.Stop(StopWhy.ATTEMPTS_GONE), next)
        assertFalse("a farm that ran out of attempts did not fail", StopWhy.ATTEMPTS_GONE.blamesTheEvent)
    }

    @Test
    fun eitherSignalOfNothingLeftIsEnough() {
        // The used-up picture with the entry picture still there, and the entry picture gone with no
        // used-up picture yet: both mean the same thing to the farm.
        assertEquals(
            Repeat.Stop(StopWhy.ATTEMPTS_GONE),
            RepeatRule.next(0, rule, stillOffered = true, usedUpSeen = true, purchaseSeen = false, elapsedMs = 0L)
        )
        assertEquals(
            Repeat.Stop(StopWhy.ATTEMPTS_GONE),
            RepeatRule.next(0, rule, stillOffered = false, usedUpSeen = false, purchaseSeen = false, elapsedMs = 0L)
        )
    }

    @Test
    fun noFarmEndingBlamesTheEvent() {
        val endings = listOf(
            StopWhy.ATTEMPTS_GONE, StopWhy.SAFETY_CEILING, StopWhy.FARM_BUDGET, StopWhy.PURCHASE_OFFER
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
            purchaseSeen = true, elapsedMs = 10_000_000L
        )
        assertEquals(Repeat.Stop(StopWhy.PURCHASE_OFFER), next)
    }

    @Test
    fun theBudgetBeatsTheCeiling() {
        val next = RepeatRule.next(
            runsDone = 40, rule = rule, stillOffered = true, usedUpSeen = false,
            purchaseSeen = false, elapsedMs = rule.budgetMs
        )
        assertEquals("time spent is the reason, not his ceiling", Repeat.Stop(StopWhy.FARM_BUDGET), next)
    }

    @Test
    fun theCeilingBeatsTheGameStillOfferingAttempts() {
        // The game still offers attempts and the budget has time left: he asked for the default
        // ceiling and got it. The line never calls it the game's cap - it is his own number.
        val next = RepeatRule.next(
            runsDone = RunsRule.DEFAULT_CEILING, rule = rule, stillOffered = true,
            usedUpSeen = false, purchaseSeen = false, elapsedMs = 60_000L
        )
        assertEquals(Repeat.Stop(StopWhy.SAFETY_CEILING), next)
        assertTrue("the ceiling line must offer to raise it", StopWhy.SAFETY_CEILING.next.contains("السقف"))
    }

    @Test
    fun aRunWithAttemptsStillOfferedIsAnotherRun() {
        val next = RepeatRule.next(
            runsDone = 0, rule = rule, stillOffered = true, usedUpSeen = false,
            purchaseSeen = false, elapsedMs = 0L
        )
        assertEquals("the first run is run one, not run zero", Repeat.Again(1), next)
        assertEquals(
            Repeat.Again(21),
            RepeatRule.next(20, rule, stillOffered = true, usedUpSeen = false, purchaseSeen = false, elapsedMs = 1_000L)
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
                stillOffered = true, usedUpSeen = false, purchaseSeen = false, elapsedMs = 0L)
        )
    }

    @Test
    fun aFarmNobodyGaveATimeLimitToStopsAtOnceAndSaysSo() {
        // A zero budget is not "unlimited": a farm with no numbers would otherwise loop all night on
        // his battery. It stops with the reason that names the number he can change.
        assertEquals(
            Repeat.Stop(StopWhy.FARM_BUDGET),
            RepeatRule.next(0, RunsRule(budgetMs = 0L, settleMs = 0L),
                stillOffered = true, usedUpSeen = false, purchaseSeen = false, elapsedMs = 0L)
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
