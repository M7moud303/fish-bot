package com.fishbot

import android.content.ComponentName
import android.content.pm.ActivityInfo
import com.fishbot.ui.BrowseActivity
import com.fishbot.ui.GalleryActivity
import com.fishbot.ui.HomeActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A second tap on a door lands on the window that is already opening.
 *
 * The doors sit a tap apart on home and the windows were `standard`, so two quick taps stacked two
 * of them: two galleries, each listing every recorded frame, each able to delete, and two backs to
 * get home. Read from the merged manifest, which is what the phone actually installs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DoorSingleTopTest {

    private fun mode(cls: Class<*>): Int {
        val app = RuntimeEnvironment.getApplication()
        return app.packageManager.getActivityInfo(ComponentName(app, cls), 0).launchMode
    }

    @Test
    fun everyWindowIsSingleTop() {
        assertEquals("the gallery door", ActivityInfo.LAUNCH_SINGLE_TOP, mode(GalleryActivity::class.java))
        assertEquals("the events door", ActivityInfo.LAUNCH_SINGLE_TOP, mode(BrowseActivity::class.java))
        assertEquals("home itself", ActivityInfo.LAUNCH_SINGLE_TOP, mode(HomeActivity::class.java))
    }
}
