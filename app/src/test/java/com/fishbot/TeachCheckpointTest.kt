package com.fishbot

import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.AutoRecord
import com.fishbot.record.EventRecorder
import com.fishbot.record.TapSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A teach checkpoints itself, so closing the app costs two seconds instead of the session.
 *
 * Two things are pinned here: the hook fires on a tap that actually landed (a merged press adds no
 * step, so it must not ask for a checkpoint), and the draft is written through a temp file that is
 * renamed over it, so a kill mid-write cannot leave a half document that recovers nothing.
 */
@RunWith(RobolectricTestRunner::class)
class TeachCheckpointTest {

    private fun app() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun everyLandedTapAsksForACheckpoint() {
        val app = app()
        EventRecorder.start()
        var asked = 0
        EventRecorder.onTapLanded = { asked++ }
        EventRecorder.onTap(10f, 10f, TapSource.CLICK)
        EventRecorder.onTap(400f, 700f, TapSource.CLICK)
        assertEquals("two taps far apart are two steps", 2, asked)
        // The same press reported twice by two signals is one step, and must not checkpoint twice.
        EventRecorder.onTap(400f, 700f, TapSource.DIFF)
        assertEquals("a merged press is not a new step", 2, asked)
        EventRecorder.onTapLanded = null
    }

    @Test
    fun theDraftIsWrittenAtomicallyAndReadsBack() {
        val app = app()
        EventRecorder.start()
        EventRecorder.onTap(11f, 12f, TapSource.CLICK)
        val target = AutoRecord.RecordTarget(isRow = true, id = "ev-1", side = "path", name = "حدث")
        AutoRecord.writeDraft(app, target, EventRecorder.tapsSnapshot())
        val file = AutoRecord.draftFile(app)
        assertTrue("the draft must exist after a write", file.isFile)
        assertFalse("no temp file may be left behind", java.io.File(file.parentFile, file.name + ".tmp").exists())
        val text = file.readText()
        assertTrue("the draft must be a JSON object", text.trimStart().startsWith("{"))
        assertTrue("the taps must be in it", text.contains("\"taps\""))
        // A second write replaces it whole rather than appending to it.
        AutoRecord.writeDraft(app, target, emptyList())
        val again = file.readText()
        assertTrue(again.trimStart().startsWith("{"))
        assertFalse("the second write must replace the first", again.contains("11.0"))
        file.delete()
    }
}
