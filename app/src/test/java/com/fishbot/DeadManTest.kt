package com.fishbot

import com.fishbot.capture.CaptureService
import com.fishbot.capture.CaptureService.Companion.DEAD_MAN_SILENCE_MS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The dead-man's one rule, on its own.
 *
 * A run's guards all live inside its own loop: a step's timeout is measured on frames, the dead-tap
 * check compares two of them, and the run's ceiling is read at the top of the frame callback. When
 * the frames stop, none of them can fire, and the bot sits mid-run with the page still saying it is
 * working. The dead-man asks the one question that needs no frame: when did the last one arrive.
 *
 * These cases are what keep it from firing on a healthy session: nothing is judged when no run is
 * live (capture alone may legitimately be quiet), and a session that has not delivered its first
 * frame yet is still starting, not dead. The one exception is the run that went live and was handed
 * no frame at all: it is judged from the moment it went live, because a capture that never delivers
 * is the case no frame-based rule can reach and it hung a session forever.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeadManTest {

    @Test
    fun aLiveRunWithNoFramesForTooLongIsStale() {
        assertTrue(
            "five silent seconds with a run live is the failure the dead-man exists for",
            CaptureService.framesAreStale(live = true, lastFrameAt = 1_000L, now = 1_000L + DEAD_MAN_SILENCE_MS + 1)
        )
    }

    @Test
    fun aFrameJustInsideTheSilenceIsNotStale() {
        assertFalse(
            "a frame inside the window is a capture that is still delivering",
            CaptureService.framesAreStale(live = true, lastFrameAt = 1_000L, now = 1_000L + DEAD_MAN_SILENCE_MS)
        )
        assertFalse(
            "a frame one tick ago is a healthy capture",
            CaptureService.framesAreStale(live = true, lastFrameAt = 5_000L, now = 5_500L)
        )
    }

    @Test
    fun nothingIsJudgedWithNoRunLive() {
        assertFalse(
            "an idle capture that has been quiet for a minute is not a failed run",
            CaptureService.framesAreStale(live = false, lastFrameAt = 1_000L, now = 61_000L)
        )
    }

    @Test
    fun aRunThatWentLiveAndNeverGetsAFrameIsStillDead() {
        assertTrue(
            "a run live for longer than the window with no frame ever: the capture that opened and stayed silent",
            CaptureService.framesAreStale(
                live = true, lastFrameAt = 0L, now = 61_000L, liveSinceAt = 1_000L
            )
        )
    }

    @Test
    fun aRunThatJustWentLiveIsGivenItsWindow() {
        assertFalse(
            "two seconds into a run with no frame yet is a capture still starting",
            CaptureService.framesAreStale(
                live = true, lastFrameAt = 0L, now = 3_000L, liveSinceAt = 1_000L
            )
        )
        assertFalse(
            "and a frame from before the run does not shorten the window it is given",
            CaptureService.framesAreStale(
                live = true, lastFrameAt = 0L, now = 1_000L + DEAD_MAN_SILENCE_MS, liveSinceAt = 1_000L
            )
        )
    }

    @Test
    fun aRunStartedOnAPausedCaptureSaysThePause() {
        // pause() refuses while a run is live, so a live run with the capture paused by hand is a run started
        // after the pause - and no frame can arrive until he resumes. It used to be stopped with the silence
        // line, which sends him to look at the capture for a fault the app made itself.
        org.junit.Assert.assertEquals(CaptureService.PAUSED_RUN_LINE, CaptureService.silenceLine(pausedByHand = true))
        org.junit.Assert.assertEquals(CaptureService.DEAD_MAN_LINE, CaptureService.silenceLine(pausedByHand = false))
        org.junit.Assert.assertNotEquals(CaptureService.PAUSED_RUN_LINE, CaptureService.DEAD_MAN_LINE)
    }

    @Test
    fun aSessionThatHasNotDeliveredAFrameYetIsNotDead() {
        assertFalse(
            "no frame yet is a session still starting, not a run that lost its frames",
            CaptureService.framesAreStale(live = true, lastFrameAt = 0L, now = 60_000L)
        )
    }
}
