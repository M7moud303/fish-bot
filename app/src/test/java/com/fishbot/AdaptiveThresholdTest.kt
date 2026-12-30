package com.fishbot

import com.fishbot.record.AdaptiveThreshold
import com.fishbot.record.MatchThreshold
import com.fishbot.store.StepRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A step is judged by what it has been watched doing, and never below what the picture can bear.
 *
 * The point of the whole app is that it gets better with every run. A step whose right control scores
 * 0.82 on his phone used to fail forever at 0.86 and get the row benched for art that never changed.
 * Once it has been seen working five times, it is judged at its own observed score minus a margin, and
 * the record it is judged from is the one the app already keeps per step and per row - so the learning
 * carries from one run to the next.
 */
class AdaptiveThresholdTest {

    private fun record(vararg scores: Double, firstTry: Int = 0): StepRecord {
        val list = scores.toList()
        return StepRecord(
            attempts = list.size,
            hits = list.size,
            firstTryHits = firstTry,
            bestScore = list.maxOrNull() ?: -1.0,
            scores = list
        )
    }

    @Test
    fun aRecordFromAnOlderBuildWithSentinelScoresCannotDragTheBarDown() {
        // Five real hits at 0.90 beside five -1.0 sentinels an older build wrote for visits that
        // produced no number. Counted as evidence they gave a median of -0.05, a proposal of -0.09 and
        // the 0.70 floor - a step that failed half its visits running at the number the file itself
        // says is under the line where the picture is recognised at all.
        val legacy = StepRecord(
            attempts = 10,
            hits = 5,
            bestScore = 0.90,
            scores = List(5) { 0.90 } + List(5) { -1.0 }
        )
        assertEquals(0.86, AdaptiveThreshold.effective(0.90, legacy), 1e-9)

        // And a sentinel is not an observation either: three hits beside three of them is still a
        // young step, judged at the number he taught.
        val thin = StepRecord(
            attempts = 6,
            hits = 3,
            bestScore = 0.88,
            scores = List(3) { 0.88 } + List(3) { -1.0 }
        )
        assertEquals(0.86, AdaptiveThreshold.effective(0.86, thin), 1e-9)
    }

    @Test
    fun aStepWithNoHistoryKeepsItsThresholdExactly() {
        assertEquals(0.86, AdaptiveThreshold.effective(0.86, null), 1e-9)
        assertEquals(0.86, AdaptiveThreshold.effective(0.86, StepRecord()), 1e-9)
        // Four hits is not five: a young step is still judged at the number he taught.
        assertEquals(0.86, AdaptiveThreshold.effective(0.86, record(0.80, 0.81, 0.82, 0.80)), 1e-9)
    }

    @Test
    fun aStepSeenWorkingLowerIsJudgedWhereItActuallyWorks() {
        val seen = record(0.82, 0.83, 0.82, 0.84, 0.81, 0.82)
        assertEquals(
            "the median of its hits, minus the margin",
            0.82 - AdaptiveThreshold.MARGIN,
            AdaptiveThreshold.effective(0.86, seen),
            1e-9
        )
    }

    @Test
    fun theAnswerNeverRisesAboveTheConfiguredThreshold() {
        val strong = record(0.95, 0.96, 0.95, 0.97, 0.95)
        assertEquals("this can only ever make a step easier to find", 0.86, AdaptiveThreshold.effective(0.86, strong), 1e-9)
        // A row configured stricter is still only ever lowered, never raised.
        assertEquals(0.91, AdaptiveThreshold.effective(0.92, strong), 1e-9)
    }

    @Test
    fun theFloorIsNeverCrossed() {
        val weak = record(0.71, 0.72, 0.71, 0.70, 0.72)
        assertEquals(AdaptiveThreshold.FLOOR, AdaptiveThreshold.effective(0.86, weak), 1e-9)
    }

    @Test
    fun oneLuckyScoreCannotLowerTheBarForEveryRunAfterIt() {
        val mixed = record(0.83, 0.84, 0.72, 0.83, 0.82)
        assertEquals(0.83 - AdaptiveThreshold.MARGIN, AdaptiveThreshold.effective(0.86, mixed), 1e-9)
    }

    @Test
    fun aMissIsAnAttemptThatAddsNoEvidence() {
        val before = record(0.83, 0.84, 0.83, 0.83, 0.84)
        val after = AdaptiveThreshold.fold(before, null, firstTry = false)
        assertEquals("the attempt is counted", before.attempts + 1, after.attempts)
        assertEquals("and nothing is added to the evidence", before.scores, after.scores)
        assertEquals(before.hits, after.hits)
        assertEquals(
            "so the threshold does not move on a miss",
            AdaptiveThreshold.effective(0.86, before),
            AdaptiveThreshold.effective(0.86, after),
            1e-9
        )
    }

    @Test
    fun aNearMissAtTheTaughtPositionLowersTheBarLikeAHitWould() {
        // Five rounds of the right control drawn at 0.80: never a hit, but the placement was where he
        // taught it every time. This is the step adaptive threshold exists for.
        var r: StepRecord? = null
        repeat(5) { r = AdaptiveThreshold.foldMiss(r, 0.80, atTaughtPosition = true) }
        val seen = r!!
        assertEquals("an attempt each round", 5, seen.attempts)
        assertEquals("no hits claimed", 0, seen.hits)
        assertEquals(
            "and the bar moves to where the control actually is",
            0.80 - AdaptiveThreshold.MARGIN,
            AdaptiveThreshold.effective(0.86, seen),
            1e-9
        )
        // The same score as a hit gives the same answer: evidence is evidence.
        var h: StepRecord? = null
        repeat(5) { h = AdaptiveThreshold.fold(h, 0.80, firstTry = true) }
        assertEquals(
            AdaptiveThreshold.effective(0.86, h),
            AdaptiveThreshold.effective(0.86, seen),
            1e-9
        )
    }

    @Test
    fun aNearMissSomewhereElseMovesNothing() {
        // The best placement on the failing frame was away from where the step was taught: that is the
        // app looking at something that is not this step, and it must never move a threshold.
        var away: StepRecord? = null
        repeat(5) { away = AdaptiveThreshold.foldMiss(away, 0.80, atTaughtPosition = false) }
        val seen = away!!
        assertEquals(5, seen.attempts)
        assertTrue("no evidence added", seen.scores.isEmpty())
        assertEquals(
            "so the step keeps its threshold exactly",
            0.86,
            AdaptiveThreshold.effective(0.86, seen),
            1e-9
        )

        // And a score under the floor is not evidence even at the taught position.
        var weak: StepRecord? = null
        repeat(5) { weak = AdaptiveThreshold.foldMiss(weak, 0.71, atTaughtPosition = true) }
        assertTrue(weak!!.scores.isEmpty())
        assertEquals(0.86, AdaptiveThreshold.effective(0.86, weak), 1e-9)
    }

    @Test
    fun theRecordStaysBoundedAndCountsTheFirstLook() {
        var r: StepRecord? = null
        repeat(30) { i -> r = AdaptiveThreshold.fold(r, 0.80 + (i % 3) * 0.01, firstTry = i % 2 == 0) }
        val done = r!!
        assertEquals(30, done.attempts)
        assertEquals(30, done.hits)
        assertEquals("only the recent scores are kept", 10, done.scores.size)
        assertEquals(15, done.firstTryHits)
        assertEquals(0.82, done.bestScore, 1e-9)
        assertTrue("and the rate is the number that has to rise", done.firstTryRate in 0.4..0.6)
    }

    @Test
    fun aRowIsNotBenchedBeforeItsRecordHasFinishedLearning() {
        // The two rules own the same runs. foldMiss adds one score per near miss at the taught
        // position, effective will not move the bar until there are MIN_OBSERVATIONS of them, and
        // isBenched counts failed runs. If the bench number is at or under the observations the
        // learning needs, a row is taken out of automatic runs with the bar still at the taught
        // value - benched for something the record would have fixed on the next visit.
        var record: StepRecord? = null
        var runs = 0
        while (record == null || record!!.scores.size < AdaptiveThreshold.MIN_OBSERVATIONS) {
            runs++
            record = AdaptiveThreshold.foldMiss(record, 0.80, atTaughtPosition = true)
            assertTrue(
                "benched after $runs runs with only ${record.scores.size} scores of " +
                    AdaptiveThreshold.MIN_OBSERVATIONS,
                runs < com.fishbot.store.EventStore.FAILS_TO_BENCH
            )
        }
        // And on the visit after the record is complete, the bar has moved: the point of waiting.
        assertEquals(
            0.80 - AdaptiveThreshold.MARGIN,
            AdaptiveThreshold.effective(0.86, record),
            0.0001
        )

    @Test
    fun aHitWithATwinBesideItIsNotEvidence() {
        // His own frames: a placement that was not the control scored 0.8528 with another placement
        // close under it. Six of those used to walk the bar down to 0.78 on a step that was never
        // really found.
        var blurred: StepRecord? = null
        repeat(6) { blurred = AdaptiveThreshold.fold(blurred, 0.82, firstTry = true, runnerUp = 0.80) }
        assertEquals(0.86, AdaptiveThreshold.effective(0.86, blurred), 0.0)
        assertEquals("the hit is still a hit", 6, blurred!!.hits)

        // The same six scores with daylight under them are evidence, and do lower it.
        var clear: StepRecord? = null
        repeat(6) { clear = AdaptiveThreshold.fold(clear, 0.82, firstTry = true, runnerUp = 0.55) }
        assertEquals(0.78, AdaptiveThreshold.effective(0.86, clear), 0.0001)
    }

    @Test
    fun theGapIsTheMatchersOwnAmbiguity() {
        assertTrue(AdaptiveThreshold.clearOfTwin(0.82, 0.82 - MatchThreshold.AMBIGUITY))
        assertFalse(AdaptiveThreshold.clearOfTwin(0.82, 0.82 - MatchThreshold.AMBIGUITY + 0.01))
        assertTrue("no runner-up measured says nothing against it", AdaptiveThreshold.clearOfTwin(0.82, -1.0))
    }
}
}
