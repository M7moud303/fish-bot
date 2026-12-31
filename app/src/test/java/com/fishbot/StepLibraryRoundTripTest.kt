package com.fishbot

import com.fishbot.store.LibraryStep
import com.fishbot.store.StepLibrary
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A library entry survives the file: what the writer puts down, the reader picks up.
 *
 * StepKeySetsTest compares the two sides of each pair, so a key missing from BOTH passes it - which is how the
 * crop age, the mode draft and the near share each cost a rebuild. This walks one entry through both functions
 * instead, and it is the cheapest version of the guard that catches that shape.
 */
class StepLibraryRoundTripTest {

    private fun step(stableNear: Double) = LibraryStep(
        id = "step-1",
        name = "زرار الشراء",
        image = "/tmp/picture.png",
        action = "tap",
        repeat = false,
        timeoutMs = 15_000L,
        fallback = "retry",
        threshold = 0.8,
        stable = 0.91,
        stableNear = stableNear,
        fragile = false,
        anchor = "",
        hash = 0L,
        taughtAt = 0L
    )

    @Test
    fun theNearShareSurvivesTheWriteAndTheRead() {
        val back = StepLibrary.parse(
            org.json.JSONObject().put("steps", org.json.JSONArray().put(StepLibrary.stepJson(step(0.72))))
        )
        assertEquals(1, back.size)
        assertEquals(0.72, back[0].stableNear, 0.0001)
        // And the wide share beside it, so the two cannot be written into one field.
        assertEquals(0.91, back[0].stable, 0.0001)
    }

    @Test
    fun anEntryWrittenBeforeTheFieldReadsTheSentinelAndNotAFailure() {
        val json = StepLibrary.stepJson(step(0.72))
        json.remove("stableNear")
        val back = StepLibrary.parse(org.json.JSONObject().put("steps", org.json.JSONArray().put(json)))
        assertEquals(1, back.size)
        // -1, the writer's sentinel for "no reading": 0 would claim a measured zero, and a step taught with
        // nothing to compare against would then wait for an agreeing look for ever.
        assertEquals(-1.0, back[0].stableNear, 0.0001)
        // And the runner's verdict on that entry: the flag alone, with no reading behind it, is not fragile.
        org.junit.Assert.assertFalse(
            com.fishbot.record.MatchThreshold.storedFragile(
                back[0].stable.toFloat(), back[0].stableNear.toFloat(), flagged = true
            )
        )
    }

}
