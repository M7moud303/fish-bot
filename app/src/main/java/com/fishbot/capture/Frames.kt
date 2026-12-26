package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*
import com.fishbot.R

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.app.RecoverableSecurityException
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import java.io.File

/** One frame that recording mode saved. */
data class Frame(val uri: Uri, val name: String, val addedAt: Long)

sealed class FrameDeleteResult {
    data class Completed(val deleted: Int, val failed: Int) : FrameDeleteResult()
    data class NeedsApproval(val intentSender: IntentSender, val retryAfterApproval: Boolean) : FrameDeleteResult()
}

/**
 * Reads the frames recording mode wrote: Pictures/FishBot/<yyyy-MM-dd>/ through MediaStore on
 * API 29+, or the app's own external Pictures folder below that.
 */
object FrameStore {

    const val FOLDER = "FishBot"

    /** MediaStore RELATIVE_PATH prefix; the writer and the gallery both use this one string. */
    const val RELATIVE_BASE = "Pictures/" + FOLDER

    /** Pictures/FishBot/<day> under the app's external files, used below API 29. */
    fun dayDir(context: Context, day: String): File = File(File(baseDir(context), FOLDER), day)

    private fun baseDir(context: Context): File =
        context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir

    fun list(context: Context, limit: Int = 800): List<Frame> =
        if (Build.VERSION.SDK_INT >= 29) fromMediaStore(context, limit) else fromFiles(context, limit)

    /** Delete the selected frames, requesting the system confirmation when MediaStore requires it. */
    fun delete(context: Context, frames: List<Frame>): FrameDeleteResult {
        if (frames.isEmpty()) return FrameDeleteResult.Completed(0, 0)
        if (Build.VERSION.SDK_INT >= 30) {
            // Called off the main thread; anything it throws used to kill the process instead of
            // letting the system sheet appear.
            val request = try {
                MediaStore.createDeleteRequest(context.contentResolver, frames.map { it.uri })
            } catch (e: Throwable) {
                return FrameDeleteResult.Completed(0, 0)
            }
            return FrameDeleteResult.NeedsApproval(request.intentSender, retryAfterApproval = false)
        }

        var deleted = 0
        var failed = 0
        for (frame in frames) {
            try {
                if (Build.VERSION.SDK_INT < 29 && frame.uri.scheme == "file") {
                    if (File(frame.uri.path ?: "").delete()) deleted++ else failed++
                } else {
                    if (context.contentResolver.delete(frame.uri, null, null) > 0) deleted++
                }
            } catch (e: RecoverableSecurityException) {
                if (Build.VERSION.SDK_INT == 29) {
                    return FrameDeleteResult.NeedsApproval(
                        e.userAction.actionIntent.intentSender, retryAfterApproval = true
                    )
                }
                failed++
            } catch (e: Exception) {
                failed++
            }
        }
        return FrameDeleteResult.Completed(deleted, failed)
    }

    /** How many frames are saved, for the badge on the main screen. */
    fun count(context: Context): Int = try {
        if (Build.VERSION.SDK_INT >= 29) {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID),
                "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
                arrayOf("$RELATIVE_BASE%"),
                null
            )?.use { it.count } ?: 0
        } else {
            fileDir(context).walkTopDown().count { it.isFile && it.name.endsWith(".jpg", true) }
        }
    } catch (e: Exception) {
        0
    }

    /** Decodes a frame scaled down to about [reqSize] pixels on its long side. */
    fun decode(context: Context, frame: Frame, reqSize: Int): Bitmap? {
        // A file: URI is a picture too. The resolver only answers content://, so a frame that is a
        // plain file decoded to null and its tile drew empty.
        val path = if (frame.uri.scheme == "file") frame.uri.path else null
        if (path != null) return decodePath(path, reqSize)
        return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(frame.uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds.outWidth, reqSize) }
        context.contentResolver.openInputStream(frame.uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
        } catch (e: Throwable) {
            null
        }
    }

    /**
     * Decodes a picture from a file path, scaled down to about [reqSize] pixels on its long side.
     *
     * The same sampler as [decode], for the pictures that are files rather than MediaStore frames -
     * a taught step, an event's own image, an account's identity. Every one of those is a full
     * screen capture, and drawing it into a 46dp thumbnail without sampling decodes about 10MB per
     * picture on the main thread: one event's detail page was decoding a hundred megabytes of
     * bitmaps to draw a list of small squares.
     */
    fun decodePath(path: String, reqSize: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleFor(bounds.outWidth, reqSize) }
        BitmapFactory.decodeFile(path, opts)
    } catch (e: Throwable) {
        null
    }

    /**
     * The power of two that leaves the long side at or above [reqSize].
     *
     * One place decides it, so a frame in the gallery and a taught step in the tree are sampled the
     * same way. [width] of zero (an unreadable file) samples by nothing, and the decode fails as it
     * would have.
     */
    private fun sampleFor(width: Int, reqSize: Int): Int {
        var sample = 1
        val want = reqSize.coerceAtLeast(1)
        while (width > 0 && width / (sample * 2) >= want) sample *= 2
        return sample
    }

    /**
     * Hands the newest frame to the phone's gallery app, which is as close as an app can get to
     * showing the folder itself. Falls back to the gallery root, then to a toast.
     */
    fun openInSystemGallery(context: Context) {
        val newest = list(context, 1).firstOrNull()
        if (newest != null) {
            val open = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(newest.uri, "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (tryStart(context, open)) return
        }
        val gallery = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
        }
        if (tryStart(context, gallery)) {
            if (newest == null) {
                Toast.makeText(context, R.string.msg_folder_empty, Toast.LENGTH_LONG).show()
            }
            return
        }
        Toast.makeText(context, R.string.msg_folder_no_app, Toast.LENGTH_LONG).show()
    }

    private fun tryStart(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }

    private fun fromMediaStore(context: Context, limit: Int): List<Frame> {
        val out = ArrayList<Frame>()
        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_ADDED
                ),
                "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
                arrayOf("$RELATIVE_BASE%"),
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(0)
                    out.add(
                        Frame(
                            uri = ContentUris.withAppendedId(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id
                            ),
                            name = c.getString(1) ?: "",
                            addedAt = c.getLong(2)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // an unreadable MediaStore just means an empty gallery
        }
        return out
    }

    private fun fromFiles(context: Context, limit: Int): List<Frame> {
        val dir = fileDir(context)
        if (!dir.exists()) return emptyList()
        return dir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".jpg", true) }
            .sortedByDescending { it.lastModified() }
            .take(limit)
            .map { Frame(Uri.fromFile(it), it.name, it.lastModified()) }
            .toList()
    }

    private fun fileDir(context: Context): File = File(baseDir(context), FOLDER)
}
