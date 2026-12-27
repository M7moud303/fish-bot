package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.BotConfigLoader
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The config is read once and a change to it is seen at once.
 *
 * load() is called on the accessibility thread for every tap and every swipe, and it used to read
 * and parse config.json from the disk each time. What matters as much as the saving is the other
 * half: a setting he changes must be the setting the next gesture uses. A cached autopilot flag
 * that outlives the switch that turned it off is worse than a re-parse, so every writer drops the
 * cache and the file's own size and time are checked on every call.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BotConfigCacheTest {

    private lateinit var context: Context

    private val config: File get() = File(context.filesDir, "config.json")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        config.delete()
        BotConfigLoader.invalidate()
        config.writeText(JSONObject().put("tapDurationMs", 60).put("autopilot", false).toString(2))
        BotConfigLoader.invalidate()
    }

    @Test
    fun aSecondLoadIsTheCachedAnswerAndNotANewParse() {
        val first = BotConfigLoader.load(context)
        val second = BotConfigLoader.load(context)

        assertEquals(60L, first.tapDurationMs)
        assertSame("the second load must not parse the file again", first, second)
    }

    @Test
    fun aWriteThroughTheAppIsSeenOnTheVeryNextLoad() {
        BotConfigLoader.load(context)                    // fill the cache with the old values
        assertTrue(BotConfigLoader.setNumericSetting(context, "tapDurationMs", 300.0))

        assertEquals(300L, BotConfigLoader.load(context).tapDurationMs)
    }

    @Test
    fun theAutopilotSwitchIsSeenAtOnce() {
        BotConfigLoader.load(context)
        assertFalse(BotConfigLoader.load(context).autopilot)

        assertTrue(BotConfigLoader.setAutopilot(context, true))

        assertTrue("a stale autopilot flag is the one thing this cache must never do",
            BotConfigLoader.load(context).autopilot)
    }

    @Test
    fun aChangeMadeOutsideTheAppIsSeenOnTheNextLoad() {
        BotConfigLoader.load(context)
        config.writeText(JSONObject().put("tapDurationMs", 120).put("autopilot", false).toString(2))
        config.setLastModified(config.lastModified() + 5000)

        assertEquals(120L, BotConfigLoader.load(context).tapDurationMs)
    }

    @Test
    fun aConfigThatDisappearsFallsBackToTheShippedDefaults() {
        BotConfigLoader.setNumericSetting(context, "tapDurationMs", 300.0)
        assertEquals(300L, BotConfigLoader.load(context).tapDurationMs)   // cached at 300
        config.delete()

        // The shipped assets/config.json is what answers now, and it says 60: the cache did not.
        assertEquals(60L, BotConfigLoader.load(context).tapDurationMs)
    }
}
