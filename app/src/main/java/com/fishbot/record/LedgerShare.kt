package com.fishbot.record

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * The run ledger, handed to the system share sheet.
 *
 * Every run writes evidence - the score a step got, the best score elsewhere, the size that found
 * it - and until now there was no way to get that file off the phone, so the calibration loop was
 * blocked on a file nobody could read. This is a share intent on a file that already exists: no new
 * screen, no new copy of the data.
 *
 * A content URI, never a file path: `file://` is refused by the receiver on a modern target. The
 * provider is not exported and grants a read for the one URI that is shared.
 */
object LedgerShare {

    /** The authority this app's ledger provider answers on. */
    const val AUTHORITY = "com.fishbot.ledger"

    /** The report's ceiling in characters, and how much of the header is always kept. */
    private const val CAP = 1_500_000
    private const val HEADER_KEEP = 4_000

    /**
     * The day, as one file.
     *
     * A day of use has to be readable afterwards without a computer and without a second control:
     * this is that file. It carries a header (version, device, the day's span and the counts), one
     * line per event (its steps, whether it finished today, whether it is benched and why, whether
     * it is محل نظر), every ledger line, and the crash record. It is capped and rotated, because a
     * heavy day must never produce a file the share sheet cannot hand over.
     */
    fun report(context: Context): File? {
        val dir = File(context.filesDir, "runledger").apply { mkdirs() }
        val ledger = RunLedger.file(context)
        val ledgerLines = if (ledger.isFile) ledger.readLines() else emptyList()
        if (ledgerLines.isEmpty() && !File(context.filesDir, "last-crash.txt").isFile) return null

        val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
            .format(java.util.Date())
        val head = StringBuilder()
        head.appendLine("fishbot 303 · " + versionName(context))
        head.appendLine(
            "device " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL +
                " · Android " + android.os.Build.VERSION.RELEASE +
                " (sdk " + android.os.Build.VERSION.SDK_INT + ")"
        )
        head.appendLine("day " + day + " · now " + System.currentTimeMillis())

        val rows = runCatching { com.fishbot.store.EventRows.list(context) }.getOrDefault(emptyList())
        var done = 0
        var benched = 0
        var review = 0
        val state = FlowState(context)
        val events = StringBuilder()
        for (row in rows) {
            val status = state.status(row.id)
            if (status == FlowState.DONE) done++
            val streak = com.fishbot.store.EventStore.consecutiveFailures(context, row.id)
            if (streak >= 3) benched++
            val reason = com.fishbot.store.EventStore.reviewReason(context, row.id)
            if (reason.isNotBlank()) review++
            events.appendLine(
                "row " + row.name + " · path " + row.path.size + " · play " + row.play.size +
                    " · today " + status + " · streak " + streak +
                    (if (reason.isNotBlank()) " · محل نظر: " + reason else "")
            )
        }
        head.appendLine("rows " + rows.size + " · done " + done + " · benched " + benched +
            " · review " + review + " · ledger lines " + ledgerLines.size)

        val tail = StringBuilder()
        tail.appendLine("--- ledger ---")
        ledgerLines.forEach { tail.appendLine(it) }
        val crash = File(context.filesDir, "last-crash.txt")
        tail.appendLine("--- crashes ---")
        if (crash.isFile) tail.append(crash.readText().take(20000)) else tail.appendLine("none")

        var body = head.toString() + events + tail
        if (body.length > CAP) {
            // Keep the header and the most recent part: the end of a day is what is being read.
            val header = body.take(HEADER_KEEP)
            body = header + "\n… " + (body.length - CAP) + " characters trimmed …\n" + body.takeLast(CAP - HEADER_KEEP)
        }
        val out = File(dir, "share-" + day + ".txt")
        return try {
            out.writeText(body)
            rotate(dir, out)
            out
        } catch (e: Throwable) {
            null
        }
    }

    private fun versionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    /** Keeps the newest three day files: a heavy day must not fill the disk with reports. */
    private fun rotate(dir: File, keep: File) {
        runCatching {
            dir.listFiles { f -> f.name.startsWith("share-") && f.name.endsWith(".txt") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(3)
                ?.forEach { it.delete() }
        }
    }

    /** What the share sheet is given, or null when there is nothing worth sharing. */
    fun uri(context: Context): Uri? {
        val file = report(context) ?: return null
        return Uri.Builder()
            .scheme("content")
            .authority(AUTHORITY)
            .appendPath(file.name)
            .build()
    }

    /**
     * Hands an already-built day file to the share sheet.
     *
     * The build reads the whole ledger and two files per row, so it happens on a worker and only
     * this part - one intent - comes back to the main thread. A share button that froze the page
     * for a second was the same defect the stop paths had.
     */
    fun shareFile(context: Context, file: File): Boolean = try {
        val uri = Uri.Builder()
            .scheme("content")
            .authority(AUTHORITY)
            .appendPath(file.name)
            .build()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "fishbot run ledger")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "شارك سجل التشغيل"))
        true
    } catch (e: Throwable) {
        false
    }

    /** Returns false when there is no ledger to share, so the caller can say so instead of sharing nothing. */
    fun share(context: Context): Boolean {
        val file = report(context) ?: return false
        return shareFile(context, file)
    }
}

/**
 * Serves one file out of `files/runledger` and nothing else.
 *
 * A provider rather than a dependency: this app has no androidx core, and a FileProvider would mean
 * adding one to hand over a single file. Read-only, one directory, no path traversal, not exported.
 */
class LedgerProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "application/octet-stream"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("read only")
        val name = uri.lastPathSegment ?: throw FileNotFoundException("no name")
        if (name.contains('/') || name.contains("..")) throw FileNotFoundException("bad name")
        val dir = File(context?.filesDir ?: throw FileNotFoundException("no context"), "runledger")
        val file = File(dir, name)
        if (!file.isFile) throw FileNotFoundException(name)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = 0
}
