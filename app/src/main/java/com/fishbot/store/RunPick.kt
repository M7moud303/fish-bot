package com.fishbot.store

import android.content.Context

/**
 * The events he ticked, which is what the one run button plays.
 *
 * «انا عايزه يجمع كل المسارات و يخليها ف زرار واحد بس و الاحداث عشان اشغلها يكون ف مربع مع كل حدث
 * واتا اغلم عليه»: the choice of what a run plays lives in a box beside each event, and the run is
 * one button. Nothing ticked means everything, so the button is never a dead end - that is his rule,
 * not a convenience.
 *
 * Stored as the set itself rather than a flag per row: the run reads it once per sweep, and a row
 * that is deleted takes its id out of the set the next time the set is read against the rows he has.
 */
object RunPick {

    private const val PREFS = "fishbot"

    /**
     * The key, per account.
     *
     * The rows are per account and this set was not, so a tick made in one account was invisible from
     * the other: the run compared it against the active account's rows, found nothing, cleared the
     * selection and said «اللي علّمت عليهم مش موجودين» about rows that existed a switch away. The set
     * is kept where the rows are kept, and switching accounts keeps each one's ticks.
     */
    private fun key(context: Context): String = "run_selection_" + AccountStore.active(context)

    /** The key before the set was per account, read once and moved to the account that had it. */
    private const val LEGACY_KEY = "run_selection"

    /** Every id he has ticked, as stored. Ids of deleted rows are dropped on read. */
    fun ids(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val own = prefs.getStringSet(key(context), null)
        if (own != null) return own.toSet()
        // The one-time move: an install that had ticks before this change keeps them on the account it
        // was on, and the shared key goes so a second account cannot inherit them.
        val legacy = prefs.getStringSet(LEGACY_KEY, null) ?: return emptySet()
        prefs.edit().putStringSet(key(context), legacy.toSet()).remove(LEGACY_KEY).apply()
        return legacy.toSet()
    }

    fun isOn(context: Context, rowId: String): Boolean = rowId in ids(context)

    fun count(context: Context): Int = ids(context).size

    fun toggle(context: Context, rowId: String) {
        if (rowId.isBlank()) return
        val now = ids(context).toMutableSet()
        if (!now.remove(rowId)) now.add(rowId)
        write(context, now)
    }

    fun set(context: Context, rowId: String, on: Boolean) {
        if (rowId.isBlank()) return
        val now = ids(context).toMutableSet()
        if (on) now.add(rowId) else now.remove(rowId)
        write(context, now)
    }

    fun clear(context: Context) = write(context, emptySet())

    /**
     * What a run may play: the ticked ids, or null when he ticked nothing.
     *
     * Null is the whole list on purpose. A run with an empty selection is a run over everything he
     * has, which is what he asked for - an empty selection that played nothing would make the one
     * button a dead end on a fresh phone.
     */
    fun filter(context: Context): Set<String>? = ids(context).takeIf { it.isNotEmpty() }

    /**
     * The ticked ids that still have a row behind them, so a deleted row cannot hold a run open on
     * an event that is not there any more.
     */
    fun live(context: Context, rowIds: Collection<String>): Set<String> {
        val have = rowIds.toSet()
        return ids(context).filter { it in have }.toSet()
    }

    private fun write(context: Context, ids: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(key(context), ids).apply()
    }
}
