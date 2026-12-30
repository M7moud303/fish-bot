package com.fishbot.store

import android.content.Context
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The one record of the run that is going on, kept where a kill cannot take it.
 *
 * Everything the app knew about a run used to be lost when the process died: log.txt has the story and he
 * cannot read it, the ledger has attempts with no seams, FlowState only writes when an event finishes, and
 * the guard's own sentence is about the service rather than about his run. So a run cut off at step 3 of 4
 * replayed from step 0 with nothing anywhere saying why - and the sentence he got said the service had come
 * back on its own, which is true and useless.
 *
 * One record, one file, written three times: when a run starts, when it moves to another step, and when it
 * ends. First end wins, because a run has one ending and the first one to say so is the one that happened.
 *
 * commit(), not apply(): the whole point is to survive a kill that lands immediately after the write, and
 * apply() would hand the bytes to a background flush that the kill can take with it.
 */
object LastRun {

    private const val PREFS = "last_run"
    private const val KEY = "record"

    /** One run, as it is written. */
    data class Record(
        val id: String,
        val startedAt: Long,
        val account: String,
        /**
         * The account's own id - the key its minutes are stored under - and not the label he reads.
         *
         * The label was the only account the record carried, and the play minutes are written under an
         * account id: so a run the process did not outlive, whose minutes are counted at the next launch,
         * landed them on whichever account the resolver had picked by then. The label cannot stand in for
         * this one, it is a name. Empty on a record written before this existed, and then the active
         * account is used exactly as it was.
         */
        val accountId: String = "",
        val eventId: String,
        val eventName: String,
        /** The step it is on, counted from 0, and how many the event has. */
        val step: Int,
        val steps: Int,
        val stepId: String,
        /**
         * 0 while the run is going. A run that never wrote an end was cut off.
         *
         * For a killed run this is the last moment the app heard from it - the newest ledger line -
         * and not the moment the app came back. The difference is a night: a run force-stopped at
         * 23:40 used to be stamped 09:12, the next launch.
         */
        val endedAt: Long,
        val reason: String,
        /** When the death was noticed, which is the launch. 0 on records written before this existed. */
        val detectedAt: Long = 0L,
        /**
         * How much of the span was not the app playing: the world away, and a teach.
         *
         * The record held only its two ends, so a run he sat through a ten-minute call with and then
         * lost to the OEM cleaner added ten minutes of play to the day - the one door that counted wall
         * time while every other door subtracted both pauses. 0 on records written before this existed.
         */
        val away: Long = 0L,
        val teach: Long = 0L,
        /**
         * The build the run was played on, as the begin seam writes it.
         *
         * The record is closed by the process that comes after - the killed seam is written at the next
         * launch - and that process knows only the build it is running. So a run that died on A and was
         * closed after an install of B was filed under B: the begin seam said A, the killed seam said B,
         * groupByBuild reads the seam, and the death of the run he asks about was attributed to a build
         * that never ran it. The account, accountId, away and teach are here for the same reason. Empty
         * on a record written before this existed, and then the seam falls back to the build in hand.
         */
        val build: String = ""
    ) {
        val open: Boolean get() = endedAt == 0L

        /** «الحدث الأول» خطوة 3 من 4 - the position as he sees it, never the internal id. */
        fun where(): String {
            if (eventName.isBlank()) return ""
            if (steps <= 0) return "«$eventName»"
            return "«$eventName» خطوة ${(step + 1).coerceIn(1, steps)} من $steps"
        }

        fun toJson(): String = JSONObject().apply {
            put("id", id)
            put("startedAt", startedAt)
            put("account", account)
            put("accountId", accountId)
            put("eventId", eventId)
            put("eventName", eventName)
            put("step", step)
            put("steps", steps)
            put("stepId", stepId)
            put("endedAt", endedAt)
            put("reason", reason)
            put("detectedAt", detectedAt)
            put("away", away)
            put("teach", teach)
            put("build", build)
        }.toString()

        companion object {
            fun fromJson(text: String): Record? = try {
                val o = JSONObject(text)
                Record(
                    id = o.optString("id"),
                    startedAt = o.optLong("startedAt"),
                    account = o.optString("account"),
                    accountId = o.optString("accountId", ""),
                    eventId = o.optString("eventId"),
                    eventName = o.optString("eventName"),
                    step = o.optInt("step"),
                    steps = o.optInt("steps"),
                    stepId = o.optString("stepId"),
                    endedAt = o.optLong("endedAt"),
                    reason = o.optString("reason"),
                    detectedAt = o.optLong("detectedAt"),
                    away = o.optLong("away", 0L),
                    teach = o.optLong("teach", 0L),
                    build = o.optString("build", "")
                )
            } catch (e: Throwable) {
                null
            }
        }
    }

    /**
     * One worker for the position writes, and one slot that always holds the newest.
     *
     * atStep runs on the frame path, and a disk write there would turn a slow frame into a stall on the
     * thread that takes frames. So the position is posted here: the slot is overwritten rather than
     * queued, so a burst of steps can never leave writes waiting behind each other, and a write is only
     * started when none is already in flight.
     *
     * The cost of that choice, said plainly: a kill that lands between the post and the write loses the
     * last position, typically tens of milliseconds of it. The record then names the step before. For
     * "which step was it on when it died" that is the right trade; for an audit trail it would not be.
     */
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "last-run").apply { isDaemon = true }
    }
    private val writing = AtomicBoolean(false)
    private val slot = Any()
    private var pendingStep = -1
    private var pendingSteps = -1
    private var pendingId = ""

    fun begin(
        context: Context,
        id: String,
        startedAt: Long,
        account: String,
        accountId: String = "",
        eventId: String,
        eventName: String,
        steps: Int,
        stepId: String
    ): Record {
        val record = Record(
            id = id, startedAt = startedAt, account = account, accountId = accountId,
            eventId = eventId, eventName = eventName,
            step = 0, steps = steps, stepId = stepId,
            endedAt = 0L, reason = "",
            // The same tag the begin seam carries, from the same reader: the record and the seam cannot
            // name different builds for the run they describe.
            build = com.fishbot.record.RunLedger.buildTag(context.applicationContext)
        )
        write(context.applicationContext, record)
        return record
    }

    /** The run moved to another step. Posted, never written on the caller's thread. */
    fun atStep(context: Context, index: Int, steps: Int, stepId: String) {
        val app = context.applicationContext
        synchronized(slot) {
            pendingStep = index
            pendingSteps = steps
            pendingId = stepId
        }
        if (!writing.compareAndSet(false, true)) return
        try {
            worker.execute {
                try {
                    drain(app)
                } finally {
                    writing.set(false)
                }
            }
        } catch (e: Exception) {
            writing.set(false)
        }
    }

    private fun drain(context: Context) {
        while (true) {
            val index: Int
            val steps: Int
            val stepId: String
            synchronized(slot) {
                if (pendingStep < 0) return
                index = pendingStep
                steps = pendingSteps
                stepId = pendingId
                pendingStep = -1
            }
            val current = read(context) ?: return
            // A record that already ended is not moved: the end is the last thing that happened to it.
            if (!current.open) return
            write(
                context,
                current.copy(step = index, steps = steps.coerceAtLeast(0), stepId = stepId)
            )
        }
    }

    /**
     * The run ended, with the reason it ended for.
     *
     * First end wins: a run has one ending, and a second call - the service tearing down after the run
     * already stopped - must not overwrite the reason the run actually stopped for.
     */
    fun end(
        context: Context,
        endedAt: Long,
        reason: String,
        awayMs: Long = 0L,
        teachMs: Long = 0L
    ): Record? {
        val app = context.applicationContext
        val current = read(app) ?: return null
        if (!current.open) return current
        // Written before the runner is let go: after that the pauses are not readable anywhere, and
        // the killed-run door is the only one that reads this record instead of the runner.
        val closed = current.copy(
            endedAt = endedAt,
            reason = reason,
            away = awayMs.coerceAtLeast(0L),
            teach = teachMs.coerceAtLeast(0L)
        )
        write(app, closed)
        return closed
    }

    /**
     * Closes a record that was never ended, as a run that was killed, and returns it.
     *
     * Called once when the service starts: an open record at that moment is a run the process did not
     * outlive. The caller decides what to say about it - this only records that it happened, and it
     * records it before anything else runs, so a second kill cannot lose it again.
     */
    fun reconcile(context: Context, now: Long): Record? {
        val app = context.applicationContext
        val current = read(app) ?: return null
        if (!current.open) return null
        // The honest time is the last thing the ledger heard from this run, not the moment the app
        // came back. The floor check rejects a line from an earlier run - he may have started
        // something else between - and falls back to now rather than borrowing another run's clock.
        val lastActivity = com.fishbot.record.RunLedger.lastLineTime(app)
            ?.takeIf { it in current.startedAt..now } ?: now
        // The pauses come from the ledger, because the runner that held them did not survive: a
        // force-stop or the OEM cleaner never runs onDestroy, so this is the only door a killed run
        // closes through, and it used to leave the zeros start wrote. The exact case the record's own
        // fields were added for - a ten-minute call, then the cleaner - was still counted as play.
        val paused = runCatching {
            com.fishbot.record.RunLedger.pausedMs(app, current.startedAt, lastActivity)
        }.getOrDefault(0L)
        val closed = current.copy(
            endedAt = lastActivity,
            detectedAt = now,
            reason = KILLED,
            away = paused.coerceAtLeast(0L)
        )
        write(app, closed)
        return closed
    }

    fun open(context: Context): Record? = read(context.applicationContext)?.takeIf { it.open }

    fun last(context: Context): Record? = read(context.applicationContext)

    /** The reason a reconciled record carries. Its own word, so the caller can tell it from a clean stop. */
    const val KILLED = "killed"

    /**
     * The sentence for the home block, when nothing is recording.
     *
     * Pure, so what he reads can be tested without a context: a run that ended cleanly says so and does
     * not alarm him, and a run that was killed says where it was, which is the only thing he can act on.
     */
    fun line(record: Record?): String {
        if (record == null) return ""
        val where = record.where()
        return when {
            record.open -> if (where.isEmpty()) "التشغيل شغال" else "شغال على $where"
            record.reason == KILLED -> {
                val base = if (where.isEmpty()) "آخر تشغيل: وقف فجأة" else "آخر تشغيل: وقف فجأة عند $where"
                val late = record.detectedAt > 0L && record.detectedAt - record.endedAt > TEN_MINUTES
                base + " — آخر نشاط " + clock(record.endedAt) +
                    if (late) " (اتعرف عليه " + clock(record.detectedAt) + ")" else ""
            }
            record.reason.isBlank() -> if (where.isEmpty()) "" else "آخر تشغيل: خلص $where"
            else -> "آخر تشغيل: وقف — ${record.reason}" + if (where.isEmpty()) "" else " ($where)"
        }
    }

    /** Ten minutes: past this the gap between the last activity and the launch is worth saying. */
    private const val TEN_MINUTES = 10L * 60_000L

    /** HH:mm, the way he reads a clock. */
    private fun clock(at: Long): String = try {
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(at))
    } catch (e: Throwable) {
        ""
    }

    private fun read(context: Context): Record? = try {
        prefs(context).getString(KEY, null)?.let { Record.fromJson(it) }
    } catch (e: Throwable) {
        null
    }

    private fun write(context: Context, record: Record) {
        try {
            prefs(context).edit().putString(KEY, record.toJson()).commit()
        } catch (e: Throwable) {
            // A record that cannot be written is a missing sentence, not a failed run.
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
