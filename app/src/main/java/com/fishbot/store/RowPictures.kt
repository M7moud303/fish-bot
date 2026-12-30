package com.fishbot.store

import android.content.Context
import com.fishbot.safety.SafetyLog
import org.json.JSONObject
import java.io.File

/**
 * The pictures a row's steps were taught on, and the ones it no longer names.
 *
 * A step's picture is named by row, side and slot ("row-arena-path-3.png"), so a teach that comes
 * back with fewer steps - the ordinary repair when the sequence changed - leaves the old tail behind
 * for ever, and a step that lost its mask leaves the mask. Nothing in the app ever deleted one, so
 * his storage grew with every re-teach, and a phone that is full is a capture that cannot write.
 *
 * Deleting is the one thing here that cannot be undone, so the sweep counts first and deletes
 * nothing: one line per teach, with the number of files and their size, so the real number on his
 * phone is seen before anything goes. A wrong picture can be re-taught; a picture deleted by a rule
 * that missed something cannot be brought back.
 *
 * When it does delete, a file only goes when nothing that can still open it names it: the row's own
 * document (either copy, the previous slot included), the shared catalogue's copy of the same event,
 * and every undo file for that row. The undo folder is the only place a dropped step's picture is
 * named. Both are kept for an undo the app does not have yet - the copy has to exist before it can be
 * restored - so the pictures they name are held on purpose rather than by an oversight.
 */
object RowPictures {

    /**
     * Off until the count has been read off his phone.
     *
     * The count is the whole point of this landing: it says how much of his storage is pictures no
     * document names, which is either the orphans this was written for or a named-set rule that
     * missed something. Turning this on is the one line.
     */
    private const val DELETE = false

    /** The folders a row's pictures can be in: the shared one, and this account's own. */
    private fun dirs(context: Context, accountId: String): List<File> =
        listOf(SharedStore.imagesDir(context), AccountStore.imagesDir(context, accountId))
            .distinctBy { it.absolutePath }

    /**
     * Finds the pictures of one side of one row that nothing names any more, and returns how many
     * there are.
     *
     * A row whose own document cannot be read is left alone: "nothing names it" is a statement about
     * a document, and a document that will not read says nothing at all.
     */
    fun sweep(
        context: Context,
        rowId: String,
        kind: String,
        accountId: String = AccountStore.active(context)
    ): Int {
        if (rowId.isBlank() || kind.isBlank()) return 0
        val (named, readable) = named(context, rowId, accountId)
        if (!readable) return 0
        val found = purge(context, dirs(context, accountId), "row-$rowId-$kind-", named)
        // The count is the whole reason [DELETE] is still false - it says how much of his storage is
        // pictures no document names, which is either the orphans this was written for or a named-set
        // rule that missed something. Every caller discards the number, so it was computed three times
        // per teach and read by nobody: the switch could never be turned on from his own phone. It
        // goes into the mechanism log, once per sweep that found something.
        if (found > 0) {
            com.fishbot.record.AppLog.write(
                context, com.fishbot.record.AppLog.Lens.MECHANISM,
                "pictures: $found unnamed in $rowId/$kind"
            )
        }
        return found
    }

    /**
     * Finds every picture of a row that is gone, except the ones an undo file still names.
     *
     * The row was removed on purpose, so there is no document left to ask - and no document is not
     * the same question as an unreadable one. Its pictures are named only by undo files now, and
     * those are what an undo would need.
     */
    fun forget(
        context: Context,
        rowId: String,
        accountId: String = AccountStore.active(context)
    ): Int {
        if (rowId.isBlank()) return 0
        val (named, _) = named(context, rowId, accountId)
        val dirs = dirs(context, accountId)
        return purge(context, dirs, "row-$rowId-${EventRows.KIND_PATH}-", named) +
            purge(context, dirs, "row-$rowId-${EventRows.KIND_PLAY}-", named)
    }

    /**
     * The files under one picture prefix that nothing names: counted always, deleted only when
     * [DELETE] says so, and always one line in the log so the number is readable on the phone.
     */
    private fun purge(context: Context, dirs: List<File>, prefix: String, named: Set<String>): Int {
        var count = 0
        var bytes = 0L
        val found = ArrayList<File>()
        for (dir in dirs) {
            for (file in dir.listFiles().orEmpty()) {
                if (!file.isFile || !file.name.startsWith(prefix)) continue
                if (file.absolutePath in named) continue
                count++
                bytes += file.length()
                found.add(file)
            }
        }
        if (count == 0) return 0
        val size = when {
            bytes >= 1024L * 1024L -> "${bytes / (1024L * 1024L)} MB"
            else -> "${(bytes + 1023L) / 1024L} KB"
        }
        if (!DELETE) {
            SafetyLog.write(context, "pictures $prefix: $count nothing names, $size - kept, counting only")
            return count
        }
        var gone = 0
        for (file in found) if (file.delete()) gone++
        SafetyLog.write(context, "pictures $prefix: $gone of $count deleted, $size")
        return gone
    }

    /**
     * Every picture path anything still names for this row, and whether the row itself could be read.
     *
     * The prefix match is exact on the row id and the side, so a row called "arena" can never reach
     * the pictures of "arena-hard": the slot number always follows the second dash.
     */
    private fun named(context: Context, rowId: String, accountId: String): Pair<Set<String>, Boolean> {
        val out = HashSet<String>()
        var readable = false
        for (file in listOf(
            File(SharedStore.windowDir(context), "$rowId.json"),
            File(AccountStore.dir(context, accountId), "window/$rowId.json")
        )) {
            val json = readJson(file) ?: continue
            readable = true
            pictures(json, out)
        }
        // The shared catalogue keeps its own copy of the same event, and the library reads those
        // documents when it learns the steps he repeats: a picture they name is one something can
        // still open.
        for (file in GlobalEvents.files(context)) {
            val json = readJson(file) ?: continue
            if (json.optString("id") != rowId) continue
            pictures(json, out)
        }
        // And the undo folder, where a dropped or replaced step's picture is named.
        for (file in File(context.filesDir, "undo").listFiles().orEmpty()) {
            if (!file.isFile || !file.name.startsWith("$rowId-")) continue
            pictures(readJson(file) ?: continue, out)
        }
        return out to readable
    }

    /** Every picture a document names, whichever side it is on, and the one step it may hold. */
    fun pictures(json: JSONObject, out: MutableSet<String>) {
        for (side in listOf(EventRows.KIND_PATH, EventRows.KIND_PLAY)) {
            val array = json.optJSONArray(side) ?: continue
            for (i in 0 until array.length()) stepPictures(array.optJSONObject(i), out)
        }
        // And the generation before it. A re-teach keeps the side it replaced in the row's previous
        // slot, and the pictures those steps were taught on are still named by the row. They are kept
        // on purpose: the slot is the copy the undo will restore, and that undo does not exist yet -
        // the row page it belongs to is behind a door nothing reaches. So the sweep holds these
        // pictures for a restore that is coming, not for one he can make today, and a sweep that did
        // not know this would delete the copy before there is anything to restore it with.
        for (side in listOf(EventRows.PREVIOUS_PATH, EventRows.PREVIOUS_PLAY)) {
            val array = json.optJSONArray(side) ?: continue
            for (i in 0 until array.length()) stepPictures(array.optJSONObject(i), out)
        }
        stepPictures(json.optJSONObject("step"), out)
    }

    private fun stepPictures(step: JSONObject?, out: MutableSet<String>) {
        if (step == null) return
        for (key in listOf("image", "mask")) {
            val path = step.optString(key)
            if (path.isNotBlank()) out.add(path)
        }
    }

    private fun readJson(file: File): JSONObject? = try {
        if (file.isFile) JSONObject(file.readText()) else null
    } catch (e: Exception) {
        null
    }
}
