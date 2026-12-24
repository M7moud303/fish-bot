package com.fishbot.record

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * One line per attempt, so a threshold or a timeout can be argued from evidence later.
 *
 * Nothing reads this to decide anything. It exists because the numbers that matter - the score a
 * step got, the best score somewhere else, the size that found it, how long it was waited for - are
 * all computed during a run and then thrown away, and without them every constant in the runner is
 * a number someone picked.
 *
 * The second-best score is the important one. A bright screen lifts every placement at once, so the
 * winner alone cannot say whether the right thing was found; the gap to the best placement
 * elsewhere can. And with the search now trying the picture at several sizes, a score without the
 * size that produced it cannot be compared with any other attempt.
 */
object RunLedger {

    private const val DIR = "runledger"
    private const val FILE = "attempts.jsonl"

    /** Lines kept before the file is halved. A ledger nobody prunes becomes a second bug. */
    private const val KEEP = 1500

    private val lock = Any()

    fun file(context: Context): File =
        File(File(context.filesDir, DIR).apply { mkdirs() }, FILE)

    /** One attempt, as a single line. Pure, so what gets written can be tested without a file. */
    fun line(
        at: Long,
        event: String,
        step: String,
        attempt: Int,
        match: Match?,
        threshold: Double,
        waitedMs: Long,
        outcome: String
    ): String {
        val score = match?.score?.let { round(it) } ?: "-"
        val second = match?.runnerUp?.takeIf { it >= 0.0 }?.let { round(it) } ?: "-"
        val ratio = if (match != null && match.runnerUp > 0.0 && match.score > 0.0) {
            round(match.score / match.runnerUp)
        } else {
            "-"
        }
        val size = match?.templateScale?.let { round(it.toDouble()) } ?: "-"
        val at_ = if (match != null) "${match.x},${match.y}" else "-"
        return listOf(
            "t=$at",
            "event=${clean(event)}",
            "step=${clean(step)}",
            "attempt=$attempt",
            "score=$score",
            "second=$second",
            "ratio=$ratio",
            "size=$size",
            "at=$at_",
            "threshold=${round(threshold)}",
            "waited=$waitedMs",
            "outcome=${clean(outcome)}"
        ).joinToString(" ")
    }

    /** Appends one line, and halves the file when it has grown past [KEEP]. */
    fun append(context: Context, text: String): Boolean = synchronized(lock) {
        val target = file(context)
        return try {
            FileOutputStream(target, true).use { out ->
                out.write((text.replace('\n', ' ') + "\n").toByteArray(Charsets.UTF_8))
                out.flush()
            }
            trim(target)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** The last [limit] lines, oldest first. For reading back what happened, never for a decision. */
    fun read(context: Context, limit: Int = 200): List<String> = try {
        val target = file(context)
        if (!target.isFile) emptyList() else target.readLines().takeLast(limit.coerceAtLeast(1))
    } catch (e: Exception) {
        emptyList()
    }

    /** Keeps the newest half once the file is too long, in one write. */
    private fun trim(target: File) {
        val lines = try {
            target.readLines()
        } catch (e: Exception) {
            return
        }
        if (lines.size <= KEEP) return
        val kept = lines.takeLast(KEEP / 2)
        try {
            target.writeJsonAtomicRaw(kept.joinToString("\n", postfix = "\n"))
        } catch (e: Exception) {
            // A ledger that cannot be trimmed is still a ledger; the next attempt tries again.
        }
    }

    private fun File.writeJsonAtomicRaw(text: String) {
        val tmp = File(parentFile, "${name}.${System.nanoTime()}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(this)) {
            tmp.delete()
            writeText(text)
        }
    }

    private fun round(value: Double): String = String.format(java.util.Locale.US, "%.3f", value)

    /** A name he typed can hold anything; a line with a newline in it is not one line. */
    private fun clean(value: String): String = value.replace('\n', ' ').replace('\r', ' ').trim()
}
