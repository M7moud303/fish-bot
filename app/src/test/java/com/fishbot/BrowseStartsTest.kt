package com.fishbot

import android.content.Intent
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The page has to come up. A wrap that reparented its content made it crash on open with an
 * uninitialised lateinit; this test fails the moment that comes back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrowseStartsTest {

    @Test
    fun theBrowsePageOpensWithoutCrashing() {
        val intent = Intent(RuntimeEnvironment.getApplication(), com.fishbot.ui.BrowseActivity::class.java)
            .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_LEVEL, com.fishbot.ui.BrowseActivity.LEVEL_TREE)
        val activity = Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java, intent).setup().get()
        assertNotNull(activity)
        assertNotNull(activity.window.decorView)
    }
}
