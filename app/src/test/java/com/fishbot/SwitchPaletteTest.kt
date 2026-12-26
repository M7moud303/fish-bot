package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.BotConfig
import com.fishbot.store.BotConfigLoader
import com.fishbot.store.GameProfiles
import com.fishbot.ui.Theme
import dev.glasskit.GlassSwitch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The switch's palette, read from the widget rather than from a flag.
 *
 * The commit before this one said the off track knew about day mode and nothing set the flag, so in
 * daylight the track was still the night white frost - a knob with no track under it. A test that
 * only checked the flag existed would have passed. These read the two colours the paint actually
 * uses, through the same expression the paint reads.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SwitchPaletteTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    @After
    fun tearDown() {
        BotConfigLoader.setTheme(context, BotConfig.THEME_AUTO)
        Theme.wrap(context)
    }

    @Test
    fun theOffTrackIsTheDayPillInDaylightAndTheNightFrostAtNight() {
        // The app is pinned to night, so the kit is told the mode directly here: asking
        // Theme.wrap for day would test the pin rather than the two palettes.
        dev.glasskit.GlassSwitch.applyDayMode(true)
        val day = GlassSwitch(context).trackColours(on = false)

        dev.glasskit.GlassSwitch.applyDayMode(false)
        val night = GlassSwitch(context).trackColours(on = false)

        assertEquals("the day off track is the light pill", 0xFFECEFF3.toInt(), day.first)
        assertEquals("with its own rim-side bottom", 0xFFE3E7EC.toInt(), day.second)
        assertEquals("the night off track is the white frost", 0x2EFFFFFF, night.first)
        assertNotEquals("the two themes must not draw the same track", day.first, night.first)
    }

    @Test
    fun theOnTrackIsTheLockedGoldInBothThemes() {
        dev.glasskit.GlassSwitch.applyDayMode(true)
        val day = GlassSwitch(context).trackColours(on = true)
        dev.glasskit.GlassSwitch.applyDayMode(false)
        val night = GlassSwitch(context).trackColours(on = true)
        assertEquals("gold does not change with the light", day.first, night.first)
        assertEquals("the locked gold", 0xF2BE9335.toInt(), day.first)
    }
}
