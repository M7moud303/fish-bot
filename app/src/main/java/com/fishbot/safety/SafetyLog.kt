package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The few lines that explain why the bot did or did not do something. It is a plain text file in
 * the app's own folder, so a reason can be read on the phone instead of guessed at.
 *
 * Two things this used to do wrong on a bad day. It deleted the whole file the moment it passed its
 * cap, which threw away exactly the lines written just before the trouble; the file that is there
 * now is kept as `safety.log.1` instead, so one rotation costs nothing that matters. And it built a
 * new SimpleDateFormat for every line, on the frame path where a refused screenshot writes one, so
 * a screen the system will not hand over cost a formatter per attempt.
 */
object SafetyLog {

    private const val FILE = "safety.log"

    /** The log as it was before the last rotation, so a rotation never deletes the story. */
    private const val PREVIOUS = "safety.log.1"

    private const val MAX_BYTES = 64 * 1024L

    /** One formatter, reused. Only ever touched under [lock], which is what makes that safe. */
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    /** One writer at a time: a rotation is a rename, and two at once lose one of the two files. */
    private val lock = Any()

    fun write(context: Context, line: String) {
        try {
            val file = File(context.filesDir, FILE)
            synchronized(lock) {
                if (file.length() > MAX_BYTES) rotate(context, file)
                file.appendText("${stamp.format(Date())}  $line\n")
                // The same line, in the one file he can open, copy and send: the faults lens.
                com.fishbot.record.AppLog.write(context, com.fishbot.record.AppLog.Lens.FAULT, line)
            }
        } catch (t: Throwable) {
            // A log that cannot be written must never break the thing it is describing.
        }
    }

    /**
     * Keeps the log that is there as the previous one, then starts a new one.
     *
     * A rename that fails - a file system that will not move it while it is open - still has to
     * make room, and the oldest lines are the ones to lose, not the newest.
     */
    private fun rotate(context: Context, file: File) {
        val previous = File(context.filesDir, PREVIOUS)
        runCatching { if (previous.exists()) previous.delete() }
        if (!runCatching { file.renameTo(previous) }.getOrDefault(false)) {
            runCatching { file.writeText("") }
        }
    }

    /** The previous log and the current one, oldest first: one rotation is not a lost day. */
    fun read(context: Context): String = try {
        val previous = File(context.filesDir, PREVIOUS).takeIf { it.isFile }?.readText().orEmpty()
        val current = File(context.filesDir, FILE).takeIf { it.isFile }?.readText().orEmpty()
        previous + current
    } catch (t: Throwable) {
        ""
    }
}
