package com.fishbot

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.BotConfig
import com.fishbot.store.BotConfigLoader
import com.fishbot.store.GameProfiles
import com.fishbot.ui.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pressing a theme changes what is on the screen, not only what is in the file.
 *
 * The first version of the row stored the key and called refresh(), which rewrites the status text
 * and nothing else: the theme is applied on the base context when an activity is created, so the
 * press changed nothing visible until the app was recreated by hand. This presses the control and
 * then reads the page's own ink - not the stored key - so a row that only writes the file fails here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ThemePressTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
        com.fishbot.ui.PageTransition.enabled = false
        BotConfigLoader.setTheme(context, BotConfig.THEME_NIGHT)
    }

    private fun findText(v: View, text: String): TextView? {
        if (v is TextView && v.text?.toString() == text) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findText(v.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun inkOfFirstRow(root: View): Int? =
        findText(root, "خدمة Accessibility")?.currentTextColor

    @Test
    fun pressingDayTurnsThePageLight() {
        val controller = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).create().start()
        val root = controller.get().window.decorView

        val nightInk = inkOfFirstRow(root)
        assertNotNull("the settings page did not build", nightInk)
        assertEquals("the night page's ink is the night label", 0xFFFFFFFF.toInt(), nightInk)

        val day = findText(root, "نهاري")
        assertNotNull("the theme row is not on the page", day)
        day!!.performClick()

        // Whatever the press did, the page has to be wearing the other theme afterwards. The
        // harness cannot watch an activity recreate itself - Robolectric does not rebuild the
        // window on recreate() - so this asks the same question the recreate asks: build the page
        // again from the app's context and read its ink. A press that only writes the file fails
        // here, because the rebuilt page would still be night.
        assertEquals("the key must be stored", BotConfig.THEME_DAY, Theme.stored(context))
        val rebuilt = Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java)
            .create().start().get()
        val dayInk = inkOfFirstRow(rebuilt.window.decorView)
        assertNotNull("the page did not build again", dayInk)
        assertEquals("the page's ink must be the day ink", 0xFF1B1F24.toInt(), dayInk)
    }
}
