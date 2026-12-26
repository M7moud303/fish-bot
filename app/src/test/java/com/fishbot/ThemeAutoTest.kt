package com.fishbot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * "auto" follows the phone, between calls, in the same process.
 *
 * The theme answer is partly remembered - the stored choice is cached so draw paths do not read
 * config.json per frame - and the phone's own setting is read every call. A cache of the *answer*
 * would freeze auto at whatever the first window saw; this is the test that fails if that happens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ThemeAutoTest {

    @Test
    fun autoFollowsThePhoneBetweenCalls() {
        // The night pin is his own decision («الغي الوضع النهاري خالص لحد ما التطبيق يستقر»), so it
        // is off here: this test is about the mechanism following the phone, not about the pin.
        val wasPinned = com.fishbot.ui.Theme.pinned
        com.fishbot.ui.Theme.pinned = false
        try {
        val ctx = RuntimeEnvironment.getApplication()
        assertEquals("the stored choice is auto by default", "auto", com.fishbot.ui.Theme.stored(ctx))
        assertTrue("a light phone is day", com.fishbot.ui.Theme.isDay(ctx))

        RuntimeEnvironment.setQualifiers("+night")
        assertFalse("the phone went night, so the answer follows", com.fishbot.ui.Theme.isDay(ctx))

        RuntimeEnvironment.setQualifiers("+notnight")
        assertTrue("and back again", com.fishbot.ui.Theme.isDay(ctx))
        } finally {
            com.fishbot.ui.Theme.pinned = wasPinned
        }
    }
}
