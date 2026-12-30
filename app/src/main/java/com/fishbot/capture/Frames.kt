package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*
import com.fishbot.R

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** One frame that recording mode saved. */
data class Frame(val uri: Uri, val name: String, val addedAt: Long)

sealed class FrameDeleteResult {
    data class Completed(val deleted: Int, val failed: Int) : FrameDeleteResult()
}

/**
 * The frames recording mode wrote, in the app's own folder: files/frames/<yyyy-MM-dd>/.
 *
 * They used to be written into the phone's gallery, Pictures/FishBot, through MediaStore. That put
 * every frame of every run into his own pictures, where the app could not clear them without a
 * system confirmation sheet, and where a year of runs is a year of screenshots in his gallery. The
 * frames are the app's working material, not his photos, so they live where the app owns them: no
 * permission to write, no sheet to delete, and clearing them cannot touch anything of his.
 *
 * What is already in the old folder is copied here once, and left where it is: nothing of his is
 * ever deleted.
 */
object FrameStore {

    /** The old shared folder, in the gallery. Read once by [migrateOldGallery], never written again. */
    const val FOLDER = "FishBot"

    private const val DIR = "frames"
    private const val PREFS = "frames"
    private const val MIGRATED = "migrated"

    /** The cap: whichever comes first, dropped a whole day at a time, oldest first. */
    const val CAP_BYTES = 1_000_000_000L
    const val CAP_FRAMES = 3000

    /** frames/<day>, in the app's own storage. */
    fun root(context: Context): File = File(context.filesDir, DIR)

    fun dayDir(context: Context, day: String): File = File(root(context), day)

    fun list(context: Context, limit: Int = 800): List<Frame> = fromFiles(context, limit)

    /**
     * Delete the selected frames. They are the app's own files now, so this is a plain delete: no
     * confirmation sheet, no permission, and nothing of his in the way.
     */
    fun delete(context: Context, frames: List<Frame>): FrameDeleteResult {
        if (frames.isEmpty()) return FrameDeleteResult.Completed(0, 0)
        var deleted = 0
        var failed = 0
        for (frame in frames) {
            val path = frame.uri.path
            try {
                if (path != null && File(path).delete()) deleted++ else failed++
            } catch (e: Exception) {
                failed++
            }
        }
        // The badge is a count of files that are no longer there.
        if (deleted > 0) invalidateCount()
        return FrameDeleteResult.Completed(deleted, failed)
    }

    /**
     * The number of saved frames, cached.
     *
     * It used to be a full walk of the folder on every call: every file stat'd, the whole list sorted
     * by modification time and built into File objects, to write one number. The home page calls it
     * every second on the thread that draws the page, so at the 3000-frame cap that was 20-60ms of
     * work and 3000 objects per second, for ever, to show a number that only changes when a frame is
     * saved or deleted. On cheap flash it reads as jank rather than as a number.
     *
     * So: the last answer is kept, a stale one is refreshed on a worker and picked up on the next
     * tick, and the first call is the only one that pays for a walk in place. Five seconds stale is
     * invisible for a badge.
     */
    fun count(context: Context): Int {
        val cached = cachedCount
        if (cached >= 0) {
            if (System.currentTimeMillis() - cachedAtMs > COUNT_TTL_MS && refreshing.compareAndSet(false, true)) {
                val app = context.applicationContext
                countWorker.execute {
                    try {
                        cachedCount = countNow(app)
                        cachedAtMs = System.currentTimeMillis()
                    } finally {
                        refreshing.set(false)
                    }
                }
            }
            return cached
        }
        // Nothing to show yet: this one walks, and every call after it reads the cache.
        val first = countNow(context)
        cachedCount = first
        cachedAtMs = System.currentTimeMillis()
        return first
    }

    /**
     * The number is wrong now, not in five seconds: called after frames he deleted himself.
     */
    fun invalidateCount() {
        cachedCount = -1
        cachedAtMs = 0L
    }

    /**
     * The number is out of date: the app dropped frames of its own, and the badge can be one tick behind.
     *
     * Not [invalidateCount]. That one erases the number, and the next caller walks the folder in place to
     * answer - which is right for a delete he made, where the number he is looking at must change, and wrong
     * for the app's own housekeeping. The housekeeping runs from every save on a phone that is short of disk
     * (freeToday and enforceCap are the save path's own calls), and the page asks for this count once a
     * second on the thread that draws it: erasing it there bought a walk of up to three thousand files a
     * second, for as long as the disk stayed tight, which is the jank this cache was built to remove. A
     * number one tick old is a badge. Expiring the stamp is enough - the refresh lands on the worker on the
     * very next call, and the answer it replaces is a count of files, not a decision.
     */
    fun markCountStale() {
        cachedAtMs = 0L
    }

    /**
     * The walk that answers the question, without building the list the gallery needs.
     *
     * No sort and no per-file list: the number only needs a count. One level of day folders under the
     * root, walked with an explicit stack so a deep tree cannot recurse.
     */
    private fun countNow(context: Context): Int {
        val dir = root(context)
        if (!dir.isDirectory) return 0
        var n = 0
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            val kids = stack.removeLast().listFiles() ?: continue
            for (f in kids) {
                if (f.isDirectory) stack.addLast(f) else if (f.name.endsWith(".jpg", true)) n++
            }
        }
        return n
    }

    @Volatile private var cachedCount = -1
    @Volatile private var cachedAtMs = 0L
    private const val COUNT_TTL_MS = 5_000L
    private val refreshing = AtomicBoolean(false)
    private val countWorker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "frame-count").apply { isDaemon = true }
    }

    /** Every frame file, newest first. One walk, shared by the count, the cap and the list. */
    private fun files(context: Context): List<File> {
        val dir = root(context)
        if (!dir.isDirectory) return emptyList()
        return dir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".jpg", true) }
            .sortedByDescending { it.lastModified() }
            .toList()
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
     * Copies what the old version wrote into the phone's gallery, once, and leaves the originals
     * where they are.
     *
     * Reading them back needs one permission on API 29+: the frames are in shared storage, which
     * belongs to him. So this is asked once, and a refusal is remembered only for the session - the
     * pictures stay his either way, and the gallery still shows whatever is already here.
     */
    fun migrationNeeded(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(MIGRATED, false)

    /** The permission the old folder needs, or null when there is nothing to ask for. */
    fun migrationPermission(): String? = when {
        Build.VERSION.SDK_INT >= 33 -> android.Manifest.permission.READ_MEDIA_IMAGES
        Build.VERSION.SDK_INT >= 29 -> android.Manifest.permission.READ_EXTERNAL_STORAGE
        else -> null
    }

    fun canReadOldGallery(context: Context): Boolean {
        val permission = migrationPermission() ?: return true
        return context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    /**
     * Copies the old folder in. Returns how many frames came over, or -1 when the permission is
     * missing; a copy that could not read is retried on a later open rather than marked done.
     */
    fun migrateOldGallery(context: Context): Int {
        if (!canReadOldGallery(context)) return -1
        var copied = 0
        try {
            if (Build.VERSION.SDK_INT >= 29) copied += copyFromMediaStore(context) else copied += copyFromOldDir(context)
        } catch (e: Exception) {
            return copied
        }
        if (copied >= 0) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(MIGRATED, true).apply()
        }
        return copied
    }

    private fun copyFromOldDir(context: Context): Int {
        val old = File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: return 0, FOLDER
        )
        if (!old.isDirectory) return 0
        var copied = 0
        old.listFiles()?.forEach { day ->
            if (!day.isDirectory) return@forEach
            day.listFiles()?.forEach { from ->
                if (!from.isFile || !from.name.endsWith(".jpg", true)) return@forEach
                val to = File(dayDir(context, day.name), from.name)
                if (to.exists()) return@forEach
                if (copyFile(from, to)) copied++
            }
        }
        return copied
    }

    private fun copyFromMediaStore(context: Context): Int {
        var copied = 0
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH
        )
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
            arrayOf("Pictures/$FOLDER%"),
            null
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                if (!name.endsWith(".jpg", true)) continue
                val relative = c.getString(2) ?: ""
                val day = relative.trimEnd('/').substringAfterLast('/')
                if (day.isBlank()) continue
                val to = File(dayDir(context, day), name)
                if (to.exists()) continue
                val uri = ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)
                )
                val ok = try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        to.parentFile?.mkdirs()
                        to.outputStream().use { input.copyTo(it) }
                        true
                    } ?: false
                } catch (e: Exception) {
                    false
                }
                if (ok) copied++
            }
        }
        return copied
    }

    private fun copyFile(from: File, to: File): Boolean = try {
        to.parentFile?.mkdirs()
        from.inputStream().use { input -> to.outputStream().use { input.copyTo(it) } }
        true
    } catch (e: Exception) {
        false
    }

    /**
     * Keeps the folder under the cap by dropping whole days, oldest first, and never today's.
     *
     * A run writes a frame a second, so a year of runs is hundreds of thousands of pictures and
     * gigabytes the app never needs again. Dropping a day whole keeps what is left coherent: the
     * gallery is read a day at a time, and half a day of frames reads as a run that lost pictures.
     * Throttled, because it is called after every save.
     */

    fun enforceCap(context: Context, now: Long = System.currentTimeMillis()): Int {
        synchronized(CAP_LOCK) {
            if (now - lastCapAt < CAP_INTERVAL_MS) return 0
            lastCapAt = now
        }
        val root = root(context)
        if (!root.isDirectory) return 0
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        // The cap needs the total weight, not the list: it used to ask files() for every frame
        // sorted by time, which at the 3000-frame cap is a 3000-element sort on the capture thread
        // every minute to answer two numbers. It cannot share the badge's cached count - that number
        // is a count, this one has to know the bytes before it deletes a day - so it walks, unsorted.
        val measured = measure(context)
        var frames = measured[0].toInt()
        var bytes = measured[1]
        if (frames <= CAP_FRAMES && bytes <= CAP_BYTES) return 0
        var dropped = 0
        // Day folders are named yyyy-MM-dd, so their names sort oldest first.
        val days = root.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name } ?: return 0
        for (day in days) {
            if (frames <= CAP_FRAMES && bytes <= CAP_BYTES) break
            if (day.name == today) continue
            val inDay = day.listFiles()?.filter { it.isFile && it.name.endsWith(".jpg", true) } ?: continue
            if (inDay.isEmpty()) {
                day.delete()
                continue
            }
            val dayBytes = inDay.sumOf { it.length() }
            var gone = 0
            for (file in inDay) if (file.delete()) gone++
            if (gone == inDay.size) day.delete()
            frames -= gone
            bytes -= dayBytes
            dropped += gone
        }
        // The number the page shows is out of date the moment a day goes: the next tick refreshes it on
        // the worker rather than walking the folder on the page's own thread.
        if (dropped > 0) markCountStale()
        return dropped
    }

    /** Today's folder keeps at least this many frames, whatever the disk is doing. */
    const val TODAY_FLOOR = 20

    /**
     * Frees up to [bytes] by deleting the oldest of today's frames, and returns what it freed.
     *
     * enforceCap deliberately skips today's folder and returns early when the total is under the cap,
     * so the case it cannot handle is today's folder alone being large while the disk is nearly full:
     * nothing is deleted, the next write throws, and the recording stops for the session with hours of
     * pictures still on disk. This is the function the save path calls when the disk is short - not
     * part of the routine cap, because a routine that deletes today's pictures is a routine that
     * throws away the frames he would want to look at.
     *
     * Bounded twice: it only ever touches today's folder, and it stops at [TODAY_FLOOR] frames.
     * Oldest first by name, which is the timestamp the writer gives them.
     */
    /** What one bounded free did: how many frames went, and how much space came back. */
    data class Freed(val count: Int, val bytes: Long)

    fun freeToday(context: Context, bytes: Long, now: Long = System.currentTimeMillis()): Freed {
        if (bytes <= 0L) return Freed(0, 0L)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        val dir = dayDir(context, today)
        if (!dir.isDirectory) return Freed(0, 0L)
        val frames = dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".jpg", true) }
            ?.sortedBy { it.name }
            ?: return Freed(0, 0L)
        var freed = 0L
        var gone = 0
        var left = frames.size
        for (file in frames) {
            if (freed >= bytes) break
            if (left <= TODAY_FLOOR) break
            val size = file.length()
            if (file.delete()) {
                freed += size
                gone++
                left--
            }
        }
        // Expired, not erased: this runs from every save while the disk is short, and the page asks for
        // the count once a second on the thread that draws it.
        if (freed > 0L) markCountStale()
        return Freed(gone, freed)
    }

    /**
     * How many frames there are and what they weigh together, in one unsorted walk.
     *
     * [0] is the count and [1] the bytes. No list and no sort: the cap only ever asks these two
     * questions, and the day folders it drops are read separately.
     */
    private fun measure(context: Context): LongArray {
        val dir = root(context)
        if (!dir.isDirectory) return longArrayOf(0L, 0L)
        var n = 0L
        var bytes = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            val kids = stack.removeLast().listFiles() ?: continue
            for (f in kids) {
                if (f.isDirectory) stack.addLast(f)
                else if (f.name.endsWith(".jpg", true)) {
                    n++
                    bytes += f.length()
                }
            }
        }
        return longArrayOf(n, bytes)
    }

    private val CAP_LOCK = Any()
    private const val CAP_INTERVAL_MS = 60_000L
    private var lastCapAt = 0L

    private fun fromFiles(context: Context, limit: Int): List<Frame> =
        files(context).take(limit).map { Frame(Uri.fromFile(it), it.name, it.lastModified()) }
}
