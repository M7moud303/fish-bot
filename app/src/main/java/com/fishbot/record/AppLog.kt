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

    /** Where the last export stopped, as a line count. */
    private const val KEY_EXPORTED = "exported_lines"

    /**
     * The count a file that has just been written would cover, parked until the share leaves the app.
     *
     * The watermark used to move when the file was written, so a share that never opened still counted as
     * an export and the lines were gone from every later file. Parked here instead, and moved by
     * [confirmExported] only after the share sheet actually opened; a count left parked is dropped by a
     * rotation or a clear, because it belonged to a file that no longer exists.
     */
    private const val KEY_EXPORTING = "exporting_lines"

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
        // The watermark is a line count, and the file it counted no longer exists. Left alone it made the
        // export disappear exactly when the log was long - his ordinary case, 256 KB is two to three
        // thousand lines and his sessions have been 1800 - and then, once the new file passed it, the
        // first lines after his last export were dropped from the file he sent. Called inside the same
        // lock as the append, so nothing interleaves with it.
        markExported(context, 0)
        runCatching { parkExported(context, 0) }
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
    /** How many lines the last export took, so the next one starts where it stopped. */
    fun exportedLines(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_EXPORTED, 0)

    private fun markExported(context: Context, lines: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_EXPORTED, lines.coerceAtLeast(0))
            .putInt(KEY_EXPORTING, 0)
            .apply()
    }

    /** The lines the file just written covers, waiting for the share to open. */
    private fun parkExported(context: Context, lines: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_EXPORTING, lines.coerceAtLeast(0)).apply()
    }

    /**
     * The file he was just given has left the app: the lines in it stop being pending.
     *
     * Called only after the share sheet opened. A share that could not start leaves the count parked, so
     * the next export carries the same lines again rather than swallowing them.
     */
    fun confirmExported(context: Context) {
        val parked = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_EXPORTING, -1)
        if (parked >= 0) markExported(context, parked)
    }

    /**
     * The lines written since the last export, and nothing before them.
     *
     * He asked for this in his own words - «كل مره اسنخ السجل السجل يتمسح» - because one file per session
     * is what makes the file he sends describe the run he is reporting. A watermark rather than a wipe:
     * the buffer stays append-only, so a crash a second later still has its lines, and the next export
     * simply starts after this one.
     */
    fun since(context: Context): String {
        val file = File(context.filesDir, FILE)
        if (!file.isFile) return ""
        val all = runCatching { file.readLines() }.getOrDefault(emptyList())
        val from = exportedLines(context).coerceIn(0, all.size)
        return all.drop(from).joinToString("\n")
    }

    /** How many lines the next export will carry, for the sentence on the page. */
    fun pendingLines(context: Context): Int {
        val all = total(context)
        return (all - exportedLines(context)).coerceAtLeast(0)
    }

    fun report(context: Context, lines: Int = 400): String =
        reportOf(context, since(context).lines().takeLast(lines).joinToString("\n"))

    /**
     * The head and one already-sliced body.
     *
     * The export needs the body it is about to write and nothing else: [report] reads the buffer a second
     * time, and a line appended between the two reads was written into neither the file nor the next export
     * - marked exported by a count taken after it, and never handed over again.
     */
    private fun reportOf(context: Context, body: String): String {
        // The file's own total, not the pending count: after a save the head read «lines: 0 من 0», and the
        // blank-body branch then printed «مفيش سطور لسه» over a two-thousand-line log - the exact sentence
        // this class exists to prevent, and the one he would have pasted into the chat.
        val all = total(context)
        val pending = pendingLines(context)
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
            head.append(
                when {
                    !anyOn -> "التلات عدسات مقفولة — مفيش سطر بيتكتب"
                    all > 0 && pending == 0 -> "مفيش سطور جديدة من آخر مرة حفظت — السجل فيه $all سطر"
                    else -> "مفيش سطور لسه"
                }
            )
            return head.toString()
        }
        head.append("\n").append(body)
        return head.toString()
    }

    /** The sentence for a body that has nothing in it, and only that: the reason, in his words. */
    fun emptyReason(context: Context): String {
        val all = total(context)
        val pending = pendingLines(context)
        return when {
            !Lens.values().any { enabled(context, it) } -> "التلات عدسات مقفولة — مفيش سطر بيتكتب"
            all > 0 && pending == 0 -> "مفيش سطور جديدة من آخر مرة حفظت — السجل فيه $all سطر"
            else -> "مفيش سطور لسه"
        }
    }

    /**
     * The whole session as one file he can send, and the log rolls over after it.
     *
     * The file is written first and only a file that exists with bytes in it is shared; the watermark
     * moves after that, so a failed write leaves the log exactly as it was and the next attempt carries
     * the same lines. Named with the build, the day and the time so two of them are told apart when he
     * sends one.
     */
    fun exportFile(context: Context): File? {
        val from = exportedLines(context)
        val body = since(context)
        if (body.isBlank()) return null
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val build = runCatching { com.fishbot.record.RunLedger.buildTag(context) }.getOrDefault("")
            .ifBlank { "?" }
        val dir = File(context.filesDir, "runledger").apply { mkdirs() }
        val file = File(dir, "fishbot-log-$build-$stamp.txt")
        // One snapshot, and the watermark moves by what this body carried - not by a count taken after the
        // write, which would mark lines exported that the file never held.
        val text = reportOf(context, body)
        return try {
            file.writeText(text)
            if (!file.isFile || file.length() == 0L) null
            else {
                // Parked, not moved: the watermark waits for the share. The file itself is on the phone
                // either way, so nothing is lost if the sheet never opens.
                parkExported(context, from + body.lines().size)
                // Nothing pruned this folder, and the watermark moves past the lines in the file it just
                // wrote - so a file that fell out of the list held lines that were neither pending nor
                // reachable. Twenty is what he can send from, and the newest is always one of them.
                for (old in exportedFiles(context).drop(KEEP_EXPORTS)) {
                    runCatching { old.delete() }
                }
                file
            }
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * The files he has already exported, newest first.
     *
     * The export writes into the folder the run ledger is shared from, which nothing in the app lists and
     * no file manager shows him - so a share sheet that closed without a pick left him the name of a file
     * he could not reach. This is the door: the same folder, listed, each one shareable again.
     */
    /** How many exported files are kept. The oldest go when a new one lands past this. */
    const val KEEP_EXPORTS = 20

    fun exportedFiles(context: Context): List<File> =
        File(context.filesDir, "runledger").listFiles()
            ?.filter { it.isFile && it.name.startsWith("fishbot-log-") && it.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
        runCatching { File(context.filesDir, PREVIOUS).delete() }
        // Same reason as the rotation: a watermark into a file that is gone points past the end of the next
        // one and hides the lines written after it.
        markExported(context, 0)
    }
}
