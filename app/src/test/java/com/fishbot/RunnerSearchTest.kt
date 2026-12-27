package com.fishbot

import android.graphics.Bitmap
import com.fishbot.record.MatchThreshold
import com.fishbot.record.RunnerSearch
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The twin, refused through the call a run actually makes.
 *
 * [MatcherAmbiguityTest] drives [TemplateMatcher] directly, so it keeps passing if the runner stops
 * asking for the gate: the gate lives inside the search and the runner's own call is what has to pass
 * the colour floor and the anchor. This test goes through [RunnerSearch.find], which is the body of
 * FlowRunner's `find` lambda, so stripping the gate out of the search makes the first case here press
 * a twin and fail - which is the failure that costs him a wrong tap in a live run.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RunnerSearchTest {

    private val w = 720
    private val h = 1440
    private val side = 120

    private fun argb(v: Int): Int = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun background(): IntArray = IntArray(w * h) { i ->
        val x = i % w
        val y = i / w
        val band = 40 + ((x / 20 + y / 30) % 6) * 12
        val shape = if (x % 160 in 40..120 && y % 200 in 60..150) 60 else 0
        argb(band + shape)
    }

    private fun control(): IntArray = IntArray(side * side) { i ->
        val x = i % side
        val y = i / side
        val border = x < 3 || y < 3 || x >= side - 3 || y >= side - 3
        val text = y in 50..64 && (x / 6) % 3 != 2 && x in 16..(side - 16)
        when {
            border -> argb(230)
            text -> argb(30)
            else -> argb(150 + (y - 3) * 60 / (side - 6))
        }
    }

    private fun paste(px: IntArray, atX: Int, atY: Int, pattern: IntArray, pw: Int, ph: Int) {
        for (y in 0 until ph) {
            for (x in 0 until pw) {
                px[(atY + y) * w + (atX + x)] = pattern[y * pw + x]
            }
        }
    }

    private fun screenWith(vararg places: Pair<Int, Int>): Bitmap {
        val px = background()
        val c = control()
        for ((x, y) in places) paste(px, x, y, c, side, side)
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun templateOf(screen: Bitmap, atX: Int, atY: Int): Bitmap =
        Bitmap.createBitmap(screen, atX, atY, side, side)

    @Test
    fun theRunnerDoesNotPressWhenTheScreenHoldsTwoOfTheSameThing() {
        // Two identical controls and no taught position to decide by. This is the case that was a coin
        // flip before the gate: the walk keeps the first best and the run presses it.
        val screen = screenWith(42 to 81, 420 to 900)
        val template = templateOf(screen, 42, 81)
        val found = RunnerSearch.find(
            screen = TemplateMatcher.Screen(screen),
            template = template,
            mask = null,
            threshold = MatchThreshold.STEP
        )
        assertNull("a twin is not a match: the runner must not press either of them", found)
        assertTrue(
            "and the refusal says why, so a caller can tell it from an empty screen",
            RunnerSearch.refusedAsAmbiguous()
        )
    }

    @Test
    fun theRunnerTakesTheCopyWhereHeTaughtIt() {
        val screen = screenWith(42 to 81, 420 to 900)
        val template = templateOf(screen, 420, 900)
        val found = RunnerSearch.find(
            screen = TemplateMatcher.Screen(screen),
            template = template,
            mask = null,
            threshold = MatchThreshold.STEP,
            anchorFx = (420 + side / 2f) / w,
            anchorFy = (900 + side / 2f) / h
        )
        assertNotNull("the copy in his place is the answer", found)
        assertEquals(420f, found!!.x.toFloat(), 6f)
        assertEquals(900f, found.y.toFloat(), 6f)
        assertFalse("and nothing was refused", RunnerSearch.refusedAsAmbiguous())
    }

    @Test
    fun theRunnerStillFindsAControlThatIsOnTheScreenOnce() {
        // The gate must cost nothing on the ordinary screen: one control, found as before.
        val screen = screenWith(42 to 81)
        val template = templateOf(screen, 42, 81)
        val found = RunnerSearch.find(
            screen = TemplateMatcher.Screen(screen),
            template = template,
            mask = null,
            threshold = MatchThreshold.STEP
        )
        assertNotNull("a unique control is found", found)
        assertEquals(42f, found!!.x.toFloat(), 6f)
        assertFalse(RunnerSearch.refusedAsAmbiguous())
    }

    @Test
    fun thePriorIsWhatMakesALookCheapAndItIsPassedEveryFrame() {
        // The runner now passes the prior on every look, so this is the count that matters: a step
        // where it was taught costs a fraction of a full walk, and the full search is still behind it
        // on the same frame when it misses.
        val screen = screenWith(261 to 702)
        val template = templateOf(screen, 261, 702)
        RunnerSearch.find(TemplateMatcher.Screen(screen), template, null, MatchThreshold.STEP)
        val whole = TemplateMatcher.lastWalks
        assertTrue("precondition: the whole screen is a real walk: $whole", whole > 1000)

        val cheap = RunnerSearch.find(
            screen = TemplateMatcher.Screen(screen),
            template = template,
            mask = null,
            threshold = MatchThreshold.STEP,
            priorFx = (261 + side / 2f) / w,
            priorFy = (702 + side / 2f) / h
        )
        val near = TemplateMatcher.lastWalks
        assertNotNull("the prior finds it", cheap)
        assertTrue(
            "a prior look must cost a tenth of the walk or less: whole=$whole near=$near",
            whole >= near * 10
        )
    }

    @Test
    fun aPriorOnTheWindowWithNothingInItStillLetsTheGateRefuse() {
        // The prior narrows the walk; it must not become the decision. With the taught window empty,
        // the full search runs, sees both copies and refuses - the same answer as with no prior.
        val screen = screenWith(42 to 81, 420 to 900)
        val template = templateOf(screen, 42, 81)
        val found = RunnerSearch.find(
            screen = TemplateMatcher.Screen(screen),
            template = template,
            mask = null,
            threshold = MatchThreshold.STEP,
            priorFx = 0.5f,
            priorFy = 0.02f
        )
        assertNull("two twins and an empty window: nothing is pressed", found)
        assertTrue(RunnerSearch.refusedAsAmbiguous())
    }

    @Test
    fun anEmptyScreenIsNotAnAmbiguousOne() {
        // The two nulls a caller can get are different facts, and the runner's confirm-gone question
        // depends on telling them apart: nothing here is "gone", two twins are "cannot tell".
        // A flat screen on purpose: a textured one can hand the centre crop two placements above the
        // threshold, and then a picture that is simply absent is refused as ambiguous - a different
        // fact, and the one this test is not about.
        val flat = IntArray(w * h) { argb(120) }
        val empty = Bitmap.createBitmap(flat, w, h, Bitmap.Config.ARGB_8888)
        val template = templateOf(screenWith(42 to 81), 42, 81)
        val found = RunnerSearch.find(
            screen = TemplateMatcher.Screen(empty),
            template = template,
            mask = null,
            threshold = MatchThreshold.STEP
        )
        assertNull("nothing on the screen is a miss", found)
        assertFalse("and it is not a refusal for ambiguity", RunnerSearch.refusedAsAmbiguous())
    }
}
