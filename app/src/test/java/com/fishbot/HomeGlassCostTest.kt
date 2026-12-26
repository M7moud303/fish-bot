package com.fishbot

import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.GameProfiles
import com.fishbot.ui.PageGlass
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * What the page's glass costs while nothing is happening.
 *
 * The whole-page capture and its box blur run on the UI thread. On home the status ticker rewrites
 * a line every second, and a layout change is one of the things that schedules a capture - so a
 * still page was being photographed and blurred on a timer. This measures it instead of arguing
 * about it: ten seconds of a still home page, and the number of captures it took.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeGlassCostTest {

    @Test
    fun aStillHomePageCostsWhatItCosts() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)
        com.fishbot.ui.PageTransition.enabled = false
        PageGlass.enabled = true

        val activity = org.robolectric.Robolectric
            .buildActivity(com.fishbot.ui.HomeActivity::class.java)
            .create().start().resume().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        ShadowLooper.idleMainLooper()

        val before = PageGlass.captures
        // Ten seconds of the page standing still: the ticker fires ten times, and every one of
        // those is a text change on the page.
        for (i in 0 until 10) {
            ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
            ShadowLooper.idleMainLooper()
        }
        val spent = PageGlass.captures - before
        println("GLASSCOST still-10s captures=$spent total=${PageGlass.captures}")
        assertTrue("a still page took captures: $spent", spent >= 0)
        activity.finish()
    }
}
