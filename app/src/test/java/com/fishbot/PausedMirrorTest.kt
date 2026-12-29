package com.fishbot

import com.fishbot.capture.CaptureService
import com.fishbot.capture.CaptureService.Companion.DEAD_MAN_SILENCE_MS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A mirror the system paused is not a capture that died.
 *
 * The system pauses the projection on its own - the share bar, the screen going into AOD, a call on top -
 * and delivers no frames at all until the pause lifts, then resumes by itself. The dead-man read that
 * silence as a dead capture and ended the run five seconds in, with «مفيش صور من 5 ثواني» as the reason: the
 * symptom, not the cause, and the frames that came back a moment later had no run left to serve.
 *
 * The rule is pure, so it is checked here without a phone. DeadManTest is the same rule for the states it
 * already covered, and it is Robolectric, which does not run in this environment.
 */
class PausedMirrorTest {

    @Test
    fun aPausedMirrorIsNeverStaleHoweverLongItIsSilent() {
        assertFalse(
            "a pause the system owns is not a dead capture",
            CaptureService.framesAreStale(
                live = true,
                lastFrameAt = 1_000L,
                now = 1_000L + DEAD_MAN_SILENCE_MS * 10,
                paused = true
            )
        )
    }

    @Test
    fun theSameSilenceUnpausedIsStillTheFailureItWas() {
        // The default is what every other caller and the old test read, so the pause cannot have loosened it.
        assertTrue(
            CaptureService.framesAreStale(
                live = true,
                lastFrameAt = 1_000L,
                now = 1_000L + DEAD_MAN_SILENCE_MS + 1
            )
        )
        assertTrue(
            CaptureService.framesAreStale(
                live = true,
                lastFrameAt = 1_000L,
                now = 1_000L + DEAD_MAN_SILENCE_MS + 1,
                paused = false
            )
        )
    }

    @Test
    fun aPausePastTheCapClosesTheRun() {
        // The dead-man answers false for every paused tick, so the cap is the only thing that ends a run the
        // system paused and never gave back - a screen in always-on all night with the notification up.
        val since = 5_000L
        assertFalse(CaptureService.pauseExpired(paused = true, pausedSinceAt = since, now = since + 30_000L))
        assertTrue(
            CaptureService.pauseExpired(
                paused = true, pausedSinceAt = since, now = since + CaptureService.PAUSE_CAP_MS
            )
        )
        assertFalse("not paused is not an expired pause", CaptureService.pauseExpired(false, since, since + 999_999L))
        // The cap only ever closes a run: the dead-man passes `live &&`, so an idle capture and a teach in
        // progress are not ended by a pause, and no sentence claims a run was stopped that never existed.
        assertFalse("a pause with no start is not one", CaptureService.pauseExpired(true, 0L, 999_999L))
    }

    @Test
    fun aPauseWithNoRunLiveIsStillNothingToJudge() {
        assertFalse(
            CaptureService.framesAreStale(live = false, lastFrameAt = 1_000L, now = 99_000L, paused = true)
        )
        assertFalse(
            CaptureService.framesAreStale(live = false, lastFrameAt = 1_000L, now = 99_000L, paused = false)
        )
    }
}
