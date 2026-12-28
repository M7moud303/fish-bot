package com.fishbot

import com.fishbot.record.HubSweep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The discovery pass's own arithmetic, on his measured frames.
 *
 * What is proved here is the part that decides a count: where a row starts and ends, when the list is not a list,
 * which rows are half-drawn, and which verdict a set of scores earns. The frame reading itself needs a Bitmap and
 * is not in this file - the numbers below are the ones the game track measured on his own frames, and they are the
 * check the reader has to land on.
 */
class HubSweepTest {

    /** A strip whose only features are the diamonds at these capture y values. */
    private fun strip(top: Int, bottom: Int, diamonds: List<Int>): IntArray {
        val out = IntArray(bottom - top) { 60 }
        for (y in diamonds) {
            val i = y - top
            if (i in 1 until out.size - 1) {
                out[i] = 140
                out[i - 1] = 90
                out[i + 1] = 90
            }
        }
        return out
    }

    @Test
    fun `the measured tops give five rows`() {
        val top = 93
        val luma = strip(top, HubSweep.CLIP_BOTTOM, listOf(182, 248, 316, 383, 449))
        val found = HubSweep.peaks(luma, top)
        assertEquals(listOf(182, 248, 316, 383, 449), found)
        val all = HubSweep.boundaries(found, 113)
        assertNotNull(all)
        val rows = HubSweep.rowsFrom(all!!)
        assertEquals(5, rows.size)
        assertEquals(113, rows.first().top)
        assertEquals(182, rows.first().bottom)
        assertEquals(449, rows.last().bottom)
        // Every row is the column's interior, and nothing else.
        assertTrue(rows.all { it.left == HubSweep.COL_LEFT && it.right == HubSweep.COL_RIGHT })
    }

    @Test
    fun `the dragon frame's tops give five rows too`() {
        val top = 93
        val luma = strip(top, HubSweep.CLIP_BOTTOM, listOf(185, 252, 315, 383, 450))
        val found = HubSweep.peaks(luma, top)
        val all = HubSweep.boundaries(found, 113)
        assertNotNull(all)
        assertEquals(5, HubSweep.rowsFrom(all!!).size)
    }

    @Test
    fun `a gap that is not the pitch is not a list`() {
        val top = 93
        val luma = strip(top, HubSweep.CLIP_BOTTOM, listOf(182, 272, 362))
        val found = HubSweep.peaks(luma, top)
        assertEquals(listOf(182, 272, 362), found)
        assertNull(HubSweep.boundaries(found, 113))
    }

    @Test
    fun `a row whose bottom is past the clip is not read`() {
        val rows = HubSweep.rowsFrom(listOf(113, 179, 245, 311, 377, 507))
        assertEquals(4, rows.size)
        assertEquals(377, rows.last().bottom)
    }

    @Test
    fun `one winner clear of the next is his row`() {
        val verdict = HubSweep.classifyScores(listOf("a" to 0.91, "b" to 0.70))
        assertTrue(verdict is HubSweep.Verdict.Recognised)
        assertEquals("a", (verdict as HubSweep.Verdict.Recognised).id)
    }

    @Test
    fun `nothing of his is a row without a name`() {
        val verdict = HubSweep.classifyScores(listOf("a" to 0.31, "b" to 0.20))
        assertTrue(verdict is HubSweep.Verdict.Unrecognised)
    }

    @Test
    fun `two of his within the ambiguity gap are refused, not chosen`() {
        val verdict = HubSweep.classifyScores(listOf("a" to 0.88, "b" to 0.86))
        assertTrue(verdict is HubSweep.Verdict.Refused)
        assertEquals("a", (verdict as HubSweep.Verdict.Refused).first)
        assertEquals("b", verdict.second)
    }

    @Test
    fun `a winner under the step line is not a name`() {
        val verdict = HubSweep.classifyScores(listOf("a" to 0.74, "b" to 0.40))
        assertTrue(verdict is HubSweep.Verdict.Unrecognised)
        assertEquals(0.74, (verdict as HubSweep.Verdict.Unrecognised).best, 0.0001)
    }

    private fun read(verdict: HubSweep.Verdict) =
        HubSweep.RowRead(com.fishbot.store.HubRect(0, 0, 10, 10), 0, verdict)

    @Test
    fun `a refused row is not a new row`() {
        val result = HubSweep.Result(
            tabs = 1,
            reads = listOf(
                read(HubSweep.Verdict.Recognised("a", 0.93)),
                read(HubSweep.Verdict.Refused("a", "b", 0.02)),
                read(HubSweep.Verdict.Unrecognised(0.20))
            ),
            stopped = null
        )
        assertEquals(3, result.rows)
        assertEquals(1, result.fresh)
        assertEquals(1, result.unclear)
        assertEquals("3 صف هنا، 1 جداد، 1 مش واضح", result.line)
    }

    @Test
    fun `the unclear clause is left out when it is zero`() {
        val result = HubSweep.Result(
            tabs = 1,
            reads = listOf(
                read(HubSweep.Verdict.Recognised("a", 0.93)),
                read(HubSweep.Verdict.Unrecognised(0.22))
            ),
            stopped = null
        )
        assertEquals("2 صف هنا، 1 جداد", result.line)
    }

    @Test
    fun `a stopped pass carries no count`() {
        val pass = HubSweep.Pass(emptyList())
        pass.stop("الصفوف مش متقاسة")
        assertTrue(pass.done)
        val result = pass.result
        assertNotNull(result)
        assertEquals("الصفوف مش متقاسة", result!!.stopped)
        assertEquals(0, result.rows)
    }
}
