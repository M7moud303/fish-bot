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

    /** Where the last export stopped, as a line count over the two files the log keeps. */
    private const val KEY_EXPORTED = "exported_lines"

    /**
     * How many lines the rotated-out file holds, which is where the watermark counts from.
     *
     * The watermark used to be a count into one file, and a rotation reset it to zero - so every line still
     * pending when the log rolled over stayed in `app.log.1`, which nothing reads: not the page, not the
     * export. A session long enough to roll over - his ordinary case, 256 KB against 1800-line sessions -
     * was then exported from its middle, with a head that said the total of the half it had. The count is
     * over both files now, and the rotation moves it into the file it just rotated instead of losing it.
     */
    private const val KEY_BASE = "previous_lines"

    /**
     * The count a file that has just been written would cover, parked until the share leaves the app.
     *
     * The watermark used to move when the file was written, so a share that never opened still counted as
     * an export and the lines were gone from every later file. Parked here instead, and moved by
     * [confirmExported] only after the share sheet actually opened; a count left parked is dropped by a
     * rotation or a clear, because it belonged to a file that no longer exists.
     */
    private const val KEY_EXPORTING = "exporting_lines"

    /**
     * The value of [KEY_EXPORTING] when no export is waiting for the share sheet.
     *
     * It cannot be 0: a park of 0 lines is a real park - an export with nothing pending - and
     * [confirmExported] reads anything at or above 0 as a count to apply. Both the rotation and the
     * confirm wrote 0 to mean "nothing parked", so a share that was still open when the log rolled over,
     * or a confirm that arrived twice, was read as a park of 0 and moved the watermark to the top of a
     * log it had already sent - the next export then carried every line again.
     */
    private const val NOTHING_PARKED = -1

    /**
     * Lines the log threw away that he never sent.
     *
     * A rotation deletes the older file before it asks whether anything in it was still pending, so two
     * rotations without an export between them lose the first file entirely: the survivor is exported
     * with a head that counts only what is left, and every number on it says the file is whole. The
     * count is kept so the head can say otherwise - a short log he knows is short beats a complete one
     * that is not.
     */
    private const val KEY_LOST = "lost_lines"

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
    fun enabled(context: Context, lens: Lens): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.contains(lens.word)) return p.getBoolean(lens.word, true)
        // Chosen before and the value is gone - a restore from a backup taken before the lens existed,
        // or a file rewritten by something else: a lens he turned down does not come back and fill the
        // file he sends. A device that has never stored either keeps the three-on default.
        return !p.getBoolean(lens.word + CHOSEN, false)
    }

    /** The suffix a lens writes beside its value the first time he touches it. See [enabled]. */
    private const val CHOSEN = ".chosen"

    fun setEnabled(context: Context, lens: Lens, on: Boolean) {
        // commit: a lens he turned down must stay down across a kill, and the value it falls back to
        // is on - the one that fills the file he sends with lines he asked not to have.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(lens.word, on)
            .putBoolean(lens.word + CHOSEN, true)
            .commit()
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

    /**
     * The one line a rotation writes into the file it just started.
     *
     * rotate() deletes the older file and renames the current one, and nothing said so: the file he sends
     * held only the lines written since the cut, and its header counted those as the day's. The mechanism
     * lens is where it goes, because that is the section the day split reads and the one whose orphan count
     * a rotation silently throws away.
     */
    const val ROLLOVER = "log rolled over"

    /**
     * How many rotations the lines in hand still show. A day with none reads as it always did.
     *
     * Matched with the lens in front of it, the way every line is written: a line that merely mentions the
     * words is not a rotation the app performed, and counting it would put a cut in a header that had none.
     */
    fun rolloverCount(lines: List<String>): Int =
        lines.count { it.contains(" " + Lens.MECHANISM.word + " " + ROLLOVER) }

    private fun rotate(context: Context, file: File) {
        val previous = File(context.filesDir, PREVIOUS)
        // Counted before the delete, from the file that is about to go: the lines in it that he never
        // sent are lost here, and the head has to be able to say so.
        val dropped = runCatching {
            lostAtRotation(
                exported = exportedLines(context),
                base = previousLines(context),
                previousLines = if (previous.isFile) previous.readLines().size else 0
            )
        }.getOrDefault(0)
        runCatching { if (previous.exists()) previous.delete() }
        // The count is taken from the file that holds the lines, which after the rename is `previous` and
        // not `file`. It used to be read from `file` after the rename, so it counted the path the rename
        // had just emptied: always 0, and every number below it was built on a log that was never empty.
        // A rename that fails deletes the file instead, so there is nothing rotated and nothing to count.
        val rotated = if (runCatching { file.renameTo(previous) }.getOrDefault(false)) {
            runCatching { previous.readLines().size }.getOrDefault(0)
        } else {
            runCatching { file.delete() }
            0
        }
        // The count is over the two files the log keeps, so a rotation moves it into the file it just
        // rotated rather than throwing it away: what was pending stays pending, and what was sent stays
        // sent. It used to reset to zero, which dropped everything the old file still held from every later
        // export - and then, once the new file passed the old count, dropped the first lines after his last
        // export as well. Called inside the same lock as the append, so nothing interleaves with it.
        val keep = keepAfterRotation(exportedLines(context), previousLines(context), rotated)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_EXPORTED, keep)
            .putInt(KEY_EXPORTING, NOTHING_PARKED)
            .putInt(KEY_BASE, rotated)
            .putInt(KEY_LOST, lostLines(context) + dropped)
            .apply()
        // The cut, written into the new file through the same append path as every other line: the file
        // he sends then says where it starts instead of reading as a whole day that simply begins here.
        // Same lock, same format, and the mechanism lens, which is the section the day split reads.
        write(context, Lens.MECHANISM, ROLLOVER + " — the lines before this one are in the previous file")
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
        val current = if (file.isFile) runCatching { file.readLines().size }.getOrDefault(0) else 0
        return previousLines(context) + current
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

    /** How many lines the rotated-out file holds, or 0 when the log has not rolled over yet. */
    private fun previousLines(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_BASE, 0).coerceAtLeast(0)

    private fun markExported(context: Context, lines: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_EXPORTED, lines.coerceAtLeast(0))
            .putInt(KEY_EXPORTING, NOTHING_PARKED)
            // An export is him taking what is left; what was lost before it is history he no longer
            // needs to be told about on every file from here on.
            .putInt(KEY_LOST, 0)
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
        val parked = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_EXPORTING, NOTHING_PARKED)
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
        val previous = File(context.filesDir, PREVIOUS)
        val older = if (previous.isFile) runCatching { previous.readLines() }.getOrDefault(emptyList()) else emptyList()
        val all = if (file.isFile) runCatching { file.readLines() }.getOrDefault(emptyList()) else emptyList()
        if (older.isEmpty() && all.isEmpty()) return ""
        // The count runs over both files, the rotated-out one first: a rotation keeps what was pending
        // instead of dropping it, so a session that rolled over is still exported whole.
        return pendingOf(older, all, previousLines(context), exportedLines(context)).joinToString("\n")
    }

    /**
     * The lines neither sent nor dropped, from the rotated-out file and the current one.
     *
     * [base] is how many lines the rotated-out file holds, so [exported] counts into it first. Pure, so the
     * arithmetic that decides what he sends can be checked without a phone: it is the half of this class
     * that a rotation used to get wrong, and the half a reader cannot see from the file it produces.
     */
    internal fun pendingOf(older: List<String>, current: List<String>, base: Int, exported: Int): List<String> {
        val skipOlder = exported.coerceIn(0, minOf(base, older.size))
        val skipNewer = (exported - base).coerceIn(0, current.size)
        return older.drop(skipOlder) + current.drop(skipNewer)
    }

    /**
     * How much of the rotated-out file had already been sent, after the log rolls over.
     *
     * The count is over the two files, so what it means changes when one of them becomes the other: the
     * lines already sent in the file being rotated are its own count minus everything that came before it,
     * and clamped to what the file actually holds, because a count left over from an older build can point
     * past the end of a file that no longer exists.
     */
    internal fun keepAfterRotation(exported: Int, base: Int, rotated: Int): Int =
        (exported - base).coerceIn(0, rotated)

    /**
     * How many lines the older file still held that he had never sent, at the moment it is deleted.
     *
     * [base] is how many lines that file holds; [exported] counts into it first. Anything past
     * [exported] was pending, and nothing can recover it once the file is gone - so it is counted, and
     * the export's head says the log is short. Pure, so the arithmetic can be checked without a phone.
     */
    internal fun lostAtRotation(exported: Int, base: Int, previousLines: Int): Int =
        (base - exported).coerceIn(0, previousLines)

    /** Lines this log has thrown away unsent since the last export or clear. */
    internal fun lostLines(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_LOST, 0).coerceAtLeast(0)

    /** How many lines the next export will carry, for the sentence on the page. */
    fun pendingLines(context: Context): Int {
        val all = total(context)
        return (all - exportedLines(context)).coerceAtLeast(0)
    }

    fun report(context: Context, lines: Int = 400): String =
        reportOf(context, since(context).lines().takeLast(lines).joinToString("\n"))

    /**
     * The copy door's snapshot: one text, written to the saved list and handed to the clipboard.
     *
     * Consuming before the copy was the defect: this door moved the watermark and then returned, so a
     * clipboard that threw - unavailable, or the activity dying at that moment - left the lines consumed
     * with nothing copied and no file behind. And a copy is not a send: a paste he never made, or
     * something else copied over it, took the lines out of the backlog all the same.
     *
     * So the text is written to a file in the export folder first, exactly like [exportFile], and the
     * watermark only moves when the caller confirms the clipboard has it - the direction 3958b64a
     * settled for the share door, where the safe failure is that he re-sends from the saved list rather
     * than losing the session.
     *
     * Oldest first, not newest. [report] takes the newest lines of what is pending, and advancing by
     * [lines] after handing over that slice would drop the oldest pending lines from every copy after it
     * - the head of the backlog would be skipped rather than walked.
     */
    fun copySnapshot(context: Context, lines: Int = 400): Pair<File, String>? {
        val file = File(context.filesDir, FILE)
        val previous = File(context.filesDir, PREVIOUS)
        val older = if (previous.isFile) runCatching { previous.readLines() }.getOrDefault(emptyList()) else emptyList()
        val all = if (file.isFile) runCatching { file.readLines() }.getOrDefault(emptyList()) else emptyList()
        val pending = pendingOf(older, all, previousLines(context), exportedLines(context))
        if (pending.isEmpty()) return null
        val taken = pending.take(lines)
        val text = reportOf(context, taken.joinToString("\n"))
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val build = runCatching { com.fishbot.record.RunLedger.buildTag(context) }.getOrDefault("")
            .ifBlank { "?" }
        val dir = File(context.filesDir, "runledger").apply { mkdirs() }
        var out = File(dir, "fishbot-log-$build-$stamp-copy.txt")
        var n = 1
        while (out.isFile && n < 100) {
            n++
            out = File(dir, "fishbot-log-$build-$stamp-copy-$n.txt")
        }
        return try {
            out.writeText(text)
            if (!out.isFile || out.length() == 0L) null
            else {
                // Parked, not moved: the clipboard has not taken it yet. Parked by what the slice carried,
                // not by the size asked for - the last copy of a backlog is shorter than the slice.
                parkExported(context, exportedLines(context) + taken.size)
                for (old in exportedFiles(context).drop(KEEP_EXPORTS)) {
                    runCatching { old.delete() }
                }
                out to text
            }
        } catch (t: Throwable) {
            null
        }
    }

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
        // A file that is short has to say it is short: the count above is over the two files the log
        // keeps, and a third rotation without an export between them takes one of those away.
        val lost = lostLines(context)
        if (lost > 0) head.append("اتشال ").append(lost).append(" سطر قبل كده — السجل لفّ مرتين قبل آخر حفظ\n")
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
        // one and hides the lines written after it. Both files are gone here, so both counts go.
        markExported(context, 0)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_BASE, 0)
            .putInt(KEY_LOST, 0)
            .apply()
    }
}
