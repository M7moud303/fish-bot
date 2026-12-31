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
 */
object RowsStamp {

    fun of(rows: List<EventRow>): Long =
        rows.size.toLong() * 1_000_003L +
            (rows.maxOfOrNull { it.updatedAt } ?: 0L) +
            rows.filter { it.benched }.sumOf { it.id.hashCode().toLong() }
}
