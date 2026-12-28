package com.fishbot

import android.graphics.Bitmap
import android.graphics.Color
import com.fishbot.learn.AttemptHistory
import com.fishbot.record.Match
import com.fishbot.record.RunLedger
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * An attempt line says which account it ran on and how well the placement agreed in colour.
 *
 * Both are one field, and both are the difference between a number that exists and one that can be acted
 * on: without the account a day's numbers read as the row's, and without the colour there is no way to
 * say whether [com.fishbot.record.MatchThreshold.CHROMA] is set where it should be.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RunLedgerAcctColourTest {

    private fun line(
        acct: String = "حساب ١",
        colour: Double = 0.87,
        match: Match? = Match(10, 20, 30, 40, 0.91, 0.42, templateScale = 1f)
    ) = RunLedger.line(
        at = 1L,
        event = "rowpath:event-1",
        step = "s1",
        attempt = 1,
        match = match,
        threshold = 0.86,
        waitedMs = 900,
        outcome = "found",
        acct = acct,
        colour = colour
    )

    @Test
    fun theLineCarriesTheAccountHeNamed() {
        val text = line(acct = "حساب ١")
        assertTrue(text, text.contains("acct=حساب ١"))
    }

    @Test
    fun anEmptyAccountIsStillAField() {
        // A reader that looks for the field must find an empty value, not a line that never had one:
        // the two mean the same thing here, and only one of them can be counted.
        assertTrue(line(acct = "").contains("acct= "))
    }

    @Test
    fun theColourIsWrittenToTwoDecimals() {
        assertTrue(line(colour = 0.87).contains("colour=0.87"))
    }

    @Test
    fun aColourThatWasNeverReadIsADashAndNotAZero() {
        // Zero is a real score - the placement's colours are unrelated to the picture's. A reading that
        // was never taken must not look like the worst possible one.
        val text = line(colour = -1.0)
        assertTrue(text, text.contains("colour=-"))
        assertTrue(text, !text.contains("colour=0.00"))
    }

    @Test
    fun theNewFieldsDoNotBreakTheAttemptReader() {
        // The reader splits the line on key=value, so a field added in the wrong place would silently
        // rename the step or swallow the outcome. It has to read the same attempt it read before.
        val attempt = AttemptHistory.parse(line())!!
        assertEquals("s1", attempt.stepId)
        assertEquals("found", attempt.outcome)
        assertEquals(0.91, attempt.score!!, 1e-9)
        assertEquals(0.86, attempt.threshold, 1e-9)
        assertTrue(attempt.found)
    }

    @Test
    fun anAccountNameHoldingAnEqualsSignCannotSwallowTheFieldsAfterIt() {
        // Every reader splits on key=value. A name he typed with one in it would make the rest of the
        // line look like different fields, so the character is dropped when the line is written.
        val text = line(acct = "حساب =١")
        assertTrue(text, !text.contains("=١"))
        assertEquals("s1", AttemptHistory.parse(text)!!.stepId)
    }

    @Test
    fun theFramesAgeIsWrittenBesideTheOutcome() {
        val text = RunLedger.line(
            at = 1L, event = "e", step = "s1", attempt = 1, match = null, threshold = 0.86,
            waitedMs = 900, outcome = "skipped-late", age = 420L
        )
        assertTrue(text, text.contains("age=420"))
    }

    @Test
    fun anAgeThatWasNeverMeasuredIsADash() {
        // The runner measures it from the frame's own stamp. Zero would read as "this press left on the very frame it
        // was taken from", which is a measurement, not a missing one.
        val text = RunLedger.line(
            at = 1L, event = "e", step = "s1", attempt = 1, match = null, threshold = 0.86,
            waitedMs = 900, outcome = "timeout", age = -1L
        )
        assertTrue(text, text.contains("age=-"))
    }

    @Test
    fun theSeparationIsItsOwnFieldAndNotTheColour() {
        // Two measurements, two ranges: colour is how well the placement agrees, 0..1; sep is how far apart the winner
        // and the runner-up are in colour, 0..2. One field carrying both would make every old line mean something else.
        val text = RunLedger.line(
            at = 1L, event = "e", step = "s1", attempt = 1, match = null, threshold = 0.86,
            waitedMs = 900, outcome = "found", colour = 0.91, sep = 1.42
        )
        assertTrue(text, text.contains("colour=0.91"))
        assertTrue(text, text.contains("sep=1.42"))
    }

    @Test
    fun aSeparationTheGateDidNotDecideIsADash() {
        val text = RunLedger.line(
            at = 1L, event = "e", step = "s1", attempt = 1, match = null, threshold = 0.86,
            waitedMs = 900, outcome = "found", sep = -1.0
        )
        assertTrue(text, text.contains("sep=-"))
    }

    @Test
    fun theMatcherPutsTheColourItReadOnTheMatch() {
        // The attempt line can only carry a colour the matcher handed back. A search with no colour floor
        // still reads it once, on the winner, so a hit's line always has one.
        // One hue at many brightnesses: the brightness walk has something to score, and the colour is
        // the same everywhere, so a copy of the screen agrees with itself in colour as well as in shape.
        val screen = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(120 * 120) { i ->
            val k = (i * 37 % 97) / 97f
            Color.rgb((60 + 150 * k).toInt(), (20 + 50 * k).toInt(), (10 + 30 * k).toInt())
        }
        screen.setPixels(pixels, 0, 120, 0, 0, 120, 120)
        val template = Bitmap.createBitmap(screen, 40, 40, 30, 30)
        val found = TemplateMatcher.findTolerant(screen, template, 0.5)
        assertTrue("the picture is on the screen", found != null)
        assertTrue("and its colour was read: ${found!!.chroma}", found.chroma >= 0.0)
        assertTrue("a copy of the screen agrees with itself: ${found.chroma}", found.chroma > 0.9)
    }
}
