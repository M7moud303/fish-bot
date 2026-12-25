package com.fishbot.capture

import android.content.Context
import android.graphics.Bitmap
import java.io.File

/**
 * The frames of the current session, kept inside the app and nowhere else.
 *
 * «لا انا عايزها مؤقته و مع بدايا اي جوله جديده لازم تختفي»: these are not gallery pictures. They
 * live in the app's own private storage, they never appear in the phone's gallery, and a new session
 * wipes them - the count on home is this store's count, so it goes back to zero with them.
 *
 * The gallery writer in [FrameStore] stays for the gallery page and the «تسجيل الصور» switch; this
 * is a separate, smaller store, and nothing here touches MediaStore.
 */
object SessionFrames {

    private const val DIR = "session-frames"

    /**
     * The hard budget: «بس دي لو هتخليه تقيل او يعلق الغيها خالص». At most [MAX_FRAMES] pictures a
     * session, each no longer than [MAX_EDGE] on its long side, so the store cannot pass a few
     * megabytes however long the session runs. The oldest goes when the cap is reached - a session
     * keeps its newest pictures, never an ever-growing pile.
     */
    const val MAX_FRAMES = 40
    const val MAX_EDGE = 720

    private fun dir(context: Context): File =
        File(context.filesDir, DIR).apply { mkdirs() }

    /**
     * Writes one frame as JPEG, downscaled to the budget. Returns false when the picture did not
     * land. Called from the capture thread, never the main one, and the compress is the only work.
     */
    fun save(context: Context, bitmap: Bitmap, atMs: Long): Boolean = try {
        val long = maxOf(bitmap.width, bitmap.height)
        val scaled = if (long > MAX_EDGE) {
            val f = MAX_EDGE.toFloat() / long
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * f).toInt().coerceAtLeast(1),
                (bitmap.height * f).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val file = File(dir(context), "$atMs.jpg")
        val ok = java.io.FileOutputStream(file).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        if (scaled !== bitmap) scaled.recycle()
        // The cap, enforced after the write: the oldest file goes, never the new one.
        val all = list(context)
        if (all.size > MAX_FRAMES) {
            for (old in all.dropLast(MAX_FRAMES)) old.delete()
        }
        ok
    } catch (e: Throwable) {
        false
    }

    /** Newest last, by the timestamp in the name. */
    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.extension == "jpg" }
            ?.sortedBy { it.nameWithoutExtension.toLongOrNull() ?: 0L }
            ?: emptyList()

    fun count(context: Context): Int = list(context).size

    /** The wipe a new session does. Returns how many files went. */
    fun clear(context: Context): Int {
        var gone = 0
        for (file in dir(context).listFiles() ?: emptyArray()) {
            if (file.isFile && file.delete()) gone++
        }
        return gone
    }
}
