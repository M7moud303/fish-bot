package com.fishbot

import com.fishbot.record.HoldPolicy
import com.fishbot.record.holdLeftMs
import com.fishbot.record.idleStopMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wait a run gives a cooling event, and the point it gives up at.
 *
 * The queue holds an event it played for [HoldPolicy.AFTER_DONE_MS], and the run's line said «لسه متلعب من قريب —
 * هستنى» while the run itself ended after ninety seconds of no progress: a promise it never performed, and the event
 * was never replayed unless he pressed start again. Nothing else in a run can outlast the hold, so this is the one
 * case where waiting is what the sentence already says.
 */
class FlowHoldTest {

    private val cooldown = HoldPolicy.AFTER_DONE_MS
    private val idleRescan = 15_000L
    private val maxIdle = 90_000L

    @Test
    fun aCoolingEventIsWaitedForNotAbandoned() {
        val now = 1_000_000L
        // Finished five minutes ago: twenty-five minutes of hold left.
        val left = holdLeftMs(
            finishedAt = now - 300_000L,
            playedAt = 0L,
            now = now,
            cooldownMs = cooldown
        )
        assertEquals(cooldown - 300_000L, left)
        val stop = idleStopMs(left, idleRescan, maxIdle)
        assertTrue("not the ninety seconds that abandoned it", stop > maxIdle)
        assertEquals("the hold that is left plus one rescan", left + idleRescan, stop)
    }

    @Test
    fun withNothingCoolingTheOldNinetySecondsStillEndsIt() {
        assertEquals(maxIdle, idleStopMs(0L, idleRescan, maxIdle))
    }

    @Test
    fun aHoldThatHasRunOutIsNoReasonToWait() {
        val now = 2_000_000L
        val left = holdLeftMs(finishedAt = now - cooldown, playedAt = 0L, now = now, cooldownMs = cooldown)
        assertEquals(0L, left)
        assertEquals(maxIdle, idleStopMs(left, idleRescan, maxIdle))
    }
}
