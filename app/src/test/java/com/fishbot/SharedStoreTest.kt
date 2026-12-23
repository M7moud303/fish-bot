package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.SharedStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** One folder for taught rows: the old account folders migrate into it and are never deleted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SharedStoreTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "window").deleteRecursively()
        File(context.filesDir, "events").deleteRecursively()
        File(context.filesDir, "accounts").deleteRecursively()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun legacyRow(account: String, id: String, name: String) {
        val dir = File(AccountStore.dir(context, account), "window").apply { mkdirs() }
        File(dir, "$id.json").writeText(JSONObject().put("id", id).put("name", name).toString(2))
    }

    @Test
    fun everyAccountRowMovesIntoTheOneFolder() {
        legacyRow("acc1", "e1", "الصيد العادي")
        legacyRow("acc2", "e2", "الصيد بالرمح تحت الماء")
        assertEquals(2, SharedStore.migrate(context))
        assertEquals(2, SharedStore.rows(context).size)
    }

    @Test
    fun theOldFoldersAreLeftInPlace() {
        legacyRow("acc1", "e1", "الصيد العادي")
        SharedStore.migrate(context)
        assertTrue(File(AccountStore.dir(context, "acc1"), "window/e1.json").isFile)
    }

    @Test
    fun theListShowsEachRowOnceAfterTheMove() {
        legacyRow("acc1", "e1", "الصيد العادي")
        SharedStore.migrate(context)
        val rows = EventRows.list(context)
        assertEquals(1, rows.count { it.name == "الصيد العادي" })
    }

    @Test
    fun aSecondMigrationChangesNothing() {
        legacyRow("acc1", "e1", "الصيد العادي")
        SharedStore.migrate(context)
        val before = SharedStore.rows(context).map { it.name }.toSet()
        assertEquals(0, SharedStore.migrate(context))
        assertEquals(before, SharedStore.rows(context).map { it.name }.toSet())
    }
}
