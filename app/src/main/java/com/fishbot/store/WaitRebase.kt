package com.fishbot.store

import android.content.Context
import com.fishbot.learn.WaitBudget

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
 * Once, and behind one flag: the numbers it writes are indistinguishable from numbers learned on the new base, so a
 * second pass would add the pause twice.
 */
object WaitRebase {

    private const val PREFS = "wait_rebase"
    private const val KEY_DONE = "tap_base_done"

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
     * Whether this step still needs the pass: a learned wait, a recorded pause, and a pass that has not run.
     *
     * The pause is the whole difference between the two bases, so a step taught with none is already correct and is
     * left exactly as it is.
     */
    fun needsRebase(done: Boolean, waitMs: Long, waitedMs: Int): Boolean =
        !done && waitMs > 0L && waitedMs > 0

    /** Runs the pass once, off the main thread. Called beside the step library's own pass. */
    fun ensureRebased(context: Context) {
        if (running) return
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_DONE, false)) return
        running = true
        Thread {
            var moved = 0
            try {
                for (row in EventRows.list(app)) {
                    for ((kind, steps) in listOf("path" to row.path, "play" to row.play)) {
                        for (step in steps) {
                            if (!needsRebase(done = false, waitMs = step.waitMs, waitedMs = step.waitedMs)) continue
                            val next = rebased(step.waitMs, step.waitedMs, step.timeoutMs)
                            if (next == step.waitMs) continue
                            if (EventRows.setStepWait(app, row.id, kind, step.id, next)) moved++
                        }
                    }
                }
                prefs.edit().putBoolean(KEY_DONE, true).commit()
                if (moved > 0) {
                    com.fishbot.safety.SafetyLog.write(app, "waits: rebased $moved steps onto the tap base")
                }
            } catch (e: Throwable) {
                // A failed pass leaves every row as it was and the flag unset, so the next launch tries again.
                com.fishbot.safety.SafetyLog.write(app, "wait rebase failed: ${e.message}")
            } finally {
                running = false
            }
        }.start()
    }
}
