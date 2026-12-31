package com.fishbot.record

/**
 * Which farm of a mode is in turn, and whether the mode itself is closed.
 *
 * A mode that holds several farms plays them one after another: each has its own ceiling for the day, and the mode
 * has one across all of them. Two numbers with the same name is the defect this file exists to keep out of the loop -
 * so the arithmetic is here, pure, and the loop asks it instead of counting in its own head.
 *
 * What it does not do: decide anything about the game. It is asked after a farm has stopped, and its answer is
 * arithmetic about ceilings he set - never a reading of a screen.
 */
object FarmTurn {

    /**
     * The farm whose turn it is: the one with the fewest rounds so far, among those with rounds left today.
     *
     * Fewest first, and his order breaking a tie. First-with-rounds-left was the obvious rule and it was wrong: both
     * ceilings default to thirty, so a mode holding three farms played the first one thirty times, closed the mode on
     * its total, and left the other two on zero - every day, with no number typed anywhere to explain it. Fewest-first
     * is what makes three farms of thirty a turn: ten each, and a farm with a ceiling of five drops out of the turn by
     * itself once it is spent.
     *
     * [missing] is the farms that cannot be played - a row that is not on the phone, and one that is there with no
     * steps inside it. Both are skipped rather than played, and skipped rather than failing the run at that point: a
     * row with no picture cannot be matched, so a farm naming it would press nothing. The page says which ones, so the
     * skip is visible where he can act on it. Every asker must pass the same filter: a narrower one here let the turn
     * claim a farm the mode would skip, and the mode rebuilt itself every round without changing a thing.
     */
    fun inTurn(
        farms: List<ModeFarm>,
        done: (String) -> Int,
        missing: (String) -> Boolean = { false }
    ): ModeFarm? = farms
        .filter { !missing(it.rowId) && done(it.rowId) < it.ceiling }
        .minByOrNull { done(it.rowId) }

    /** The mode's own count for the day: every round played across every farm. */
    fun total(farms: List<ModeFarm>, done: (String) -> Int): Int = farms.sumOf { done(it.rowId) }

    /** Whether the mode's own ceiling has closed, across all its farms. */
    fun modeClosed(total: Int, ceiling: Int): Boolean = ceiling > 0 && total >= ceiling

    /**
     * Whether every farm is done, as opposed to one that still has rounds left.
     *
     * Asked apart from [inTurn] so the loop can say which ending it reached: «كل المزارع خلصت» and «فيه مزرعة
     * لسه فيها لفات» are two different facts about his day, and one line for both would be a line he cannot use.
     */
    fun allDone(farms: List<ModeFarm>, done: (String) -> Int, missing: (String) -> Boolean = { false }): Boolean =
        farms.isNotEmpty() && farms.filterNot { missing(it.rowId) }.all { done(it.rowId) >= it.ceiling }
}
