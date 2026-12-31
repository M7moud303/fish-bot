package com.fishbot

import android.app.Activity
import android.content.Intent
import com.fishbot.store.AccountStore
import com.fishbot.ui.BrowsePage
import com.fishbot.ui.PageHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The tree's event files are read off the main thread, once per folder state.
 *
 * The read - list the folder, read every file, parse every file - used to happen inside the page's
 * build, on the tap that opens the door. It runs on a worker now, the page renders again when it
 * lands, and the cache is keyed on the folder's own state so nothing has to remember to invalidate
 * it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BrowseEventsReadTest {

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

    private val context get() = org.robolectric.RuntimeEnvironment.getApplication()

    private fun writeEvent(name: String) {
        val dir = AccountStore.eventsDir(context, AccountStore.active(context))
        File(dir, name).writeText("{\"id\":\"$name\",\"name\":\"$name\",\"steps\":[]}")
    }

    private fun awaitRead(page: BrowsePage, atLeast: Int) {
        val deadline = System.currentTimeMillis() + 5_000L
        while (page.readCountForTest < atLeast && System.currentTimeMillis() < deadline) Thread.sleep(10L)
    }

    /**
     * The page at the level that reads the events.
     *
     * The tree level lists accounts and doors; the events of an account are read at the account
     * level, which is where the folder read happens now. The test opened the tree and asked it for a
     * read it never does - so the read count stayed at zero and the test was the thing that was
     * wrong, not the worker.
     */
    private fun page(): BrowsePage {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val args = Intent().putExtra(
            BrowsePage.EXTRA_LEVEL, BrowsePage.LEVEL_ACCOUNT
        ).putExtra(
            BrowsePage.EXTRA_ACCOUNT, AccountStore.active(activity)
        )
        val p = BrowsePage(Host(activity), args)
        p.attach()
        return p
    }

    @Test
    fun theBuildDoesNotReadTheFolderAndTheWorkerDoes() {
        writeEvent("a.json")
        writeEvent("b.json")
        val p = page()
        // The read is on a worker, and the worker can finish before this line runs - so the claim is
        // where it ran, not how many had finished by the time the build returned.
        awaitRead(p, 1)
        assertEquals(1, p.readCountForTest)
        assertTrue(
            "the folder was read on «${p.lastReadThreadForTest}», which is the main thread",
            p.lastReadThreadForTest != "main" && p.lastReadThreadForTest.isNotEmpty()
        )
        // A second build with the folder unchanged reads nothing again.
        p.buildForTest()
        assertEquals("the same folder state is read once", 1, p.readCountForTest)
        // A new event moves the folder, so the next build reads it again.
        writeEvent("c.json")
        p.buildForTest()
        awaitRead(p, 2)
        assertTrue("a changed folder is read again", p.readCountForTest >= 2)
    }
}
