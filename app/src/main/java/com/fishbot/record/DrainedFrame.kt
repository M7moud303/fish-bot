package com.fishbot.record

import android.content.Context
import android.graphics.Bitmap
import com.fishbot.store.AccountStore
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * The screen a farm gave up on, kept so he can say whether it is the used-up screen.
 *
 * The reader and the two writers for a drained picture have been in the tree for a while - usedUpPath
 * reads row.drainedFrame or entry.drainedFrame, and EventRows.saveDrainedFrame and
 * ModeCatalogue.saveDrainedFrame write them - and nothing ever called a writer, so the app could only
 * end a farm with «اللعبة مش رجعت لشاشة الوضع»: it never knew, because it never asked.
 *
 * This holds the frame and the question, not the answer. Nothing is written to the row or the mode
 * until he says yes; a no clears the pending frame and leaves the farm's ending exactly as it is today.
 */
object DrainedFrame {

    /** One writer, off the capture thread: the encode is the expensive half. */
    private val ENCODER = Executors.newSingleThreadExecutor { r ->
        Thread(r, "drained-frame").apply { isDaemon = true }
    }

    /** A frame waiting for his answer. */
    data class Pending(
        val file: File,
        /** The row the farm was running, when it was started from one. */
        val rowId: String?,
        /** The mode the farm was running. */
        val modeId: String?,
        val at: Long
    )

    private fun dir(context: Context): File =
        File(File(context.filesDir, "drained"), AccountStore.active(context))

    private fun meta(context: Context): File = File(dir(context), "pending.json")

    private fun picture(context: Context): File = File(dir(context), "pending.png")

    /**
     * Keeps [screen] as the frame the farm ended on, with the row or the mode it was running.
     *
     * The copy happens here - the frame is reused the moment this returns - and the encode does not.
     */
    fun note(context: Context, screen: Bitmap, rowId: String?, modeId: String?, at: Long): Boolean {
        if (screen.width <= 0 || screen.height <= 0) return false
        if (rowId.isNullOrBlank() && modeId.isNullOrBlank()) return false
        val app = context.applicationContext
        val copy = try {
            screen.copy(Bitmap.Config.ARGB_8888, false)
        } catch (e: Throwable) {
            null
        } ?: return false
        ENCODER.execute {
            try {
                val folder = dir(app)
                folder.mkdirs()
                FileOutputStream(picture(app)).use { copy.compress(Bitmap.CompressFormat.PNG, 100, it) }
                meta(app).writeText(
                    JSONObject()
                        .put("row", rowId ?: "")
                        .put("mode", modeId ?: "")
                        .put("at", at)
                        .toString(2)
                )
            } catch (e: Throwable) {
                // A frame that cannot be written is not a question: the farm's ending stays as it was.
            } finally {
                copy.recycle()
            }
        }
        return true
    }

    /** The frame waiting for an answer on this account, or null when there is none. */
    fun pending(context: Context): Pending? {
        val app = context.applicationContext
        val meta = meta(app)
        val file = picture(app)
        if (!meta.isFile || !file.isFile || file.length() == 0L) return null
        val json = try {
            JSONObject(meta.readText())
        } catch (e: Exception) {
            return null
        }
        return Pending(
            file = file,
            rowId = json.optString("row").takeIf { it.isNotBlank() },
            modeId = json.optString("mode").takeIf { it.isNotBlank() },
            at = json.optLong("at", 0L)
        )
    }

    /** Forgets the question, and the frame with it. Called on both answers. */
    fun clear(context: Context) {
        val app = context.applicationContext
        runCatching { meta(app).delete() }
        runCatching { picture(app).delete() }
    }
}
