package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.BotConfig
import com.fishbot.store.BotConfigLoader
import com.fishbot.store.GameProfiles
import com.fishbot.ui.Surface
import com.fishbot.ui.Theme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The page material, read from the values the drawables are built from.
 *
 * The night card is a dark fill; on a light ground the same fill is a card he cannot see. These read
 * the numbers after the theme is applied, so a page material that never learned about day fails
 * here rather than in a render nobody looked at.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SurfacePaletteTest {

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
    fun thePageMaterialIsLightInDaylightAndDarkAtNight() {
        // The app is pinned to night («الغي الوضع النهاري خالص لحد ما التطبيق يستقر»), so the
        // palette is asked directly here: the pin is checked separately below, and asking
        // Theme.wrap for day would test the pin, not the colours.
        Surface.applyTheme(false)
        val nightRow = Surface.ROW_FILL
        val nightControl = Surface.SECONDARY_FILL

        Surface.applyTheme(true)
        val dayRow = Surface.ROW_FILL
        val dayControl = Surface.SECONDARY_FILL

        assertNotEquals("the row material must not be the night fill in day", nightRow, dayRow)
        assertNotEquals("the control material must not be the night fill in day", nightControl, dayControl)
        assertTrue(
            "the day row must be light: white with most of its alpha",
            android.graphics.Color.red(dayRow) > 200 && android.graphics.Color.alpha(dayRow) > 140
        )
        assertTrue(
            "the night row must stay dark",
            android.graphics.Color.red(nightRow) < 80
        )
    }

    @Test
    fun thePinKeepsDayOut() {
        BotConfigLoader.setTheme(context, BotConfig.THEME_DAY)
        Theme.wrap(context)
        assertFalse("a stored day choice must not turn the app light while the pin is on", Surface.day)
    }
}
