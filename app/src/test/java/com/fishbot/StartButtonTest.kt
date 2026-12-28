package com.fishbot

import com.fishbot.ui.Gates
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The one start button: the judgement in one place, and it names what is missing instead of leaving
 * him to read six switches as a checklist.
 */
class StartButtonTest {

    @Test
    fun withNothingInTheWayItStarts() {
        val b = Gates.startButton(running = false, serviceUp = true, notifications = true, rows = 3)
        assertEquals("ابدأ", b.title)
        assertEquals(Gates.Opens.START, b.opens)
    }

    @Test
    fun aShutServiceIsNamedAndItsPressOpensIt() {
        val b = Gates.startButton(running = false, serviceUp = false, notifications = true, rows = 3)
        assertEquals("ابدأ", b.title)
        assertEquals(Gates.Opens.SERVICE, b.opens)
        assertEquals(true, b.subtitle.contains("الخدمة"))
    }

    @Test
    fun notificationsComeAfterTheService() {
        val b = Gates.startButton(running = false, serviceUp = true, notifications = false, rows = 3)
        assertEquals(Gates.Opens.NOTIFICATIONS, b.opens)
        assertEquals(true, b.subtitle.contains("الإشعارات"))
        // Both shut: the button names the one a press would actually open, in the gates' own order.
        val both = Gates.startButton(running = false, serviceUp = false, notifications = false, rows = 3)
        assertEquals(Gates.Opens.SERVICE, both.opens)
    }

    @Test
    fun withNothingTaughtThePressIsTheTeach() {
        val b = Gates.startButton(running = false, serviceUp = true, notifications = true, rows = 0)
        assertEquals(Gates.Opens.TEACH, b.opens)
        assertEquals("سجّل حدث الأول", b.title)
    }

    @Test
    fun aLiveSessionIsStoppedByTheSameButton() {
        val b = Gates.startButton(running = true, serviceUp = true, notifications = true, rows = 3)
        assertEquals("إيقاف", b.title)
        assertEquals(Gates.Opens.STOP, b.opens)
    }
}
