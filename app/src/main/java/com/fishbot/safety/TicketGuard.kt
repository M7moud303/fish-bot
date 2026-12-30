package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.os.Build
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

    /**
     * How old a frame may be at the press and still be judged as the screen under his finger.
     *
     * Generous on purpose: this is not a frame-rate test, it is the line past which a picture says
     * nothing about the moment of the press. A phone that answers in a second is still believed.
     */
    const val STALE_FRAME_MS = 1500L

    /** How many pictures the guard holds. Zero means it cannot judge anything yet. */
    fun count(context: Context): Int = pictures(context).size

    /**
     * The pictures the guard compares against, as the 32x32 grey copies the comparison uses. They
     * are read once per process from the images the guard owns.
     */
    fun pictures(context: Context): List<IntArray> = cache.getOrPut(key(context)) {
        // Seed on a first run only. A file that will not parse is not quietly replaced here: writing
        // over it would hide the fault, and the guard would go on holding whatever the seed found
        // instead of the pictures he had.
        val read = read(context)
        val stored = read.paths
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
    fun add(
        context: Context,
        name: String,
        picture: File,
        /**
         * What this picture is. One guard holds them all, and the sentence he reads depends on which
         * one refused: a ticket button means "wait for the tickets", a purchase confirm means "close it
         * yourself". Every entry was written without one, so every refusal said the ticket thing.
         */
        kind: String = TapGate.TICKET
    ): Boolean = addOrRekind(context, name, picture, kind) != Add.FAILED

    /** What [addOrRekind] did, so the page can say which of the two happened. */
    enum class Add { ADDED, REKINDED, FAILED }

    /**
     * Marks a picture, or changes what an already-marked one is.
     *
     * The entry's id is the picture's own print, so one step image is always one entry. Pressing
     * «علّمها زرار شراء» on a picture already marked as a ticket therefore found the entry present,
     * changed nothing and returned true - the card said it took, and the next refusal still used the
     * old sentence. Changing what a picture is now rewrites its kind, and says so.
     */
    fun addOrRekind(
        context: Context,
        name: String,
        picture: File,
        kind: String = TapGate.TICKET
    ): Add {
        try {
            if (!picture.isFile) return Add.FAILED
            val print = StepLibrary.print(picture.absolutePath) ?: return Add.FAILED
            if (print.hash == 0L) return Add.FAILED
            val id = "ticket-" + java.lang.Long.toHexString(print.hash)
            val target = File(imagesDir(context), "$id.png")
            if (!target.isFile) picture.copyTo(target, overwrite = false)
            val read = read(context)
            // Appending to a file that will not parse would replace it with only the new picture,
            // losing whatever it held. A broken guard needs a person, not a quiet overwrite.
            if (read.store == TicketRule.Store.UNREADABLE) {
                SafetyLog.write(context, "ticket guard add refused: the guard's file will not parse")
                return Add.FAILED
            }
            val entries = read.paths.toMutableList()
            val kinds = read.kinds.toMutableMap()
            val done = when {
                entries.none { it == target.absolutePath } -> {
                    entries.add(target.absolutePath)
                    kinds[target.absolutePath] = kind
                    write(context, entries, name, kinds)
                    Add.ADDED
                }
                // Compared against what the entry reads as, not against the raw map: a guard
                // written before kinds has no kinds object at all, so the raw map answers null for
                // every picture on his phone and every first mark would report a change that did
                // not happen. kindOf is the same reading the refusal uses, and it defaults to TICKET.
                kindOf(context, target.absolutePath) != kind -> {
                    kinds[target.absolutePath] = kind
                    write(context, entries, name, kinds)
                    Add.REKINDED
                }
                // Already held as this: nothing changed, and nothing is wrong.
                else -> Add.ADDED
            }
            cache.remove(key(context))
            bitmapsCache.remove(key(context))
            return done
        } catch (e: Exception) {
            SafetyLog.write(context, "ticket guard add failed: ${e.message}")
            return Add.FAILED
        }
    }

    /** The pictures the guard holds now, as files, in the order its own file lists them. */
    fun marked(context: Context): List<File> =
        read(context).paths.map { File(it) }.filter { it.isFile }

    /**
     * Takes one picture back out.
     *
     * Adding was one-way, and that is a trap: one wrong press on a normal button made the guard
     * refuse every press on that button from then on, with no way back short of clearing the app's
     * data. Removing the last picture is refused - a guard with nothing to judge by is not the same
     * thing as no guard, and the shipped picture is what makes a first run safe.
     */
    fun remove(context: Context, picture: File): Boolean {
        return try {
            val read = read(context)
            if (read.store == TicketRule.Store.UNREADABLE) {
                SafetyLog.write(context, "ticket guard remove refused: the guard's file will not parse")
                return false
            }
            val keep = read.paths.filter { it != picture.absolutePath }
            if (keep.size == read.paths.size) return false
            if (keep.isEmpty()) {
                SafetyLog.write(context, "ticket guard remove refused: it would leave nothing to judge by")
                return false
            }
            write(context, keep, "removed ${picture.name}")
            picture.delete()
            cache.remove(key(context))
            bitmapsCache.remove(key(context))
            true
        } catch (e: Exception) {
            SafetyLog.write(context, "ticket guard remove failed: ${e.message}")
            false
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
        scale: Float,
        /** The vertical factor, when the capture did not shrink both axes by the same amount. */
        scaleY: Float = scale,
        /**
         * How old the frame was when the press arrived, in milliseconds.
         *
         * The guard used to judge a picture without asking when it was taken, so a frame from a
         * second ago read exactly like the frame under his finger: "the button is not there" when
         * the truth was "the button was not there a second ago". Zero means the caller does not
         * know, which is the old behaviour and never a refusal of its own.
         */
        frameAgeMs: Long = 0L
    ): TicketRule.Verdict {
        // What the guard's own file says, before the screen is looked at at all. It used to be a
        // list: empty meant both "nothing was ever seeded" and "the file will not parse", and empty
        // is the one case that allows a press - so deleting or corrupting ticketguard.json switched
        // the guard off. Those are separate facts now, and only a first run is allowed through.
        var read = read(context)
        // Seeded here, where the press arrives, and the store is read again afterwards. Two states reach
        // this line: a first run, which used to be seeded inside pictures() and would now never be seeded
        // at all; and a seed that stored nothing, which leaves no file and answers GONE for the life of
        // the install. decide() refuses GONE before it looks at anything, so a retry that succeeded under
        // the old value would leave every press refused over a guard that has its pictures again.
        // And once per installed build, not once per install. The store is READY after his first
        // press and seed() is only reached from here, so the shipped pictures - the whole of the guard
        // before he marks anything himself - were frozen at whatever shipped the day he first pressed.
        val appVersion = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode
            else @Suppress("DEPRECATION") info.versionCode.toLong()
        }.getOrDefault(0L)
        if (read.store == TicketRule.Store.NEVER_SEEDED ||
            (read.store == TicketRule.Store.GONE && !file(context).isFile) ||
            // READY only: an unreadable file has no paths to carry forward, and seeding over it would
            // drop every picture he marked himself. A broken guard keeps refusing; it is not rebuilt.
            (read.store == TicketRule.Store.READY && appVersion != 0L && read.seededFor != appVersion)
        ) {
            seed(context, seededFor = appVersion)
            read = read(context)
        }
        val held = when (read.store) {
            TicketRule.Store.READY, TicketRule.Store.NEVER_SEEDED -> pictures(context)
            else -> emptyList()
        }
        // One exit, so no allowed verdict can leave without its clearance. The empty case used to
        // return straight from here: decide() allows it - refusing everything would take the app
        // away from him - but the clearance was never written, so the tap refused the press anyway
        // and an unseeded guard stopped the bot dead. Both halves have to hold at once: a refused
        // verdict means no gesture, and an empty first-run guard allows one.
        val verdict = if (held.isEmpty()) {
            refusal = when (read.store) {
                TicketRule.Store.UNREADABLE -> "the guard's file will not parse"
                TicketRule.Store.GONE -> "the guard's pictures are not on the device"
                TicketRule.Store.READY -> "the pictures are on disk and none of them could be read"
                TicketRule.Store.NEVER_SEEDED -> "nothing has been seeded yet"
            }
            TicketRule.decide(held, TicketRule.Look.NOT_SEEN, store = read.store)
        } else {
            // One question, one answer: is the ticket button under the finger. There is no second
            // path here any more - the exception this guard used to offer needed a switch nothing in
            // the app wrote and a slot reading that always answered "unknown", so the only thing it
            // could ever do was refuse. The refusal is the policy, and it is written in one place.
            TicketRule.decide(
                held,
                look(context, screen, x, y, scale, scaleY, frameAgeMs = frameAgeMs),
                store = read.store
            )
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
    fun look(
        context: Context,
        screen: Bitmap?,
        x: Float,
        y: Float,
        scale: Float,
        /** The vertical factor: the capture's width is rounded down to 16 and its height is not. */
        scaleY: Float = scale,
        /**
         * The matcher, as a parameter so a test can make it fault.
         *
         * A guard that fails closed cannot be tested by a matcher that never fails. This default is
         * the real matcher and every caller gets it; the one test that needs a fault passes its own.
         */
        match: (Bitmap, Bitmap, Double) -> Match? = { s, p, t -> TemplateMatcher.findTolerant(s, p, t) },
        /** How old the frame was at the press. See [check]; zero is "not known". */
        frameAgeMs: Long = 0L
    ): TicketRule.Look {
        // Cleared first: every early return below is a refusal, and a refusal must never be
        // described with the previous press's reason.
        refusal = ""
        // And the same for the picture: this was written only on a match and never cleared, so a
        // refusal with no picture under the press - an unreadable screen, a missing file - inherited
        // the kind of the last picture that ever matched, possibly from an earlier run, and told him
        // to close a button that was not on the screen. Empty means "there was no picture".
        lastMatchedPath = ""
        if (screen == null || screen.width < 16 || screen.height < 16) return TicketRule.Look.NOT_SEEN
        // A recycled capture still reports its width and height and throws on every read of its
        // pixels. Asking whether it can be read at all is the difference between "the button is not
        // there" and "I cannot see", and only the second one refuses.
        if (screen.isRecycled) {
            refusal = "the screen at the press had already been released"
            return TicketRule.Look.NOT_SEEN
        }
        // A picture that cannot be decoded is a guard that cannot see, not a picture that is
        // absent. Skipping it left the guard looking at fewer pictures - or none - and allowing.
        val decoded = bitmaps(context)
        if (decoded == null) {
            refusal = "a ticket picture could not be decoded, so the guard cannot see"
            return TicketRule.Look.NOT_SEEN
        }
        var blind = false
        // The best score any held picture reached anywhere in the window, and which one, so a miss can
        // say what it nearly was. A refusal already carries its score; a miss carried nothing, and a
        // guard that misses its own picture and a guard that was never looking at the right window look
        // identical in the log without this number.
        var bestScore = 0.0
        var bestPath = ""
        // Which held picture is under the press: the kind he marked it with is what the sentence he
        // reads has to name, and bitmaps() is decoded in the same order as read().paths.
        val paths = read(context).paths
        var matchedPath = ""
        val s = if (scale > 0f) scale else 1f
        val sy = if (scaleY > 0f) scaleY else s
        val px = x / s
        val py = y / sy
        val pad = PAD_PX / s
        // The press is judged in the window it is in, not on the whole screen. Matching each picture
        // against the full capture asked the wrong question: any placement anywhere could win the
        // match, and the press only had to fall inside that placement to be refused - so a cream
        // panel edge, banner text, sand and a roof, none of them the button, refused his presses on
        // scenery. The window is the same CROP_PX square cropPrint cuts, centred on the press and
        // clamped to the screen, so the picture is compared on far more cells at its true size and a
        // placement elsewhere on the screen cannot win at all.
        // Wide enough for the widest picture it holds, not only for CROP_PX. A picture he marks
        // himself is a taught crop - 17 cells, 114 capture px - and CROP_PX/2/s came to 55, so the
        // window was 110 and the picture was four pixels wider than the frame it was searched in:
        // findAt refuses a template as wide as the screen, so every picture he marked was invisible
        // to the guard while the shipped one, cut at screen resolution, was the only one it could see.
        val widest = decoded.maxOfOrNull { it.width } ?: 0
        val forPicture = (widest / 2) + pad.toInt() + 1
        val half = maxOf((CROP_PX / 2f / s).toInt().coerceAtLeast(24), forPicture)
        val windowSize = half * 2
        val left = (px - half).toInt().coerceIn(0, (screen.width - windowSize).coerceAtLeast(0))
        val top = (py - half).toInt().coerceIn(0, (screen.height - windowSize).coerceAtLeast(0))
        val windowW = windowSize.coerceAtMost(screen.width)
        val windowH = windowSize.coerceAtMost(screen.height)
        if (windowW < 16 || windowH < 16) {
            refusal = "the screen around the press was too small to judge"
            return TicketRule.Look.NOT_SEEN
        }
        val window = try {
            Bitmap.createBitmap(screen, left, top, windowW, windowH)
        } catch (e: Throwable) {
            // Not "no button": the screen could not be cut, which is a guard that cannot see.
            refusal = "the screen around the press could not be cut out"
            return TicketRule.Look.NOT_SEEN
        }
        for ((index, picture) in decoded.withIndex()) {
            // Two looks, both of them refusing. The strict one is the button as it was when the
            // picture was taken. The loose one exists because of the count: the number drawn on
            // that button is the thing most likely to change, and a changed number only weakens the
            // match - which would read as "not the button" and allow the tap. So a picture that
            // looks like the button without being identical, under the press, is refused too. A
            // false refusal costs him one tap he can do himself; the other direction costs a
            // gold ticket.
            var how = "strict"
            var found = try {
                match(window, picture, MATCH)
            } catch (e: Throwable) {
                // A throw is not "not the button". It is "this picture could not be judged", and a
                // guard that cannot judge a picture refuses the press rather than allowing it.
                blind = true
                null
            }
            if (found == null) {
                how = "loose"
                found = try {
                    match(window, picture, LOOSE)
                } catch (e: Throwable) {
                    blind = true
                    null
                }
            }
            if (found == null) continue
            if (found.score > bestScore) {
                bestScore = found.score
                bestPath = paths.getOrElse(index) { "" }
            }
            // The window's origin is not the screen's: the box goes back into the capture's own
            // pixels before it is compared with the press, and the colour is read out of the window
            // it was actually found in.
            val inWindow = found
            val boxX = inWindow.x + left
            val boxY = inWindow.y + top
            val insideX = px >= boxX - pad && px <= boxX + inWindow.width + pad
            val insideY = py >= boxY - pad && py <= boxY + inWindow.height + pad
            if (insideX && insideY) {
                // Brightness found the picture under the press. Colour decides whether it is the same
                // button: a different hue of the same shape is not, and refusing it cost him a tap
                // every time. Where the colour cannot be read, the refusal stands - a false refusal
                // costs one tap, a false pass presses a button he never marked.
                val distance = TemplateMatcher.colourDistance(window, picture, inWindow)
                if (!TicketRule.sameColour(distance)) {
                    refusal = "a picture matched under the press in another colour " +
                        "(distance ${String.format(java.util.Locale.US, "%.1f", distance)})"
                    // Said, not only logged: this is the refusal he will meet most often, and one he
                    // cannot explain reads as the app being broken. It ignores the chatter switch.
                    com.fishbot.ui.Say.refuse(context, TicketRule.REFUSAL_COLOUR)
                    continue
                }
                matchedPath = paths.getOrElse(index) { "" }
                lastMatchedPath = matchedPath
                refusal = "the button was found under the press ($how match, score " +
                    "${String.format(java.util.Locale.US, "%.2f", inWindow.score)}, size ${inWindow.templateScale}, " +
                    "colour distance ${String.format(java.util.Locale.US, "%.1f", distance)})"
                return TicketRule.Look.BUTTON
            }
        }
        if (blind) {
            refusal = "the guard could not judge every picture under the press"
            return TicketRule.Look.NOT_SEEN
        }
        // A frame older than this is not evidence either way, and it only decides the one case that
        // reaches here: the pictures were looked for and none was under the press. A picture that WAS
        // found returns above, before this line, and refuses on its own reason - so this names the age
        // on a miss, it does not change the decision, and a stale frame still refuses when the button
        // is visible and still lets the press through when it is not.
        if (frameAgeMs > STALE_FRAME_MS) {
            refusal = "the frame at the press was ${frameAgeMs}ms old, so nothing under it can be " +
                "read as absent (a frame this old is not evidence either way)"
            return TicketRule.Look.NOT_SEEN
        }
        // Only when nothing else already said why: a picture that matched in another colour sets its own
        // message above, and overwriting it here would replace the one refusal he will meet most often.
        if (refusal.isBlank()) refusal = if (bestScore > 0.0) {
            "no picture was under the press; the best was " +
                String.format(java.util.Locale.US, "%.2f", bestScore) +
                " at ${java.io.File(bestPath).name.ifBlank { "?" }} (needs " +
                String.format(java.util.Locale.US, "%.2f", MATCH) + ")"
        } else {
            "no held picture reached a score in the window at the press"
        }
        return TicketRule.Look.NOT_BUTTON
    }

    /** Why the last refusal happened, for the log: which pass, what score, at what size. */
    @Volatile
    private var refusal = ""

    /** The picture that was under the press, so a refusal can name the kind he marked it with. */
    @Volatile
    private var lastMatchedPath = ""

    /**
     * What the last refusal was about, as the entry was marked.
     *
     * Empty when the refusal was not a picture under the press - an unreadable screen, a file that will
     * not parse - because those have their own reason and no mark to blame.
     */
    fun lastRefusedKind(context: Context): String =
        lastMatchedPath.takeIf { it.isNotBlank() }?.let { kindOf(context, it) } ?: ""

    private fun lastRefusalDetail(): String = refusal.ifBlank { "the screen could not be read at the press" }

    /**
     * What the last look at the screen concluded, for a caller that has to explain a miss.
     *
     * A refusal has always carried its detail into the log; an allowed press had nothing to say, and a
     * press the guard did not refuse because it never saw its own picture read exactly like a press it
     * examined and cleared. This is that number.
     */
    fun lastLookDetail(): String = refusal.ifBlank { "" }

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

    /**
     * The pictures decoded, or null when one of them could not be decoded.
     *
     * Null is the whole point. A picture that failed to decode used to be skipped and the short list
     * cached for the life of the process, so the guard went on believing it held pictures while it
     * was looking at fewer than it held - and allowed every press it could not judge. A failed
     * decode is not cached, so the next press tries again.
     */
    private fun bitmaps(context: Context): List<Bitmap>? {
        bitmapsCache[key(context)]?.let { return it }
        val out = ArrayList<Bitmap>()
        for (path in read(context).paths) {
            val bitmap = try {
                BitmapFactory.decodeFile(path)
            } catch (e: Throwable) {
                null
            } ?: return null
            out.add(bitmap)
        }
        bitmapsCache[key(context)] = out
        return out
    }

    /**
     * The picture under the tap point, as a 64x64 grey copy, or null when there is none.
     *
     * Kept for the one thing it is still right for: a picture of a button is cut from a screenshot
     * with this same window at the point the bot presses, so a later press in the same place lines
     * up. It is not what decides a refusal any more - [look] does.
     */
    fun cropPrint(
        screen: Bitmap?,
        x: Float,
        y: Float,
        scale: Float,
        scaleY: Float = scale
    ): IntArray? {
        if (screen == null || screen.width < 16 || screen.height < 16) return null
        val s = if (scale > 0f) scale else 1f
        val sy = if (scaleY > 0f) scaleY else s
        val half = (CROP_PX / 2f / s).toInt().coerceAtLeast(24)
        val size = half * 2
        val cx = x / s
        val cy = y / sy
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
     * into the refuse list with them; a slot picture that ever matched would have refused a tap the
     * bot is allowed to make, with the message for a ticket button. They were moved out to
     * assets/elements when the slot reading was deleted, nothing has opened them since, and they are
     * gone from the assets now - so this folder is ticket buttons only, which is what the guard says.
     */
    private fun seed(context: Context, seededFor: Long = 0L) {
        val assets = try {
            context.assets.list("ticketguard") ?: return
        } catch (e: Exception) {
            return
        }
        val stored = read(context).paths.toMutableList()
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
        if (stored.isNotEmpty()) {
            write(context, stored, "seed", seededFor = seededFor)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_SEED_EMPTY, false).apply()
        } else {
            // A seed that stored nothing leaves no file behind, so read() answered NEVER_SEEDED on every
            // press for the life of the install - and NEVER_SEEDED is the one state the rule allows a
            // press on, so the guard was open every time with nothing on the screen saying so. Remembered
            // once: an install that really is new still gets its one allowed press, and a guard that
            // failed to feed itself refuses the way a guard whose pictures are gone does.
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_SEED_EMPTY, true).apply()
            SafetyLog.write(
                context,
                "ticket guard seed stored no picture — the guard has nothing to judge by"
            )
        }
        cache.remove(key(context))
        bitmapsCache.remove(key(context))
    }

    /** Where the seed's own outcome is remembered, beside nothing else the guard keeps. */
    private const val PREFS = "fishbot"

    /** True once a seed ran and stored no picture: the difference between a new install and a dead guard. */
    private const val KEY_SEED_EMPTY = "ticket_seed_empty"

    /** What the guard's file says, and the pictures it names that are really on disk. */
    private data class Read(
        val store: TicketRule.Store,
        val paths: List<String>,
        val kinds: Map<String, String> = emptyMap(),
        /**
         * Which installed build the shipped pictures were copied for.
         *
         * Zero on every file written before this existed, and on a first run. The pictures in assets
         * reach a phone once and never again without it: seed() is only reached from the first-run
         * branch, so a build that adds a picture, or ships a corrected one, changed nothing on a phone
         * that had pressed once - and the only guard the app applies before he marks anything is that
         * shipped picture.
         */
        val seededFor: Long = 0L
    )

    /**
     * The guard's own file, read as a state rather than as a list of paths.
     *
     * It used to answer an empty list for "no file yet", for "the file will not parse", for "the
     * list is empty" and for "the pictures it names are gone" - four different facts, one value, and
     * that value is the one the decision allows a press on. A file that exists and will not parse is
     * a broken guard now, and a broken guard refuses.
     */
    private fun read(context: Context): Read {
        val f = file(context)
        if (!f.isFile) {
            // A seed that ran and stored nothing is not a first run: the pictures are not coming by
            // waiting, so the guard refuses instead of opening every press for the life of the install.
            val seedEmpty = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_SEED_EMPTY, false)
            return Read(
                if (seedEmpty) TicketRule.Store.GONE else TicketRule.Store.NEVER_SEEDED,
                emptyList()
            )
        }
        // Parsed once, and both halves come out of that one parse. The file used to be read and parsed
        // twice - once for the pictures and once for the kinds - and this runs on every press: twice from
        // check and twice from look. The two reads are also two versions of the file if he marks a
        // picture while a press is being judged, and then the pictures and the kinds are a pair that never
        // existed on disk - a path with no kind of its own, or a kind for a path the list no longer holds,
        // which is a refusal that names the wrong button to close.
        val json = try {
            JSONObject(f.readText())
        } catch (e: Throwable) {
            null
        } ?: return Read(TicketRule.Store.UNREADABLE, emptyList())
        val array = json.optJSONArray("pictures")
            ?: return Read(TicketRule.Store.UNREADABLE, emptyList())
        // A file that lists nothing was written by something, so this is not a first run: it is a
        // guard with nothing to judge by.
        if (array.length() == 0) return Read(TicketRule.Store.UNREADABLE, emptyList())
        val kinds = LinkedHashMap<String, String>()
        json.optJSONObject("kinds")?.let { k ->
            for (name in k.keys()) kinds[name] = k.optString(name, TapGate.TICKET)
        }
        val seededFor = json.optLong("seededFor", 0L)
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val path = array.optString(i)
            if (path.isNotBlank() && File(path).isFile) out.add(path)
        }
        return if (out.isEmpty()) Read(TicketRule.Store.GONE, emptyList(), emptyMap(), seededFor)
        else Read(TicketRule.Store.READY, out, kinds, seededFor)
    }

    private fun write(
        context: Context,
        pictures: List<String>,
        name: String,
        /**
         * What each picture is. Null keeps whatever the file already says.
         *
         * Defaulting to an empty map wrote every entry as `ticket`, so a write that was not about the
         * kinds rewrote them all: a purchase button he marked read «معلّمة زرار ممنوع» after the next
         * build seeded again, and removing one picture turned every other one into a ticket. The list
         * was carried forward by every caller and the kinds were not.
         */
        kinds: Map<String, String>? = null,
        /** -1 keeps whatever the file already says: every write but the seed is about the list. */
        seededFor: Long = -1L
    ) {
        val seeded = if (seededFor >= 0L) seededFor else read(context).seededFor
        val kept = kinds ?: read(context).kinds
        val array = JSONArray()
        pictures.forEach { array.put(it) }
        val kindJson = JSONObject()
        pictures.forEach { kindJson.put(it, kept[it] ?: TapGate.TICKET) }
        file(context).writeJsonAtomic(
            JSONObject()
                .put("version", 1)
                .put("seededFor", seeded)
                .put("note", name)
                .put("pictures", array)
                .put("kinds", kindJson)
                .toString(2)
        )
    }

    /**
     * What the picture at [path] is, as it was marked.
     *
     * A guard written before kinds existed has no map, and every entry in it was a ticket button, so
     * the default is the ticket kind and not an empty string.
     */
    fun kindOf(context: Context, path: String): String =
        read(context).kinds[path] ?: TapGate.TICKET

    /**
     * What [picture] is held as, or null when the guard does not hold it at all.
     *
     * [kindOf] answers for a path the guard knows, and defaults to the ticket kind - which is right
     * for reading a stored entry and wrong for asking whether one exists: a picture he has never
     * marked would answer «ticket» and the page would show a protected step that protects nothing.
     * So the presence question is asked with the same id [addOrRekind] writes, and the answer is null
     * until there is something to answer about.
     */
    fun heldKind(context: Context, picture: File): String? =
        held(context, picture)?.let { kindOf(context, it.absolutePath) }

    /**
     * The guard's own file for [picture], or null when it does not hold it.
     *
     * The entry is a copy the guard made, under the picture's print, so it is not the step's file:
     * removing the step's crop from the guard found no such entry and quietly did nothing, which
     * read as «مش قدرت أشيلها» on a mark he could see. Everything that adds, reads or removes a mark
     * goes through this one answer.
     */
    fun held(context: Context, picture: File): File? {
        if (!picture.isFile) return null
        return try {
            val print = StepLibrary.print(picture.absolutePath) ?: return null
            if (print.hash == 0L) return null
            val id = "ticket-" + java.lang.Long.toHexString(print.hash)
            val target = File(imagesDir(context), "$id.png")
            val read = read(context)
            // A guard whose file will not parse holds nothing that can be read, and saying
            // «مش معلّمة» about a broken guard would be a promise this cannot keep.
            if (read.store == TicketRule.Store.UNREADABLE) return null
            if (read.paths.none { it == target.absolutePath }) return null
            target.takeIf { it.isFile }
        } catch (e: Exception) {
            SafetyLog.write(context, "ticket guard held check failed: ${e.message}")
            null
        }
    }
}
