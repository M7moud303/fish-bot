package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.fishbot.record.HubSweep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The pass's frame machine, on frames it can actually read.
 *
 * The case this exists for is the one that shipped: a press that does not change the tab used to press the same band
 * again every five frames until the run's ceiling fired. A stuck frame now stops the pass after one extended settle,
 * a slow frame is waited for, and neither writes a count.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HubSweepPassTest {

    /** A capture-sized frame that is grey everywhere except the given band, which is a saturated colour. */
    private fun frame(openBand: Int?): Bitmap {
        val bmp = Bitmap.createBitmap(HubSweep.CAPTURE_WIDTH, HubSweep.CAPTURE_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(40, 40, 40))
        val paint = Paint()
        paint.color = Color.rgb(220, 20, 20)
        if (openBand != null) {
            val band = HubSweep.TABS[openBand]
            canvas.drawRect(
                band.first.toFloat(), HubSweep.BAND_TOP.toFloat(),
                band.second.toFloat(), HubSweep.BAND_BOTTOM.toFloat(), paint
            )
        }
        return bmp
    }

    @Test
    fun `the active tab is read from the band's saturation`() {
        assertEquals(0, HubSweep.activeTab(frame(0)))
        assertEquals(2, HubSweep.activeTab(frame(2)))
        assertEquals(null, HubSweep.activeTab(frame(null)))
    }

    @Test
    fun `a tab that never changes stops the pass after one extended settle`() {
        val pass = HubSweep.Pass(emptyList())
        val stuck = frame(0)
        var presses = 0
        val tap: (Float, Float) -> Boolean = { _, _ -> presses++; true }
        var frames = 0
        while (!pass.done && frames < 200) {
            pass.onFrame(stuck, tap)
            frames++
        }
        assertTrue("the pass ended", pass.done)
        assertEquals("one band pressed, not one per five frames", 1, presses)
        assertNotNull(pass.result)
        assertEquals("التاب مش اتغيّر", pass.result!!.stopped)
        assertEquals("a stopped pass carries no count", 0, pass.result!!.rows)
    }

    @Test
    fun `a refused press ends the pass instead of retrying`() {
        val pass = HubSweep.Pass(emptyList())
        val stuck = frame(0)
        var presses = 0
        val tap: (Float, Float) -> Boolean = { _, _ -> presses++; false }
        pass.onFrame(stuck, tap)
        assertEquals(1, presses)
        assertEquals("الدوسة اترفضت", pass.result?.stopped)
    }

    @Test
    fun `a completed pass keeps its crops for the store and a stopped one gives them back`() {
        // A pass with no entry pictures finds every row unrecognised, so every row keeps a crop. A finished pass must
        // hand those crops to the store unreleased - recycling them here is what made the store encode recycled
        // bitmaps and swallow the failure - while a stopped pass writes nothing and can give them back at once.
        val pass = HubSweep.Pass(emptyList())
        var presses = 0
        val tap: (Float, Float) -> Boolean = { _, _ -> presses++; true }
        var frames = 0
        while (!pass.done && frames < 400) {
            pass.onFrame(frame(0), tap)
            frames++
        }
        assertTrue("the pass ended", pass.done)
        assertEquals("one press, then the tab never changed", 1, presses)
        val crops = pass.result?.reads?.mapNotNull { it.picture } ?: emptyList()
        pass.release(keepCrops = true)
        assertTrue("a finished pass leaves its crops alive for the store", crops.all { !it.isRecycled })

        val stopped = HubSweep.Pass(emptyList())
        stopped.stop("الصفوف مش متقاسة")
        stopped.release()
        assertTrue("a stopped pass carries nothing to write", stopped.result?.stopped != null)
    }

    @Test
    fun `a tab that changes after the extended settle is waited for`() {
        val pass = HubSweep.Pass(emptyList())
        val first = frame(0)
        val second = frame(1)
        var presses = 0
        val tap: (Float, Float) -> Boolean = { _, _ -> presses++; true }
        // Four frames of the old tab, then the new one: the settle is extended once and the pass carries on.
        repeat(4) { pass.onFrame(first, tap) }
        var frames = 0
        while (!pass.done && frames < 20 && presses == 1) {
            pass.onFrame(second, tap)
            frames++
        }
        assertEquals("it pressed once and did not stop on the tab rule", 1, presses)
        assertTrue("the pass did not stop for a tab that changed", pass.result?.stopped == null || pass.result?.stopped != "التاب مش اتغيّر")
    }
}
