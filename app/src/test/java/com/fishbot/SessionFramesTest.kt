package com.fishbot

import android.graphics.Bitmap
import com.fishbot.capture.SessionFrames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionFramesTest {

    private fun bmp(): Bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)

    @Test
    fun whatIsSavedIsCountedAndOrdered() {
        val app = RuntimeEnvironment.getApplication()
        SessionFrames.clear(app)
        assertTrue(SessionFrames.save(app, bmp(), 1_700_000_000_000))
        assertTrue(SessionFrames.save(app, bmp(), 1_700_000_005_000))
        assertEquals(2, SessionFrames.count(app))
        val names = SessionFrames.list(app).map { it.nameWithoutExtension }
        assertEquals(listOf("1700000000000", "1700000005000"), names)
    }

    @Test
    fun theStoreNeverPassesItsBudget() {
        val app = RuntimeEnvironment.getApplication()
        SessionFrames.clear(app)
        // A 1200px picture lands at no more than MAX_EDGE on its long side.
        val big = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        assertTrue(SessionFrames.save(app, big, 1L))
        val saved = android.graphics.BitmapFactory.decodeFile(SessionFrames.list(app).first().path)
        assertTrue("long side stays inside the budget", maxOf(saved.width, saved.height) <= SessionFrames.MAX_EDGE)
        // Past the cap the oldest goes and the newest stays.
        SessionFrames.clear(app)
        for (i in 1..(SessionFrames.MAX_FRAMES + 5)) {
            SessionFrames.save(app, bmp(), i.toLong())
        }
        assertEquals(SessionFrames.MAX_FRAMES, SessionFrames.count(app))
        assertTrue(SessionFrames.list(app).last().nameWithoutExtension == (SessionFrames.MAX_FRAMES + 5).toString())
    }

    @Test
    fun aNewSessionTakesThemAll() {
        val app = RuntimeEnvironment.getApplication()
        SessionFrames.clear(app)
        SessionFrames.save(app, bmp(), 1L)
        SessionFrames.save(app, bmp(), 2L)
        assertEquals(2, SessionFrames.clear(app))
        assertEquals(0, SessionFrames.count(app))
        assertEquals(0, SessionFrames.clear(app))
    }
}
