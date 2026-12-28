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

    /** Where the newest note's picture is, or null when there is none. */
    fun picture(context: Context): File? = File(dir(context), "latest.jpg").takeIf { it.isFile }

    /** The newest note itself, or null when there is none. */
    fun latest(context: Context): JSONObject? = try {
        val file = File(dir(context), "latest.json")
        if (file.isFile) JSONObject(file.readText()) else null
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
            scaled.copy(Bitmap.Config.ARGB_8888, false)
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
                prune(folder, at)
            } catch (e: Throwable) {
                // A note that cannot be written is not the run's business: the stop already happened and said why.
            } finally {
                copy.recycle()
            }
        }
    }

    /** Drops a note that has outlived its usefulness. */
    private fun prune(folder: File, now: Long) {
        val json = File(folder, "latest.json")
        if (!json.isFile) return
        val age = now - json.lastModified()
        if (age > KEEP_DAYS * 24L * 60L * 60L * 1000L) {
            json.delete()
            File(folder, "latest.jpg").delete()
        }
    }
}
