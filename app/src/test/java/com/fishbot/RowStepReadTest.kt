package com.fishbot

import com.fishbot.store.EventRows
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Every key a row's step carries survives the reader.
 *
 * Three rebuilds tonight came from this one shape: the writer wrote a key, the reader built every field by hand and
 * had no line for it, and the number read as zero on every row he taught - the crop age, the mode draft, and the
 * near share the fragile rule needs. StepKeySetsTest cannot see it, because it compares the two sides of a pair and
 * a key missing from both passes. This feeds the reader a step that carries all of them and asks what came back.
 */
class RowStepReadTest {

    /**
     * readStep is private, so it is called the way StepNumbersTest calls it - through reflection, which is also why
     * it stays private: `internal` mangles the JVM name and that reflection stops finding it.
     */
    private fun read(json: JSONObject): com.fishbot.record.FlowStep {
        val method = EventRows::class.java.getDeclaredMethod(
            "readStep",
            JSONObject::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            String::class.java,
            String::class.java
        )
        method.isAccessible = true
        return method.invoke(EventRows, json, 0, 3, "/tmp/picture.png", null) as com.fishbot.record.FlowStep
    }

    @Test
    fun theNumbersARowStepCarriesAllReachTheStep() {
        val step = read(
            JSONObject()
                .put("x", 120.5)
                .put("y", 640.25)
                .put("pressFx", 0.42)
                .put("pressFy", 0.58)
                .put("label", "شراء")
                .put("screen", "abc")
                .put("matchX", 0.25)
                .put("matchY", 0.75)
                .put("fw", 1080)
                .put("fh", 2340)
                .put("proof", 0.88)
                .put("proofRunnerUp", 0.31)
                .put("stable", 0.91)
                .put("stableNear", 0.72)
                .put("cropAgeMs", 340)
                .put("stableGapMs", 1950)
                .put("waitedMs", 1500)
                .put("timeoutOverrideMs", 9000)
                .put("waitMs", 4500)
        )
        assertEquals(120.5f, step.pressX, 0.001f)
        assertEquals(640.25f, step.pressY, 0.001f)
        assertEquals(0.42f, step.pressFx, 0.001f)
        assertEquals(0.58f, step.pressFy, 0.001f)
        assertEquals("شراء", step.label)
        assertEquals("abc", step.screen)
        assertEquals(0.25f, step.matchX, 0.001f)
        assertEquals(0.75f, step.matchY, 0.001f)
        assertEquals(1080, step.frameWidth)
        assertEquals(2340, step.frameHeight)
        assertEquals(0.91f, step.stable, 0.001f)
        // The one this test was written for.
        assertEquals(0.72f, step.stableNear, 0.001f)
        assertEquals(340, step.cropAgeMs)
        assertEquals(1950, step.stableGapMs)
        assertEquals(1500, step.waitedMs)
        assertEquals(9000L, step.timeoutOverrideMs)
        assertEquals(4500L, step.waitMs)
    }

    /**
     * The two numbers a repair measures on the new crop, from the writer to the reader.
     *
     * `carryCropNumbers` is the half of replaceStep that can be reached without a phone; the wiring into
     * replaceStep is a line beside the stable put and has no pure seam. What this holds is the pair: the key
     * the repair writes is a key the reader reads, which is the shape that cost three rebuilds.
     */
    @Test
    fun theCropNumbersARepairWritesReachTheStep() {
        val repaired = com.fishbot.record.EventRecorder.Step(
            id = "s1",
            crop = null,
            taps = 1,
            cropAgeMs = 2400,
            stableGapMs = 90
        )
        val written = JSONObject()
        EventRows.carryCropNumbers(written, repaired)
        val read = read(written)
        assertEquals(2400, read.cropAgeMs)
        assertEquals(90, read.stableGapMs)
    }

    @Test
    fun aStepWrittenBeforeTheseKeysReadsTheSentinelAndNotAFailure() {
        val step = read(JSONObject().put("x", 10.0).put("y", 20.0))
        assertEquals(0f, step.stable, 0f)
        // Not zero: a row with no near reading has none, and zero is a measured zero that the fragile rule
        // honours as a picture that moved. The recorder's sentinel is the only value that says "no reading".
        assertEquals(-1f, step.stableNear, 0f)
        assertEquals(0, step.stableGapMs)
        assertEquals(0, step.cropAgeMs)
    }

    /**
     * A row taught with nothing to compare against, and the case the sentinel exists for.
     *
     * The recorder sets `fragile` when the anchor came back null, so this row carries the flag with no reading
     * behind it. Read with "measured" as `stableNear >= 0f` and a loader default of 0, that flag was honoured:
     * the step waited for an agreeing look for ever. The loader hands -1 back, so it presses straight away.
     */
    @Test
    fun aRowWithTheFragileFlagAndNoNearReadingPressesStraightAway() {
        val step = read(
            JSONObject().put("x", 10.0).put("y", 20.0)
                .put("stable", -1.0)
                .put("fragile", true)
        )
        assertEquals(-1f, step.stableNear, 0f)
        assertEquals(true, step.fragile)
        org.junit.Assert.assertFalse(
            com.fishbot.record.MatchThreshold.storedFragile(step.stable, step.stableNear, step.fragile)
        )
    }

    /** And the row the other way: a real measured zero, written as 0, is fragile and waits for the second look. */
    @Test
    fun aRowWithAMeasuredZeroAndTheFlagWaitsForTheSecondLook() {
        val step = read(
            JSONObject().put("x", 10.0).put("y", 20.0)
                .put("stable", 0.0)
                .put("stableNear", 0.0)
                .put("fragile", true)
        )
        org.junit.Assert.assertTrue(
            com.fishbot.record.MatchThreshold.storedFragile(step.stable, step.stableNear, step.fragile)
        )
    }
}
