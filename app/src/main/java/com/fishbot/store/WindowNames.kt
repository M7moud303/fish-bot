package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

/**
 * The names the app actually read off the last screen the game was showing, offered back to him so
 * he picks one instead of retyping it. A row name typed with one wrong letter never matches the
 * window it was taught for, and he would never learn why; the app has just seen the name, so it
 * should hand it over.
 *
 * This reads only. Nothing here taps, records, or keeps a picture.
 */
object WindowNames {

    /** Old enough that the screen has probably changed: the list is not offered as the truth. */
    private const val FRESH_MS = 5 * 60_000L

    private const val MAX_NAMES = 14

    /** The names from the last read screen, newest first in the order they appeared. */
    fun recent(context: android.content.Context): List<String> {
        // One read of the tree, for the reason the store was made one field: the package, the age and the
        // nodes below are three facts about ONE screen, and three accessors are three moments - a walk that
        // landed between them offered him another app's texts as the game's names. Snap's own doc names this
        // reader as the one that read another app's nodes under a fresh stamp, and it went on reading them
        // one at a time after the store was made whole.
        val tree = TreeSnapshot.taken()
        if (tree.pkg.isEmpty()) return emptyList()
        // A duration off the monotonic clock, like the tree's own age checks: a clock correction made
        // `now - takenAt` negative (a tree that never ages) or made every tree stale, and this reader was
        // left on the wall clock when the other three moved - so the names he is offered while teaching
        // were the last thing still able to go blank for no reason the screen could explain.
        if (ageMs(tree.atUp) > FRESH_MS) return emptyList()
        val game = AutoRecord.gamePackage(context)
        if (!AutoRecord.isTheGamePackage(context, tree.pkg)) return emptyList()
        val seen = LinkedHashSet<String>()
        for (node in tree.nodes) {
            // A label can carry the text and its description joined with a dot; the text is the name.
            val text = node.text.substringBefore(" · ").trim()
            if (text.length < 2 || text.length > 40) continue
            if (text.all { !it.isLetterOrDigit() }) continue
            seen.add(text)
            if (seen.size >= MAX_NAMES) break
        }
        return seen.toList()
    }

    /** How old the tree is, as a duration, or a value past any freshness when nothing was ever walked. */
    private fun ageMs(atUp: Long = TreeSnapshot.takenAtUp): Long {
        if (atUp <= 0L) return Long.MAX_VALUE
        return (android.os.SystemClock.elapsedRealtime() - atUp).coerceAtLeast(0L)
    }

    /**
     * How long ago the screen was read, in words he can act on.
     *
     * A tree that was never walked has no age, and this says so itself rather than trusting the caller's guard:
     * [ageMs] answers Long.MAX_VALUE for that state, and divided down and narrowed to an Int it printed
     * «قبل -2047687697 ساعة». The one caller sits behind `names.isNotEmpty()` today, which is why nobody saw it.
     */
    fun age(context: android.content.Context): String {
        val atUp = TreeSnapshot.takenAtUp
        return ageWords(
            if (atUp <= 0L) -1L
            else (android.os.SystemClock.elapsedRealtime() - atUp).coerceAtLeast(0L) / 1000L
        )
    }

    /**
     * The same words from whole seconds, and a negative for a screen that was never read.
     *
     * Pure, so the sentence is checkable without a phone: the app's own rule for an Arabic count says a screen read
     * two minutes ago is «قبل دقيقتين», not «قبل 2 دقيقة», and this line sits under a name he is told to press.
     */
    internal fun ageWords(seconds: Long): String = when {
        seconds < 0L -> "لسه مقريتش الشاشة"
        seconds < 60 -> "قبل ثواني"
        seconds < 3600 -> "قبل " + com.fishbot.ui.Counts.minutes((seconds / 60).toInt())
        else -> "قبل " + com.fishbot.ui.Counts.hours((seconds / 3600).toInt())
    }
}
