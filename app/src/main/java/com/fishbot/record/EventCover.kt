package com.fishbot.record

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.fishbot.store.AccountStore
import java.io.File
import java.io.FileOutputStream

/**
 * The picture on an event's row: the screen its run started on.
 *
 * One file per event, replaced by the next run, so the folder cannot grow past one picture per row
 * however many times the bot plays it. There is no record beside the file: the file's existence is
 * the answer, so nothing can point at a picture that is not there.
 *
 * It is scaled before it is written, not after. A full frame on disk would cost the phone two
 * megabytes a row to draw a thumbnail, and shrinking it later means the disk paid for the frame
 * every time.
 *
 * Nothing in a run reads a cover back, and a row with no cover is a row without a picture: a write
 * that fails is a false, not an exception and not a placeholder.
 */
object EventCover {

    /** The width a cover is kept at, in pixels. It is drawn at 40dp, so this is already generous. */
    private const val WIDTH = 240

    /**
     * Bumped by every save.
     *
     * A row caches whether an event has a cover and the decoded picture, and both go stale the moment
     * a run writes a new one - which happens while the window is open, so a row would show the
     * picture from before the run, or no picture at all, until the app was restarted. The counter is
     * the cheapest thing that lets a cache know: nobody has to tell it when a run ended.
     */
    @Volatile
    private var generation: Int = 0

    fun generation(): Int = generation

    /**
     * Saves [screen] as this event's cover, replacing the one before it.
     *
     * [accountId] is passed rather than read here: a run resolves its account once, when it reads
     * its rows, and the resolver switches the active account from the screen during a session
     * whenever the account is not manually confirmed. Reading the active account at the moment the
     * frame arrived put the cover in whichever account the screen had moved to, and the prune at run
     * start then compared one account's rows against another account's folder - deleting every cover
     * that account had that the run's rows did not name.
     */
    fun save(context: Context, accountId: String, eventId: String, screen: Bitmap): Boolean {
        if (eventId.isBlank() || screen.width <= 0 || screen.height <= 0) return false
        val file = file(context, accountId, eventId) ?: return false
        val height = (screen.height.toLong() * WIDTH / screen.width).toInt().coerceAtLeast(1)
        val scaled = if (screen.width == WIDTH) {
            screen
        } else {
            try {
                Bitmap.createScaledBitmap(screen, WIDTH, height, true)
            } catch (e: Throwable) {
                return false
            }
        }
        val written = try {
            FileOutputStream(file).use { out -> scaled.compress(Bitmap.CompressFormat.PNG, 100, out) }
        } catch (e: Throwable) {
            false
        } finally {
            if (scaled !== screen) scaled.recycle()
        }
        // A write that stopped half way leaves a file that will not decode. It is not a cover.
        if (!written) {
            file.delete()
        } else {
            generation++
        }
        return written
    }

    /** The cover waiting on this event, or null when there is none to draw. */
    fun load(context: Context, accountId: String, eventId: String): Bitmap? = try {
        val file = file(context, accountId, eventId)
        if (file != null && file.isFile) BitmapFactory.decodeFile(file.absolutePath) else null
    } catch (e: Throwable) {
        null
    }

    /** True when this event has a cover on disk. */
    fun has(context: Context, accountId: String, eventId: String): Boolean = try {
        file(context, accountId, eventId)?.isFile == true
    } catch (e: Throwable) {
        false
    }

    /**
     * Drops the covers of events that are no longer in the list.
     *
     * A deleted event leaving its picture behind is invisible until the folder is full, and the run
     * has the row list in hand already.
     */
    fun prune(context: Context, accountId: String, keep: Set<String>) {
        // A prune that cannot tell "there are no events" from "the events could not be read" must do
        // nothing. Doing nothing is recoverable - the pictures are still there on the next run -
        // and deleting every cover he has is not.
        if (keep.isEmpty()) return
        try {
            val dir = dir(context, accountId) ?: return
            val wanted = keep.mapTo(HashSet()) { key(it) + ".png" }
            dir.listFiles()?.forEach { if (it.name !in wanted) it.delete() }
        } catch (e: Exception) {
            // A folder that cannot be read is not a reason to stop a run.
        }
    }

    private fun dir(context: Context, accountId: String): File? = try {
        File(AccountStore.dir(context, accountId), "covers").apply { mkdirs() }
    } catch (e: Exception) {
        null
    }

    private fun file(context: Context, accountId: String, eventId: String): File? =
        dir(context, accountId)?.let { File(it, key(eventId) + ".png") }

    /**
     * One key for one cover.
     *
     * A cover was written under the flow event's own id - `rowpath:<row>` - while [has], [load] and
     * [prune] were handed the bare row id. So the file was never found again: [has] said no, the row
     * drew no picture, and the prune at the start of the next run deleted it as an orphan. Every run
     * deleted every cover it had made.
     *
     * The prefix is stripped here, in the one place the four entry points share, so a save and a read
     * cannot disagree again whatever the caller passes.
     */
    private fun key(id: String): String = safe(id.substringAfterLast(':'))

    /** An id is a file name here: anything that is not a letter, a digit or a dash goes. */
    private fun safe(id: String): String =
        id.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString("")
}
