package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The frame diff must find a tap and refuse everything that is not one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenDiffTest {

    private fun screen(color: Int = Color.BLACK): Bitmap =
        Bitmap.createBitmap(240, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun dot(bmp: Bitmap, cx: Int, cy: Int, radius: Int = 14) {
        for (x in cx - radius..cx + radius) {
            for (y in cy - radius..cy + radius) {
                if (x in 0 until bmp.width && y in 0 until bmp.height) bmp.setPixel(x, y, Color.WHITE)
            }
        }
    }

    @Test
    fun `a small change is a tap at its centre`() {
        val before = screen()
        val after = screen()
        dot(after, 120, 300)
        val result = ScreenDiff.changedCentre(before, after)
        assertTrue(result.note, result.ok)
        assertTrue("x was ${result.x}", kotlin.math.abs(result.x - 120) < 30)
        assertTrue("y was ${result.y}", kotlin.math.abs(result.y - 300) < 30)
    }

    @Test
    fun `an unchanged screen produces no step and says so`() {
        val before = screen()
        val after = screen()
        val result = ScreenDiff.changedCentre(before, after)
        assertFalse(result.ok)
        assertTrue(result.note.contains("ما اتغيرتش"))
    }

    @Test
    fun `a whole screen change is never a tap`() {
        val before = screen(Color.BLACK)
        val after = screen(Color.WHITE)
        val result = ScreenDiff.changedCentre(before, after)
        assertFalse(result.ok)
    }
}
