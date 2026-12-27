package com.fishbot

import android.view.View
import com.fishbot.ui.GalleryPage
import com.fishbot.ui.HomeActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.ExecutorService

/**
 * The gallery opened over home is let go when it closes.
 *
 * Every page over home stands inside a BackdropHost, so the gallery is a grandchild of the door. The
 * close looked at the door's direct children, found nothing, and removed the view anyway: the page's
 * back callback stayed on top of home's - so back on home did nothing for the rest of the session -
 * and its two-thread pool and thumbnail cache were never shut down, once per open.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GalleryDetachTest {

    private fun home(): HomeActivity {
        val a = Robolectric.buildActivity(HomeActivity::class.java).create().start().get()
        val v: View = a.window.decorView
        val dm = v.resources.displayMetrics
        v.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        return a
    }

    private fun find(v: View): GalleryPage? = when (v) {
        is GalleryPage -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
        else -> null
    }

    /** The page's own loader, which detach() shuts down. */
    private fun loader(page: GalleryPage): ExecutorService {
        val field = GalleryPage::class.java.getDeclaredField("loader").apply { isAccessible = true }
        return field.get(page) as ExecutorService
    }

    @Test
    fun closingTheGalleryLetsThePageGo() {
        val a = home()
        a.openGalleryPage()
        val door = a.pageOverHomeForTest()
        assertNotNull("the gallery is standing over home", door)
        val page = find(door!!)
        assertNotNull("the gallery page is inside the door, under its backdrop", page)
        assertFalse("it starts live", loader(page!!).isShutdown)

        a.onBackPressed()

        assertNull("the door is gone", a.pageOverHomeForTest())
        assertTrue("and the page was detached, not just removed", loader(page).isShutdown)
    }

    @Test
    fun openingItTwiceDetachesTheFirstOne() {
        val a = home()
        a.openGalleryPage()
        val first = find(a.pageOverHomeForTest()!!)!!
        a.onBackPressed()
        a.openGalleryPage()

        assertTrue("the first page is shut down", loader(first).isShutdown)
        val second = find(a.pageOverHomeForTest()!!)!!
        assertFalse("the second one is live", loader(second).isShutdown)
    }
}
