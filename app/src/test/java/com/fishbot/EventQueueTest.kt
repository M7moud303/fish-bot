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
        // Named, but as what it is: a row that can never be recognised, not one that is off screen today.
        assertEquals(listOf("a"), scan.blind)
        assertTrue("and not in the list that says it will be back", scan.missing.isEmpty())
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

    @Test
    fun anEventTheSweepHasNotReachedIsNotCalledMissing() {
        // A sweep can span frames. An event it has not looked at yet is not on the missing list:
        // "not on the screen" is a claim about the screen, and this is only a claim about how far the
        // sweep has got - the line he reads says "مش موجود النهارده", which would be a lie.
        val queue = EventQueue(listOf(member("a"), member("b"), member("c")))
        val scan = queue.scan(present = { m -> if (m.id == "a") true else null })
        assertEquals(listOf("a"), scan.queue.map { it.id })
        assertTrue("nothing may be called missing by an unfinished sweep", scan.missing.isEmpty())
        assertFalse("and the sweep says it is unfinished", scan.complete)
    }

    @Test
    fun aFinishedSweepAnswersAsItAlwaysDid() {
        // The frame that finishes the sweep is the one that decides, and it decides with the same
        // lists the app has always read: found, missing, and the three it never looked for.
        val queue = EventQueue(
            listOf(
                member("a"),
                member("b"),
                QueueMember("c", "c", "/tmp/c.png", benched = true),
                member("d", entry = null)
            )
        )
        val scan = queue.scan(present = { m -> m.id == "a" })
        assertTrue("every member was answered", scan.complete)
        assertEquals(listOf("a"), scan.queue.map { it.id })
        assertEquals("not there this time", listOf("b"), scan.missing)
        // d has no picture at all, which is a different fact and its own list: nothing about it changes tomorrow.
        assertEquals("no picture to look for", listOf("d"), scan.blind)
        assertEquals(listOf("c"), scan.benched)
    }

    @Test
    fun theSameAnswerIsNotLookedForTwiceInOneSweep() {
        // The cache is the point of the sweep: a frame answers from what the sweep already learned
        // instead of walking the same picture again. Counted, so the claim is a number.
        val queue = EventQueue(listOf(member("a"), member("b")))
        var looks = 0
        val answers = HashMap<String, Boolean?>()
        fun present(m: QueueMember): Boolean? {
            val known = answers[m.id]
            if (known != null) return known
            looks++
            answers[m.id] = m.id == "a"
            return answers[m.id]
        }
        val first = queue.scan(present = { m -> present(m) })
        assertTrue(first.complete)
        val second = queue.scan(present = { m -> present(m) })
        assertTrue(second.complete)
        assertEquals("two members, two looks, however many frames the sweep spans", 2, looks)
    }

    @Test
    fun aFailedRunIsNotHeldBackLikeACleanOne() {
        // The cooldown exists so the bot does not walk straight back into something it just did well.
        // An event that failed did not do well, and holding it for the same half hour is how a broken
        // step got to look like an event that was never offered.
        val now = 1_000_000L
        val clean = QueueMember("clean", "clean", "/tmp/clean.png", lastRunAt = now - 60_000L)
        val failed = QueueMember("failed", "failed", "/tmp/failed.png", lastRunAt = now - 60_000L)
        val queue = EventQueue(listOf(clean, failed))
        val scan = queue.scan(
            present = { true },
            now = now,
            skipIfPlayedWithin = 30 * 60_000L,
            holdOf = { m -> com.fishbot.record.HoldPolicy.Held(if (m.id == "failed") 0L else 30 * 60_000L, m.lastRunAt) }
        )
        assertEquals("the one that failed is offered again at once", listOf("failed"), scan.queue.map { it.id })
        assertEquals("the one that finished cleanly waits", listOf("clean"), scan.cooling)
    }

    @Test
    fun aLongRunIsStillHeldAfterItFinishes() {
        // The half hour is measured from the finish, not from the start of the run that finished. Measured from the
        // start, a 35-minute run had spent the whole hold before it ended, and the next sweep walked straight back
        // into the event it had just finished - which is the one thing the hold exists to stop.
        val now = 1_000_000L
        val long = QueueMember("long", "long", "/tmp/long.png", lastRunAt = now - 40 * 60_000L)
        val queue = EventQueue(listOf(long))
        val scan = queue.scan(
            present = { true },
            now = now,
            holdOf = { m -> com.fishbot.record.HoldPolicy.held(now - 5 * 60_000L, m.lastRunAt) }
        )
        assertEquals("the event it just finished is not offered again", emptyList<String>(), scan.queue.map { it.id })
        assertEquals("it is cooling", listOf("long"), scan.cooling)
    }

    @Test
    fun theLineHeReadsCountsFromTheFinishToo() {
        // The queue holds from the finish, and the sentence that says how long is left has to be measured from the
        // same moment: a twenty-five minute run that finished a minute ago is held for twenty-nine more minutes, and
        // counting from the start said four.
        val now = 1_000_000L
        val startedAt = now - 25 * 60_000L
        val finishedAt = now - 60_000L
        val left = com.fishbot.record.holdLeftMs(
            finishedAt = finishedAt,
            playedAt = startedAt,
            now = now,
            cooldownMs = com.fishbot.record.HoldPolicy.AFTER_DONE_MS
        )
        assertEquals(29 * 60_000L, left)
        // And with no finish recorded it falls back to the start, which is the net rather than a case.
        assertEquals(
            5 * 60_000L,
            com.fishbot.record.holdLeftMs(0L, startedAt, now, com.fishbot.record.HoldPolicy.AFTER_DONE_MS)
        )
    }

    @Test
    fun aFinishOlderThanTheRunThatReplacedItIsNotTheMoment() {
        // An event whose run was cut off mid-way: its last finish is an hour old, and the run that replaced it
        // started a minute ago. The queue counts the hold from the start of that run (HoldPolicy.held drops a
        // finish that is older than the last run), so the line has to count from the same moment - it counted from
        // the hour-old finish, where the hold had already run out, and printed nothing while the queue held the
        // event for twenty-nine more minutes.
        val now = 10_000_000L
        val staleFinish = now - 60 * 60_000L
        val startedAgain = now - 60_000L
        val left = com.fishbot.record.holdLeftMs(
            finishedAt = staleFinish,
            playedAt = startedAgain,
            now = now,
            cooldownMs = com.fishbot.record.HoldPolicy.AFTER_DONE_MS
        )
        assertEquals(29 * 60_000L, left)
        // And it is the queue's own answer, not a second rule that happens to agree.
        assertEquals(
            com.fishbot.record.HoldPolicy.held(staleFinish, startedAgain).from + com.fishbot.record.HoldPolicy.AFTER_DONE_MS - now,
            left
        )
    }

    @Test
    fun withoutAPerMemberHoldNothingChanges() {
        // Every call site that has no answer to give keeps the behaviour it had: one hold for all.
        val now = 1_000_000L
        val recent = QueueMember("a", "a", "/tmp/a.png", lastRunAt = now - 60_000L)
        val queue = EventQueue(listOf(recent, member("b")))
        val scan = queue.scan(present = { true }, now = now, skipIfPlayedWithin = 30 * 60_000L)
        assertEquals(listOf("b"), scan.queue.map { it.id })
        assertEquals(listOf("a"), scan.cooling)
    }
}
