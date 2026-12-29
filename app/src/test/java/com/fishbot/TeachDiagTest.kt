package com.fishbot

import androidx.test.core.app.ApplicationProvider

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every way a teach run can end with nothing has a name and one sentence, and the most basic cause
 * wins: a service that was off explains every other symptom.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TeachDiagTest {

    @Test
    fun theCauseIsTheMostBasicOneThatExplainsIt() {
        assertEquals(
            TeachDiag.Cause.SERVICE_OFF,
            TeachDiag.diagnose(serviceOn = false, gameInFront = true, touches = 9, frames = 9, diffs = 4)
        )
        assertEquals(
            TeachDiag.Cause.NO_FRAMES,
            TeachDiag.diagnose(serviceOn = true, gameInFront = true, touches = 9, frames = 0, diffs = 0)
        )
        assertEquals(
            TeachDiag.Cause.NO_TOUCHES,
            TeachDiag.diagnose(serviceOn = true, gameInFront = true, touches = 0, frames = 12, diffs = 0)
        )
        // The presses arrived and the recorder took none of them. The phone is not the fault here, and
        // the sentence that sent him to accessibility was the wrong one to act on.
        assertEquals(
            TeachDiag.Cause.TOUCHES_LOST,
            TeachDiag.diagnose(
                serviceOn = true, gameInFront = true, touches = 0, seen = 5, frames = 12, diffs = 0
            )
        )
        assertEquals(
            TeachDiag.Cause.GAME_NOT_IN_FRONT,
            TeachDiag.diagnose(serviceOn = true, gameInFront = false, touches = 3, frames = 8, diffs = 0)
        )
        assertEquals(
            TeachDiag.Cause.NO_CHANGE,
            TeachDiag.diagnose(serviceOn = true, gameInFront = true, touches = 3, frames = 8, diffs = 0)
        )
    }

    @Test
    fun everyCauseHasOneSentence() {
        for (cause in TeachDiag.Cause.values()) {
            val line = TeachDiag.sentence(
                androidx.test.core.app.ApplicationProvider.getApplicationContext(),
                cause
            )
            if (cause == TeachDiag.Cause.NONE) {
                assertEquals("", line)
            } else {
                assert(line.isNotBlank()) { "no sentence for $cause" }
            }
        }
    }
}
