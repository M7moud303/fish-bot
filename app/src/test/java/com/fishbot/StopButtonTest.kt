package com.fishbot

import com.fishbot.safety.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A run with no stop control is refused before it starts.
 *
 * The notification is how a run is stopped once the game is in front. The bubble is a second control he
 * may not have, and the events page's starts never pass the settings gates - so a phone with
 * notifications off used to run the bot with no button anywhere that stops it.
 */
class StopButtonTest {

    @Test
    fun aStartWithNotificationsOffIsRefusedInHisWords() {
        assertEquals(
            "الإشعارات مقفولة — من غيرها مفيش زرار إيقاف، فعّلهم من إعدادات التطبيق",
            SafetyCheck.stopButtonLine(notificationsEnabled = false)
        )
    }

    @Test
    fun aStartWithNotificationsOnSaysNothing() {
        assertNull(SafetyCheck.stopButtonLine(notificationsEnabled = true))
    }

    @Test
    fun aChannelSwitchedOffOnItsOwnIsTheSameRefusal() {
        // The app-level switch can be on while this channel is at IMPORTANCE_NONE, and then every
        // notify is dropped: the same run with no stop button.
        assertEquals(
            "الإشعارات مقفولة — من غيرها مفيش زرار إيقاف، فعّلهم من إعدادات التطبيق",
            SafetyCheck.stopButtonLine(notificationsEnabled = true, channelBlocked = true)
        )
    }

    /**
     * The gate asks the service's two questions, not one of them.
     *
     * A blocked capture channel used to pass every gate, so the button promised a start, the consent
     * prompt was answered, and the service refused and stopped itself: the refusal arrived after the
     * one system dialog the start costs.
     */
    @Test
    fun theGatesNotificationQuestionIsTheServicesTwoQuestions() {
        assertTrue(SafetyCheck.runNotificationOn(notificationsEnabled = true, channelBlocked = false))
        assertFalse(SafetyCheck.runNotificationOn(notificationsEnabled = true, channelBlocked = true))
        assertFalse(SafetyCheck.runNotificationOn(notificationsEnabled = false, channelBlocked = false))
    }
}
