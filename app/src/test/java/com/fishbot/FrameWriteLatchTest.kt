package com.fishbot

import com.fishbot.capture.FrameWriteLatch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A full disk fails once, not once per frame.
 *
 * The write was attempted every frame, threw every frame, and wrote an error line every frame, while the page went
 * on saying the session was recording. The latch is what turns sixty failures a minute into one sentence he can act
 * on, and the one case that lifts it is a picture he asked for himself.
 */
class FrameWriteLatchTest {

    @Test
    fun aFailedWriteStopsTheWritesAndIsSaidOnce() {
        val latch = FrameWriteLatch()
        assertTrue("nothing has failed yet", latch.allow())

        assertTrue("the first failure is the one that gets said", latch.noteFailure())
        assertFalse("and it stops the writes", latch.allow())
        assertFalse("a second failure in the same session says nothing", latch.noteFailure())
        assertFalse("and it is still stopped", latch.allow())
    }

    @Test
    fun aSnapshotHeAskedForIsAFreshTry() {
        val latch = FrameWriteLatch()
        latch.noteFailure()
        assertFalse("stopped", latch.allow())

        latch.retry()
        assertTrue("he asked for this picture, so it is attempted", latch.allow())
        assertTrue("and if it fails again the line is said again", latch.noteFailure())
    }
}
