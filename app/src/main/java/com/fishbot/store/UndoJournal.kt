package com.fishbot.store

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * The records of what he dropped or replaced, and how many of them one row keeps.
 *
 * Every drop and every replacement writes one file into the app's undo folder, and nothing listed,
 * read or deleted that folder - so it grew for the life of the install. Undo itself is a real
 * feature waiting for a decision from him, not a defect: this object does not build it, and it does
 * not stop the writing. What it does is keep the folder bounded, so the newest record of what he
 * dropped is still there after a season of repairs without the folder growing without limit.
 */
object UndoJournal {

    /** How many undo records one row keeps. Twenty is plenty for a repair he did not mean to make. */
    const val KEEP = 20

    fun dir(context: Context): File = File(context.filesDir, "undo").apply { mkdirs() }

    /**
     * Deletes all but the newest [limit] records for one row, and returns how many went.
     *
     * A record is matched by the row id it carries, not by the name of its file alone, so a row
     * called "arena" can never prune the records of "arena-hard". A file that will not read keeps
     * its place: what cannot be read cannot be shown to be old, and deleting it would be the one
     * loss this folder exists to prevent.
     */
    fun keep(context: Context, rowId: String, limit: Int = KEEP): Int {
        if (rowId.isBlank() || limit < 1) return 0
        val mine = ArrayList<Pair<File, Long>>()
        for (file in dir(context).listFiles().orEmpty()) {
            if (!file.isFile || !file.name.startsWith("$rowId-")) continue
            val json = try {
                JSONObject(file.readText())
            } catch (e: Exception) {
                continue
            }
            val owner = json.optString("rowId")
            if (owner.isNotBlank() && owner != rowId) continue
            val at = json.optLong("removedAt", json.optLong("replacedAt", file.lastModified()))
            mine.add(file to at)
        }
        if (mine.size <= limit) return 0
        // Newest first: the record of the drop he just made is the one that has to survive.
        mine.sortByDescending { it.second }
        var gone = 0
        for ((file, _) in mine.drop(limit)) if (file.delete()) gone++
        return gone
    }
}
