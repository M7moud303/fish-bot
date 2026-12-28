package com.fishbot

import com.fishbot.capture.FramePrint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fingerprint's arithmetic.
 *
 * These are the properties that make the number usable at all: the same reading is the same number, a flat screen is
 * not a fingerprint of anything, and a screen whose light moved is a different number. The question that decides
 * whether it goes into the run path - how close two frames of one screen are against two different screens - is a
 * measurement on his own frames, not a unit test, and it is not claimed here.
 */
class FramePrintTest {

    private fun grey(f: (x: Int, y: Int) -> Int): IntArray =
        IntArray(FramePrint.WIDTH * FramePrint.HEIGHT) { i ->
            f(i % FramePrint.WIDTH, i / FramePrint.WIDTH)
        }

    @Test
    fun `a frame against itself is nothing`() {
        val frame = grey { x, y -> (x * 20 + y * 7) % 256 }
        val hash = FramePrint.of(frame)
        assertEquals(0, FramePrint.distance(hash, FramePrint.of(frame)))
    }

    @Test
    fun `a flat screen has no fingerprint at all`() {
        // Every neighbour is equal, so every comparison is a zero: the hash says "nothing here", which is the
        // honest reading of a flat frame and the reason a caller must not treat 0 as a screen's identity.
        assertEquals(0L, FramePrint.of(grey { _, _ -> 128 }))
    }

    @Test
    fun `light moving across the screen is a different fingerprint`() {
        val left = grey { x, _ -> if (x < 4) 30 else 200 }
        val right = grey { x, _ -> if (x < 4) 200 else 30 }
        // One vertical edge can only set one bit per row: the hash compares horizontal neighbours, so
        // the widest these two readings can be apart is HEIGHT (8 of 64 bits). Asking for 16 asked for
        // more than the fingerprint has, and the test could never pass for any implementation of it.
        assertTrue(
            "a moved edge sets a bit in every row",
            FramePrint.distance(FramePrint.of(left), FramePrint.of(right)) >= FramePrint.HEIGHT
        )
    }

    @Test
    fun `a gradient and the same gradient a shade brighter are close`() {
        val a = grey { x, _ -> x * 28 }
        val b = grey { x, _ -> (x * 28 + 4).coerceAtMost(255) }
        assertTrue(FramePrint.distance(FramePrint.of(a), FramePrint.of(b)) <= 4)
    }

    @Test
    fun `the hex form is sixteen digits and round-trips the distance`() {
        val a = grey { x, y -> (x * 31 + y * 17) % 256 }
        val hash = FramePrint.of(a)
        assertEquals(16, FramePrint.hex(hash).length)
        assertEquals(0, FramePrint.distance(hash, java.lang.Long.parseLong(FramePrint.hex(hash), 16)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a reading of the wrong size is refused`() {
        FramePrint.of(IntArray(10))
    }
}
