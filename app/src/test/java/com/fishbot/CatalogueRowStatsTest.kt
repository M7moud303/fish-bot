package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.EventStore
import com.fishbot.store.GlobalEvents
import com.fishbot.store.SharedStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * An event that lives in the shared catalogue records its own runs.
 *
 * The catalogue is where an event taught on another account ends up (events/ev-<hash>.json), and
 * the list shows those rows like any other. A run of one looked for its stats file in the window
 * folders and then in the account's events folder, where it never is - and updateJsonAtomic only
 * writes a file that exists, so nothing was written at all: no last run, no failure streak, no
 * bench, and a broken catalogue event offered on every run for ever.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogueRowStatsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "events").deleteRecursively()
        SharedStore.windowDir(context).deleteRecursively()
        File(context.filesDir, "accounts").deleteRecursively()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** One catalogue event, exactly as the catalogue migration writes it. */
    private fun catalogueEvent(id: String, name: String): File =
        File(GlobalEvents.dir(context), "$id.json").apply {
            writeText(JSONObject().put("id", id).put("name", name).put("key", name).toString(2))
        }

    private fun stored(id: String): JSONObject =
        JSONObject(File(GlobalEvents.dir(context), "$id.json").readText())

    @Test
    fun aRunOfACatalogueEventIsRecordedInItsOwnFile() {
        catalogueEvent("ev-test", "حدث مشترك")

        EventStore.noteFailure(
            context, "rowplay:ev-test", "الخطوة مش ظهرت", step = 2, steps = 5,
            lastRun = EventStore.LastRun(
                at = 1_700_000_000_000, ms = 40_000, done = 1, of = 5, tries = 3, first = 1,
                why = "الخطوة مش ظهرت", v = "1.9.15"
            )
        )

        val written = stored("ev-test")
        assertEquals(EventStore.REVIEW, written.optString("state"))
        assertEquals(1, written.optJSONObject("stats")?.optInt("failed"))
        assertEquals(1_700_000_000_000L, written.optJSONObject("lastRun")?.optLong("at"))
        assertFalse("a stats file was invented in the account's events folder",
            File(AccountStore.eventsDir(context), "ev-test.json").exists())
    }

    @Test
    fun threeFailuresBenchACatalogueEventAndTheListSaysSo() {
        catalogueEvent("ev-test", "حدث مشترك")
        repeat(3) { EventStore.noteFailure(context, "rowplay:ev-test", "الخطوة مش ظهرت") }

        assertTrue(EventStore.isBenched(context, "ev-test"))
        val row = EventRows.list(context).firstOrNull { it.id == "ev-test" }
        assertTrue("the list still offers a broken catalogue event as runnable", row?.benched == true)
    }

    @Test
    fun theListCarriesTheLastRunOfACatalogueEvent() {
        catalogueEvent("ev-test", "حدث مشترك")
        EventStore.noteSuccess(
            context, "ev-test",
            EventStore.LastRun(at = 42L, ms = 7L, done = 5, of = 5, tries = 5, first = 5, v = "1.9.15")
        )

        val row = EventRows.list(context).firstOrNull { it.id == "ev-test" }

        assertEquals(42L, row?.lastRunAt)
        assertEquals(5, row?.lastRunOf)
        assertEquals(7L, row?.lastRunMs)
    }
}
