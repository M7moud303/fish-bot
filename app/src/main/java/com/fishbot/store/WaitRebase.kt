package com.fishbot.store

import android.content.Context
import com.fishbot.learn.WaitBudget
import com.fishbot.record.ModeCatalogue

/**
 * One pass that moves the waits already learned on his phone onto the base the run measures on now.
 *
 * The ledger's `waited=` used to be the step's own clock - search time, the pause excluded - so every stored `waitMs`
 * was a search time. Since the ledger's wait moved onto the budget clock, the same field is the time from the tap,
 * pause included, and a stored number is applied from the tap: a step with a 6s pause and a learned 21s would get 15
 * seconds of search instead of 21, and the steps that needed the most time are the ones that would stop early.
 *
 * The rebase adds the pause back. It cannot do that alone - the window a learned wait is clamped into carries the
 * pause too, or the cap would put the number straight back where it was - which is why the two landed together.
 *
 * The marker lives on the row, not in a flag. The numbers it writes are indistinguishable from numbers learned on the
 * new base, so something has to say which steps it has already moved: a pref flag says "a pass ran" and nothing about
 * which rows, which account or which backup it covered, so it made an interrupted walk double the pause on the rows it
 * had reached, skipped every account that was not active on the first launch, and ignored a restored backup either way.
 * [MARK] on the step is the record, so the walk can be repeated, resumed and run per account.
 */
object WaitRebase {

    /** The base a step's learned wait is on once this pass has moved it. */
    internal const val MARK = "tap"

    /**
     * Accounts walked in this process.
     *
     * The marker is what makes a second launch safe; this only keeps the walk off the common path inside one launch,
     * where [EventRows.list] is called on every page. Per account, because the rows are.
     */
    private val walked = java.util.Collections.synchronizedSet(HashSet<String>())

    /** A pass in flight, so the walk below cannot re-enter through EventRows.list and rebase twice. */
    @Volatile
    private var running = false

    /**
     * The number a stored learned wait becomes, on the base the run uses now.
     *
     * Pure, so the arithmetic is checkable without a phone: [waitMs] was learned as search time, so it gains the
     * recorded pause, and the result stays inside the window that wait will be clamped into when it is read.
     */
    fun rebased(waitMs: Long, waitedMs: Int, taughtMs: Long): Long {
        if (waitMs <= 0L) return waitMs
        val ceiling = WaitBudget.ceilingOf(taughtMs, waitedMs)
        return (waitMs + waitedMs.coerceAtLeast(0).toLong()).coerceAtMost(ceiling)
    }

    /**
     * Whether this step still needs the pass: a learned wait, a recorded pause, and no marker saying it is on the
     * base the run uses now.
     *
     * The pause is the whole difference between the two bases, so a step taught with none is already correct and is
     * left exactly as it is. A step this pass already wrote is skipped: the numbers cannot say which base they are on,
     * and the marker is the only thing that can.
     */
    fun needsRebase(waitBase: String, waitMs: Long, waitedMs: Int): Boolean =
        waitBase != MARK && waitMs > 0L && waitedMs > 0

    /** Runs the pass for one account, off the main thread. Called beside the step library's own pass. */
    fun ensureRebased(context: Context, accountId: String) {
        if (running) return
        if (!walked.add(accountId)) return
        val app = context.applicationContext
        running = true
        Thread {
            var moved = 0
            try {
                for (row in EventRows.list(app, accountId)) {
                    for ((kind, steps) in listOf("path" to row.path, "play" to row.play)) {
                        for (step in steps) {
                            if (!needsRebase(step.waitBase, step.waitMs, step.waitedMs)) continue
                            val next = rebased(step.waitMs, step.waitedMs, step.timeoutMs)
                            // Marked even when the number does not move: it is already inside the window on the tap
                            // base, and leaving it unmarked would put it back in this walk on every launch.
                            if (EventRows.setStepWait(app, row.id, kind, step.id, next, accountId, tapBase = true)) {
                                if (next != step.waitMs) moved++
                            }
                        }
                    }
                }
                // And the modes: their steps live in their own file, so the row walk above never saw them, and a
                // mode is the path the farm plays everything by.
                moved += ModeCatalogue.rebaseWaits(app, accountId) { waitMs, waitedMs, taughtMs ->
                    rebased(waitMs, waitedMs, taughtMs)
                }
                if (moved > 0) {
                    com.fishbot.safety.SafetyLog.write(app, "waits: rebased $moved steps onto the tap base")
                }
            } catch (e: Throwable) {
                // Not atomic, and it does not need to be: each row is written on its own and marked as it is written,
                // so a throw or a kill leaves the rows this pass reached moved and marked, and the rest untouched. The
                // next launch skips the marked ones and carries on - instead of adding the pause to them a second time,
                // which is what a single flag for the whole phone did.
                com.fishbot.safety.SafetyLog.write(app, "wait rebase stopped: ${e.message}")
            } finally {
                running = false
            }
        }.start()
    }
}
