package com.fishbot.record

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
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

    /** What the share sheet is given, or null when there is nothing worth sharing. */
    fun uri(activity: Activity): Uri? {
        val file = RunLedger.file(activity)
        if (!file.isFile || file.length() <= 0L) return null
        return Uri.Builder()
            .scheme("content")
            .authority(AUTHORITY)
            .appendPath(file.name)
            .build()
    }

    /** Returns false when there is no ledger to share, so the caller can say so instead of sharing nothing. */
    fun share(activity: Activity): Boolean {
        val uri = uri(activity) ?: return false
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "fishbot run ledger")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.startActivity(Intent.createChooser(send, "شارك سجل التشغيل"))
        return true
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
