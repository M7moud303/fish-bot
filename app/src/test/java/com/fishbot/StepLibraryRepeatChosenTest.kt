package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.StepLibrary
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A shared step keeps who decided to repeat it.
 *
 * `repeat` is what the step does; `repeatChosen` is who decided. The runner repeats only when both
 * are true, so a library entry that kept the behaviour and dropped the choice would give every row
 * that borrows the step a repeat he never asked for - or lose the one he did.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StepLibraryRepeatChosenTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        StepLibrary.file(context).delete()
        StepLibrary.invalidate(context)
    }

    private fun entry(id: String, repeat: Boolean, chosen: Boolean?): JSONObject = JSONObject()
        .put("id", id)
        .put("image", "/pictures/$id.png")
        .put("repeat", repeat)
        .apply { if (chosen != null) put("repeatChosen", chosen) }

    @Test
    fun theChoiceSurvivesTheLibraryAndReachesTheStepTheRunnerPlays() {
        val steps = JSONArray()
            .put(entry("lib-aaa", repeat = true, chosen = true))
            .put(entry("lib-bbb", repeat = true, chosen = null))
            .put(entry("lib-ccc", repeat = false, chosen = true))
        StepLibrary.file(context).writeText(JSONObject().put("version", 1).put("steps", steps).toString(2))
        StepLibrary.invalidate(context)

        val all = StepLibrary.all(context)
        val chosen = all.first { it.id == "lib-aaa" }
        assertTrue("the entry that carries the choice lost it", chosen.repeatChosen)
        assertTrue("the behaviour was dropped beside it", chosen.repeat)
        assertTrue("the choice did not reach the step the runner plays", chosen.toFlowStep().repeatChosen)
        assertTrue("the behaviour did not reach the step the runner plays", chosen.toFlowStep().repeat)

        assertFalse(
            "an entry written before the choice existed reads as chosen",
            all.first { it.id == "lib-bbb" }.repeatChosen
        )
        assertTrue(
            "a choice with no behaviour stopped being a choice",
            all.first { it.id == "lib-ccc" }.repeatChosen
        )
    }
}
