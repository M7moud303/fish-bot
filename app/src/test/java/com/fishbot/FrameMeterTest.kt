package com.fishbot

import com.fishbot.capture.FrameMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The cost is the whole frame, and the rate is the frames the app processed.
 *
 * Both numbers used to measure something else: the cost stopped before the search, which is most of a frame, and
 * the rate counted the mirror's callbacks, which arrive at the display's rate whether or not anything is
 * processed. On a hot phone the page read «30-60 fps · 8 ms» while the bot ran at one to five frames a second -
 * a diagnostic that says a weak phone is fine.
 */
class FrameMeterTest {

    @Before
    fun setUp() {
        FrameMeter.reset()
    }

    @Test
    fun theCostOfAFrameBodyIncludesTheWorkInsideIt() {
        // What a caller measures around the whole body: the frame here is a fifty millisecond sleep, which is
        // the shape of a frame whose search dominates. The meter must record that, not the part before it.
        val t0 = System.currentTimeMillis()
        Thread.sleep(50)
        FrameMeter.noteCost(System.currentTimeMillis() - t0)
        assertTrue("a 50ms body must not read as less: ${FrameMeter.lastCostMs}", FrameMeter.lastCostMs >= 50)
    }

    @Test
    fun beforeTheFirstFrameFinishesThereIsNoCost() {
        // -1, not 0: a frame that has not finished has no cost, and zero is a measurement.
        assertEquals(-1L, FrameMeter.lastCostMs)
    }

    @Test
    fun callbacksDoNotCountAsProcessedFrames() {
        // The mirror fires sixty times a second while the app processes three. The rate he reads is the second.
        var t = 1_000L
        repeat(60) {
            FrameMeter.noteCallback(t)
            t += 16
        }
        repeat(3) {
            FrameMeter.noteProcessed(t)
            t += 200
        }
        assertEquals(3.0, FrameMeter.processedRate(t), 0.001)
        assertTrue("the callback rate is kept, separately: ${FrameMeter.callbackRate(t)}", FrameMeter.callbackRate(t) >= 5.0)
    }

    @Test
    fun theWindowOnlyHoldsTheLastSecond() {
        var t = 1_000L
        repeat(5) {
            FrameMeter.noteProcessed(t)
            t += 100
        }
        // Two seconds later, nothing is in the window: a run that stopped must read as zero, not as its last rate.
        assertEquals(0.0, FrameMeter.processedRate(t + 2_000), 0.001)
    }
}
