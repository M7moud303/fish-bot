package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRow
import com.fishbot.store.EventRows
import com.fishbot.store.EventStore
import com.fishbot.store.GameProfiles
import com.fishbot.store.GlobalEvents
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A stop note carries the date it was written, and a row written before that date existed says so.
 *
 * The note stays on the row until a run succeeds, so a stop from three days ago reads as the last
 * thing that happened. The run already writes reviewedAt beside the reason; the row never read it.
 * A missing date is [EventRow.NOT_KNOWN], not 0, so an old row prints the note undated instead of
 * printing 1970.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ReviewedAtTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun write(id: String, name: String, extra: JSONObject.() -> Unit = {}) {
        val json = JSONObject()
            .put("id", id)
            .put("name", name)
            .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", "")))
            .put("play", JSONArray())
        json.extra()
        File(SharedStore.windowDir(context), "$id.json").writeText(json.toString(2))
    }

    @Test
    fun theDateTheStopNoteWasWrittenReadsBack() {
        val at = 1_700_000_000_000L
        write("stopped", "الحلبة") {
            put("state", EventStore.REVIEW)
            put("reviewReason", "الخطوة مش ظهرت في وقتها")
            put("reviewAtStep", 4)
            put("reviewOfSteps", 9)
            put("reviewedAt", at)
        }

        val row = EventRows.get(context, "stopped", AccountStore.active(context))!!

        assertTrue("the stop note stopped reading: ${row.stopNote}", row.stopNote.isNotBlank())
        assertEquals("the date the note was written did not read back", at, row.reviewedAt)
    }

    @Test
    fun aRowWrittenBeforeTheDateExistedShowsItsNoteWithoutADate() {
        write("old", "قديم") {
            put("state", EventStore.REVIEW)
            put("reviewReason", "الخطوة مش اتطابقت")
        }

        val row = EventRows.get(context, "old", AccountStore.active(context))!!

        assertTrue("an old row lost its note: ${row.stopNote}", row.stopNote.isNotBlank())
        assertEquals("an old row reported a date it does not have", EventRow.NOT_KNOWN, row.reviewedAt)
        assertTrue("no date must not be zero, or the card prints 1970", EventRow.NOT_KNOWN < 0L)
    }

    @Test
    fun aRowThatLivesOnlyInTheCatalogueDatesItsNoteTheSameWay() {
        val at = 1_700_000_000_500L
        GlobalEvents.put(
            context,
            "بعيد",
            JSONObject()
                .put("id", "faraway")
                .put("name", "بعيد")
                .put("state", EventStore.REVIEW)
                .put("reviewReason", "الشاشة مش بتتغير بعد الدوس")
                .put("reviewedAt", at),
            "main"
        )

        val row = EventRows.list(context).firstOrNull { it.name == "بعيد" }

        assertNotNull("a catalogue-only row is not listed", row)
        assertEquals("a catalogue-only row did not date its note", at, row!!.reviewedAt)
    }
}
