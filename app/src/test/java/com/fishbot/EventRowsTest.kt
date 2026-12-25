package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The events window: rows are taught as he finds them, named by what he read off the screen, and a
 * row that is not on the screen today is simply not there. Nothing is invented and nothing is
 * renamed by guesswork.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class EventRowsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun steps(n: Int): List<EventRecorder.Step> = (0 until n).map { i ->
        EventRecorder.Step("step-$i", Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888), 1)
    }

    @Test
    fun aFreshInstallHasNoRowsAtAll() {
        // Nothing is seeded: a row exists only because he made it.
        assertTrue(EventRows.list(context).isEmpty())
    }

    @Test
    fun aTaughtPathAndItsStepsStayApartAndThePathConfirmsTheSelection() {
        val id = "underwater-spear"
        EventRows.rename(context, id, "الصيد بالرمح تحت الماء")
        assertTrue(EventRows.saveSteps(context, id, "", EventRows.KIND_PATH, steps(3)))
        val afterPath = EventRows.get(context, id)!!
        assertEquals(3, afterPath.path.size)
        assertFalse(afterPath.playTaught)
        // Inside steps never run from the path alone: with nothing taught inside there is nothing
        // for the autopilot to play.
        assertNull(afterPath.autoPlayEvent)
        // The step before متابعة is the row itself: its picture must be gone before متابعة runs.
        assertEquals(1, afterPath.autoPathEvent?.confirmGoneAfter)

        assertTrue(EventRows.saveSteps(context, id, "", EventRows.KIND_PLAY, steps(2)))
        val both = EventRows.get(context, id)!!
        assertEquals(3, both.path.size)
        assertEquals(2, both.play.size)
        // The name survives a save that was given no name.
        assertEquals("الصيد بالرمح تحت الماء", both.name)
        // And teaching the inside switches the row on - «و اربطهم كلهم بالبوت الاوتو عشان مش كل حدث
        // يقف لوحده» - so the inside is runnable now that it has been taught, and only now.
        assertNotNull(both.autoPlayEvent)
    }

    @Test
    fun clearingOneSideLeavesTheOtherAndRemovingTakesTheRowAway() {
        val id = "underwater-spear"
        EventRows.rename(context, id, "الصيد بالرمح تحت الماء")
        EventRows.saveSteps(context, id, "", EventRows.KIND_PATH, steps(2))
        EventRows.saveSteps(context, id, "", EventRows.KIND_PLAY, steps(2))
        assertTrue(EventRows.clear(context, id, EventRows.KIND_PATH))
        val row = EventRows.get(context, id)!!
        assertFalse(row.pathTaught)
        assertTrue(row.playTaught)
        assertTrue(EventRows.remove(context, id))
        assertNull(EventRows.get(context, id))
    }
}
