package com.fishbot

import com.fishbot.capture.screenshotRefusalLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The one status line that has to tell a protected screen from a throttle from lost access.
 *
 * The numbers were read as if they were a different list, so a capture loop asking faster than the
 * system allows (3) was shown as «خدمة Accessibility مش مفعّلة صح» - sending him to a system setting
 * that was already fine - and lost access (2) as a screen that is not there. These cases pin each
 * code to the platform's meaning, and pin the three sentences that matter apart from each other.
 */
class ScreenshotRefusalTest {

    @Test
    fun everyCodeGetsThePlatformsMeaning() {
        assertEquals("internal error", "التصوير وقع من جوه النظام", screenshotRefusalLine(1))
        assertEquals("no accessibility access", "خدمة Accessibility مش مفعّلة صح", screenshotRefusalLine(2))
        assertEquals(
            "interval too short - the one a 340ms loop actually hits",
            "بطلب صور أسرع من اللي النظام بيسمح بيه",
            screenshotRefusalLine(3)
        )
        assertEquals("invalid display", "الشاشة اللي بحاول أصورها مش موجودة", screenshotRefusalLine(4))
        assertEquals("invalid window (Android 14+)", "النافذة اللي بحاول أصورها مش موجودة", screenshotRefusalLine(5))
        assertEquals("secure window (Android 14+)", "النافذة دي محمية من التصوير", screenshotRefusalLine(6))
        assertEquals("anything else", "النظام رفض التصوير", screenshotRefusalLine(99))
    }

    @Test
    fun theThreeSentencesHeActsOnAreNotTheSameSentence() {
        assertNotEquals(screenshotRefusalLine(2), screenshotRefusalLine(3))
        assertNotEquals(screenshotRefusalLine(3), screenshotRefusalLine(6))
        assertNotEquals(screenshotRefusalLine(2), screenshotRefusalLine(6))
    }
}
