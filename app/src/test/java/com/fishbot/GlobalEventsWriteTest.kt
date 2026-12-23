package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.GlobalEvents
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A recorded event lands in the shared set, and two accounts' versions of one name stay two. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlobalEventsWriteTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "events").deleteRecursively()
    }

    private fun event(name: String) = JSONObject().put("name", name).put("steps", 3)

    @Test
    fun aRecordedEventLandsInTheSharedSet() {
        val file = GlobalEvents.put(context, "الصيد بالرمح تحت الماء", event("الصيد بالرمح تحت الماء"), "acc1")
        assertNotNull(file)
        val all = GlobalEvents.files(context)
        assertEquals(1, all.size)
        val saved = GlobalEvents.read(context, all.first().nameWithoutExtension)!!
        assertEquals(3, saved.optInt("steps"))
        assertEquals("acc1", saved.optJSONArray("accounts")!!.optString(0))
    }

    @Test
    fun theSameAccountUpdatesItsOwnEvent() {
        GlobalEvents.put(context, "الصيد العادي", event("الصيد العادي"), "acc1")
        val again = JSONObject().put("name", "الصيد العادي").put("steps", 5)
        GlobalEvents.put(context, "الصيد العادي", again, "acc1")
        val all = GlobalEvents.files(context)
        assertEquals(1, all.size)
        assertEquals(5, GlobalEvents.read(context, all.first().nameWithoutExtension)!!.optInt("steps"))
    }

    @Test
    fun anotherAccountsVersionOfTheSameNameIsNotOverwritten() {
        GlobalEvents.put(context, "الصيد العادي", event("الصيد العادي"), "acc1")
        GlobalEvents.put(context, "الصيد العادي", event("الصيد العادي"), "acc2")
        assertEquals(2, GlobalEvents.files(context).size)
    }
}
