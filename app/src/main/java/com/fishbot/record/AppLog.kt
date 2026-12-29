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

    /**
     * How many lines the file holds right now, and how many of them [text] hands over.
     *
     * A slice of unknown size from an unknown build with unknown lenses on is not a report: a log
     * that is empty because all three lenses are off read exactly like a day with no faults, and a
     * log cut at 400 lines read like a complete one. Both facts are the reader's, so both are said.
     */
    fun total(context: Context): Int {
        val file = File(context.filesDir, FILE)
        if (!file.isFile) return 0
        return runCatching { file.readLines().size }.getOrDefault(0)
    }

    /**
     * What leaves the phone: a head that describes the slice, then the lines.
     *
     * One function for the three doors - the sheet, the clipboard and the share - because three
     * readers each building their own head is three descriptions of one file, and they drifted: the
     * sheet printed a sentence for an empty body that named none of the three reasons it can be
     * empty, and the share sent the body alone with no build, no device and no count, so what came
     * back to me was a slice of unknown size from an unknown build.
     *
     * [lines] is how many of the newest lines the body carries. The head always says the total.
     */
    fun report(context: Context, lines: Int = 400): String {
        val all = total(context)
        val body = text(context, lines)
        val shown = if (body.isBlank()) 0 else body.lines().size
        val head = StringBuilder()
        val build = runCatching { com.fishbot.record.RunLedger.buildTag(context) }.getOrDefault("")
        head.append("build: ").append(if (build.isBlank()) "?" else build).append('\n')
        head.append("device: ").append(android.os.Build.MANUFACTURER).append(' ')
            .append(android.os.Build.MODEL).append(" · Android ")
            .append(android.os.Build.VERSION.RELEASE).append('\n')
        head.append("day: ")
            .append(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())).append('\n')
        head.append("lines: ").append(shown).append(" من ").append(all).append('\n')
        head.append("lenses: ")
        head.append(Lens.values().joinToString(" · ") { "${it.label} ${if (enabled(context, it)) "شغالة" else "مقفولة"}" })
        head.append('\n')
        if (body.isBlank()) {
            // The sentence has to name the reason. «مفيش سطور لسه» was printed for a file that was
            // never written because every lens is off, which is the one state that reads as health.
            val anyOn = Lens.values().any { enabled(context, it) }
            head.append(if (!anyOn) "التلات عدسات مقفولة — مفيش سطر بيتكتب" else "مفيش سطور لسه")
            return head.toString()
        }
        head.append("\n").append(body)
        return head.toString()
    }

    /** The sentence for a body that has nothing in it, and only that: the reason, in his words. */
    fun emptyReason(context: Context): String =
        if (Lens.values().any { enabled(context, it) }) "مفيش سطور لسه"
        else "التلات عدسات مقفولة — مفيش سطر بيتكتب"

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
        runCatching { File(context.filesDir, PREVIOUS).delete() }
    }
}
