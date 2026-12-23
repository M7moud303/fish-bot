package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.GlobalEvents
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
 * The install-over-196 path: a per-account layout as it exists today, migrated into the shared
 * store, with nothing lost, a collision kept rather than merged, and a second run changing nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlobalEventsMigrationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "events").deleteRecursively()
        File(context.filesDir, "accounts").deleteRecursively()
    }

    private fun legacy(account: String, id: String, name: String, steps: Int) {
        val dir = File(context.filesDir, "accounts/$account/events").apply { mkdirs() }
        File(dir, "$id.json").writeText(
            JSONObject()
                .put("id", id)
                .put("name", name)
                .put("steps", steps)
                .put("state", "ok")
                .toString(2)
        )
    }

    @Test
    fun everyTaughtEventSurvivesTheMigration() {
        legacy("acc1", "e1", "الصيد بالرمح تحت الماء", 4)
        legacy("acc1", "e2", "الصيد العادي", 2)
        legacy("acc2", "e3", "الصيد بالرمح في البحر المفتوح", 5)

        val report = GlobalEvents.migrate(context)
        assertEquals(3, report.migrated)
        assertTrue(report.collisions.isEmpty())

        val all = GlobalEvents.files(context).mapNotNull { GlobalEvents.read(context, it.nameWithoutExtension) }
        assertEquals(3, all.size)
        val names = all.map { it.optString("name") }.toSet()
        assertTrue(names.containsAll(listOf("الصيد بالرمح تحت الماء", "الصيد العادي", "الصيد بالرمح في البحر المفتوح")))
        // steps come across untouched
        assertEquals(4, all.first { it.optString("name") == "الصيد بالرمح تحت الماء" }.optInt("steps"))
    }

    @Test
    fun theOldFilesAreLeftExactlyWhereTheyWere() {
        legacy("acc1", "e1", "الصيد العادي", 2)
        GlobalEvents.migrate(context)
        assertTrue(File(context.filesDir, "accounts/acc1/events/e1.json").isFile)
    }

    @Test
    fun theSameNameOnTwoAccountsIsKeptTwiceAndReported() {
        legacy("acc1", "e1", "الصيد العادي", 2)
        legacy("acc2", "e2", "الصيد العادي", 3)
        val report = GlobalEvents.migrate(context)
        assertEquals(1, report.collisions.size)
        assertEquals("الصيد العادي", report.collisions.first())
        assertEquals(2, GlobalEvents.files(context).size)
        assertTrue(report.line().contains("الصيد العادي"))
    }

    @Test
    fun aSecondRunChangesNothing() {
        legacy("acc1", "e1", "الصيد العادي", 2)
        GlobalEvents.migrate(context)
        val after = GlobalEvents.files(context).map { it.name }.toSet()
        val second = GlobalEvents.migrate(context)
        assertTrue(second.alreadyDone)
        assertEquals(after, GlobalEvents.files(context).map { it.name }.toSet())
    }

    @Test
    fun anEmptyInstallMigratesToNothingWithoutFailing() {
        val report = GlobalEvents.migrate(context)
        assertEquals(0, report.migrated)
        assertTrue(GlobalEvents.files(context).isEmpty())
    }
}
