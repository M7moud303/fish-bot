package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.StopWhy
import com.fishbot.store.AccountStore
import com.fishbot.store.EventStore
import com.fishbot.store.GameProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A stop the app caused still says where it stopped, and still does not count against the event.
 *
 * The two used to be one decision: abort() only wrote anything when the stop blamed the event, so a stop the app was
 * responsible for - a picture file the phone lost, a capture that could not keep up - left him with no record of which
 * step to repair, while a stop that did blame the event benched a row that behaved.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopPointerTest {

    private lateinit var context: Context
    private val event = "rowpath:pointer"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    @Test
    fun aStopThatDoesNotBlameTheEventStillSaysWhichStep() {
        EventStore.noteFailure(context, event, "صورة الخطوة مش موجودة", step = 3, steps = 7, counts = false)
        assertEquals("the pointer he needs to repair it", 3, EventStore.stopStep(context, event))
        assertEquals(7, EventStore.stopOfSteps(context, event))
        assertEquals("and it does not count against the event", 0, EventStore.consecutiveFailures(context, event))
        assertFalse(EventStore.isBenched(context, event))
    }

    @Test
    fun aStopThatBlamesTheEventCountsAndPoints() {
        EventStore.noteFailure(context, event, "الخطوة مش ظهرت", step = 2, steps = 5)
        assertEquals(2, EventStore.stopStep(context, event))
        assertEquals(1, EventStore.consecutiveFailures(context, event))
    }

    @Test
    fun aLostPictureIsThePhonesFaultAndNotTheEvents() {
        // Three of these used to bench a row whose path was fine.
        assertFalse(StopWhy.STEP_IMAGE_GONE.blamesTheEvent)
        assertTrue("but he is still told what to do", StopWhy.STEP_IMAGE_GONE.next.isNotBlank())
    }
}
