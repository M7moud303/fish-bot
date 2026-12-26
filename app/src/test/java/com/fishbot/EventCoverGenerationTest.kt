package com.fishbot

import android.graphics.Bitmap
import com.fishbot.record.EventCover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A cover that is written while the app is open is a cover the rows can see.
 *
 * The row caches whether an event has a cover and the decoded picture, and a run writes a new one
 * while the window is open. Without something that changes when the store changes, the row keeps
 * saying "no picture" until the app is restarted - which is exactly what it did.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventCoverGenerationTest {

    private val context get() = RuntimeEnvironment.getApplication()

    private fun frame(): Bitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)

    @Test
    fun everySavedCoverMovesTheGeneration() {
        val before = EventCover.generation()
        EventCover.save(context, com.fishbot.store.AccountStore.active(context), "row-1", frame())
        assertEquals("a cover was written, so the caches are stale", before + 1, EventCover.generation())
        EventCover.save(context, com.fishbot.store.AccountStore.active(context), "row-1", frame())
        assertEquals("and a second write is a second change", before + 2, EventCover.generation())
    }

    @Test
    fun aWriteThatFailsMovesNothing() {
        val before = EventCover.generation()
        // No id: nothing is written, so nothing the rows cached has changed.
        assertTrue(!EventCover.save(context, com.fishbot.store.AccountStore.active(context), "   ", frame()))
        assertEquals(before, EventCover.generation())
    }
}
