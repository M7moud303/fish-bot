package com.fishbot

import com.fishbot.store.EventStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One press on a row is two events, and the row keeps one record of them.
 *
 * A hand-started row queues its doorway and what is inside it, and both halves finish through the same per-event
 * block. Both wrote `lastRun` and both moved the counters, so the record every reader saw was whichever half finished
 * last - on a row with a play side, the play half's step count overwrote the doorway's - and one press added two to
 * every number he reads: «شغّل N مرة», ok, failed and the day's finished events.
 */
class PressCountTest {

    @Test
    fun theDoorwayKeepsTheRowsOwnRecord() {
        assertEquals("lastRun", EventStore.lastRunKey("rowpath:e1"))
        assertEquals("lastRunPlay", EventStore.lastRunKey("rowplay:e1"))
    }

    @Test
    fun onlyTheDoorwayCountsAsARun() {
        assertTrue(EventStore.countsRun("rowpath:e1"))
        assertFalse(EventStore.countsRun("rowplay:e1"))
        // Every other id is its own event and counts as itself.
        assertTrue(EventStore.countsRun("play-e1"))
        assertTrue(EventStore.countsRun("e1"))
    }

    @Test
    fun aPlayHalfThatIsTheWholePressKeepsTheRowsRecord() {
        // A row whose path has no pictures is sent as one event, rowplay:. It counts, so it must also keep the
        // record the row's readers look at - otherwise the row counted a run and lost it.
        assertEquals("lastRun", EventStore.lastRunKey("rowplay:e1", countsForPress = true))
        assertEquals("lastRunPlay", EventStore.lastRunKey("rowplay:e1", countsForPress = false))
        assertEquals("lastRun", EventStore.lastRunKey("rowpath:e1", countsForPress = true))
    }

    @Test
    fun theDoorwayKeepsTheRowsStopPointer() {
        // The card reads «وقف عند الخطوة N من M» from these two, against the path's own step count - so the play
        // half's stop must not move them.
        assertEquals("lastStopStep" to "lastStopOfSteps", EventStore.lastStopKeys("rowpath:e1"))
        assertEquals("lastStopStepPlay" to "lastStopOfStepsPlay", EventStore.lastStopKeys("rowplay:e1"))
        assertEquals("lastStopStep" to "lastStopOfSteps", EventStore.lastStopKeys("e1"))
    }

    @Test
    fun theTwoHalvesAreToldApartByThePrefixOnly() {
        assertTrue(EventStore.isPlayHalf("rowplay:e1"))
        assertFalse(EventStore.isPlayHalf("rowpath:e1"))
        // A row whose id happens to contain the word is not a play half.
        assertFalse(EventStore.isPlayHalf("e-rowplay-x"))
    }
}
