package com.fishbot

import com.fishbot.record.EventRecorder
import com.fishbot.record.TemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A taught crop is a whole number of the matcher's cells.
 *
 * The crop was a fixed 220 screen pixels, which at his capture is 110 capture pixels - 16.5 cells at
 * 180 across. The matcher truncates that and stretches the template to fit, and the stretch costs
 * about a third of the correlation: a crop of a frame, searched in the frame it came from, scored
 * 0.677 against the app's own 0.86 threshold. These two numbers are the fact that cannot regress.
 */
class CropCellTest {

    private fun cellsOf(widthPx: Int, captureWidth: Int): Double =
        widthPx.toDouble() / TemplateMatcher.cellPx(captureWidth)

    @Test
    fun theCropIsAWholeNumberOfCellsOnHisCapture() {
        val captureWidth = 1200
        val box = EventRecorder.cropBox(captureWidth, 540, 600f, 270f, 2f)
        assertTrue("the crop exists", box != null)
        val width = box!![2]
        val cells = cellsOf(width, captureWidth)
        // The matcher keeps (width * 180 / captureWidth).toInt() cells and stretches the template to
        // that count. A length that lands a whole cell short is the stretch that cost a third of the
        // score; the crop is the nearest whole count, rounded up by at most a pixel, so the count it
        // keeps is that whole number and what is left over is a fraction of one cell.
        assertEquals("crop $width px keeps 17 cells", 17.0, Math.floor(cells), 0.0)
        assertTrue("crop $width px is $cells cells - the stretch is a whole cell", cells - 17.0 < 0.2)
    }

    @Test
    fun theOldFixedLengthIsNotAWholeNumberOfCells() {
        val captureWidth = 1200
        val old = 110
        val cells = cellsOf(old, captureWidth)
        assertEquals("the old length is 16.5 cells, and that half cell is the stretch", 16.5, cells, 0.01)
    }
}
