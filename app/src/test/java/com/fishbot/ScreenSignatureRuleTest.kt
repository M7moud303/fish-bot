package com.fishbot

import com.fishbot.capture.accountScreenSignature
import com.fishbot.capture.sameAccountScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A screen that says nothing still has to be told apart from the next one, and the same screen twice
 * must not count as two.
 *
 * The account reader decided "is this a new screen" from a hash of the screen's texts. This game
 * exposes none, so every screen hashed the same and the taught identity crop was consulted once per
 * process instead of once per screen. The fix has to do both halves: a silent screen is named by its
 * picture, and two pictures of the same silent screen are the same screen.
 */
class ScreenSignatureRuleTest {

    private val HEX = "0123456789abcdef"

    /** A real signature is 24x48 cells as bits: 144 bytes, 288 hex characters. */
    private fun sig(vararg set: Int): String {
        val bytes = ByteArray(144)
        for (cell in set) {
            bytes[cell / 8] = (bytes[cell / 8].toInt() or (1 shl (cell % 8))).toByte()
        }
        val out = StringBuilder(288)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            out.append(HEX[v shr 4]).append(HEX[v and 0x0F])
        }
        return out.toString()
    }

    @Test
    fun aScreenWithTextIsItsText() {
        val a = accountScreenSignature(listOf("A", "B"), frameSignature = null)
        val b = accountScreenSignature(listOf("B", "A"), frameSignature = sig(1, 2, 3))
        assertEquals("the text decides when there is text, in any order, and no frame is needed", a, b)
        assertTrue("and it says it was text", a!!.startsWith("text:"))
        assertTrue(
            "different text is a different screen",
            !sameAccountScreen(a, accountScreenSignature(listOf("C"), null))
        )
    }

    @Test
    fun aScreenWithNoTextIsItsPicture() {
        val first = accountScreenSignature(emptyList(), sig(1, 2, 3))
        val second = accountScreenSignature(emptyList(), sig(10, 20, 30, 40, 50))
        assertTrue("it is named as a frame, not as text", first!!.startsWith("frame:"))
        assertFalse("two silent screens are told apart by the picture", sameAccountScreen(first, second))
    }

    @Test
    fun theSameSilentScreenTwiceIsNotANewScreen() {
        // One cell out of 1152 moved: the same screen, photographed again. An exact hash would call
        // this new and read the account crop on every single frame.
        val a = accountScreenSignature(emptyList(), sig(1, 2, 3))
        val b = accountScreenSignature(emptyList(), sig(1, 2, 4))
        assertTrue(sameAccountScreen(a, b))
        assertTrue("and the other way round", sameAccountScreen(b, a))
    }

    @Test
    fun withNoTextAndNoFrameNothingIsClaimed() {
        assertNull("no frame at all", accountScreenSignature(emptyList(), null))
        assertNull("an empty frame signature is no signature", accountScreenSignature(emptyList(), ""))
        assertFalse("no answer is not the same screen", sameAccountScreen(null, null))
        assertFalse(
            "and a frame is never the same screen as a text",
            sameAccountScreen(accountScreenSignature(listOf("A"), null), accountScreenSignature(emptyList(), sig(1)))
        )
    }
}
