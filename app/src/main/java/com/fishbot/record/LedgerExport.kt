package com.fishbot.record

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Gets the run ledger off the phone.
 *
 * The ledger is the only record of what a step actually scored on his screen, and it lives in the
 * app's private storage where nothing - not him, not a file manager, not us - can reach it. Every run
 * he does writes evidence that cannot leave the device, which makes the whole calibration loop
 * theoretical: thresholds argued from runs nobody can read.
 *
 * So this copies it somewhere he can see: a `fishbot` folder inside Downloads on a modern Android,
 * where it appears in his own Files app and can be attached to a message in two taps. No share sheet,
 * no FileProvider, no permission - writing to Downloads through MediaStore is allowed to the app that
 * writes it, and a copy is safer than moving the original, which the app keeps appending to.
 *
 * What comes back is a sentence to show him, not a File: on the MediaStore path there is no file path
 * worth handing out, and the only thing that matters to him is where to find it.
 */
object LedgerExport {

    /** Where the copy goes, as a person would say it. Null when there was nothing to copy. */
    fun toDownloads(context: Context): String? {
        val ledger = RunLedger.file(context)
        if (!ledger.isFile || ledger.length() == 0L) return null
        val name = "fishbot-attempts-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".txt"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            writeThroughDownloads(context, ledger, name)
        } else {
            writeBesideTheApp(context, ledger, name)
        }
    }

    /**
     * A modern Android: one row in Downloads, the ledger copied into it. A failure here falls back to
     * the app's own external folder rather than doing nothing, because a copy he has to hunt for is
     * still a copy he can send.
     */
    private fun writeThroughDownloads(context: Context, ledger: File, name: String): String? {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/fishbot")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return writeBesideTheApp(context, ledger, name)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                ledger.inputStream().use { input -> input.copyTo(out) }
            } ?: return writeBesideTheApp(context, ledger, name)
            "التنزيلات/fishbot/$name"
        } catch (e: Exception) {
            writeBesideTheApp(context, ledger, name)
        }
    }

    /** An older Android, or a Downloads that refused: the app's own external folder, reachable by USB. */
    private fun writeBesideTheApp(context: Context, ledger: File, name: String): String? {
        return try {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir, "logs")
                .apply { mkdirs() }
            val target = File(dir, name)
            ledger.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
            target.absolutePath
        } catch (e: Exception) {
            null
        }
    }
}
