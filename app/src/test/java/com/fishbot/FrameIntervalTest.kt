package com.fishbot

import com.fishbot.capture.FishAccessibilityService
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How often the recorder asks for a screenshot.
 *
 * The system refuses a screenshot taken sooner than 333 ms after the last one (error 1), so a request
 * every 250 ms did not buy four frames a second: it bought two, plus a refusal on the status line for
 * every other request. The recording interval has to sit above the floor, and the idle one above the
 * recording one.
 */
class FrameIntervalTest {

    /** The framework's own floor, from AccessibilityService.takeScreenshot. */
    private val floorMs = 333L

    @Test
    fun recordingNeverAsksFasterThanTheSystemAllows() {
        assertTrue(
            "recording asks every ${FishAccessibilityService.FRAME_INTERVAL_RECORDING_MS} ms, under the " +
                "system's ${floorMs} ms floor, so every other request is refused",
            FishAccessibilityService.FRAME_INTERVAL_RECORDING_MS >= floorMs
        )
    }

    @Test
    fun recordingIsFasterThanIdleAndIdleIsOverTheFloorToo() {
        assertTrue(
            "recording is not faster than idle",
            FishAccessibilityService.FRAME_INTERVAL_RECORDING_MS < FishAccessibilityService.FRAME_INTERVAL_MS
        )
        assertTrue(
            "idle asks faster than the system allows",
            FishAccessibilityService.FRAME_INTERVAL_MS >= floorMs
        )
    }
}
