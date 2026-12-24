package com.fishbot

import com.fishbot.record.EventQueue
import com.fishbot.record.QueueMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One queue, one look at the screen at a time: what is actually there is taken, what is not is named,
 * and what was already played is not played again.
 */
class EventQueueTest {

    private fun member(id: String, entry: String? = "/tmp/$id.png") =
        QueueMember(id = id, name = id, entry = entry)

    @Test
    fun whateverIsOnScreenIsTakenInHisOrder() {
        val queue = EventQueue(listOf(member("a"), member("b"), member("c")))
        val scan = queue.scan(present = { it.id == "a" || it.id == "c" })
        assertEquals(listOf("a", "c"), scan.queue.map { it.id })
        assertEquals(listOf("b"), scan.missing)
        assertFalse(scan.nothingToTake)
    }

    @Test
    fun anEventAlreadyPlayedIsNotOfferedAgain() {
        val queue = EventQueue(listOf(member("a"), member("b")))
        val first = queue.scan(present = { true })
        assertEquals(listOf("a", "b"), first.queue.map { it.id })
        queue.played(first.queue[0])
        queue.played(first.queue[1])
        val second = queue.scan(present = { true })
        assertTrue(second.queue.isEmpty())
        assertTrue(second.missing.isEmpty())
    }

    @Test
    fun anEventThatAppearsOnALaterLookIsTakenThen() {
        val queue = EventQueue(listOf(member("a"), member("b")))
        val first = queue.scan(present = { it.id == "a" })
        queue.played(first.queue[0])
        val second = queue.scan(present = { it.id == "b" })
        assertEquals(listOf("b"), second.queue.map { it.id })
    }

    @Test
    fun aBenchedEventIsNamedAndNeverTaken() {
        val queue = EventQueue(listOf(QueueMember("a", "a", "/tmp/a.png", benched = true), member("b")))
        val scan = queue.scan(present = { true })
        assertEquals(listOf("b"), scan.queue.map { it.id })
        assertEquals(listOf("a"), scan.benched)
    }

    @Test
    fun aBrokenEventIsNamedAndNeverTaken() {
        val broken = QueueMember("a", "a", "/tmp/a.png", broken = "خطوة مشتركة مش موجودة")
        val queue = EventQueue(listOf(broken, member("b")))
        val scan = queue.scan(present = { true })
        assertEquals(listOf("b"), scan.queue.map { it.id })
        assertEquals(1, scan.broken.size)
        assertEquals("a", scan.broken[0].id)
    }

    @Test
    fun anEventWithNoPictureIsNamedRatherThanGuessedAt() {
        val queue = EventQueue(listOf(member("a", entry = null)))
        val scan = queue.scan(present = { true })
        assertTrue(scan.queue.isEmpty())
        assertEquals(listOf("a"), scan.missing)
    }

    @Test
    fun aSingleEventAskedForIsTheSameQueueNarrowedToOne() {
        val queue = EventQueue(listOf(member("a"), member("b")), onlyId = "b")
        val scan = queue.scan(present = { true })
        assertEquals(listOf("b"), scan.queue.map { it.id })
        assertEquals(1, queue.size)
    }

    @Test
    fun whatWasDoneTodayIsSkippedOnTheFirstLookOnly() {
        val queue = EventQueue(listOf(member("a"), member("b")))
        val doneToday = setOf("a")
        val first = queue.scan(present = { true }, skipDoneToday = true, isDoneToday = { it.id in doneToday })
        assertEquals(listOf("b"), first.queue.map { it.id })
        // A later look in the same run still offers whatever appeared in the meantime, exactly as
        // the runner did before: only the first look respects the day's progress.
        val later = queue.scan(present = { true }, skipDoneToday = false, isDoneToday = { it.id in doneToday })
        assertEquals(listOf("a", "b"), later.queue.map { it.id })
    }
}
