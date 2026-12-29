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
        if (System.currentTimeMillis() - TreeSnapshot.takenAt > FRESH_MS) return emptyList()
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

    /** How long ago the screen was read, in words he can act on. */
    fun age(context: android.content.Context): String {
        val seconds = ((System.currentTimeMillis() - TreeSnapshot.takenAt) / 1000L).coerceAtLeast(0L)
        return when {
            seconds < 60 -> "قبل ثواني"
            seconds < 3600 -> "قبل ${seconds / 60} دقيقة"
            else -> "قبل ${seconds / 3600} ساعة"
        }
    }
}
