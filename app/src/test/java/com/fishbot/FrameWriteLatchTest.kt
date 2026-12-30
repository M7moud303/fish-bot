package com.fishbot

import com.fishbot.capture.FrameWriteLatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A full disk fails once, not once per frame - and a failure that was not the disk does not end the session.
 *
 * The write was attempted every frame, threw every frame, and wrote an error line every frame, while the page went
 * on saying the session was recording. The latch is what turns sixty failures a minute into one sentence he can act
 * on. It used to be permanent: the only thing that lifted it was a picture he asked for himself, so one transient
 * error - a folder that would not be made, a write that threw - ended the pictures for the rest of the session, and
 * the page said «المساحة قليلة» about a disk that was not full. «838 لقطة» beside «0 صور» is that card.
 */
class FrameWriteLatchTest {

    @Test
    fun aFailedWriteStopsTheWritesAndIsSaidOnce() {
        val now = 1_000L
        val latch = FrameWriteLatch { now }
        assertTrue("nothing has failed yet", latch.allow())

        assertTrue("the first failure is the one that gets said", latch.noteFailure())
        assertFalse("and it stops the writes", latch.allow())
        assertFalse("a second failure in the same session says nothing", latch.noteFailure())
        assertFalse("and it is still stopped", latch.allow())
    }

    @Test
    fun aFailedWriteIsTriedAgainAfterTheWait() {
        val latch = FrameWriteLatch()
        latch.noteFailure(now = 1_000L)
        assertFalse("the next frame is not a new try", latch.allow(now = 1_001L))
        assertFalse("nor the last millisecond before the wait is up", latch.allow(now = 30_999L))
        assertTrue("half a minute later it is", latch.allow(now = 31_000L))
        assertTrue("and a failure in the new stint is said again", latch.noteFailure(now = 31_000L))
    }

    @Test
    fun aDiskThatKeepsFailingIsStillTriedEveryHalfMinute() {
        // Five minutes of frames at five a second, every attempt failing. The old latch made one attempt and
        // then nothing for the rest of the session; this one keeps trying, and says the line once per stint.
        val latch = FrameWriteLatch()
        var attempts = 0
        var said = 0
        var t = 0L
        while (t < 300_000L) {
            if (latch.allow(now = t)) {
                attempts++
                if (latch.noteFailure(now = t)) said++
            }
            t += 200L
        }
        assertTrue("about one attempt every half minute: $attempts", attempts in 9..11)
        assertTrue("and one line per stint, not one per frame: $said", said == attempts)
    }

    @Test
    fun aSnapshotHeAskedForIsAFreshTry() {
        val now = 5_000L
        val latch = FrameWriteLatch { now }
        latch.noteFailure()
        assertFalse("stopped", latch.allow())

        latch.retry()
        assertTrue("he asked for this picture, so it is attempted", latch.allow())
        assertTrue("and if it fails again the line is said again", latch.noteFailure())
    }
}
