package com.fishbot

import com.fishbot.learn.AttemptHistory
import com.fishbot.learn.TimeoutPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How long a step should be given, from how long it actually took.
 *
 * The numbers here are the ones that made the file exist: a step taught in a hurry is given eight
 * seconds, times out on a busy phone, and benches the event for the app's impatience - while the
 * ledger has carried the wait on every attempt all along.
 */
class TimeoutPolicyTest {

    private fun waits(
        hits: Int = 5,
        slowestHitMs: Long = 7_900L,
        misses: Int = 2,
        lateMisses: Int = 2,
        bestMiss: Double = 0.84,
        threshold: Double = 0.86,
        stepId: String = "step-1"
    ) = TimeoutPolicy.Waits(stepId, hits, slowestHitMs, misses, lateMisses, bestMiss, threshold)

    @Test
    fun aStepThatRanOutOfRoomIsGivenMoreOfIt() {
        val verdict = TimeoutPolicy.judge(waits(), currentMs = 8_000L)
        val proposal = verdict.proposal
        assertNotNull("a step whose slowest hit was at 7.9s of an 8s limit must be given more", proposal)
        assertEquals(8_000L, proposal!!.fromMs)
        // The slowest hit plus the margin, capped by one move: 7.9 + 2 is 9.9, under the 14 the cap
        // would allow.
        assertEquals(9_900L, proposal.toMs)
        assertEquals(
            "ارفع الوقت من 8 ثانية لـ9.9 ثانية — أبطأ مرة اتلاقت كانت عند 7.9",
            proposal.because
        )
        assertTrue("the threshold proposal has to wait for this one", verdict.withholdsThreshold)
    }

    @Test
    fun aStepThatIsGoneIsNotAStepThatIsSlow() {
        // The clock cannot tell a screen that arrived late from a screen that never arrived. The score
        // can: these misses were nowhere near the line, so a longer wait would only make the step take
        // longer to fail.
        val verdict = TimeoutPolicy.judge(
            waits(misses = 4, lateMisses = 0, bestMiss = 0.31),
            currentMs = 8_000L
        )
        assertNull(verdict.proposal)
        assertFalse(verdict.withholdsThreshold)
        assertTrue(verdict.because.contains("الوقت مش هو المشكلة"))
    }

    @Test
    fun aStepWithRoomToSpareKeepsItsLimit() {
        // Five hits, all inside five seconds of an eight second limit: nothing is running out.
        val verdict = TimeoutPolicy.judge(waits(slowestHitMs = 5_000L), currentMs = 8_000L)
        assertNull(verdict.proposal)
        assertTrue(verdict.because.contains("الحد الحالي كفاية"))
    }

    @Test
    fun aYoungStepIsLeftAlone() {
        val verdict = TimeoutPolicy.judge(waits(hits = 3), currentMs = 8_000L)
        assertNull(verdict.proposal)
        assertTrue(verdict.because.contains("محتاج 5"))
    }

    @Test
    fun oneRunMovesTheLimitByOneStep() {
        // A slowest hit far past the limit does not become a sixty second wait in one move.
        val verdict = TimeoutPolicy.judge(waits(slowestHitMs = 40_000L), currentMs = 8_000L)
        assertEquals(8_000L + TimeoutPolicy.MAX_STEP_MS, verdict.proposal!!.toMs)
    }

    @Test
    fun theCeilingIsNeverCrossed() {
        val atTop = TimeoutPolicy.judge(waits(slowestHitMs = 58_900L), currentMs = 59_000L)
        assertEquals(TimeoutPolicy.CEILING_MS, atTop.proposal!!.toMs)

        val already = TimeoutPolicy.judge(waits(slowestHitMs = 59_900L), currentMs = TimeoutPolicy.CEILING_MS)
        assertNull("a limit at the ceiling stays there", already.proposal)
    }

    @Test
    fun theWaitsComeOffTheLinesTheLedgerWrites() {
        fun hit(ms: Long) =
            "t=1 event=row step=step-1 attempt=1 score=0.92 second=0.4 ratio=2.3 size=1.0 at=10,20 " +
                "threshold=0.86 waited=$ms outcome=found frames=8 how=exact fps=30.0"
        fun miss(score: Double, ms: Long) =
            "t=2 event=row step=step-1 attempt=1 score=$score second=0.3 ratio=1.4 size=1.0 at=11,21 " +
                "threshold=0.86 waited=$ms outcome=timeout frames=20 how=exact fps=30.0"

        val attempts = listOf(
            hit(1_200), hit(3_400), hit(7_900), hit(2_000), hit(5_500),
            miss(0.84, 8_000), miss(0.30, 8_000)
        ).mapNotNull { AttemptHistory.parse(it) }

        val w = TimeoutPolicy.waitsOf("step-1", attempts, threshold = 0.86)
        assertEquals(5, w.hits)
        assertEquals(7_900L, w.slowestHitMs)
        assertEquals(2, w.misses)
        // One of the two misses was within three hundredths of the line: the one the clock may be
        // blamed for. The other was nowhere near it.
        assertEquals(1, w.lateMisses)
        assertEquals(0.84, w.bestMiss, 1e-9)
    }
}
