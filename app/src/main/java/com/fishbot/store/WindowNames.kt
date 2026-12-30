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
        if (TreeSnapshot.packageName.isEmpty()) return emptyList()
        // A duration off the monotonic clock, like the tree's own age checks: a clock correction made
        // `now - takenAt` negative (a tree that never ages) or made every tree stale, and this reader was
        // left on the wall clock when the other three moved - so the names he is offered while teaching
        // were the last thing still able to go blank for no reason the screen could explain.
        if (ageMs() > FRESH_MS) return emptyList()
        val game = AutoRecord.gamePackage(context)
        if (!AutoRecord.isTheGamePackage(context, TreeSnapshot.packageName)) return emptyList()
        val seen = LinkedHashSet<String>()
        for (node in TreeSnapshot.nodes) {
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
    private fun ageMs(): Long {
        val atUp = TreeSnapshot.takenAtUp
        if (atUp <= 0L) return Long.MAX_VALUE
        return (android.os.SystemClock.elapsedRealtime() - atUp).coerceAtLeast(0L)
    }

    /** How long ago the screen was read, in words he can act on. */
    fun age(context: android.content.Context): String {
        val seconds = ageMs() / 1000L
        return when {
            seconds < 60 -> "قبل ثواني"
            // The app's own rule for an Arabic count: a screen read two minutes ago is «قبل
            // دقيقتين», not «قبل 2 دقيقة», and this line sits under a name he is told to press.
            seconds < 3600 -> "قبل " + com.fishbot.ui.Counts.minutes((seconds / 60).toInt())
            else -> "قبل " + com.fishbot.ui.Counts.hours((seconds / 3600).toInt())
        }
    }
}
