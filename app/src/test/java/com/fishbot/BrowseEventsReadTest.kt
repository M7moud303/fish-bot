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

    private fun page(): BrowsePage {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val p = BrowsePage(Host(activity), null)
        p.attach()
        return p
    }

    @Test
    fun theBuildDoesNotReadTheFolderAndTheWorkerDoes() {
        writeEvent("a.json")
        writeEvent("b.json")
        val p = page()
        // The build asked for the events and got nothing: the read is on a worker.
        assertEquals("the page's own build must not read the folder", 0, p.readCountForTest)
        awaitRead(p, 1)
        assertEquals(1, p.readCountForTest)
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
