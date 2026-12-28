package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.UnknownScreen
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The note a run leaves when it meets a screen nobody taught.
 *
 * This is the app's central loop at the writing end: the screen is kept as a picture and as the words it
 * carried, with the event that was waiting, so that a card can show it to him and he can teach or mark from
 * it. Nothing asserted any of it until now, which is the shape that has bitten this tree all night - a path
 * that writes a file, on a worker thread, that no test has ever looked at.
 *
 * The write is asynchronous on purpose (encoding is the expensive half), so the test waits for its own note
 * rather than sleeping a fixed time: the file is only trusted once it carries this test's event id.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class UnknownScreenNoteTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "unknown-screens").deleteRecursively()
    }

    private fun await(eventId: String): JSONObject? {
        val until = System.currentTimeMillis() + 4_000L
        while (System.currentTimeMillis() < until) {
            val note = UnknownScreen.latest(context)
            if (note != null && note.optString("event") == eventId) return note
            Thread.sleep(20L)
        }
        return null
    }

    @Test
    fun aNoteKeepsTheScreenItsWordsAndTheEventThatWasWaiting() {
        val screen = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
        UnknownScreen.note(
            context = context,
            eventId = "row-note",
            stepId = "step-2",
            screen = screen,
            words = listOf("شراء", "100 جوهرة"),
            at = 1_700_000_000_000L,
            eventName = "الصيد"
        )

        val note = await("row-note")
        assertTrue("the note was never written", note != null)
        assertEquals("the step that was waiting is not on the note", "step-2", note!!.optString("step"))
        assertEquals("the event's own name is not on the note", "الصيد", note.optString("eventName"))
        assertEquals("the words the screen carried were dropped", 2, note.optJSONArray("words")?.length() ?: 0)
        assertTrue("the picture was not kept beside the words", UnknownScreen.picture(context) != null)
    }

    @Test
    fun aNoteWithoutANameStillWritesWhatItKnows() {
        // Every call site before tonight passed no name. The note must still be a note, not an empty file.
        val screen = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
        UnknownScreen.note(context, "row-nameless", "step-0", screen, emptyList(), 1L)

        val note = await("row-nameless")
        assertTrue("the note was never written", note != null)
        assertEquals("", note!!.optString("eventName"))
        assertEquals("step-0", note.optString("step"))
    }

    @Test
    fun aNoteOlderThanAWeekIsNotOfferedAsTheLastRun() {
        // The note says it is worth nothing after seven days, and the prune on the write path measured that
        // age against the note's own frame time - two instants milliseconds apart - so nothing was ever
        // deleted. The readers are where a months-old screen would have been shown as this run's.
        val screen = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
        UnknownScreen.note(context, "row-old", "step-1", screen, listOf("اعلان"), 1L, "الصيد")
        assertTrue("the note was never written", await("row-old") != null)

        val folder = File(context.filesDir, "unknown-screens")
        val eightDaysAgo = System.currentTimeMillis() - 8L * 24L * 60L * 60L * 1000L
        assertTrue(File(folder, "latest.json").setLastModified(eightDaysAgo))
        assertTrue(File(folder, "latest.jpg").setLastModified(eightDaysAgo))

        assertTrue(
            "a week-old note is still offered as the last run's",
            UnknownScreen.latest(context) == null
        )
        assertTrue("its picture outlived it", UnknownScreen.picture(context) == null)
    }

    @Test
    fun aNoteWrittenNowIsStillServed() {
        // The other side of the same guard: the age check must not refuse the note it was just handed.
        val screen = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
        UnknownScreen.note(context, "row-fresh", "step-0", screen, emptyList(), 1L)
        assertTrue("the note was never written", await("row-fresh") != null)
        assertTrue("a note written now was read as stale", UnknownScreen.picture(context) != null)
    }
}
