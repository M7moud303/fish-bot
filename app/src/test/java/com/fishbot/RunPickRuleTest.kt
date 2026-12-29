package com.fishbot

import com.fishbot.record.Pick
import com.fishbot.record.pickFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a run does with the events he ticked.
 *
 * The rule is pure, so it is asked here without a phone, a flow or a screen. Each case is a way a run
 * can start, because the first three each cleared his selection at some point tonight - a mode round
 * and a picked row called his ticks dead because they hold their own few events, and a benched row was
 * called deleted because the flow only carries the rows that may play.
 */
class RunPickRuleTest {

    private val ticks = setOf("row1", "row2")

    @Test
    fun nothingTickedIsEveryEvent() {
        assertTrue(pickFor(emptySet(), setOf("row1", "row2", "row3"), singleRow = false) is Pick.All)
    }

    @Test
    fun aModeRoundDoesNotCallHisTicksDead() {
        // A mode round and a farm pass are built with an empty flow and driven by their own event.
        assertTrue(pickFor(ticks, emptySet(), singleRow = false) is Pick.All)
    }

    @Test
    fun aPickedRowDoesNotCallHisTicksDead() {
        // A hand pick is a stronger statement than a box: it plays that row whatever the boxes say.
        assertTrue(pickFor(ticks, setOf("row9"), singleRow = true) is Pick.All)
    }

    @Test
    fun theListsRunPlaysExactlyWhatHeTicked() {
        val only = pickFor(ticks, setOf("row1", "row2", "row3"), singleRow = false)
        assertTrue(only is Pick.Only)
        assertEquals(ticks, (only as Pick.Only).ids)
    }

    @Test
    fun aTickWhoseRowIsGoneIsDroppedAndTheRestStillPlays() {
        val partly = pickFor(ticks, setOf("row2", "row3"), singleRow = false)
        assertTrue(partly is Pick.Only)
        assertEquals(setOf("row2"), (partly as Pick.Only).ids)
    }

    @Test
    fun everyTickedRowDeletedPlaysEverythingAndForgetsTheTicks() {
        assertTrue(
            pickFor(ticks, setOf("row8", "row9"), singleRow = false, anyOnDisk = false) is Pick.Dead
        )
    }

    @Test
    fun everyTickedRowBenchedKeepsTheTicksAndPlaysEverything() {
        // Benched is temporary: the row is still on disk, so the ticks stay and the run plays everything.
        assertTrue(
            pickFor(ticks, setOf("row8", "row9"), singleRow = false, anyOnDisk = true) is Pick.All
        )
    }
}
