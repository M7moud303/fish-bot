package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GlobalEvents
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The events screen is the shared catalogue: an event taught elsewhere still shows here, once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventCatalogueUnionTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "events").deleteRecursively()
        File(context.filesDir, "accounts").deleteRecursively()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun legacyEvent(id: String, name: String) {
        val dir = File(AccountStore.dir(context, AccountStore.active(context)), "window").apply { mkdirs() }
        File(dir, "$id.json").writeText(JSONObject().put("id", id).put("name", name).toString(2))
    }

    @Test
    fun anEventTaughtOnAnotherAccountStillShows() {
        legacyEvent("e1", "الصيد العادي")
        GlobalEvents.put(context, "الصيد بالرمح تحت الماء", JSONObject().put("name", "الصيد بالرمح تحت الماء"), "acc2")
        val rows = EventRows.list(context)
        val names = rows.map { it.name }.toSet()
        assertTrue(names.contains("الصيد العادي"))
        assertTrue(names.contains("الصيد بالرمح تحت الماء"))
    }

    @Test
    fun theSameEventIsNeverListedTwice() {
        legacyEvent("e1", "الصيد العادي")
        GlobalEvents.put(context, "الصيد العادي", JSONObject().put("name", "الصيد العادي"), "acc1")
        val rows = EventRows.list(context)
        assertEquals(1, rows.count { it.name == "الصيد العادي" })
    }
}
