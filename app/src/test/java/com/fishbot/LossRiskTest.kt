package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.GameMode
import com.fishbot.record.ModeCatalogue
import com.fishbot.record.RISK_LOSS
import com.fishbot.record.RISK_NONE
import com.fishbot.record.StopWhy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A mode that can be lost is not played by the app, and every mode is playable until one says otherwise.
 *
 * Nothing is marked today: which of his modes costs him something is his fact, and the profile carries it
 * only once he says it. These tests pin the mechanism, so the day the word arrives the only change is one
 * line in modes.json.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LossRiskTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun aModeWithNoWordIsPlayable() {
        assertFalse(GameMode("raid", "", "Raid").lossBearing)
        assertEquals(RISK_NONE, GameMode("raid", "", "Raid").risk)
    }

    @Test
    fun theLossWordIsWhatMarksAMode() {
        assertTrue(GameMode("raid", "", "Raid", risk = RISK_LOSS).lossBearing)
    }

    @Test
    fun anAbsentFieldReadsAsNoRiskAndAnyOtherWordStopsTheRun() {
        assertEquals(RISK_NONE, ModeCatalogue.riskOf(""))
        assertEquals(RISK_NONE, ModeCatalogue.riskOf("   "))
        assertEquals(RISK_LOSS, ModeCatalogue.riskOf("loss"))
        assertEquals(RISK_LOSS, ModeCatalogue.riskOf(" Loss "))
        assertTrue(GameMode("raid", "", "Raid", risk = ModeCatalogue.riskOf("loss")).lossBearing)
        assertFalse(GameMode("raid", "", "Raid", risk = ModeCatalogue.riskOf("loss")).riskUnknown)
        // A word the app does not understand is not a licence to play, and it is not flattened to the word it
        // knows either: the mode stops, and the stop prints the word so a typo cannot pass for a decision.
        val typo = GameMode("raid", "", "Raid", risk = ModeCatalogue.riskOf(" Losss "))
        assertTrue(typo.lossBearing)
        assertTrue(typo.riskUnknown)
        assertEquals("losss", typo.risk)
    }

    @Test
    fun theShippedProfileMarksNothingAndStillReads() {
        // The mechanism has to be ready before the answer arrives, and until then it must change nothing:
        // every mode in the profile he has today is playable unattended.
        val modes = ModeCatalogue.modes(context)
        assertTrue("the profile still lists his modes", modes.isNotEmpty())
        assertTrue("none of them is marked", modes.none { it.lossBearing })
    }

    @Test
    fun theRefusalDoesNotBlameTheEvent() {
        // A stop that blames the event benches the row after three, and this one says nothing about the
        // event: the mode is what the app will not spend.
        assertFalse(StopWhy.LOSS_RISK.blamesTheEvent)
        assertTrue(StopWhy.LOSS_RISK.line().isNotBlank())
    }
}
