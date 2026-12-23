package com.fishbot

import com.fishbot.record.EventLoop
import com.fishbot.record.LoopEvent
import com.fishbot.record.LoopEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Chaining: available events run one after another, each once, and the loop always ends by name. */
class EventLoopTest {

    private val rows = listOf(
        LoopEvent("الصيد العادي", 3),
        LoopEvent("الصيد بالرمح تحت الماء", 0),
        LoopEvent("الصيد بالرمح في البحر المفتوح", 4),
        LoopEvent("حدث من غير عدد", null)
    )

    @Test
    fun onlyTaughtEventsAreAvailable() {
        assertTrue(rows[0].available)
        assertEquals(false, rows[1].available)   // 0 steps: the same event, not yet taught
        assertTrue(rows[2].available)
        assertEquals(false, rows[3].available)   // no count on the row at all
    }

    @Test
    fun theLoopRunsEveryAvailableEventOnceThenStops() {
        val loop = EventLoop(rows)
        loop.start(0)
        val first = loop.next(10) as LoopEvent
        val second = loop.next(20) as LoopEvent
        assertEquals("الصيد العادي", first.key)
        assertEquals("الصيد بالرمح في البحر المفتوح", second.key)
        val end = loop.next(30)
        assertTrue(end is LoopEnd.NothingAvailable)
        assertEquals(2, (end as LoopEnd.NothingAvailable).ran)
    }

    @Test
    fun hisLimitStopsItEvenWithEventsLeft() {
        val loop = EventLoop(rows, maxEvents = 1)
        loop.start(0)
        assertTrue(loop.next(10) is LoopEvent)
        val end = loop.next(20)
        assertTrue(end is LoopEnd.LimitReached)
        assertEquals(1, (end as LoopEnd.LimitReached).ran)
    }

    @Test
    fun theClockStopsItToo() {
        val loop = EventLoop(rows, maxMillis = 1000)
        loop.start(0)
        assertTrue(loop.next(10) is LoopEvent)
        val end = loop.next(2000)
        assertTrue(end is LoopEnd.LimitReached)
    }

    @Test
    fun oneEventFailingDoesNotSpeakForTheOthers() {
        val loop = EventLoop(rows)
        loop.start(0)
        assertTrue(loop.next(10) is com.fishbot.record.LoopEvent)
        loop.record("الصيد العادي", ok = false, reason = "الشرط محصلش")
        assertTrue(loop.next(20) is com.fishbot.record.LoopEvent)
        loop.record("الصيد بالرمح في البحر المفتوح", ok = true)
        val line = loop.endLine(LoopEnd.NothingAvailable(loop.ranCount))
        assertTrue(line.contains("الصيد العادي: وقف"))
        assertTrue(line.contains("الصيد بالرمح في البحر المفتوح: تمام"))
    }

    @Test
    fun aStuckConditionAndAnEmptyCollectionAreNamedStops() {
        val loop = EventLoop(rows)
        loop.start(0)
        val stuck = loop.finishedBy("الصيد العادي", "لما الصيد يبان")
        assertTrue(stuck is LoopEnd.ConditionNeverTrue)
        assertEquals("لما الصيد يبان", (stuck as LoopEnd.ConditionNeverTrue).condition)
        val empty = loop.emptyCollection("الصيد العادي")
        assertTrue(empty is LoopEnd.NothingToTake)
    }
}
