package com.fishbot.record

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One file he can open, read, copy and send: what the app did, why, and what he saw.
 *
 * He asked for this while the app was still being built - «عشان يكشف الاخطاء و يكشف آلية العمل و يكشف
 * جودة تجربة المستخدم» - so the lines answer three different questions, and every line says which one
 * it answers. That is what makes the switch able to turn the volume down by kind later rather than
 * throwing the whole thing away: the lenses stay, the noise goes.
 *
 * This is a sink, not a second diagnostics system. It carries the words the app already writes -
 * SafetyLog's refusals and faults, the runner's own log, and the lines the page shows him - and adds
 * nothing of its own except which lens each line belongs to and when it was written.
 */
object AppLog {

    /** The three questions a line can answer, in his words. */
    enum class Lens(val word: String, val label: String) {
        /** Something went wrong, or was refused: the faults. */
        FAULT("fault", "الأخطاء"),
        /** What the app did and why: the mechanism, step by step. */
        MECHANISM("mechanism", "آلية العمل"),
        /** What he saw and read on the screen: the quality of the experience. */
        EXPERIENCE("experience", "تجربة المستخدم")
    }

    private const val FILE = "app.log"
    private const val PREVIOUS = "app.log.1"
    private const val MAX_BYTES = 256 * 1024L
    private const val PREFS = "app_log"

    private val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val lock = Any()

    /**
     * The application context, once, so a caller that has none - a status line that only carries words -
     * can still write. Set from the app's own entry points.
     */
    @Volatile
    private var app: Context? = null

    fun init(context: Context) {
        if (app == null) app = context.applicationContext
    }

    /** One line, for a caller that has no context of its own. Silent before [init]. */
    fun write(lens: Lens, line: String) {
        val context = app ?: return
        write(context, lens, line)
    }

    /** Whether a lens is on. All three on to begin with: this exists to be read, then turned down. */
    fun enabled(context: Context, lens: Lens): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(lens.word, true)

    fun setEnabled(context: Context, lens: Lens, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(lens.word, on).apply()
    }

    /** One line, in the lens it belongs to. A lens that is off writes nothing at all. */
    fun write(context: Context, lens: Lens, line: String) {
        if (line.isBlank()) return
        if (!enabled(context, lens)) return
        try {
            val file = File(context.filesDir, FILE)
            synchronized(lock) {
                if (file.length() > MAX_BYTES) rotate(context, file)
                // One line per event, and the lens is a field of the line rather than a file of its own:
                // he reads one story in order, not three files to line up by hand.
                file.appendText("${stamp.format(Date())} ${lens.word} $line\n")
            }
        } catch (t: Throwable) {
            // A log that cannot be written must never break the thing it is describing.
        }
    }

    private fun rotate(context: Context, file: File) {
        val previous = File(context.filesDir, PREVIOUS)
        runCatching { if (previous.exists()) previous.delete() }
        if (!runCatching { file.renameTo(previous) }.getOrDefault(false)) {
            runCatching { file.delete() }
        }
    }

    /**
     * The newest [lines] of the file, for the page and for the clipboard.
     *
     * Plain text and nothing else: what he copies has to be readable pasted into a message, so there
     * are no ids he cannot read and nothing binary.
     */
    fun text(context: Context, lines: Int = 400): String {
        val file = File(context.filesDir, FILE)
        if (!file.isFile) return ""
        val all = runCatching { file.readLines() }.getOrDefault(emptyList())
        return all.takeLast(lines).joinToString("\n")
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
        runCatching { File(context.filesDir, PREVIOUS).delete() }
    }
}
