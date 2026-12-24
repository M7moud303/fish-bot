package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The one place a gold ticket can be protected from: a picture of the button, kept outside every
 * flow, and a look at the screen under each tap before the touch leaves.
 *
 * It is a guard, not a step. No flow carries it, no resolver can produce it, no recording teaches it
 * as part of an event, and no event file can name it. The pictures live in their own folder with
 * their own file, and the check runs inside the tap path, so the only way past it is to change this
 * class.
 */
object TicketGuard {

    private const val DIR = "ticketguard"
    private const val FILE = "ticketguard.json"

    /** The same window the recorder crops around a taught tap, so the two compare like for like. */
    private const val CROP_PX = 220f

    private val cache = java.util.concurrent.ConcurrentHashMap<String, List<IntArray>>()

    fun imagesDir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    fun file(context: Context): File = File(context.filesDir, FILE)

    private fun key(context: Context): String = context.filesDir.absolutePath

    /** How many pictures the guard holds. Zero means it cannot judge anything yet. */
    fun count(context: Context): Int = pictures(context).size

    /**
     * The pictures the guard compares against, as the 32x32 grey copies the comparison uses. They
     * are read once per process from the images the guard owns.
     */
    fun pictures(context: Context): List<IntArray> = cache.getOrPut(key(context)) {
        if (read(context).isEmpty()) seed(context)
        val stored = read(context)
        val out = ArrayList<IntArray>(stored.size)
        for (entry in stored) {
            val print = StepLibrary.print(entry) ?: continue
            out.add(print.grey)
        }
        out
    }

    /**
     * Adds a picture of the ticket button. Called from wherever he can mark one; the guard itself
     * never guesses that a picture is the ticket button.
     */
    fun add(context: Context, name: String, picture: File): Boolean {
        try {
            if (!picture.isFile) return false
            val print = StepLibrary.print(picture.absolutePath) ?: return false
            if (print.hash == 0L) return false
            val id = "ticket-" + java.lang.Long.toHexString(print.hash)
            val target = File(imagesDir(context), "$id.png")
            if (!target.isFile) picture.copyTo(target, overwrite = false)
            val entries = read(context).toMutableList()
            if (entries.none { it == target.absolutePath }) {
                entries.add(target.absolutePath)
                write(context, entries, name)
            }
            cache.remove(key(context))
            bitmapsCache.remove(key(context))
            return true
        } catch (e: Exception) {
            SafetyLog.write(context, "ticket guard add failed: ${e.message}")
            return false
        }
    }

    /**
     * Looks at the screen around one tap and says whether the touch may leave.
     *
     * [x] and [y] are in the screen's own pixels; [scale] is what the capture shrank the screen by.
     *
     * The question is "is the ticket button here, near this press", and it is answered by looking
     * for the button's picture and measuring how far the press is from it. The first version
     * compared one fixed crop taken at the press point against the picture cell by cell, which only
     * ever recognised a press within a few pixels of the point the picture was cut at: a press on
     * the edge of the same button was allowed, and so was a step whose crop had the button off
     * centre. That is the whole hole the guard was meant to close.
     */
    fun check(
        context: Context,
        screen: Bitmap?,
        x: Float,
        y: Float,
        scale: Float
    ): TicketRule.Verdict {
        val held = pictures(context)
        // One exit, so no allowed verdict can leave without its clearance. The empty case used to
        // return straight from here: decide() allows it - refusing everything would take the app
        // away from him - but the clearance was never written, so the tap refused the press anyway
        // and an unseeded guard stopped the bot dead. Both halves have to hold at once: a refused
        // verdict means no gesture, and an empty guard allows one.
        val verdict = if (held.isEmpty()) {
            TicketRule.decide(held, TicketRule.Look.NOT_SEEN)
        } else {
            // The element slots are read whether or not the exception is on, so the day it is
            // turned on there is already a reading behind it rather than a new code path nobody
            // has seen.
            TicketRule.decide(held, look(context, screen, x, y, scale), ElementSlots.read(context, screen))
        }
        if (verdict.refused) {
            // Which of the two thresholds said no, and at which size: a false refusal from the
            // loose pass and a real one look identical in the log without this.
            SafetyLog.write(context, "ticket guard refused: ${lastRefusalDetail()}")
        } else {
            TapGate.guardCleared(x, y)
        }
        return verdict
    }

    /**
     * Whether the press is on the button, or null when the screen could not be read at all.
     *
     * The test is the button's own box, not a circle around a point. The first version measured the
     * distance from the press to the middle of the matched picture, and the picture was a 220 pixel
     * window with the button low in it - so its middle sat in the element row above, and a press on
     * an element came out as a press on the button. The picture is a tight crop of the button now,
     * and the press is judged against the box the button was actually found in.
     *
     * Everything here is in the capture's own pixels: [x] and [y] are the screen's, and [scale] is
     * what the capture shrank the screen by, so the press is divided by it to land in the same space
     * the match is reported in.
     */
    fun look(context: Context, screen: Bitmap?, x: Float, y: Float, scale: Float): TicketRule.Look {
        if (screen == null || screen.width < 16 || screen.height < 16) return TicketRule.Look.NOT_SEEN
        refusal = ""
        val s = if (scale > 0f) scale else 1f
        val px = x / s
        val py = y / s
        val pad = PAD_PX / s
        for (picture in bitmaps(context)) {
            // Two looks, both of them refusing. The strict one is the button as it was when the
            // picture was taken. The loose one exists because of the count: the number drawn on
            // that button is the thing most likely to change, and a changed number only weakens the
            // match - which would read as "not the button" and allow the tap. So a picture that
            // looks like the button without being identical, under the press, is refused too. A
            // false refusal costs him one tap he can do himself; the other direction costs a
            // gold ticket.
            var how = "strict"
            var match = try {
                TemplateMatcher.findTolerant(screen, picture, MATCH)
            } catch (e: Throwable) {
                null
            }
            if (match == null) {
                how = "loose"
                match = try {
                    TemplateMatcher.findTolerant(screen, picture, LOOSE)
                } catch (e: Throwable) {
                    null
                }
            }
            if (match == null) continue
            val insideX = px >= match.x - pad && px <= match.x + match.width + pad
            val insideY = py >= match.y - pad && py <= match.y + match.height + pad
            if (insideX && insideY) {
                refusal = "the button was found under the press ($how match, score " +
                    "${String.format(java.util.Locale.US, "%.2f", match.score)}, size ${match.templateScale})"
                return TicketRule.Look.BUTTON
            }
        }
        return TicketRule.Look.NOT_BUTTON
    }

    /** Why the last refusal happened, for the log: which pass, what score, at what size. */
    @Volatile
    private var refusal = ""

    private fun lastRefusalDetail(): String = refusal.ifBlank { "the screen could not be read at the press" }

    /** How far outside the button's box a press still counts as being on it, in screen pixels. */
    private const val PAD_PX = 10f

    /** The score a picture has to reach to count as the button. A false refusal is cheap. */
    private const val MATCH = 0.80

    /**
     * The score at which a picture counts as "this is the button, but something on it changed".
     *
     * The count is drawn on the button and changes; the shape of the button does not. Set low enough
     * to survive a redrawn number, high enough that ordinary screen furniture does not reach it.
     */
    private const val LOOSE = 0.62

    /** The button's pictures, decoded once per process, beside the prints used to hold and count them. */
    private val bitmapsCache = java.util.concurrent.ConcurrentHashMap<String, List<Bitmap>>()

    private fun bitmaps(context: Context): List<Bitmap> = bitmapsCache.getOrPut(key(context)) {
        val out = ArrayList<Bitmap>()
        for (path in read(context)) {
            val bitmap = try {
                BitmapFactory.decodeFile(path)
            } catch (e: Throwable) {
                null
            } ?: continue
            out.add(bitmap)
        }
        out
    }

    /**
     * The picture under the tap point, as a 64x64 grey copy, or null when there is none.
     *
     * Kept for the one thing it is still right for: a picture of a button is cut from a screenshot
     * with this same window at the point the bot presses, so a later press in the same place lines
     * up. It is not what decides a refusal any more - [look] does.
     */
    fun cropPrint(screen: Bitmap?, x: Float, y: Float, scale: Float): IntArray? {
        if (screen == null || screen.width < 16 || screen.height < 16) return null
        val s = if (scale > 0f) scale else 1f
        val half = (CROP_PX / 2f / s).toInt().coerceAtLeast(24)
        val size = half * 2
        val cx = x / s
        val cy = y / s
        val left = (cx - half).toInt().coerceIn(0, (screen.width - size).coerceAtLeast(0))
        val top = (cy - half).toInt().coerceIn(0, (screen.height - size).coerceAtLeast(0))
        val width = size.coerceAtMost(screen.width)
        val height = size.coerceAtMost(screen.height)
        if (width < 16 || height < 16) return null
        return try {
            StepLibrary.printOf(Bitmap.createBitmap(screen, left, top, width, height))?.grey
        } catch (e: Exception) {
            null
        }
    }

    /**
     * The pictures that ship with the app: the orange advanced-stage button, which spends a ticket.
     * Copied into the guard's own folder the first time the guard is asked, so a later picture he
     * adds sits beside them instead of replacing them.
     *
     * Every picture in that folder is refused on sight, so the folder holds ticket buttons and
     * nothing else. The four element-slot pictures used to sit here too and would have been copied
     * into the refuse list with them; they are in assets/elements now, which this never reads. A
     * slot picture that ever matched would have refused a tap the bot is allowed to make, with the
     * message for a ticket button.
     */
    private fun seed(context: Context) {
        val assets = try {
            context.assets.list("ticketguard") ?: return
        } catch (e: Exception) {
            return
        }
        val stored = read(context).toMutableList()
        for (name in assets.sorted()) {
            if (!name.endsWith(".png")) continue
            val target = File(imagesDir(context), name)
            try {
                val bytes = context.assets.open("ticketguard/$name").use { it.readBytes() }
                // Replaced when it differs, not only when it is missing: a picture that ships
                // corrected has to reach the phone the guard is already running on.
                if (!target.isFile || !target.readBytes().contentEquals(bytes)) {
                    target.outputStream().use { output -> output.write(bytes) }
                }
                if (target.isFile && StepLibrary.print(target.absolutePath) != null &&
                    stored.none { it == target.absolutePath }
                ) {
                    stored.add(target.absolutePath)
                }
            } catch (e: Exception) {
                SafetyLog.write(context, "ticket guard seed failed for $name: ${e.message}")
            }
        }
        if (stored.isNotEmpty()) write(context, stored, "seed")
        cache.remove(key(context))
        bitmapsCache.remove(key(context))
    }

    private fun read(context: Context): MutableList<String> {
        val f = file(context)
        if (!f.isFile) return ArrayList()
        return try {
            val array = JSONObject(f.readText()).optJSONArray("pictures") ?: return ArrayList()
            val out = ArrayList<String>(array.length())
            for (i in 0 until array.length()) {
                val path = array.optString(i)
                if (path.isNotBlank() && File(path).isFile) out.add(path)
            }
            out
        } catch (e: Exception) {
            ArrayList()
        }
    }

    private fun write(context: Context, pictures: List<String>, name: String) {
        val array = JSONArray()
        pictures.forEach { array.put(it) }
        file(context).writeJsonAtomic(
            JSONObject()
                .put("version", 1)
                .put("note", name)
                .put("pictures", array)
                .toString(2)
        )
    }
}
