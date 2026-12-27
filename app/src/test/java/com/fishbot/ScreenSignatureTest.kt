package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.fishbot.capture.ScreenDiff
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A screen's signature says where its structure is, not what colour it is.
 *
 * It exists so a failed step can be asked whether the frame in hand is even the screen it was taught
 * on, before a crop of it is offered as a new picture: a picture taken from another screen is one
 * nobody can judge. Structure rather than colour is what makes it survive a reskin or a tint.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenSignatureTest {

    private fun paint(color: Int) = Paint().apply { this.color = color }

    /** A dark screen with one control drawn on it, at the place given. */
    private fun screen(scale: Float = 1f, left: Float = 100f, top: Float = 300f): Bitmap {
        val b = Bitmap.createBitmap(480, 960, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val base = (0x20 * scale).toInt().coerceIn(0, 255)
        c.drawColor(0xFF000000.toInt() or (base shl 16) or (base shl 8) or base)
        val ink = (0xFF * scale).toInt().coerceIn(0, 255)
        c.drawRect(left, top, left + 100f, top + 80f, paint(0xFF000000.toInt() or (ink shl 16) or (ink shl 8) or ink))
        return b
    }

    @Test
    fun theSameFrameGivesTheSameSignature() {
        val a = ScreenDiff.signature(screen())
        val b = ScreenDiff.signature(screen())
        assertTrue("a signature is a property of the frame, not of the call", a == b)
        assertTrue("and it is the same screen", ScreenDiff.sameScreen(a, b))
        assertTrue("it is 144 bytes of hex", a.length == 288)
    }

    @Test
    fun aTintOfTheSameFrameStillMatches() {
        // Every channel a fifth lower: the structure has not moved, so neither has the signature.
        val plain = ScreenDiff.signature(screen())
        val dimmed = ScreenDiff.signature(screen(scale = 0.8f))
        assertTrue(
            "a tint is not a different screen",
            ScreenDiff.sameScreen(plain, dimmed)
        )
    }

    @Test
    fun aControlThatMovedChangesTheSignature() {
        val before = ScreenDiff.signature(screen())
        val after = ScreenDiff.signature(screen(left = 300f, top = 620f))
        assertNotEquals("a control in another place is another signature", before, after)
        // A moved control is not a different screen, though: it moves a few cells, not a quarter of
        // them. That is the honest reading of the tolerance - it answers "is this the step's screen",
        // not "has anything at all changed".
        assertTrue(
            "a few moved cells are still the same screen",
            ScreenDiff.sameScreen(before, after)
        )
    }

    @Test
    fun aDifferentScreenDoesNotMatch() {
        // A screen that is not this step's: the whole top half is different.
        val step = ScreenDiff.signature(screen())
        val other = ScreenDiff.signature(
            Bitmap.createBitmap(480, 960, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                c.drawColor(0xFF101010.toInt())
                c.drawRect(0f, 0f, 480f, 200f, paint(0xFFFFFFFF.toInt()))
                c.drawRect(0f, 600f, 480f, 700f, paint(0xFF808080.toInt()))
                c.drawRect(40f, 800f, 300f, 860f, paint(0xFF404040.toInt()))
            }
        )
        assertFalse("another screen is not this step's screen", ScreenDiff.sameScreen(step, other))
    }

    @Test
    fun nothingIsNeverTheSameAsSomething() {
        assertFalse(ScreenDiff.sameScreen(null, null))
        assertFalse(ScreenDiff.sameScreen("", ""))
        assertFalse(ScreenDiff.sameScreen(ScreenDiff.signature(screen()), ""))
    }
}
