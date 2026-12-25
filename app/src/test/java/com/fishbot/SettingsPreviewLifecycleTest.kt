package com.fishbot

import android.view.View
import com.fishbot.capture.CaptureService
import com.fishbot.ui.HomeActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The settings page's preview has a stop, not only a start.
 *
 * resume() asks the capture service to write last.jpg every second for the live preview, and pause()
 * is what turns that off. Nothing called pause(), so the service kept writing for a page that was
 * not on screen for as long as the app was open. These assert the moments: the page asks while it is
 * up, stops when it leaves for a deeper page, starts again when it comes back, and stops when the
 * window goes to the background.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsPreviewLifecycleTest {

    private fun home(): Pair<ActivityController<HomeActivity>, HomeActivity> {
        val controller = Robolectric.buildActivity(HomeActivity::class.java).create().start()
        val a = controller.get()
        val v = a.window.decorView
        val dm = v.resources.displayMetrics
        v.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        a.buildSettingsForTest()
        return controller to a
    }

    @Test
    fun theDeckRestingOnHomeDoesNotWantThePreview() {
        val (_, a) = home()
        assertNotNull(a.deckForTest())
        // The page is built on the first frame, while home is the page he is looking at. Nothing is
        // looking at the preview then, so the service must not be writing it.
        assertFalse(
            "built is not live: nothing is on the settings page yet",
            CaptureService.isPreviewWanted()
        )
    }

    @Test
    fun goingToTheBackgroundStopsThePreview() {
        val (controller, a) = home()
        a.deckForTest()!!.onSettled?.invoke(1)
        assertTrue("resting on settings, so the preview is on to be stopped", CaptureService.isPreviewWanted())
        controller.pause()
        assertFalse(
            "the service must not keep writing last.jpg behind a backgrounded app",
            CaptureService.isPreviewWanted()
        )
    }

    @Test
    fun leavingForADeeperPageStopsThePreviewAndComingBackStartsIt() {
        val (_, a) = home()
        val deck = a.deckForTest()!!
        // The landings the deck reports, which is what HomeActivity listens to.
        deck.onSettled?.invoke(1)
        assertTrue("resting on settings, so the preview is wanted", CaptureService.isPreviewWanted())
        deck.onSettled?.invoke(2)
        assertFalse("a page above settings means nothing is looking at the preview", CaptureService.isPreviewWanted())
        deck.onSettled?.invoke(1)
        assertTrue("back on settings, so the preview is wanted again", CaptureService.isPreviewWanted())
    }

    @Test
    fun theActivityCountsTheSettingsPageItBuilt() {
        val (_, a) = home()
        assertEquals("the page is held, not just built and forgotten", 1, a.debugPageCount())
    }
}
