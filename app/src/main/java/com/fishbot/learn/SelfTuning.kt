package com.fishbot.learn

import android.content.Context
import com.fishbot.store.BotConfigLoader

/**
 * The bot's own hand on its numbers.
 *
 * «خلي ف مساحه للبوت يعدل اعداداته و يظبط كركته زي ما هو عايز»: the settings stay in the persisted
 * config - they are not constants and the page no longer binds them - and the bot may move them from
 * what its own runs showed. What it may NOT do is move one past its bounds or jump: every change is
 * one step toward the number the run pointed at, and a value already at its edge stays there.
 *
 * This is the writing half only. It reads no ledger and decides nothing about what "worked"; the
 * caller passes the number the run pointed at. [ThresholdPolicy] keeps producing the proposals a
 * person sees, and this is what a run uses when nobody is looking.
 */
object SelfTuning {

    /** Where a number may live and how far one run may move it. */
    data class Bound(val min: Double, val max: Double, val step: Double)

    /**
     * The five numbers the bot tunes, with the range each is allowed in. The floors are the values
     * below which a run stops being a run (a 5ms tap never lands, a 1m depth never scrolls), and the
     * ceilings are the point past which the screen no longer answers.
     */
    val BOUNDS: Map<String, Bound> = mapOf(
        "tapDurationMs" to Bound(20.0, 400.0, 40.0),
        "swipeDurationMs" to Bound(100.0, 1500.0, 100.0)
    )
    // Three keys left this map because nothing on the run path reads them, and a number the app offers to move while
    // nothing reads it tells him the bot is tuning something it is not.
    //
    // matchThreshold went first: the number a step is actually matched at is its own threshold floored at
    // MatchThreshold.STEP, and MatchThreshold records why - after a reskin a shipped picture scored 0.53 to 0.59, and
    // at 0.50 the bot matched a different item and pressed it. A tunable that can reach 0.50 is exactly the state
    // that floor exists to make impossible.
    //
    // maxDepth and seats went next: their only appearance in the run path is one log line (CaptureService.kt:1011).
    //
    // What stays is real: tapDurationMs and swipeDurationMs are read by the tap and the swipe themselves
    // (FishAccessibilityService.kt:767 and :677).

    /** The value one step from [current] toward [target], inside the key's bounds. */
    fun next(key: String, current: Double, target: Double): Double? {
        val bound = BOUNDS[key] ?: return null
        val delta = (target - current).coerceIn(-bound.step, bound.step)
        val next = (current + delta).coerceIn(bound.min, bound.max)
        return if (next == current) null else next
    }

    /**
     * Write one step. Returns the value written, or null when the key is not tunable, the run pointed
     * at the value already there, or the write itself failed - a tuner that says "done" when the
     * file did not change is worse than one that does nothing.
     */
    fun apply(context: Context, key: String, current: Double, target: Double): Double? {
        val next = next(key, current, target) ?: return null
        return if (BotConfigLoader.setNumericSetting(context, key, next, byUser = false)) next else null
    }
}
