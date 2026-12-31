package com.fishbot

import android.graphics.Bitmap
import com.fishbot.record.EventRecorder
import com.fishbot.record.TapSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The presses a stop takes are taken and emptied in one step.
 *
 * They used to be read when the drain began and cleared when it ended - seconds later, while the
 * crops and the matcher ran. A teach started in that window collected its first presses into a list
 * the old drain then wiped, so a second teach came back with nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TeachTapsLockTest {

    @Test
    fun takingThePressesEmptiesTheListAtThatMoment() {
        val recorder = EventRecorder
        recorder.start()
        recorder.onFrame(
            Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888),
            System.currentTimeMillis(),
            3f
        )
        recorder.onTap(450f, 600f, TapSource.CLICK)
        recorder.onTap(750f, 600f, TapSource.CLICK)

        val taken = recorder.takeTaps()

        assertEquals("both presses come back", 2, taken.size)
        assertTrue("and the list is already empty", recorder.takeTaps().isEmpty())
    }

    @Test
    fun aPressAfterTheTakeBelongsToTheNextTeach() {
        val recorder = EventRecorder
        recorder.start()
        recorder.onFrame(
            Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888),
            System.currentTimeMillis(),
            3f
        )
        recorder.onTap(450f, 600f, TapSource.CLICK)
        recorder.takeTaps()

        // The second teach's first press: it must not be wiped by the first one finishing.
        recorder.onTap(750f, 600f, TapSource.CLICK)
        val second = recorder.takeTaps()

        assertEquals(1, second.size)
        assertEquals(750f, second.first().x, 0.01f)
    }
}
