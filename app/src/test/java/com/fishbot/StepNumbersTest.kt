package com.fishbot

import com.fishbot.record.FlowStep
import com.fishbot.store.EventRows
import com.fishbot.store.LibraryStep
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The two numbers the step page prints reach the page from a row and from the library.
 *
 * 72744768 added both to the readers and the number stayed zero, because the row's writer wrote
 * neither - a field is only as good as the pair of functions that carry it. These assert the readers
 * themselves: a step JSON carrying the keys answers the number, and a step from before they existed
 * answers 0, which is the app's word for "not measured".
 *
 * readStep is private and takes a JSONObject, so it is called through reflection. Nothing here touches a
 * phone: the two keys are read out of a document and handed back.
 *
 * Written and not run: there is no kotlinc in the environment this was written in, and CI compiles
 * without running tests.
 */
class StepNumbersTest {

    private fun readStep(json: JSONObject): FlowStep {
        val method = EventRows::class.java.getDeclaredMethod(
            "readStep",
            JSONObject::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            String::class.java,
            String::class.java
        )
        method.isAccessible = true
        return method.invoke(EventRows, json, 0, 1, null, null) as FlowStep
    }

    private fun libraryStep(cropAgeMs: Int, stableGapMs: Int) = LibraryStep(
        id = "s1",
        name = "صيد",
        image = "s1.png",
        action = "tap",
        repeat = false,
        timeoutMs = 15_000L,
        fallback = "retry",
        threshold = 0.9,
        stable = 0.9,
        fragile = false,
        anchor = "",
        hash = 0L,
        taughtAt = 0L,
        cropAgeMs = cropAgeMs,
        stableGapMs = stableGapMs
    )

    @Test
    fun theRowReaderAnswersBothNumbers() {
        val json = JSONObject()
            .put("id", "s1")
            .put("image", "s1.png")
            .put("action", "tap")
            .put("cropAgeMs", 1200)
            .put("stableGapMs", 900)
        val step = readStep(json)
        assertEquals("the row reader dropped the crop's age", 1200, step.cropAgeMs)
        assertEquals("the row reader dropped the stillness's spacing", 900, step.stableGapMs)
    }

    @Test
    fun aRowStepFromBeforeTheFieldsExistedAnswersZero() {
        val json = JSONObject()
            .put("id", "s1")
            .put("image", "s1.png")
            .put("action", "tap")
        val step = readStep(json)
        assertEquals(0, step.cropAgeMs)
        assertEquals(0, step.stableGapMs)
    }

    @Test
    fun theLibraryAnswersBothNumbers() {
        val step = libraryStep(cropAgeMs = 1200, stableGapMs = 900).toFlowStep()
        assertEquals("toFlowStep dropped the crop's age", 1200, step.cropAgeMs)
        assertEquals("toFlowStep dropped the stillness's spacing", 900, step.stableGapMs)
    }

    @Test
    fun aLibraryStepFromBeforeTheFieldsExistedAnswersZero() {
        val step = libraryStep(cropAgeMs = 0, stableGapMs = 0).toFlowStep()
        assertEquals(0, step.cropAgeMs)
        assertEquals(0, step.stableGapMs)
    }
}
