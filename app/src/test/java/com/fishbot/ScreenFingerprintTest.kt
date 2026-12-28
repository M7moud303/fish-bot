package com.fishbot

import com.fishbot.capture.ScreenFingerprint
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
class ScreenFingerprintTest {

    private fun grey(f: (x: Int, y: Int) -> Int): IntArray =
        IntArray(ScreenFingerprint.WIDTH * ScreenFingerprint.HEIGHT) { i ->
            f(i % ScreenFingerprint.WIDTH, i / ScreenFingerprint.WIDTH)
        }

    @Test
    fun `a frame against itself is nothing`() {
        val frame = grey { x, y -> (x * 20 + y * 7) % 256 }
        val hash = ScreenFingerprint.of(frame)
        assertEquals(0, ScreenFingerprint.distance(hash, ScreenFingerprint.of(frame)))
    }

    @Test
    fun `a flat screen has no fingerprint at all`() {
        // Every neighbour is equal, so every comparison is a zero: the hash says "nothing here", which is the
        // honest reading of a flat frame and the reason a caller must not treat 0 as a screen's identity.
        assertEquals(0L, ScreenFingerprint.of(grey { _, _ -> 128 }))
    }

    @Test
    fun `light moving across the screen is a different fingerprint`() {
        val left = grey { x, _ -> if (x < 4) 30 else 200 }
        val right = grey { x, _ -> if (x < 4) 200 else 30 }
        assertTrue(ScreenFingerprint.distance(ScreenFingerprint.of(left), ScreenFingerprint.of(right)) >= 16)
    }

    @Test
    fun `a gradient and the same gradient a shade brighter are close`() {
        val a = grey { x, _ -> x * 28 }
        val b = grey { x, _ -> (x * 28 + 4).coerceAtMost(255) }
        assertTrue(ScreenFingerprint.distance(ScreenFingerprint.of(a), ScreenFingerprint.of(b)) <= 4)
    }

    @Test
    fun `the hex form is sixteen digits and round-trips the distance`() {
        val a = grey { x, y -> (x * 31 + y * 17) % 256 }
        val hash = ScreenFingerprint.of(a)
        assertEquals(16, ScreenFingerprint.hex(hash).length)
        assertEquals(0, ScreenFingerprint.distance(hash, java.lang.Long.parseLong(ScreenFingerprint.hex(hash), 16)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a reading of the wrong size is refused`() {
        ScreenFingerprint.of(IntArray(10))
    }
}
