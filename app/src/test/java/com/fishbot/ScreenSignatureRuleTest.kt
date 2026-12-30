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
 *
 * The quarter tolerance is deliberate and is not to be loosened or tightened to make a fixture pass.
 * sameScreen has two callers and only one of them decides: FlowRunner writes a log line with it, and
 * sameAccountScreen decides whether to re-read the account - and the account is only ever resolved when
 * the identity is unknown, which is a run start, not mid-run. So a loose comparison costs a stale
 * account read only inside a window where nothing can change the account anyway.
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

    /** A signature with the first [cells] cells set, so a pair can differ by any amount on purpose. */
    private fun sigCells(cells: Int): String = sig(*IntArray(cells.coerceIn(0, 1152)) { it })

    @Test
    fun aScreenWithNoTextIsItsPicture() {
        val first = accountScreenSignature(emptyList(), sig(1, 2, 3))
        val second = accountScreenSignature(emptyList(), sig(10, 20, 30, 40, 50))
        assertTrue("it is named as a frame, not as text", first!!.startsWith("frame:"))
        // Two near-empty fixtures are the same screen, and this used to assert the opposite: five bits
        // of one thousand one hundred and fifty-two is not "another screen", it is the same blank screen
        // with a few marks. The tolerance is deliberate and stays - see the note on the class.
        assertTrue(
            "five cells of a blank screen is the same screen",
            sameAccountScreen(first, second)
        )
    }

    @Test
    fun aDifferentScreenIsRefusedAndANearlyIdenticalOneIsNot() {
        // The contract the class is named for, with pairs that actually differ by the amount they claim:
        // more than the tolerance is another screen, a cell or two is the same one photographed again.
        val blank = accountScreenSignature(emptyList(), sigCells(0))
        val far = accountScreenSignature(emptyList(), sigCells(600))
        assertFalse("six hundred cells apart is another screen", sameAccountScreen(blank, far))
        val nudged = accountScreenSignature(emptyList(), sigCells(2))
        assertTrue("two cells apart is the same screen", sameAccountScreen(blank, nudged))
    }

    @Test
    fun theToleranceIsPinnedToTheGridItWasChosenOn() {
        // A later change to the tolerance has to come here and say what it means. On a 24x48 grid the
        // quarter tolerance is 288 cells of 1152: a pair one cell under it is the same screen, a pair
        // one cell over it is not.
        val cells = 24 * 48
        val allowed = (0.25 * cells).toInt()
        assertEquals("a quarter of the grid", 288, allowed)
        assertTrue(
            "at the line, still the same screen",
            sameAccountScreen(
                accountScreenSignature(emptyList(), sigCells(0)),
                accountScreenSignature(emptyList(), sigCells(allowed))
            )
        )
        assertFalse(
            "one cell past it, another screen",
            sameAccountScreen(
                accountScreenSignature(emptyList(), sigCells(0)),
                accountScreenSignature(emptyList(), sigCells(allowed + 1))
            )
        )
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
