package com.fishbot

import com.fishbot.capture.FishAccessibilityService
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Where the recording marker goes.
 *
 * The marker layer is attached for a recording session and nothing else, and until now nothing ever
 * told it where a gesture happened - it was added to the window and painted nothing, so he taught a
 * step with no dot to show what had been recorded. The rule is one dot for a tap and two for a swipe,
 * and it is pure so it can be checked without a service, a window or a touch.
 */
class TapMarkerTest {

    @Test
    fun aTapMarksOnePointAtTheTap() {
        val points = FishAccessibilityService.markerPoints(120f, 340f, 120f, 340f)
        assertEquals("a tap marked more than one point", 1, points.size)
        assertArrayEquals(floatArrayOf(120f, 340f), points[0], 0.001f)
    }

    @Test
    fun aSwipeMarksWhereItStartedAndWhereItEnded() {
        val points = FishAccessibilityService.markerPoints(10f, 20f, 30f, 40f)
        assertEquals("a swipe did not mark both ends", 2, points.size)
        assertArrayEquals(floatArrayOf(10f, 20f), points[0], 0.001f)
        assertArrayEquals(floatArrayOf(30f, 40f), points[1], 0.001f)
    }
}
