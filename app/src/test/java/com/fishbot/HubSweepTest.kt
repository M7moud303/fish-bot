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

    /**
     * The pitch rule, on the numbers it is asked about.
     *
     * The reader that produces separators is measured on his two frames in HubGeometryTest; this is the arithmetic
     * that turns a series into boundaries and rows.
     */
    @Test
    fun `a row whose bottom is at the clip is the clipped one`() {
        val rows = HubSweep.rowsFrom(listOf(118, 184, 250, 316, 382, 448, 505))
        assertEquals("the last row ends exactly at the clip and is dropped", 5, rows.size)
        assertEquals(118, rows.first().top)
        assertEquals(448, rows.last().bottom)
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
        // The sweep's own word: this row could not be told apart from another of his, and nothing was played.
        assertEquals("3 صفوف هنا، واحد جديد، واحد مش واضح", result.line)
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
        assertEquals("صفين هنا، واحد جديد", result.line)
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
