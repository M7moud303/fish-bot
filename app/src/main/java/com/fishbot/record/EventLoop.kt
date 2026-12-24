package com.fishbot.record

/**
 * The run is a loop over the events that are available, not one event and stop.
 *
 * Availability is read from the screen, never from a list: an event row is available when it is
 * taught - its row carries a step count of at least one ("3 خطوات"). The same event with "0 خطوات"
 * is the same event in a different state, so it is skipped rather than guessed at. An event already
 * run in this loop is not picked again.
 *
 * The loop always ends in one of four ways, and each one is reported by name:
 *  - nothing available left,
 *  - the limit he set (events per loop, or wall clock),
 *  - a condition that never became true,
 *  - a collection check that found nothing to take, when that event was the only one left.
 */
data class LoopEvent(
    /** The normalised key of the event's name. */
    val key: String,
    /** The count on the row, or null when the row carries no number. */
    val stepsTaught: Int?
) {
    /** Taught and therefore doable now. A row with no count, or a zero, is not available. */
    val available: Boolean get() = (stepsTaught ?: 0) > 0
}

sealed class LoopEnd {
    data class NothingAvailable(val ran: Int) : LoopEnd()
    data class LimitReached(val ran: Int, val reason: String) : LoopEnd()
    data class ConditionNeverTrue(val ran: Int, val event: String, val condition: String) : LoopEnd()
    data class NothingToTake(val ran: Int, val event: String) : LoopEnd()
}

/** One event's own result. Events are separate units: one failing never speaks for another. */
data class EventOutcome(val event: String, val ok: Boolean, val reason: String = "")

class EventLoop(
    private val rows: List<LoopEvent>,
    /** How many events one loop may run. His number, not mine; five is the starting default. */
    private val maxEvents: Int = 5,
    /** How long the whole loop may take, in milliseconds. */
    private val maxMillis: Long = 15 * 60 * 1000L
) {
    private val done = LinkedHashSet<String>()
    private var startedAt = 0L
    private var started = false
    private var ran = 0

    fun start(now: Long) {
        startedAt = now
        started = true
    }

    /** The next event to run, or the reason there is none. Called after each event finishes. */
    fun next(now: Long): Any {
        if (ran >= maxEvents) return LoopEnd.LimitReached(ran, "الحد $maxEvents أحداث")
        if (started && now - startedAt >= maxMillis) {
            return LoopEnd.LimitReached(ran, "الوقت خلص")
        }
        val next = rows.firstOrNull { it.available && it.key !in done }
            ?: return LoopEnd.NothingAvailable(ran)
        done.add(next.key)
        ran++
        return next
    }

    fun finishedBy(event: String, condition: String): LoopEnd =
        LoopEnd.ConditionNeverTrue(ran, event, condition)

    fun emptyCollection(event: String): LoopEnd = LoopEnd.NothingToTake(ran, event)

    val ranCount: Int get() = ran

    private val outcomes = ArrayList<EventOutcome>()

    /** Each event reports for itself, and a failure is recorded rather than ending the loop. */
    fun record(event: String, ok: Boolean, reason: String = "") {
        outcomes.add(EventOutcome(event, ok, reason))
    }

    /** The end line: every event's own result, then what stopped the loop. */
    fun endLine(end: LoopEnd): String {
        val each = outcomes.joinToString(" • ") { o ->
            if (o.ok) "${o.event}: تمام" else "${o.event}: وقف — ${o.reason}"
        }
        val stop = when (end) {
            is LoopEnd.NothingAvailable -> "مفيش أحداث متاحة"
            is LoopEnd.LimitReached -> end.reason
            is LoopEnd.ConditionNeverTrue -> "الشرط «${end.condition}» محصلش في ${end.event}"
            is LoopEnd.NothingToTake -> "مفيش ناقص في المجرة لـ${end.event}"
        }
        return listOf(each, stop).filter { it.isNotEmpty() }.joinToString("\n")
    }
}
