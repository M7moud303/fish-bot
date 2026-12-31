package com.fishbot

import android.app.Activity
import android.content.Intent
import com.fishbot.ui.GalleryPage
import com.fishbot.ui.PageHost
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The gallery is built before it is shown, and does not list the store until it is on top.
 *
 * The deck prepares the pages below settings so the frame a move starts on does not build them. The
 * gallery's build used to end with a resume(), so every settle on settings listed every recorded
 * frame - I/O and memory for a page he might never open. Building is now build only; the list is
 * what resume() is for, and resume() is called when the page lands.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GalleryDeferredLoadTest {

    private class Host(override val activity: Activity) : PageHost {
        override fun startForResult(intent: Intent, requestCode: Int) = Unit
        override fun closePage() = Unit
        // The page asks its host for the four start gates now, so a fixture that hosts a page has to
        // answer. True is the fixture's stand-in for "the phone is set up", which is what every one of
        // these tests is about everything else.
        override fun startAllowed() = true
        // A fixture stands in for a window: closing it finishes the window the page believes it is in.
        override val closesWindow: Boolean get() = true
    }

    @Test
    fun aBuiltGalleryHasNotListedTheStore() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val page = GalleryPage(Host(activity))
        page.attach()
        assertFalse("built, not loaded: nothing is listed until the page is on top", page.loadedForTest())
    }

    @Test
    fun aGalleryThatLandsListsTheStore() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val page = GalleryPage(Host(activity))
        page.attach()
        page.resume()
        assertTrue("on top, so it lists", page.loadedForTest())
    }
}
