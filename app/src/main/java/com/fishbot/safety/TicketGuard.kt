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
            return true
        } catch (e: Exception) {
            SafetyLog.write(context, "ticket guard add failed: ${e.message}")
            return false
        }
    }

    /**
     * Looks at the screen under one tap and says whether the touch may leave.
     *
     * [x] and [y] are in the screen's own pixels; [scale] is what the capture shrank the screen by,
     * so the crop lands on the same place the touch would.
     */
    fun check(
        context: Context,
        screen: Bitmap?,
        x: Float,
        y: Float,
        scale: Float
    ): TicketRule.Verdict {
        val held = pictures(context)
        if (held.isEmpty()) return TicketRule.decide(held, null)
        val tap = cropPrint(screen, x, y, scale)
        // The element slots are read whether or not the exception is on, so the day it is turned on
        // there is already a reading behind it rather than a new code path nobody has seen.
        return TicketRule.decide(held, tap, ElementSlots.read(context, screen))
    }

    /** The picture under the tap point, as the guard compares it, or null when there is none. */
    fun cropPrint(screen: Bitmap?, x: Float, y: Float, scale: Float): IntArray? {
        if (screen == null || screen.width < 16 || screen.height < 16) return null
        val s = if (scale > 0f) scale else 1f
        val half = (CROP_PX / 2f / s).toInt().coerceAtLeast(24)
        val cx = x / s
        val cy = y / s
        val left = (cx - half).toInt().coerceIn(0, (screen.width - 1).coerceAtLeast(0))
        val top = (cy - half).toInt().coerceIn(0, (screen.height - 1).coerceAtLeast(0))
        val width = (half * 2).coerceAtMost(screen.width - left)
        val height = (half * 2).coerceAtMost(screen.height - top)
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
                if (!target.isFile) {
                    context.assets.open("ticketguard/$name").use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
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
