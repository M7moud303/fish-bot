package com.fishbot

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.fishbot.record.HubSweep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The geometry, on his two hub frames.
 *
 * These are his screenshots, resized to the capture size the reader works at. The acceptance series is the one the
 * recognition track measured: separators at 184/250/316/382/448/505 on the snow list and 186/252/318/384/450/505 on
 * the dragon list, six rows each with the last clipped and dropped.
 *
 * The earlier dragon numbers (261, 314) were the maroon banner's own shadow edges, not separators: gaps of 75 and 53,
 * outside the pitch, and a reader that finds them fails its own filter.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HubGeometryTest {

    private fun frame(name: String): Bitmap {
        val stream = javaClass.classLoader!!.getResourceAsStream("hub/$name")
            ?: throw IllegalStateException("missing fixture hub/$name")
        return BitmapFactory.decodeStream(stream)
    }

    @Test
    fun `the snow list gives its separators`() {
        val found = HubSweep.separators(frame("snow.jpg"))
        assertTrue("six separators, not a wall of glyph peaks", found.size in 5..7)
        val expected = listOf(184, 250, 316, 382, 448, 505)
        expected.forEach { want ->
            assertTrue("a separator within 3 px of $want, got $found", found.any { kotlin.math.abs(it - want) <= 3 })
        }
    }

    @Test
    fun `the dragon list gives its separators`() {
        val found = HubSweep.separators(frame("dragon.jpg"))
        val expected = listOf(186, 252, 318, 384, 450, 505)
        expected.forEach { want ->
            assertTrue("a separator within 3 px of $want, got $found", found.any { kotlin.math.abs(it - want) <= 3 })
        }
    }

    @Test
    fun `both frames give a list with the clipped row dropped`() {
        for (name in listOf("snow.jpg", "dragon.jpg")) {
            val geometry = HubSweep.geometry(frame(name), null, 0)
            assertNotNull("$name: the column is read as a list", geometry)
            assertEquals("$name: five rows taught", 5, geometry!!.rows().size)
            assertTrue("$name: the last row ends before the clip", geometry.rows().last().bottom < HubSweep.CLIP_BOTTOM)
        }
    }
}
