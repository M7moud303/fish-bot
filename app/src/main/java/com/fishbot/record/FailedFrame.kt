package com.fishbot.record

import com.fishbot.learn.Recut
import com.fishbot.store.AccountStore
import com.fishbot.store.GlobalEvents
import com.fishbot.store.SharedStore
import com.fishbot.store.updateJsonAtomic

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * The frame a step failed on, kept so it can be offered to him as a new picture.
 *
 * At the moment a step runs out of time the app already holds the best placement on that frame - the
 * probe in the runner found it - and the frame itself. That is exactly the pair a re-cut needs, and
 * throwing them away is why a step whose art changed can only be fixed by teaching the whole event
 * again.
 *
 * What this writes is a proposal, never a change. The crop is judged first by [Recut], which refuses
 * anything that is not recognisably the same control under the same press point, and what survives is
 * stored beside the row as a candidate. The runner keeps looking for the picture he taught; nothing
 * reads the candidate until he taps.
 *
 * One per step, replaced on the next failure, and dropped after [KEEP_DAYS]. A frame that outlives its
 * proposal is a file nothing reads.
 */
object FailedFrame {

    /** One writer, off the capture thread: the encode is the expensive half of a note. */
    private val ENCODER = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "failed-frame").apply { isDaemon = true }
    }

    /** How long a candidate may wait for him before it is worth nothing: [CandidateAge]'s rule. */
    private const val KEEP_DAYS = CandidateAge.KEEP_DAYS

    /** The key a candidate is recorded under, beside the steps and the stats of its row. */
    private const val KEY = "failedFrame"

    /** Saves the crop of [box] as this step's candidate, or returns false when it is not one. */
    fun note(
        context: Context,
        eventId: String,
        stepId: String,
        screen: Bitmap,
        box: Recut.Box,
        pressX: Float,
        pressY: Float,
        threshold: Double,
        look: Double
    ): Boolean {
        if (screen.width <= 0 || screen.height <= 0 || stepId.isBlank()) return false
        val pixels = IntArray(screen.width * screen.height)
        screen.getPixels(pixels, 0, screen.width, 0, 0, screen.width, screen.height)
        val candidate = Recut.candidate(pixels, screen.width, screen.height, box, pressX, pressY, threshold, look)
            ?: return false
        val dir = dir(context, eventId) ?: return false
        // The copy above has to happen here - the frame is reused the moment this returns - but the
        // crop, the PNG encode and the prune do not. They were running on the capture thread at the
        // instant a step timed out, which is the worst moment to spend ten megabytes and an encode
        // on the thread that feeds the runner.
        ENCODER.execute {
            // An exception out of an executor task kills the process, and createBitmap throws on a
            // box that does not fit or an allocation failure. The whole runnable is guarded.
            try {
            val file = File(dir, safe(stepId) + ".png")
            val crop = Bitmap.createBitmap(
                candidate.pixels, candidate.box.width, candidate.box.height, Bitmap.Config.ARGB_8888
            )
            val written = try {
                FileOutputStream(file).use { out -> crop.compress(Bitmap.CompressFormat.PNG, 100, out) }
            } catch (e: Throwable) {
                false
            } finally {
                crop.recycle()
            }
            if (!written) return@execute
            runCatching {
                // The box the match was found in used to be written beside the pointer as "x,y,w,h" and read by
                // nothing - the card shows the picture and the score, and no reader ever asked where on the frame
                // it sat. A key written and never read is a fact the file claims to hold and does not.
                record(context, eventId, stepId, file, candidate.look)
                prune(dir)
            }
            } catch (e: Throwable) {
                com.fishbot.safety.SafetyLog.write(context, "failed-frame encode threw: ${e.message}")
            }
        }
        return true
    }

    /**
     * The candidate waiting on this row, whichever side it came from, or null when there is none.
     *
     * [take] needs the step id handed to it, and a card does not know which step failed until it
     * asks. One read of the row's own file answers both questions at once, so a card can be built
     * from one call instead of one per step.
     */
    fun pending(context: Context, eventId: String): Pending? {
        val entry = live(context, eventId) ?: return null
        val step = entry.optString("step")
        val path = entry.optString("file")
        if (step.isBlank() || path.isBlank()) return null
        val file = File(path)
        if (!file.isFile || file.length() == 0L) return null
        return Pending(step, file, entry.optDouble("look", 0.0), entry.optLong("at", 0L))
    }

    /**
     * A candidate waiting for his decision: which step, the picture, how the old one scored, and when it was
     * kept.
     *
     * The stamp is read back from the entry rather than counted by the reader: more than one row can hold a
     * card, each card decodes two pictures on the main thread, and «newest only» has to come from the data
     * and not from the order a loop happens to walk.
     */
    data class Pending(val stepId: String, val file: File, val look: Double, val at: Long = 0L)

    /** The candidate waiting for this step, or null when there is none. What a card shows. */
    fun take(context: Context, eventId: String, stepId: String): File? {
        val entry = live(context, eventId) ?: return null
        if (entry.optString("step") != stepId) return null
        val path = entry.optString("file")
        if (path.isBlank()) return null
        val file = File(path)
        return if (file.isFile) file else null
    }

    /** The candidate's own numbers, for a card that wants to say how the old picture scored. */
    fun look(context: Context, eventId: String): Double? =
        live(context, eventId)?.optDouble("look")?.takeIf { it > 0.0 }

    /** Called when he decides: an accepted or refused candidate is not a file anything reads. */
    fun forget(context: Context, eventId: String, stepId: String) {
        take(context, eventId, stepId)?.delete()
        try {
            rowFile(context, eventId)?.updateJsonAtomic { json ->
                val entry = json.optJSONObject(KEY) ?: return@updateJsonAtomic
                if (entry.optString("step") == stepId) json.remove(KEY)
            }
        } catch (e: Exception) {
            // A candidate that outlives its decision is pruned by age; never worth a crash.
        }
    }

    private fun record(context: Context, eventId: String, stepId: String, file: File, look: Double) {
        try {
            rowFile(context, eventId)?.updateJsonAtomic { json ->
                json.put(
                    KEY,
                    JSONObject()
                        .put("step", stepId)
                        .put("file", file.absolutePath)
                        .put("look", look)
                        .put("at", System.currentTimeMillis())
                )
            }
        } catch (e: Exception) {
            // The picture on disk is the thing that matters; a lost pointer is pruned by age.
        }
    }

    /**
     * The row's candidate, if it is still one worth offering.
     *
     * Every reader goes through here, because the write path was the only place that pruned: `note` drops
     * old files after it writes a new crop, and a row that never fails again never writes one, so its
     * candidate was kept and offered for ever. The `at` it stores was written and read by nothing.
     *
     * A stale candidate is removed here rather than left for the next write: the file and the pointer both
     * go, so the read path does the pruning and the next card has nothing to find.
     */
    private fun live(context: Context, eventId: String): JSONObject? {
        val entry = read(context, eventId)?.optJSONObject(KEY) ?: return null
        if (CandidateAge.keep(entry.optLong("at", 0L), System.currentTimeMillis())) return entry
        expire(context, eventId, entry)
        return null
    }

    /** Drops one candidate: its file, and the pointer to it if the pointer is still that one. */
    private fun expire(context: Context, eventId: String, entry: JSONObject) {
        val path = entry.optString("file")
        val at = entry.optLong("at", 0L)
        if (path.isNotBlank()) runCatching { File(path).delete() }
        runCatching {
            rowFile(context, eventId)?.updateJsonAtomic { json ->
                val now = json.optJSONObject(KEY) ?: return@updateJsonAtomic
                // Only the entry that was read: a fresh candidate written since - same step, new file,
                // new time - must not be cleared by a read that started before it landed.
                if (now.optString("file") == path && now.optLong("at", 0L) == at) json.remove(KEY)
            }
        }
    }

    private fun read(context: Context, eventId: String): JSONObject? = try {
        rowFile(context, eventId)?.takeIf { it.isFile }?.let { JSONObject(it.readText()) }
    } catch (e: Exception) {
        null
    }

    private fun dir(context: Context, eventId: String): File? = try {
        val account = AccountStore.active(context)
        File(File(AccountStore.dir(context, account), "failed"), safe(eventId)).apply { mkdirs() }
    } catch (e: Exception) {
        null
    }

    /** Old candidates go first: nothing reads one that has waited a week. */
    private fun prune(dir: File) {
        val cutoff = System.currentTimeMillis() - KEEP_DAYS * 24 * 60 * 60 * 1000L
        try {
            dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
        } catch (e: Exception) {
            // ignore
        }
    }

    /**
     * The file a step's row actually lives in: the shared folder first, since that is where a row
     * taught now lands, then the account folder for one not yet moved - the same order the event
     * store reads and writes by.
     */
    private fun rowFile(context: Context, eventId: String): File? = try {
        val rowId = eventId.removePrefix("rowpath:").removePrefix("rowplay:")
        // The same order the store and ScoreNotes use. The catalogue was missing here, so a catalogue row's pointer
        // was written to a name that is not the row's file - with the rowpath: prefix still on the id - and the repair
        // card never appeared. The old events folder stays as this file's own last resort, unchanged in shape.
        com.fishbot.store.RowHome.of(
            shared = File(SharedStore.windowDir(context), "$rowId.json"),
            own = File(AccountStore.dir(context), "window/$rowId.json"),
            catalogue = File(GlobalEvents.dir(context), "$rowId.json")
        ) ?: File(AccountStore.eventsDir(context), "$eventId.json")
    } catch (e: Exception) {
        null
    }

    /** An id is a file name here: anything that is not a letter, a digit or a dash goes. */
    private fun safe(id: String): String =
        id.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString("")
}
