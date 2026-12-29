package com.fishbot

import com.fishbot.record.AppLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What he sends is the whole session, including the half that rolled over.
 *
 * The log keeps two files: `app.log` and the one it rotated out of, `app.log.1`. The watermark that says
 * where the last export stopped was a count into `app.log` alone, and a rotation reset it to zero - so a
 * session long enough to roll over was exported from its middle, with a head that said the total of the
 * half it had. These are the two rules that decide what is pending, and they are pure so they can be
 * asked without a phone.
 */
class AppLogRotationTest {

    private fun lines(n: Int, tag: String) = (1..n).map { "$tag$it" }

    private val older = lines(10, "old")
    private val current = lines(5, "new")

    @Test
    fun whatWasPendingWhenTheLogRolledOverIsStillPending() {
        assertEquals(
            "nothing sent: every line of both files is his to send",
            older + current,
            AppLog.pendingOf(older, current, base = 10, exported = 0)
        )
        assertEquals(
            "three sent: the other seven of the older file and all five of the new one",
            older.drop(3) + current,
            AppLog.pendingOf(older, current, base = 10, exported = 3)
        )
        assertEquals(
            "the older file sent: only the new one is pending",
            current,
            AppLog.pendingOf(older, current, base = 10, exported = 10)
        )
        assertEquals(
            "two of the new file sent as well: three left",
            current.drop(2),
            AppLog.pendingOf(older, current, base = 10, exported = 12)
        )
    }

    @Test
    fun nothingPendingIsEmptyAndNeverNegative() {
        assertTrue(
            "everything sent",
            AppLog.pendingOf(older, current, base = 10, exported = 15).isEmpty()
        )
        assertTrue(
            "a count past the end of both files is not a negative slice",
            AppLog.pendingOf(older, current, base = 10, exported = 99).isEmpty()
        )
        assertEquals(
            "with no rotation yet the count is into one file, as it always was",
            current.drop(2),
            AppLog.pendingOf(emptyList(), current, base = 0, exported = 2)
        )
    }

    @Test
    fun aRotationMovesTheCountIntoTheFileItRotated() {
        assertEquals("nothing sent, nothing to keep", 0, AppLog.keepAfterRotation(0, 0, 10))
        assertEquals("three of ten sent", 3, AppLog.keepAfterRotation(3, 0, 10))
        assertEquals("all ten sent", 10, AppLog.keepAfterRotation(10, 0, 10))
        assertEquals(
            "a second rotation keeps only what was sent inside the file being rotated",
            3,
            AppLog.keepAfterRotation(13, 10, 10)
        )
        assertEquals(
            "a count left over from before the first rotation is clamped to the file",
            10,
            AppLog.keepAfterRotation(40, 0, 10)
        )
    }

    @Test
    fun aRotationSaysHowMuchItThrewAwayUnsent() {
        // The older file holds ten lines and he has sent three of them: seven go with the delete.
        assertEquals(7, AppLog.lostAtRotation(exported = 3, base = 10, previousLines = 10))
        // He sent everything in it: nothing is lost.
        assertEquals(0, AppLog.lostAtRotation(exported = 10, base = 10, previousLines = 10))
        // He sent more than it holds - the count runs over the pair and points past this file.
        assertEquals(0, AppLog.lostAtRotation(exported = 14, base = 10, previousLines = 10))
        // Nothing sent at all, and the whole file goes.
        assertEquals(10, AppLog.lostAtRotation(exported = 0, base = 10, previousLines = 10))
        // A file smaller than the count says it is: only what it really holds can be lost.
        assertEquals(4, AppLog.lostAtRotation(exported = 0, base = 10, previousLines = 4))
    }
}
