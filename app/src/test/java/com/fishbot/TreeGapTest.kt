package com.fishbot

import com.fishbot.capture.treeGapMs
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The order of the three cadences, which is the whole of one bug.
 *
 * The empty verdict was checked first, so during every run a new window - the game's shop, a rate
 * dialog - waited out a minute on a tree measured empty, the popup gate read "unknown", and a press that
 * opened a sheet asking for money was written as landed. No test could reach that branch: the service
 * holds it, and nothing could be built without a phone. The decision is a pure function now.
 */
class TreeGapTest {

    @Test
    fun aNewWindowIsWalkedAtTheFastCadenceEvenWhenTheLastVerdictWasEmpty() {
        assertEquals(1_500L, treeGapMs(stateChanged = true, offersNothing = true, needed = true))
        assertEquals(1_500L, treeGapMs(stateChanged = true, offersNothing = true, needed = false))
    }

    @Test
    fun anEmptyVerdictIsSlowWhenNoWindowChanged() {
        assertEquals(60_000L, treeGapMs(stateChanged = false, offersNothing = true, needed = true))
        assertEquals(60_000L, treeGapMs(stateChanged = false, offersNothing = true, needed = false))
    }

    @Test
    fun aRunOrATeachThatNeedsTheTreeKeepsTheFastCadence() {
        assertEquals(1_500L, treeGapMs(stateChanged = false, offersNothing = false, needed = true))
    }

    @Test
    fun nothingReadingItAndNothingNewMeansTheSlowOne() {
        assertEquals(20_000L, treeGapMs(stateChanged = false, offersNothing = false, needed = false))
    }
}
