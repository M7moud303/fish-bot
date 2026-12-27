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

    /**
     * The wreck a killed copy leaves: the file is there, and it is not a row.
     *
     * The copy used to go straight onto the real path, so a process killed halfway through it left
     * half a JSON document where the app reads the row - and every later start skipped it, because
     * the file existed. The event was gone from his list for good, while its own copy sat untouched
     * in the account folder beside it.
     */
    @Test
    fun aRowWhoseCopyWasKilledHalfwayIsReplacedFromTheAccountFolder() {
        legacyRow("acc1", "e1", "الصيد العادي")
        val shared = File(context.filesDir, "window").apply { mkdirs() }
        File(shared, "e1.json").writeText("{\"id\":\"e1\",\"name\":\"الص")

        SharedStore.migrate(context)

        assertEquals(1, EventRows.list(context).count { it.name == "الصيد العادي" })
        assertEquals("الصيد العادي", JSONObject(File(shared, "e1.json").readText()).optString("name"))
    }

    /** A picture cut short is the same loss, and it breaks every step that matches against it. */
    @Test
    fun aPictureWhoseCopyWasKilledHalfwayIsReplaced() {
        val taught = File(AccountStore.dir(context, "acc1"), "images").apply { mkdirs() }
        val bytes = ByteArray(4096) { (it % 251).toByte() }
        File(taught, "step-1.png").writeBytes(bytes)
        val shared = File(context.filesDir, "images").apply { mkdirs() }
        File(shared, "step-1.png").writeBytes(ByteArray(0))

        SharedStore.migrate(context)

        assertEquals(bytes.size.toLong(), File(shared, "step-1.png").length())
    }

    /** A picture that is already there is his, and a later teach may have replaced it. */
    @Test
    fun aPictureAlreadyInTheSharedFolderIsNotOverwritten() {
        val taught = File(AccountStore.dir(context, "acc1"), "images").apply { mkdirs() }
        File(taught, "step-1.png").writeBytes(ByteArray(4096) { 1 })
        val shared = File(context.filesDir, "images").apply { mkdirs() }
        File(shared, "step-1.png").writeBytes(ByteArray(32) { 2 })

        SharedStore.migrate(context)

        assertEquals(32L, File(shared, "step-1.png").length())
    }

    /** Nothing half-written is left beside the files it was writing. */
    @Test
    fun theMigrationLeavesNoTemporaryFileBehind() {
        legacyRow("acc1", "e1", "الصيد العادي")
        val taught = File(AccountStore.dir(context, "acc1"), "images").apply { mkdirs() }
        File(taught, "step-1.png").writeBytes(ByteArray(1024) { 3 })

        SharedStore.migrate(context)

        assertEquals(0, File(context.filesDir, "window").listFiles().orEmpty().count { it.name.endsWith(".tmp") })
        assertEquals(0, File(context.filesDir, "images").listFiles().orEmpty().count { it.name.endsWith(".tmp") })
    }
}
