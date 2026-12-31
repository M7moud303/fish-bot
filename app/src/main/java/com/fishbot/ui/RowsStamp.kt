package com.fishbot.ui

import com.fishbot.store.EventRow

/**
 * What the events page was built from, as one number, so a return can tell whether it is still true.
 *
 * The page is built once: a row created from its own «سجّل حدث جديد» pill, or one taught while the page stood behind
 * the game, left it showing the list from before. The stamp is what makes a return rebuild only when something moved,
 * so the scroll stays where he left it on a plain return.
 *
 * The bench is not a row edit. It lives in EventStore's stats, and nothing moves `updatedAt` when a run benches a row
 * - while the list draws that row three ways from it: its words, its amber, and its height. So a run that benched a
 * row left the page showing it as playable, with a tick box that played nothing because the queue drops benched rows.
 * That is a control that looks usable and is not, which is why the bench has its own term here.
 *
 * The term is the set of benched rows, not their count: benching one row and approving another in the same interval
 * leaves a count the same and the list stale.
 *
 * Two more things the line draws are written outside the row document as well, and a running session changes both:
 * today's state («اتلعب النهاردة», «اتلعب — النهاية مش متأكدة») lives in FlowState's own prefs, and the stop note comes
 * from the review state EventStore.noteFailure writes - and the store writes no `updatedAt` at all. An open list over a
 * session that finishes or stops a row showed a bench that was current beside a day state and a stop reason that were
 * not, which reads worse than all three being stale. So both have terms here too, and the page stamps from the same
 * function it draws from.
 *
 * The facts this stamp covers, all of them drawn on a row and none of them moving `updatedAt`:
 *   - the bench, which decides the row's words, its amber and its height;
 *   - today's state, from FlowState's prefs;
 *   - the stop note, from the review state EventStore.noteFailure writes.
 *
 * The rule for the next one: anything new the list draws on a row needs its own term in [of], in the same change that
 * starts drawing it. A field that only arrives with a row edit is already covered by `updatedAt`; a field written
 * somewhere else is not, and a page that misses it shows a live session's result as the state before it.
 */
object RowsStamp {

    fun of(rows: List<EventRow>, playedToday: Set<String> = emptySet()): Long =
        rows.size.toLong() * 1_000_003L +
            (rows.maxOfOrNull { it.updatedAt } ?: 0L) +
            rows.filter { it.benched }.sumOf { it.id.hashCode().toLong() } +
            // The day's own state, by row: a set, because which row was played matters and a count would let one
            // row's finish hide another's.
            playedToday.sumOf { it.hashCode().toLong() } +
            // The stop note, with the row it belongs to: the same sentence on another row is another fact.
            rows.filter { it.stopNote.isNotBlank() }.sumOf { (it.id + "\u0000" + it.stopNote).hashCode().toLong() }
}
