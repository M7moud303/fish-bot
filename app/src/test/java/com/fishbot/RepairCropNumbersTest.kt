package com.fishbot

import com.fishbot.record.EventRecorder
import com.fishbot.store.EventRows
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A repaired step carries the numbers measured on the picture it now has.
 *
 * `replaceStep` rewrites the crop and everything measured on it, and it did that one key at a time: `stable`
 * and `stableNear` went in separately, the near share last, after a repair kept a verdict about a crop it had
 * thrown away. The two readings beside them were still missing, and the step page prints both - «الصورة دي
 * اتقطعت من فريم قديم بـ N» and «الماسك اتحسب على فريمين بينهم N» - so a repaired step either warned him about a
 * picture that no longer existed or said nothing about one cut from a frame seconds old.
 */
class RepairCropNumbersTest {

    private fun step(cropAgeMs: Int, stableGapMs: Int) = EventRecorder.Step(
        id = "s1",
        crop = null,
        taps = 1,
        cropAgeMs = cropAgeMs,
        stableGapMs = stableGapMs
    )

    @Test
    fun aRepairedStepTakesTheNewCropsNumbers() {
        // What the row held before the repair: a crop cut from a frame 900ms old, judged across a 400ms gap.
        val o = JSONObject().put("cropAgeMs", 900).put("stableGapMs", 400)
        EventRows.carryCropNumbers(o, step(cropAgeMs = 30, stableGapMs = 0))
        assertEquals(30, o.getInt("cropAgeMs"))
        assertEquals(0, o.getInt("stableGapMs"))
    }

    @Test
    fun aRepairThatMeasuredNothingSaysSoRatherThanKeepingTheOldReading() {
        val o = JSONObject().put("cropAgeMs", 900).put("stableGapMs", 400)
        EventRows.carryCropNumbers(o, step(cropAgeMs = 0, stableGapMs = 0))
        assertEquals("not measured is 0, never the number the old picture had", 0, o.getInt("cropAgeMs"))
        assertEquals(0, o.getInt("stableGapMs"))
    }
}
