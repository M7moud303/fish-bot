package com.fishbot

import android.content.Context
import com.fishbot.record.PlayBudget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The renumber is a move, so it has to survive being run twice and being killed between the journal and the write.
 *
 * AccountStore applies it from the journal before the file is deleted, and every other step in that function is
 * absolute and repeatable. This is the half that makes the same true of the numbers: a second pass finds each
 * from-key gone and writes nothing, so a removal killed at any point finishes on the next start instead of leaving
 * the survivor reading the removed account's minutes for ever.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayBudgetRenumberApplyTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun prefs() = context.getSharedPreferences("fishbot_play", Context.MODE_PRIVATE)

    @Test
    fun theSamePlanTwiceLeavesThePrefsIdentical() {
        prefs().edit()
            .putLong("2026-12-30.acc1.ms", 60_000L)
            .putInt("2026-12-30.acc1.events", 3)
            .putLong("2026-12-30.acc2.ms", 120_000L)
            .putInt("2026-12-30.acc2.events", 7)
            .putString("2026-12-30.acc2.note", "x")
            .commit()
        val plan = PlayBudget.plan(context, removed = 1, total = 2)
        PlayBudget.applyRenumber(context, plan)
        val once = prefs().all.toMap()
        // The survivor's own numbers arrived in slot 1, not the removed account's.
        assertEquals(120_000L, once["2026-12-30.acc1.ms"])
        assertEquals(7, once["2026-12-30.acc1.events"])
        assertFalse(once.containsKey("2026-12-30.acc2.ms"))
        PlayBudget.applyRenumber(context, plan)
        assertEquals("a second pass must write nothing", once, prefs().all.toMap())
    }

    @Test
    fun aPlanWhoseFromKeysAreGoneWritesAndRemovesNothing() {
        // The state a killed removal leaves behind: the journal's plan, and the keys it names already moved.
        prefs().edit()
            .putLong("2026-12-30.acc1.ms", 120_000L)
            .commit()
        val plan = PlayBudget.plan(context, removed = 1, total = 2)
        val before = prefs().all.toMap()
        PlayBudget.applyRenumber(context, plan)
        assertEquals(before, prefs().all.toMap())
    }

    @Test
    fun aJournalFromAnOlderBuildDoesNothing() {
        prefs().edit().putLong("2026-12-30.acc2.ms", 5_000L).commit()
        val before = prefs().all.toMap()
        PlayBudget.applyRenumber(context, null)
        assertEquals(before, prefs().all.toMap())
    }

    @Test
    fun thePlanCarriesTheValuesAndTheirTypes() {
        prefs().edit()
            .putLong("2026-12-30.acc2.ms", 120_000L)
            .putInt("2026-12-30.acc2.events", 7)
            .putString("2026-12-30.acc2.note", "x")
            .commit()
        val plan = PlayBudget.plan(context, removed = 1, total = 2)
        val moves = plan.optJSONArray("moves")!!
        val types = (0 until moves.length()).map { moves.optJSONObject(it).optString("t") }.toSet()
        assertEquals(setOf("L", "I", "S"), types)
        // And they land as their own types, not all as one.
        PlayBudget.applyRenumber(context, plan)
        assertTrue(prefs().all["2026-12-30.acc1.ms"] is Long)
        assertTrue(prefs().all["2026-12-30.acc1.events"] is Int)
        assertTrue(prefs().all["2026-12-30.acc1.note"] is String)
    }
}
