package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.usedUpPath
import com.fishbot.record.EventRecorder
import com.fishbot.record.ModeEntry
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A row can end a farm with «المحاولات خلصت», not only with «اللعبة مش رجعت».
 *
 * The used-up picture lived on the catalogue mode and never on a row, so every row farm ended with the app saying
 * it did not know why the game stopped - which is true, but it was the only thing a row could ever say. The row now
 * carries its own picture, and the row's wins over a mode's because it was taught on that row's screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class EventRowDrainedTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun taughtRow(): String {
        val id = "rowpath:drained"
        EventRows.rename(context, id, "الصيد بالرمح تحت الماء")
        EventRows.saveSteps(
            context, id, "", EventRows.KIND_PATH,
            listOf(EventRecorder.Step("s0", Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888), 1))
        )
        return id
    }

    @Test
    fun aRowWithoutAUsedUpPictureHasNone() {
        val id = taughtRow()
        assertNull(EventRows.get(context, id)!!.drainedFrame)
    }

    @Test
    fun aSavedUsedUpPictureReadsBackOnTheRow() {
        val id = taughtRow()
        val source = File(context.cacheDir, "drained.png")
        source.writeBytes(ByteArray(16) { 7 })
        val path = EventRows.saveDrainedFrame(context, id, source)
        assertTrue("the picture was kept: $path", path != null)
        assertEquals(path, EventRows.get(context, id)!!.drainedFrame)
        assertTrue("and it is on disk", File(path!!).isFile)
    }

    @Test
    fun theRowsOwnPictureWinsOverTheModes() {
        // Taught on this row's screen, so it is the one that proves the game is out of attempts for this row.
        val row = EventRows.get(context, taughtRow())!!
        val withPicture = row.copy(drainedFrame = "/rows/drained.png")
        val mode = ModeEntry(
            mode = com.fishbot.record.GameMode(id = "m1", name = "طور", sub = ""),
            drainedFrame = "/modes/drained.png"
        )
        assertEquals("/rows/drained.png", usedUpPath(withPicture, mode))
        assertEquals("/modes/drained.png", usedUpPath(row, mode))
        assertNull(usedUpPath(row, null))
    }

    @Test
    fun aRowEndingAndAModeEndingNoLongerReadTheSame() {
        // The two endings are the whole point of this: one is the game saying no, the other is the app admitting it
        // does not know where the game went.
        assertTrue(com.fishbot.record.StopWhy.ATTEMPTS_GONE.cause != com.fishbot.record.StopWhy.END_UNKNOWN.cause)
        assertTrue(com.fishbot.record.StopWhy.END_UNKNOWN.next.contains("بإيدك"))
        assertTrue(!com.fishbot.record.StopWhy.END_UNKNOWN.blamesTheEvent)
    }
}
