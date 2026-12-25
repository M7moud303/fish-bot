package com.fishbot

import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.BotConfig
import com.fishbot.store.BotConfigLoader
import com.fishbot.ui.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The pin decides the theme while it is on. The stored choice is remembered for the day the pin is
 * lifted, and the phone's own theme is not consulted at all - that combination is the one that was
 * broken: a stored "auto" on a light phone took every day branch inside a night-only app.
 */
@RunWith(RobolectricTestRunner::class)
class ThemePinTest {

    @Test
    fun aLightPhoneStoredAsAutoStillAnswersNightWhilePinned() {
        val base = ApplicationProvider.getApplicationContext<android.app.Application>()
        BotConfigLoader.setTheme(base, BotConfig.THEME_AUTO)
        val config = Configuration(base.resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            Configuration.UI_MODE_NIGHT_NO
        val light = base.createConfigurationContext(config)
        assertFalse("pinned night must not answer day on a light phone", Theme.isDay(light))
        // Remembered, not consulted: the loader still reads his own value back, so lifting the pin
        // restores it. Read through the loader rather than Theme's cache, which another window in
        // this process has already filled.
        assertEquals(
            "the stored choice must still be remembered for when the pin is lifted",
            BotConfig.THEME_AUTO, BotConfigLoader.load(light).theme
        )
    }
}
