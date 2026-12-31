package com.fishbot

import com.fishbot.capture.CaptureService
import com.fishbot.record.LiveStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A capture he paused says so on the page.
 *
 * The pause had no surface on home: a paused session is still a running one, so the badge stayed
 * green, the card's word stayed the press that stops it, and the counts simply stopped moving. The
 * one sentence that named the state sat in a branch nothing could reach, because it was ordered
 * after the branch for the state that is always true at the same time.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveStatusPausedTest {

    @Test
    fun aPausedCaptureIsSaidOnThePage() {
        val was = CaptureService.paused
        try {
            CaptureService.paused = false
            assertFalse(
                "nothing says paused while the capture is running",
                LiveStatus.lines().contains(LiveStatus.PAUSED_BY_HAND_LINE)
            )
            CaptureService.paused = true
            assertTrue(
                "a paused capture is not a silent one",
                LiveStatus.lines().contains(LiveStatus.PAUSED_BY_HAND_LINE)
            )
        } finally {
            CaptureService.paused = was
        }
    }
}
