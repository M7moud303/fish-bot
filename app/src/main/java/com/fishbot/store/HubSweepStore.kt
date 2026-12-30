package com.fishbot.store

import android.content.Context
import android.graphics.Bitmap
import com.fishbot.record.HubSweep
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * What one discovery pass found on the hub: a count, and a picture of each row the app could not name.
 *
 * The same shape as [com.fishbot.record.UnknownScreen], and for the same reason: a run that met something it did
 * not know used to leave nothing behind, so the only record was a line in a log he never reads. This is a note for
 * him and for whoever reads a report. Nothing in a run reads it back, and it never changes a row.
 *
 * A stopped pass writes nothing. Half a screen counted is worse than no count: the number would be read as what
 * the hub holds.
 */
object HubSweepStore {

    /** One writer, off the capture thread: encoding is the expensive half of a note. */
    private val WRITER = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "hub-sweep").apply { isDaemon = true }
    }

    /** How long a sweep may sit there before it is about a run he no longer remembers. */
    private const val KEEP_DAYS = 7L

    /** The pictures are kept small on purpose: they are there to be recognised, not to be matched. */
    private const val WIDTH = 360

    private const val DIR = "hub-sweeps"

    /** The card shows the first eight and says how many more there are. */
    const val SHOWN = 8

    private fun dir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    private fun stale(file: File, now: Long = System.currentTimeMillis()): Boolean =
        now - file.lastModified() > KEEP_DAYS * 24L * 60L * 60L * 1000L

    /**
     * Writes the pass, on a worker thread: the summary line, and one picture per row that is not his.
     *
     * The pass's own crops are recycled here, whether the write worked or not - they are the writer's now.
     */
    fun write(context: Context, result: HubSweep.Result) {
        if (result.stopped != null) return
        val app = context.applicationContext
        WRITER.execute {
            try {
                val folder = dir(app)
                val rows = File(folder, "rows").apply { mkdirs() }
                rows.listFiles()?.forEach { it.delete() }
                val list = JSONArray()
                var shown = 0
                for (read in result.reads) {
                    val verdict = when (val v = read.verdict) {
                        is HubSweep.Verdict.Recognised -> "recognised"
                        // A near row - above CENSUS, below STEP, so one of his pictures answered
                        // without winning - is the row the page means by «مش واضح». Written as
                        // «unrecognised» it was counted in that line and then drawn like any row
                        // nothing answered to, because BrowsePage looks for this one word.
                        is HubSweep.Verdict.Unrecognised -> if (v.near) "unclear" else "unrecognised"
                        is HubSweep.Verdict.Refused -> "unclear"
                        // The row he had open: counted, never cut, never attached to anything.
                        HubSweep.Verdict.Selected -> "selected"
                    }
                    val entry = JSONObject()
                        .put("tab", read.tab + 1)
                        .put("left", read.rect.left)
                        .put("top", read.rect.top)
                        .put("right", read.rect.right)
                        .put("bottom", read.rect.bottom)
                        .put("verdict", verdict)
                        // The dot the hub draws on a new or unclaimed row. It is the one thing known about a
                        // row nothing can name, and it is only ever a caption: nothing reads it back.
                        .put(
                            "dotted",
                            (read.verdict as? HubSweep.Verdict.Unrecognised)?.dotted == true
                        )
                    val picture = read.picture
                    if (picture != null && shown < SHOWN) {
                        val name = "row-$shown.png"
                        val scaled = if (picture.width > WIDTH) {
                            Bitmap.createScaledBitmap(
                                picture,
                                WIDTH,
                                (picture.height.toLong() * WIDTH / picture.width).toInt().coerceAtLeast(1),
                                true
                            )
                        } else {
                            picture
                        }
                        FileOutputStream(File(rows, name)).use {
                            scaled.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        if (scaled !== picture) scaled.recycle()
                        entry.put("picture", name)
                        shown++
                    }
                    list.put(entry)
                }
                val json = JSONObject()
                    .put("at", System.currentTimeMillis())
                    .put("rows", result.rows)
                    .put("fresh", result.fresh)
                    .put("unclear", result.unclear)
                    .put("tabs", result.tabs)
                    .put("line", result.line)
                    .put("shown", shown)
                    .put("list", list)
                File(folder, "latest.json").writeText(json.toString(2))
            } catch (e: Throwable) {
                // A note that cannot be written is not the run's business: the pass already happened.
            } finally {
                for (read in result.reads) runCatching { read.picture?.recycle() }
            }
        }
    }

    /** The newest pass, or null when there is none or it is too old to be about a run he remembers. */
    fun latest(context: Context): JSONObject? = try {
        val file = File(dir(context), "latest.json")
        if (file.isFile && !stale(file)) JSONObject(file.readText()) else null
    } catch (e: Throwable) {
        null
    }

    /** One of the pass's pictures, by the name the summary carries. */
    fun picture(context: Context, name: String): File? =
        File(File(dir(context), "rows"), name).takeIf { it.isFile && !stale(it) }
}
