package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.fishbot.learn.AttemptHistory
import com.fishbot.record.EffectSample
import com.fishbot.record.MatchThreshold
import com.fishbot.record.RunLedger
import com.fishbot.record.StepEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A declared effect, and the region reading it is judged by.
 *
 * Only a step that says what its press does is checked; everything else is written as unchecked. These
 * tests pin the two halves: the word a profile carries, and the measurement that decides «changed» from
 * «unchanged».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StepEffectTest {

    private fun frame(fill: Int): Bitmap {
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(fill)
        return bmp
    }

    private fun frameWithPatch(base: Int, patch: Int): Bitmap {
        val bmp = frame(base)
        Canvas(bmp).drawRect(60f, 60f, 120f, 120f, Paint().apply { color = patch })
        return bmp
    }

    @Test
    fun theSameRegionTwiceIsNoDifferenceAtAll() {
        val before = EffectSample.of(frame(Color.rgb(40, 40, 40)), 60, 60, 60, 60)!!
        val after = EffectSample.of(frame(Color.rgb(40, 40, 40)), 60, 60, 60, 60)!!
        assertEquals(0.0, before.difference(after), 1e-9)
    }

    @Test
    fun aRegionThatChangedIsAboveTheLineAndOneThatBarelyMovedIsNot() {
        val before = EffectSample.of(frameWithPatch(Color.rgb(40, 40, 40), Color.rgb(60, 60, 60)), 60, 60, 60, 60)!!
        val after = EffectSample.of(frameWithPatch(Color.rgb(40, 40, 40), Color.WHITE), 60, 60, 60, 60)!!
        assertTrue("a control replaced by a bright page is a change", before.difference(after) >= MatchThreshold.EFFECT)

        val shimmer = EffectSample.of(frameWithPatch(Color.rgb(40, 40, 40), Color.rgb(66, 66, 66)), 60, 60, 60, 60)!!
        assertTrue("a shimmer over the same control is not", before.difference(shimmer) < MatchThreshold.EFFECT)
    }

    @Test
    fun aBoxTheAppCannotReadIsNullAndNotAVerdict() {
        val bmp = frame(Color.BLACK)
        assertNull("empty box", EffectSample.of(bmp, 10, 10, 0, 40))
        assertNull("smaller than the grid", EffectSample.of(bmp, 10, 10, 8, 8))
        // Clamped, not null: a box that runs off the frame is read as far as the frame goes.
        assertTrue(EffectSample.of(bmp, 180, 180, 60, 60) != null)
    }

    @Test
    fun onlyTheWordThisBuildKnowsDeclaresAnEffect() {
        assertEquals(StepEffect.CHANGED, StepEffect.of("changed"))
        assertEquals(StepEffect.CHANGED, StepEffect.of(" Changed "))
        assertEquals(StepEffect.NONE, StepEffect.of(""))
        // A word it cannot read declares nothing: an effect is a promise the app then has to keep with a
        // check, and an unreadable word cannot be kept.
        assertEquals(StepEffect.NONE, StepEffect.of("moved"))
        assertEquals("unchecked", StepEffect.NONE.word)
    }

    @Test
    fun theLedgerLineSaysWhatWasProvenAndIsNotReadAsAnAttempt() {
        val line = RunLedger.effectLine(1L, "rowpath:event-1", "s1", StepEffect.NONE.word, -1.0, 0L)
        assertTrue(line.startsWith("t=1 effect=unchecked"))
        assertTrue("nothing was measured, so no number is invented", line.contains("delta=-"))
        assertNull(
            "an effect line has no outcome=, so a threshold's history never sees it",
            AttemptHistory.parse(line)
        )
        val changed = RunLedger.effectLine(2L, "rowpath:event-1", "s1", StepEffect.CHANGED.word, 0.41, 700)
        assertTrue(changed.contains("delta=0.41"))
        assertTrue(changed.contains("waited=700"))
        assertFalse(changed.contains("outcome="))
    }
}
