package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.GlobalEvents
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One event is one row.
 *
 * A teach leaves a copy of the event in the shared catalogue, filed under the name it was taught
 * under, and the list merges that catalogue with his own rows. A rename changed the row's name and
 * left the catalogue copy under the old one, so the event was listed twice: once renamed, with its
 * steps, and once as a name with nothing behind it. A second teach under the new name then started
 * a third entry, and the run stats of one event were split between two files.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RenameKeepsOneRowTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun catalogueEntries(): List<JSONObject> = GlobalEvents.files(context).mapNotNull { file ->
        GlobalEvents.read(context, file.nameWithoutExtension)
    }

    @Test
    fun aRenamedEventIsStillOneRowWithOneCatalogueEntry() {
        val id = "underwater-spear"
        val taught = "الصيد بالرمح"
        val renamed = "صيد الكهف"
        assertTrue("the row was not created", EventRows.rename(context, id, taught))
        // The catalogue copy a teach leaves behind, filed under the name it was taught under.
        GlobalEvents.put(context, taught, JSONObject().put("id", id).put("name", taught), AccountStore.active(context))
        assertEquals("the event is not one row before the rename", 1, EventRows.list(context).size)

        assertTrue("the rename did not land", EventRows.rename(context, id, renamed))

        val rows = EventRows.list(context)
        assertEquals(
            "a renamed event is listed twice: once renamed and once under the name it was taught under",
            1,
            rows.size
        )
        assertEquals("the one row left is not the renamed one", renamed, rows[0].name)

        val entries = catalogueEntries()
        assertEquals(
            "the catalogue kept a second entry for one event: ${entries.map { it.optString("name") }}",
            1,
            entries.size
        )
        assertEquals(
            "the catalogue entry did not follow the rename",
            renamed,
            entries[0].optString("name")
        )

        // And teaching it again under the new name lands on the entry that is already there.
        GlobalEvents.put(context, renamed, JSONObject().put("id", id).put("name", renamed), AccountStore.active(context))
        assertEquals(
            "a teach under the new name started a second catalogue entry for one event",
            1,
            catalogueEntries().size
        )
    }

    @Test
    fun aSecondNameForTheSameEventIsStillOneRow() {
        val id = "underwater-spear"
        val taught = "الصيد بالرمح"
        val seasonal = "صيد الكهف ٢"
        assertTrue("the row was not created", EventRows.rename(context, id, taught))
        GlobalEvents.put(context, taught, JSONObject().put("id", id).put("name", taught), AccountStore.active(context))

        assertTrue("the second name did not land", EventRows.addName(context, id, seasonal))

        val rows = EventRows.list(context)
        assertEquals(
            "the same event is listed once per name it has been given: ${rows.map { it.name }}",
            1,
            rows.size
        )
        assertEquals("the newest name is not the one shown", seasonal, rows[0].name)
        assertEquals("the catalogue kept a second entry for the same event", 1, catalogueEntries().size)
    }
}
