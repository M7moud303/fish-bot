package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.EventRows
import com.fishbot.store.EventStore
import com.fishbot.store.SharedStore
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
 * A run now leaves a record of itself on the event's own file: when it ended, how long it took, how
 * far it got, how many touches it needed and why it stopped.
 *
 * Nothing in a run reads it back - it is there so a row can say what happened instead of only that
 * it failed. What matters is that it is complete after both endings, that a later run replaces it
 * rather than piling up, and that a row which never ran has none at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventStoreLastRunTest {

    private lateinit var context: Context

    private fun rowFile(id: String): File =
        File(SharedStore.windowDir(context), "$id.json").apply {
            writeText(JSONObject().put("id", id).put("name", "حدث").toString(2))
        }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SharedStore.windowDir(context).deleteRecursively()
        File(context.filesDir, "events").deleteRecursively()
        File(context.filesDir, "accounts").deleteRecursively()
    }

    private fun stored(id: String): JSONObject =
        JSONObject(File(SharedStore.windowDir(context), "$id.json").readText())

    @Test
    fun aRunThatWorkedLeavesACompleteRecord() {
        rowFile("e1")

        EventStore.noteSuccess(
            context, "e1",
            EventStore.LastRun(at = 1_700_000_000_000, ms = 92_000, done = 9, of = 9, tries = 11, first = 8, v = "1.9.14")
        )

        val run = stored("e1").getJSONObject("lastRun")
        assertEquals(1_700_000_000_000, run.getLong("at"))
        assertEquals(92_000, run.getLong("ms"))
        assertEquals(9, run.getInt("done"))
        assertEquals(9, run.getInt("of"))
        assertEquals(11, run.getInt("tries"))
        assertEquals(8, run.getInt("first"))
        assertEquals("", run.getString("why"))
        assertEquals("1.9.14", run.getString("v"))
    }

    @Test
    fun aRunThatFailedLeavesWhyItStopped() {
        rowFile("e2")

        EventStore.noteFailure(
            context, "e2", "الخطوة 6 مش موجودة على الشاشة", step = 6, steps = 9,
            lastRun = EventStore.LastRun(
                at = 1_700_000_100_000, ms = 45_000, done = 5, of = 9, tries = 7, first = 3,
                why = "الخطوة 6 مش موجودة على الشاشة", v = "1.9.14"
            )
        )

        val run = stored("e2").getJSONObject("lastRun")
        assertEquals(5, run.getInt("done"))
        assertEquals(9, run.getInt("of"))
        assertEquals("الخطوة 6 مش موجودة على الشاشة", run.getString("why"))
        // The stats and the review reason are still written exactly as they were.
        assertEquals(EventStore.REVIEW, stored("e2").getString("state"))
        assertEquals(6, stored("e2").getInt("reviewAtStep"))
    }

    @Test
    fun aSecondRunReplacesTheFirstInsteadOfPilingUp() {
        rowFile("e3")
        EventStore.noteFailure(
            context, "e3", "وقفت", lastRun = EventStore.LastRun(
                at = 1L, ms = 10L, done = 1, of = 4, tries = 1, first = 0, why = "وقفت", v = "a"
            )
        )
        EventStore.noteSuccess(
            context, "e3", EventStore.LastRun(at = 2L, ms = 20L, done = 4, of = 4, tries = 5, first = 4, v = "b")
        )

        val run = stored("e3").getJSONObject("lastRun")
        assertEquals(2L, run.getLong("at"))
        assertEquals(4, run.getInt("done"))
        assertEquals("", run.getString("why"))
        assertEquals("b", run.getString("v"))
    }

    @Test
    fun aRowThatNeverRanHasNoRecord() {
        rowFile("e4")
        EventStore.noteSuccess(context, "e4")   // no run handed over: the stats only

        assertTrue(!stored("e4").has("lastRun"))
        val row = EventRows.get(context, "e4")
        assertEquals(0L, row?.lastRunAt ?: -1L)
        assertEquals(0, row?.lastRunOf ?: -1)
        assertEquals("", row?.lastRunWhy ?: "missing")
    }

    @Test
    fun aRunThatPassedAStepOverSaysSo() {
        rowFile("e6")
        EventStore.noteSuccess(
            context, "e6",
            EventStore.LastRun(at = 9L, ms = 10L, done = 4, of = 5, tries = 6, first = 3, skipped = 1)
        )

        assertEquals(1, stored("e6").getJSONObject("lastRun").getInt("skipped"))
        assertEquals(1, EventRows.get(context, "e6")?.lastRunSkipped)
    }

    @Test
    fun aRunThatPassedNothingOverReadsAsZero() {
        rowFile("e7")
        EventStore.noteSuccess(context, "e7", EventStore.LastRun(at = 1L, ms = 2L, done = 5, of = 5, tries = 5, first = 5))

        assertEquals(0, EventRows.get(context, "e7")?.lastRunSkipped)
    }

    @Test
    fun theRowCarriesWhatTheLastRunDid() {
        rowFile("e5")
        EventStore.noteSuccess(
            context, "e5", EventStore.LastRun(at = 7L, ms = 8L, done = 3, of = 5, tries = 6, first = 2, v = "1.9.14")
        )

        val row = EventRows.get(context, "e5")
        assertEquals(7L, row?.lastRunAt)
        assertEquals(8L, row?.lastRunMs)
        assertEquals(3, row?.lastRunDone)
        assertEquals(5, row?.lastRunOf)
        assertEquals(6, row?.lastRunTries)
        assertEquals(2, row?.lastRunFirst)
        assertEquals(0, row?.lastRunSkipped)
        assertEquals("", row?.lastRunWhy)
    }
}
