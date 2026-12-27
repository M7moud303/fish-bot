package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.EventRecorder
import com.fishbot.record.RunsRule
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A row carries its own repeat rule, in the same shape a mode's does.
 *
 * The same clamps, because a hand edit in a row's file must not be able to make a row farm for a night any more than
 * it can for a mode - and an absent block is a row that runs once, not a row that farms on a default.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class EventRowRunsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun taughtRow(): String {
        val id = "rowpath:runs"
        EventRows.rename(context, id, "الصيد بالرمح تحت الماء")
        EventRows.saveSteps(
            context, id, "", EventRows.KIND_PATH,
            listOf(EventRecorder.Step("s0", Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888), 1))
        )
        return id
    }

    @Test
    fun aRowWithoutABlockRunsOnce() {
        assertNull(EventRows.get(context, taughtRow())!!.runs)
    }

    @Test
    fun aSavedBlockReadsBackOnTheRow() {
        val id = taughtRow()
        val rule = RunsRule(ceiling = 6, budgetMs = 30 * 60_000L, settleMs = 8_000L)
        assertTrue(EventRows.saveRuns(context, id, rule))
        val read = EventRows.get(context, id)!!.runs!!
        assertEquals(6, read.ceilingUsed())
        assertEquals(30 * 60_000L, read.budgetMs)
        assertEquals(8_000L, read.settleMs)
    }

    @Test
    fun clearingItIsARowThatRunsOnceAgain() {
        val id = taughtRow()
        EventRows.saveRuns(context, id, RunsRule(ceiling = 4, budgetMs = 10 * 60_000L, settleMs = 5_000L))
        assertTrue(EventRows.saveRuns(context, id, null))
        assertNull(EventRows.get(context, id)!!.runs)
    }

    @Test
    fun theClampsAreTheModesClamps() {
        // A hand edit with no ceiling is no rule at all, and a ceiling of five thousand is pulled back to the
        // ceiling a mode is pulled back to: the number is his safety limit, not the game's.
        val id = taughtRow()
        val file = File(AccountStore.dir(context), "window/$id.json")
        assertTrue(file.isFile)
        val text = file.readText()
            .replaceFirst("\"id\"", "\"runs\":{\"ceiling\":5000,\"budgetMs\":999999999,\"settleMs\":1},\n  \"id\"")
        file.writeText(text)
        val read = EventRows.get(context, id)!!.runs!!
        assertEquals(RunsRule.MAX_CEILING, read.ceilingUsed())
        assertEquals(7_200_000L, read.budgetMs)
        assertEquals(1_000L, read.settleMs)
    }
}
