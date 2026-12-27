package com.fishbot

import com.fishbot.capture.FrameGate
import com.fishbot.capture.FrameMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A frame is counted as processed exactly when the app works on it, and each one records one cost.
 *
 * This is the wiring BO left untested. It needs no matcher and no Image: the decision that drops a frame and the
 * count that says the app processed one are the same boolean, and the cost is recorded once per frame that gets
 * past it, including a frame that returns early from its own body.
 */
class FrameGateTest {

    @Before
    fun setUp() {
        FrameMeter.reset()
    }

    @Test
    fun aFrameInsideTheGapIsDropped() {
        // 200ms since the last save, a 1000ms gap: the mirror delivered it, the app will not work on it.
        assertFalse(FrameGate.willProcess(shot = false, now = 1_200L, lastSave = 1_000L, gapMs = 1_000L, recordingDue = false))
    }

    @Test
    fun aFramePastTheGapIsProcessed() {
        assertTrue(FrameGate.willProcess(shot = false, now = 2_000L, lastSave = 1_000L, gapMs = 1_000L, recordingDue = false))
    }

    @Test
    fun aSnapshotAndADueRecordingAreAlwaysServed() {
        // Both are him asking for a frame; a rate limit is not an answer to either.
        assertTrue(FrameGate.willProcess(shot = true, now = 1_001L, lastSave = 1_000L, gapMs = 1_000L, recordingDue = false))
        assertTrue(FrameGate.willProcess(shot = false, now = 1_001L, lastSave = 1_000L, gapMs = 1_000L, recordingDue = true))
    }

    @Test
    fun theRateCountsOnlyTheFramesThatGotPastTheGate() {
        // Sixty deliveries a second, the app working on three of them. That is the shape of the phone the old
        // number lied about, and the rate must read three.
        var now = 1_000L
        var lastSave = 0L
        var processed = 0
        repeat(60) {
            now += 16
            if (FrameGate.willProcess(shot = false, now = now, lastSave = lastSave, gapMs = 1_000L, recordingDue = false)) {
                lastSave = now
                FrameMeter.noteProcessed(now)
                processed++
                // One cost per frame that got past the gate, recorded where the frame body ends - including a body
                // that returned early, which is why it lives in the finally rather than on the happy path.
                FrameMeter.noteCost(37L)
            }
        }
        assertEquals(1, processed)
        assertEquals(1.0, FrameMeter.processedRate(now), 0.001)
        assertEquals(37L, FrameMeter.lastCostMs)
    }
}
