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
    fun anEventThatAlreadyRanTodayIsStillOffered() {
        // The queue used to skip anything the app's own state called done today, and that was a
        // claim it could not back up: the game renews attempts and gives more than one. The queue
        // knows nothing about the day, so an event the screen shows is offered whatever the app
        // recorded earlier - and it is offered, not called missing.
        val queue = EventQueue(listOf(member("a"), member("b")))
        val scan = queue.scan(present = { true })
        assertEquals(listOf("a", "b"), scan.queue.map { it.id })
        assertTrue(scan.missing.isEmpty())
        assertTrue(scan.cooling.isEmpty())
    }

    @Test
    fun anEventPlayedTwoMinutesAgoWaitsOutTheCooldown() {
        val now = 1_000_000L
        val recent = QueueMember("a", "a", "/tmp/a.png", lastRunAt = now - 2 * 60_000L)
        val queue = EventQueue(listOf(recent, member("b")))
        val scan = queue.scan(present = { true }, now = now, skipIfPlayedWithin = 30 * 60_000L)
        assertEquals(listOf("b"), scan.queue.map { it.id })
        // On the screen and fine, so it is named as cooling rather than as missing: the app is
        // pacing itself, and it does not get to say the event is not there.
        assertEquals(listOf("a"), scan.cooling)
        assertTrue(scan.missing.isEmpty())
    }

    @Test
    fun theSameEventIsOfferedOnceTheCooldownHasPassed() {
        val now = 1_000_000L
        val older = QueueMember("a", "a", "/tmp/a.png", lastRunAt = now - 31 * 60_000L)
        val queue = EventQueue(listOf(older))
        val scan = queue.scan(present = { true }, now = now, skipIfPlayedWithin = 30 * 60_000L)
        assertEquals(listOf("a"), scan.queue.map { it.id })
        assertTrue(scan.cooling.isEmpty())
    }

    @Test
    fun anEventHeAskedForByNameIsNeverHeldBackByTheCooldown() {
        // The cooldown is the app's pacing. It never overrides his own pick, or asking for one event
        // by name right after playing it would wait out half an hour on an empty screen.
        val now = 1_000_000L
        val justPlayed = QueueMember("a", "a", "/tmp/a.png", lastRunAt = now - 60_000L)
        val queue = EventQueue(listOf(justPlayed), onlyId = "a")
        val scan = queue.scan(present = { true }, now = now, skipIfPlayedWithin = 30 * 60_000L)
        assertEquals(listOf("a"), scan.queue.map { it.id })
        assertTrue(scan.cooling.isEmpty())
    }

    @Test
    fun theEventThatRanLastGoesToTheBack() {
        // The order is fixed at teach time and a loop plays only the first few of it, so without
        // rotation the tail is never reached: the same events played in the same order every loop,
        // and the cooldown never shook it for someone who plays once a day.
        val queue = EventQueue(
            listOf(
                QueueMember("a", "a", "/tmp/a.png", lastRunAt = 0L),
                QueueMember("b", "b", "/tmp/b.png", lastRunAt = 900_000L),
                QueueMember("c", "c", "/tmp/c.png", lastRunAt = 300_000L)
            )
        )
        val scan = queue.scan(present = { true })
        assertEquals("never-run first, then the oldest", listOf("a", "c", "b"), scan.queue.map { it.id })
    }

    @Test
    fun everyoneNeverRunKeepsTheOrderHeTaught() {
        // A fresh install, everything taught today: every stamp is zero, and nothing he taught first
        // may jump the queue for no reason.
        val queue = EventQueue(listOf(member("a"), member("b"), member("c")))
        val scan = queue.scan(present = { true })
        assertEquals(listOf("a", "b", "c"), scan.queue.map { it.id })
    }

    @Test
    fun onlyWhatWillRunIsReordered() {
        // Missing, benched and broken are reports he reads, not a run order: they keep the order he
        // taught so the lines do not shuffle between looks.
        val queue = EventQueue(
            listOf(
                QueueMember("a", "a", "/tmp/a.png", lastRunAt = 900_000L),
                QueueMember("b", "b", "/tmp/b.png", benched = true, lastRunAt = 0L),
                member("c"),
                member("d")
            )
        )
        val scan = queue.scan(present = { it.id == "a" || it.id == "c" })
        assertEquals(listOf("c", "a"), scan.queue.map { it.id })
        assertEquals(listOf("b"), scan.benched)
        assertEquals(listOf("d"), scan.missing)
    }
}
