package com.fishbot.record

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * The screen a run met that held none of the app's own pictures.
 *
 * A step that times out is not always a step that broke: an ad, a maintenance notice, a level-up, a shop page
 * are all screens nobody taught, and the run used to blame the row for them - three of those bench a path that
 * is fine. The frame that would have explained it was thrown away too, because the recut refuses a crop from a
 * screen that is not the game's own, which is right and also means nothing survived to look at.
 *
 * So this keeps one per run: a small picture, the screen's own words when Android gave the app any, and which
 * event and step expected something else. It is a note for him and for whoever reads a report - nothing in a run
 * reads it back, and it never changes a row.
 */
object UnknownScreen {

    /** One writer, off the capture thread: encoding is the expensive half of a note. */
    private val WRITER = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "unknown-screen").apply { isDaemon = true }
    }

    /** How long a note may wait for him before it is worth nothing. */
    private const val KEEP_DAYS = 7L

    /** The picture is kept small on purpose: it is there to be recognised, not to be matched. */
    private const val WIDTH = 360

    private const val DIR = "unknown-screens"

    private fun dir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    /**
     * Whether this file has outlived [KEEP_DAYS].
     *
     * Measured from when the file was written, not from the frame time the note carries: the frame time is
     * what the note is about, and the question here is how long it has been sitting there since.
     */
    private fun stale(file: File, now: Long = System.currentTimeMillis()): Boolean =
        now - file.lastModified() > KEEP_DAYS * 24L * 60L * 60L * 1000L

    /** Where the newest note's picture is, or null when there is none or it is too old to be about a run. */
    fun picture(context: Context): File? =
        File(dir(context), "latest.jpg").takeIf { it.isFile && !stale(it) }

    /** The newest note itself, or null when there is none or it is too old to be about a run. */
    fun latest(context: Context): JSONObject? = try {
        val file = File(dir(context), "latest.json")
        if (file.isFile && !stale(file)) JSONObject(file.readText()) else null
    } catch (e: Throwable) {
        null
    }

    /**
     * Writes the note, at most one per run, on a worker thread.
     *
     * [words] is what the screen said when the tree was usable, already trimmed and de-duplicated by the caller;
     * empty when this game hands Android no text at all, which is the normal case on this one.
     */
    fun note(
        context: Context,
        eventId: String,
        stepId: String,
        screen: Bitmap,
        words: List<String>,
        at: Long,
        /**
         * The event's own name, which is what a card can show him. The id is a file-shaped string he has
         * never seen, and the note is the only place that knows which row was waiting, so the name travels
         * with it rather than being looked up again by whoever draws it.
         */
        eventName: String = ""
    ) {
        val app = context.applicationContext
        val copy = try {
            val scaled = if (screen.width > WIDTH) {
                Bitmap.createScaledBitmap(
                    screen,
                    WIDTH,
                    (screen.height.toLong() * WIDTH / screen.width).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                screen
            }
            try {
                scaled.copy(Bitmap.Config.ARGB_8888, false)
            } finally {
                // The reduction is this call's own, and it is released here - the same line EventCover.save
                // and EventRows.noteUnknownScreen keep around theirs. It is a full-frame scale of the screen,
                // about a megabyte at this note's width, made on the capture thread inside the frame that
                // has just stopped a run, and this file's own writer comment says the encode is the half
                // that belongs off that thread. Leaving it to the collector is the one thing the frame path
                // does not do: a note exists for the moment the phone is short of memory, and every other
                // picture this app cuts from a frame is recycled at the call that made it.
                if (scaled !== screen) scaled.recycle()
            }
        } catch (e: Throwable) {
            null
        } ?: return
        WRITER.execute {
            try {
                val folder = dir(app)
                val picture = File(folder, "latest.jpg")
                FileOutputStream(picture).use { copy.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                val json = JSONObject()
                    .put("at", at)
                    .put("event", eventId)
                    .put("eventName", eventName)
                    .put("step", stepId)
                    .put("picture", picture.name)
                    .put("words", JSONArray(words))
                File(folder, "latest.json").writeText(json.toString(2))
                prune(folder)
            } catch (e: Throwable) {
                // A note that cannot be written is not the run's business: the stop already happened and said why.
            } finally {
                copy.recycle()
            }
        }
    }

    /**
     * Drops a note that has outlived its usefulness.
     *
     * This used to be handed the note's own frame time as "now" and compare it against the file's write
     * time, so the age it measured was the gap between two instants a few milliseconds apart and the seven
     * days could never pass. Nothing ever deleted a note, which the readers cover for on their own now; this
     * is the file that stops growing.
     */
    private fun prune(folder: File) {
        val json = File(folder, "latest.json")
        if (!json.isFile) return
        if (!stale(json)) return
        json.delete()
        File(folder, "latest.jpg").delete()
    }
}
