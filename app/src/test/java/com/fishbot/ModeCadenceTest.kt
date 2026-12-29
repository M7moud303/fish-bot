package com.fishbot

import com.fishbot.record.GameMode
import com.fishbot.record.ModeCatalogue
import com.fishbot.record.ModeGate
import com.fishbot.record.StopWhy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The word that says a mode is his to start, from the profile to the gate that acts on it.
 *
 * ModeGate has carried AUTO and MANUAL, a stop sentence of its own and a test since it was written, and
 * the catalogue had no field to carry the word: every mode read as automatic, so the rule that stops a
 * mode with no counter from becoming the mode the bot runs hardest could never be said. This is the round
 * trip that was missing - a profile word in, a refusal out - and the two ways it must not change anything:
 * a mode with no word, and a word this build does not know.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModeCadenceTest {

    private fun oneMode(cadence: String?): GameMode {
        val mode = JSONObject().put("id", "arena").put("name", "Arena").put("sub", "Arena")
        if (cadence != null) mode.put("cadence", cadence)
        val json = JSONObject().put("modes", JSONArray().put(mode)).toString()
        return ModeCatalogue.parse(json).single()
    }

    @Test
    fun aProfileWordOfManualReachesTheGateAndRefusesTheRun() {
        val mode = oneMode("manual")
        assertEquals("the profile's word did not reach the catalogue", ModeGate.MANUAL, mode.cadence)
        assertEquals(
            "a manual mode is still taken by the autopilot",
            StopWhy.MANUAL_ONLY,
            ModeGate.refuses(mode.party, windowOpen = true, cadence = mode.cadence)
        )
    }

    @Test
    fun aModeWithNoWordStaysAutomaticAndIsNotRefused() {
        val mode = oneMode(null)
        assertEquals("a mode with no word is not automatic", ModeGate.AUTO, mode.cadence)
        assertNull(
            "a mode the profile says nothing about was refused",
            ModeGate.refuses(mode.party, windowOpen = true, cadence = mode.cadence)
        )
    }

    @Test
    fun aWordThisBuildDoesNotKnowIsAutomatic() {
        // The fail-safe direction is the other one here: reading a typo as manual would take a mode he can
        // play away from him, silently, and nothing would ever say why.
        for (word in listOf("manul", "auto", "", "  ")) {
            val mode = oneMode(word)
            assertEquals("«$word» was read as manual", ModeGate.AUTO, mode.cadence)
            assertNull(
                "«$word» refused a run",
                ModeGate.refuses(mode.party, windowOpen = true, cadence = mode.cadence)
            )
        }
    }

    @Test
    fun theGamesOwnListIsAllAutomatic() {
        // The word is the profile's, and the game's own list carries none: nothing about tonight's behaviour
        // changes until a mode is marked, which is what makes this a wire and not a behaviour change.
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.fishbot.store.GameProfiles.load(context)
        val modes = ModeCatalogue.modes(context)
        assertEquals("the game's own modes are not 21", 21, modes.size)
        assertEquals(
            "a mode in the game's own list is marked manual",
            0,
            modes.count { it.cadence != ModeGate.AUTO }
        )
    }
}
