package com.fishbot.record

import android.graphics.Bitmap
import com.fishbot.capture.RedDot
import com.fishbot.store.HubBlock
import com.fishbot.store.HubRect
import com.fishbot.ui.Counts

/**
 * One pass over the hub window: what rows are on it, and which of them the app has never played.
 *
 * This is a discovery pass, not a run. It presses one thing in the whole pass - a hub tab band, after that band's
 * own saturation has been read - and it writes nothing to a taught row: no step, no picture, no bench, no
 * play count, no mark. Its only output is a count, a picture of each row it could not recognise, and a line for
 * the page that already shows him what the bot met and did not know.
 *
 * The two facts it must never invent are the ones the rest of the app spends its care on: what a row *is*, and
 * where it sits. A row it cannot name is reported as unnamed. A row whose column is not on the screen, or whose
 * boundaries are not a list, is not read at all - a count taken from a scrolling list is worse than no count.
 *
 * Geometry is in capture pixels at [CAPTURE_WIDTH] x [CAPTURE_HEIGHT], which is the size the game track measured
 * on his own frames. A frame of another size is scaled on the way in, never assumed.
 */
object HubSweep {

    const val CAPTURE_WIDTH = 1200
    const val CAPTURE_HEIGHT = 540

    /** The four category bands at the top of the hub, left to right, in capture pixels. */
    val TABS = listOf(440 to 520, 552 to 632, 665 to 745, 777 to 857)

    /** The band's own vertical extent: the row the tabs are drawn in. */
    const val BAND_TOP = 25
    const val BAND_BOTTOM = 65

    /** The one band whose mean saturation reaches this is the open category. */
    const val ACTIVE = 0.40

    /**
     * The column's interior, and the row pitch the list is drawn at.
     *
     * Fixed numbers, measured on his own frames, and nothing moves them: there used to be a columnFor()
     * here that scaled a taught block's column into this frame, and nothing called it - so the sweep read
     * as adaptive while the geometry used these two numbers whatever the block said. A game update that
     * moves the list needs a new measurement, not a parameter.
     */
    const val COL_LEFT = 240
    const val COL_RIGHT = 428
    const val COL_TOP = 113
    const val CLIP_BOTTOM = 505

    /*
     * No constants for the separator diamonds. Row boundaries are not read off the ornament strip: they
     * come from separators(), which reads the column's own row profile, and the pitch between rows is
     * PITCH - the strip runs where the row text is centred, so glyphs peak there as hard as a diamond
     * does. The two constants that used to sit here named a mechanism the code does not use, which is the
     * defect: a doc describing one is worse than no constant at all.
     */

    const val PITCH = 66
    const val PITCH_SLACK = 6

    /** The profile's own rows, and what makes a separator: pale, warm, flat, and below its pale neighbours. */
    /**
     * How much redder than green a row's interior has to be to be the selected maroon banner.
     *
     * Measured on his two hub frames: the selected rows read 84.5 and 95.4, every pale row 11.4 to 17.6.
     * One constant for both users - [hubSeen] over the column's interior, and [selectedRow] per row.
     */
    private const val SELECTED_RED = 60

    private const val COL_PROFILE_TOP = 60
    private const val COL_PROFILE_BOTTOM = 540
    private const val PROFILE_WIDTH = COL_RIGHT - COL_LEFT
    private const val WARM_MIN = 0.90
    private const val SPREAD_MAX = 20
    private const val DIP_MAX = -8.0
    private const val PALE_MEAN = 180.0

    /** The shortest gap the last row may have: it is the clipped one, and 57 and 56 px on his two frames. */
    private const val CLIP_SHORT_GAP = 50

    /** The thresholds this pass judges with: the app's own, not new ones. */
    const val STEP = MatchThreshold.STEP
    const val TIE = MatchThreshold.TIE
    const val AMBIGUITY = MatchThreshold.AMBIGUITY

    /**
     * Below this a row holds nothing of his at all: it is a row of some other event, and it is kept as a picture
     * rather than attached to anything. It is the floor, not a match: nothing at this score is ever named.
     */
    const val CENSUS = 0.45

    /** How far clear of the runner-up a winner has to be before the pass will call a row by its name. */
    const val MARGIN = 0.06

    /** Frames to let a tab press land before the next read: the list animates, and a frame mid-slide is not a list. */
    private const val SETTLE_FRAMES = 4

    // ---------------------------------------------------------------- reading a frame

    fun luma(colour: Int): Int {
        val r = (colour shr 16) and 0xFF
        val g = (colour shr 8) and 0xFF
        val b = colour and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    /** How far a mean colour is from grey: 0 for a grey, 1 for a pure hue. */
    private fun saturationOf(colour: IntArray): Double {
        val max = maxOf(colour[0], colour[1], colour[2])
        val min = minOf(colour[0], colour[1], colour[2])
        return if (max == 0) 0.0 else (max - min).toDouble() / max
    }

    /**
     * A frame's rows, read once each, so a rect is measured with one read per row and not one per sample.
     *
     * getPixel is a JNI call that locks the pixels to answer it, and both readers below asked it for every
     * sample: profile() alone was 480 rows x 84 samples = 40,320 calls for one separators() pass, and
     * hubSeen() was about 6,171 calls on every frame the runner handed it - it asks on each frame until a
     * sweep is armed or the hub is seen (FlowRunner:2051), so an empty run paid that five times a second on
     * the capture thread. ScreenDiff.sampleFrame reads three rows a band for exactly this reason; this is
     * the same shape, and the samples it returns are the same pixels in the same order.
     */
    private class Rows(val bitmap: Bitmap) {
        private var cachedY = -1
        private var row = IntArray(0)

        operator fun get(py: Int): IntArray {
            val width = bitmap.width
            if (row.size != width) {
                row = IntArray(width)
                cachedY = -1
            }
            if (py != cachedY) {
                bitmap.getPixels(row, 0, width, 0, py, width, 1)
                cachedY = py
            }
            return row
        }
    }

    /** The mean colour of a capture-pixel rect, as r, g, b. */
    fun meanColour(frame: Bitmap, left: Int, top: Int, right: Int, bottom: Int): IntArray =
        meanColourOf(Rows(frame), left, top, right, bottom)

    /** The same reading, over rows a caller has already opened - the shape the per-frame readers use. */
    private fun meanColourOf(rows: Rows, left: Int, top: Int, right: Int, bottom: Int): IntArray {
        val frame = rows.bitmap
        val sx = frame.width.toFloat() / CAPTURE_WIDTH
        val sy = frame.height.toFloat() / CAPTURE_HEIGHT
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0
        var y = top
        while (y < bottom) {
            val py = (y * sy).toInt().coerceIn(0, frame.height - 1)
            val line = rows[py]
            var x = left
            while (x < right) {
                val px = (x * sx).toInt().coerceIn(0, frame.width - 1)
                val c = line[px]
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
                n++
                x += 3
            }
            y += 3
        }
        return if (n == 0) intArrayOf(0, 0, 0) else intArrayOf((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    /** The band index that is open: exactly one band at or above [ACTIVE], or null when none or two are. */
    fun activeTab(frame: Bitmap): Int? {
        var found = -1
        var count = 0
        // One row buffer for the three bands: the bands are read one after another from the same frame.
        val rows = Rows(frame)
        for ((i, band) in TABS.withIndex()) {
            val c = meanColourOf(rows, band.first, BAND_TOP, band.second, BAND_BOTTOM)
            if (saturationOf(c) >= ACTIVE) {
                found = i
                count++
            }
        }
        return if (count == 1) found else null
    }

    /**
     * Whether this frame is the hub at all.
     *
     * Two things the window cannot be mistaken for: the fixed entry button at the bottom, which is blue, and a row
     * filled maroon, which is what a selected row looks like. A screen with neither is some other screen, and the
     * pass does not start on it.
     */
    fun hubSeen(frame: Bitmap): Boolean {
        // This is the call the runner makes on every frame until the sweep is armed, so it reads the
        // frame's rows once and asks the same buffer for every rect below.
        val rows = Rows(frame)
        val button = meanColourOf(rows, 635, 437, 795, 482)
        val blue = button[2] - button[0] > 25 && button[2] > 90
        if (!blue) return false
        var y = COL_TOP
        while (y + PITCH <= CLIP_BOTTOM) {
            val c = meanColourOf(rows, COL_LEFT + 10, y + 8, COL_RIGHT - 10, y + PITCH - 8)
            if (c[0] - c[1] > SELECTED_RED) return true
            y += PITCH
        }
        return false
    }

    /**
     * True when a row is the maroon selected banner rather than a pale row.
     *
     * The same test and the same constant [SELECTED_RED] that [hubSeen] uses over the column's interior,
     * applied to one row: on his two frames the selected rows read 84.5 and 95.4 while every pale row read
     * 11.4 to 17.6, so the margin is wide in both directions. The sweep cuts a picture of every row it
     * cannot name, and a picture of the banner matches only while that row is selected - so the row is
     * skipped rather than cut, which is one comparison and needs no new sentence on the page.
     */
    fun selectedRow(frame: Bitmap, row: HubRect): Boolean {
        val c = meanColour(frame, row.left + 10, row.top + 8, row.right - 10, row.bottom - 8)
        return c[0] - c[1] > SELECTED_RED
    }

    /**
     * The y of every separator in the column, in capture pixels.
     *
     * Read from the column's own row profile, not from a strip down its middle: that strip runs exactly where the
     * row text is centred, so glyphs peak in luma as hard as the separator diamond does. Measured on his two hub
     * frames, the strip found 31 and 32 peaks 2 to 14 px apart and the pitch filter refused the whole list.
     *
     * A separator is a pale warm band with almost no variation across it, sitting below the pale rows around it:
     * warm >= [WARM_MIN] and spread <= [SPREAD_MAX] and dip <= [DIP_MAX]. Each term alone fails - glyph rows reach
     * warm 0.79 and uniform dark rows reach warm 0.99 - which is why it is a conjunction.
     *
     * Known limit: these numbers were measured on his screenshots, not on live capture frames. If the live hub draws
     * the separator with different contrast, [DIP_MAX] is the number that moves, and it has the thinnest margin in the
     * whole rule (-8.4 against -8).
     */
    fun separators(frame: Bitmap): List<Int> {
        val rows = profile(frame)
        val pale = rows.map { it.mean > PALE_MEAN }
        val out = ArrayList<Int>()
        var run: Int? = null
        for (i in rows.indices) {
            val r = rows[i]
            val dip = dipOf(rows, pale, i)
            // And there has to be a pale row below it. Without this clause the panel's own bottom edge - where
            // the cream interior ends and the brown frame begins - passes the rule: it is pale, warm and flat,
            // and the dark edge under it drags its pale-neighbour median down. Measured on his frames that edge
            // sits at 505, which then becomes the last "separator", so the final gap is measured from it to the
            // clip edge - 57 on snow and 55 on dragon against a 50 minimum. Eight pixels of scroll makes it 49
            // and geometry refuses the whole column, so the pass read "not a list" on every scroll phase but
            // the one his screenshots happened to be in. The row two below a real separator reads 215 to 234;
            // the row two below 505 reads 109.
            val paleBelow = i + 2 < rows.size && rows[i + 2].mean > PALE_MEAN
            val separator = r.warm >= WARM_MIN && r.spread <= SPREAD_MAX && dip <= DIP_MAX && paleBelow
            if (separator) {
                if (run == null) run = i
            } else if (run != null) {
                out.add(run + (i - 1 - run) / 2)
                run = null
            }
        }
        if (run != null) out.add(run + (rows.size - 1 - run) / 2)
        return out
    }

    /** One capture row of the column's profile. */
    private class RowProfile(val warm: Double, val spread: Int, val mean: Double)

    private fun profile(frame: Bitmap): List<RowProfile> {
        val sx = frame.width.toFloat() / CAPTURE_WIDTH
        val sy = frame.height.toFloat() / CAPTURE_HEIGHT
        val rows = Rows(frame)
        val out = ArrayList<RowProfile>(COL_PROFILE_BOTTOM - COL_PROFILE_TOP)
        for (y in COL_PROFILE_TOP until COL_PROFILE_BOTTOM) {
            val py = (y * sy).toInt().coerceIn(0, frame.height - 1)
            val line = rows[py]
            var warm = 0
            var n = 0
            val lum = ArrayList<Int>(PROFILE_WIDTH / 2)
            var x = COL_LEFT + 10
            while (x < COL_RIGHT - 10) {
                val px = (x * sx).toInt().coerceIn(0, frame.width - 1)
                val c = line[px]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (r > 195 && g > 165 && b < 200 && r - b > 25) warm++
                lum.add((r * 299 + g * 587 + b * 114) / 1000)
                n++
                x += 2
            }
            val sorted = lum.sorted()
            val p10 = if (sorted.isEmpty()) 0 else sorted[(0.10 * sorted.size).toInt().coerceIn(0, sorted.size - 1)]
            val p90 = if (sorted.isEmpty()) 0 else sorted[(0.90 * sorted.size).toInt().coerceIn(0, sorted.size - 1)]
            out.add(RowProfile(if (n == 0) 0.0 else warm.toDouble() / n, p90 - p10, lum.average()))
        }
        return out
    }

    /**
     * The row's mean luma minus the median mean of the pale rows three to twelve pixels above and below it.
     *
     * Pale only, because beside the maroon banner the rows are dark and would drag the median down until every row
     * looked like a separator.
     */
    private fun dipOf(rows: List<RowProfile>, pale: List<Boolean>, i: Int): Double {
        val near = ArrayList<Double>()
        for (j in maxOf(0, i - 12)..minOf(rows.size - 1, i + 12)) {
            if (kotlin.math.abs(j - i) < 3) continue
            if (!pale[j]) continue
            near.add(rows[j].mean)
        }
        if (near.isEmpty()) return 0.0
        near.sort()
        val median = if (near.size % 2 == 1) near[near.size / 2]
        else (near[near.size / 2 - 1] + near[near.size / 2]) / 2.0
        return rows[i].mean - median
    }

    /** The rows the boundaries describe, with the half-drawn one at the bottom left out. */
    fun rowsFrom(boundaries: List<Int>): List<HubRect> {
        val out = ArrayList<HubRect>()
        for (i in 1 until boundaries.size) {
            val top = boundaries[i - 1]
            val bottom = boundaries[i]
            // At the clip, not only past it: 505 is exactly where the cream interior ends on his frames, and the row
            // that reaches it is the half-drawn one.
            if (bottom >= CLIP_BOTTOM) break
            out.add(HubRect(COL_LEFT, top, COL_RIGHT, bottom))
        }
        return out
    }

    /**
     * The whole geometry of one frame's list, or null when the list cannot be read.
     *
     * The top edge is the first separator minus one pitch: on his frames the column's own top is 113 and 122, and the
     * first separators are at 184 and 186, so the arithmetic lands within six pixels of it. The last gap is allowed to
     * be short, because the last row is the clipped one.
     */
    fun geometry(frame: Bitmap, hub: HubBlock?, tab: Int): Geometry? {
        val found = separators(frame)
        if (found.isEmpty()) return null
        val topEdge = found.first() - PITCH
        if (topEdge < 60) return null
        val all = ArrayList<Int>(found.size + 1)
        all.add(topEdge)
        all.addAll(found)
        for (i in 1 until all.size) {
            val gap = all[i] - all[i - 1]
            val last = i == all.size - 1
            val low = if (last) CLIP_SHORT_GAP else PITCH - PITCH_SLACK
            if (gap < low || gap > PITCH + PITCH_SLACK) return null
        }
        return Geometry(tab, topEdge, all)
    }

    data class Geometry(val tab: Int, val topEdge: Int, val boundaries: List<Int>) {
        fun rows(): List<HubRect> = rowsFrom(boundaries)
    }

    /** A capture-pixel rect, in the frame's own pixels. */
    fun inFrame(rect: HubRect, frame: Bitmap): HubRect {
        val sx = frame.width.toFloat() / CAPTURE_WIDTH
        val sy = frame.height.toFloat() / CAPTURE_HEIGHT
        return HubRect(
            (rect.left * sx).toInt().coerceIn(0, frame.width - 1),
            (rect.top * sy).toInt().coerceIn(0, frame.height - 1),
            (rect.right * sx).toInt().coerceIn(1, frame.width),
            (rect.bottom * sy).toInt().coerceIn(1, frame.height)
        )
    }

    // ---------------------------------------------------------------- judging a row

    sealed class Verdict {
        /** This row is one of his, and clear of the next by [MARGIN]. It is not reported as new. */
        data class Recognised(val id: String, val score: Double) : Verdict()

        /**
         * Nothing here is his, or nothing here is his by enough. Kept as a picture, attached to nothing.
         *
         * [dotted] is the one extra fact the frame can give about a row nothing can name: the red dot the
         * hub puts on a row that is new or unclaimed. It is a description, never a decision - it does not
         * press, it does not stop, and it does not make the row his.
         */
        /**
         * A row the pass could not name. [near] is the half that matters to the page: the row answered at
         * or above CENSUS and still was not decided, which is a row he has taught, not one he has never
         * taught. Counting both as «جديد» sent him to re-teach rows he already had, the queue got a
         * duplicate, and then isTwin refused the very press that would have fixed it.
         */
        data class Unrecognised(val best: Double, val dotted: Boolean = false, val near: Boolean = false) : Verdict()

        /** Two of his own pictures answer to this row, or two answers are too close to choose between. */
        data class Refused(val first: String, val second: String, val gap: Double) : Verdict()

        /**
         * The row he has open: the maroon banner. Counted, never cut and never classified.
         *
         * A picture cut from the banner matches only while that row is selected, so it is not worth taking - but
         * the row is on the screen and has to be counted, or the card says one fewer row than the column holds,
         * and the one missing is always the row he is looking at.
         */
        object Selected : Verdict()
    }

    /**
     * The verdict for one row's scores.
     *
     * The order matters and it is the app's own: a tie is refused before a winner is believed, because a row
     * attached to the wrong event is a lie about what he taught, and a picture of an unnamed row is not.
     */
    fun classifyScores(scores: List<Pair<String, Double>>): Verdict {
        val ranked = scores.sortedByDescending { it.second }
        val best = ranked.firstOrNull() ?: return Verdict.Unrecognised(0.0)
        if (best.second < CENSUS) return Verdict.Unrecognised(best.second)
        val second = ranked.getOrNull(1)
        val gap = if (second == null) 1.0 else best.second - second.second
        if (second != null && gap < AMBIGUITY) return Verdict.Refused(best.first, second.first, gap)
        if (best.second >= STEP && gap >= MARGIN) return Verdict.Recognised(best.first, best.second)
        // Above CENSUS and still not a winner: one of his pictures answered, so this is not a row he has
        // never taught - it is a row the pass could not decide.
        return Verdict.Unrecognised(best.second, near = best.second >= CENSUS)
    }

    /** The row's own picture, in the frame's pixels, or null when it cannot be cut. */
    fun crop(row: HubRect, frame: Bitmap): Bitmap? {
        val rect = inFrame(row, frame)
        return try {
            Bitmap.createBitmap(frame, rect.left, rect.top, rect.width, rect.height)
        } catch (e: Throwable) {
            null
        }
    }

    /**
     * The part of an entry picture that a row actually shows.
     *
     * The picture is cut where he taught it - a square window around his press - and a hub row is
     * 188 wide by 66 tall, so the square is taller than the row and necessarily reaches into the row
     * above and the row below. Comparing the two whole shapes can only work by shrinking the reference
     * down the phone-size ladder, which is the route that file calls where the confident wrong answers
     * live. The band is the picture's full width and the height that matches the row's aspect, taken
     * from the middle, where his press was.
     *
     * Full width on purpose: a band taken thinner loses the art that tells two rows apart, and two rows
     * would start matching one entry.
     */
    data class Band(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    fun bandIn(pictureW: Int, pictureH: Int, rowW: Int, rowH: Int): Band? {
        if (pictureW <= 0 || pictureH <= 0 || rowW <= 0 || rowH <= 0) return null
        val bandH = (pictureW.toLong() * rowH / rowW).toInt().coerceIn(1, pictureH)
        val top = (pictureH - bandH) / 2
        return Band(0, top, pictureW, top + bandH)
    }

    /** The verdict for one row of a frame, looked at with every entry picture the queue knows. */
    fun classify(row: HubRect, frame: Bitmap, entries: List<Pair<String, Bitmap>>): Verdict {
        val rect = inFrame(row, frame)
        val crop = try {
            Bitmap.createBitmap(frame, rect.left, rect.top, rect.width, rect.height)
        } catch (e: Throwable) {
            null
        } ?: return Verdict.Unrecognised(0.0)
        return try {
            val scores = ArrayList<Pair<String, Double>>()
            for ((id, picture) in entries) {
                // Like with like: the row-shaped part of the taught picture, not the whole square it
                // was cut as. Without this the reference is taller than the row it is looked for in,
                // and only the shrink ladder can place it.
                val band = bandIn(picture.width, picture.height, crop.width, crop.height)
                if (band == null) continue
                val wholePicture = band.top == 0 && band.height == picture.height
                val reference = if (wholePicture) {
                    picture
                } else {
                    runCatching {
                        Bitmap.createBitmap(picture, band.left, band.top, band.width, band.height)
                    }.getOrNull() ?: continue
                }
                try {
                    val found = TemplateMatcher.findTolerant(crop, reference, CENSUS)
                    if (found != null) scores.add(id to found.score)
                } finally {
                    if (!wholePicture) reference.recycle()
                }
            }
            val verdict = classifyScores(scores)
            // Read on the column's own rect, which is the only place a dot means anything: the same disc
            // sits on a chest button in the treasure mini-game, and a dot found anywhere else says
            // nothing about a row.
            if (verdict is Verdict.Unrecognised) {
                verdict.copy(dotted = RedDot.present(frame, rect.left, rect.top, rect.right, rect.bottom))
            } else {
                verdict
            }
        } finally {
            crop.recycle()
        }
    }

    // ---------------------------------------------------------------- one pass

    /**
     * One row, as this pass read it.
     *
     * [picture] is the row's own crop, kept only when the row is not his: a recognised row is not reported and its
     * crop is thrown away on the spot. The crop is the pass's, and whoever writes it recycles it.
     */
    data class RowRead(
        val rect: HubRect,
        val tab: Int,
        val verdict: Verdict,
        val picture: Bitmap? = null
    )

    data class Result(val tabs: Int, val reads: List<RowRead>, val stopped: String?) {
        /**
         * Rows nothing of his answered to at all: these are the ones he has never taught.
         *
         * A refused row is deliberately not in this count. It is refused precisely because one of his own pictures
         * answered to it and the pass would not choose between two of them, so calling it new would send him to
         * re-teach a row he already has - the opposite of what this pass is for.
         */
        val fresh: Int get() = reads.count { it.verdict is Verdict.Unrecognised && !it.verdict.near }

        /** Rows two of his pictures answered to, or two answers too close to choose between. */
        val unclear: Int get() = reads.count {
            it.verdict is Verdict.Refused ||
                (it.verdict is Verdict.Unrecognised && it.verdict.near)
        }

        val rows: Int get() = reads.size

        /**
         * «صفوف هنا، جداد، مش واضح» - the one line the page shows.
         *
         * Each clause counts rows, so each is said the way Arabic counts them: one row is «صف واحد هنا»
         * and two are «صفين هنا» - the line said «1 صف هنا، 1 جداد» for a single row, which is how
         * neither is counted. A zero clause is left out, the fresh one as well as the unclear one: a
         * zero he cannot act on is noise beside a count, and «0 جداد» was the one that always showed.
         */
        val line: String
            get() {
                val parts = mutableListOf(Counts.rows(rows) + " هنا")
                // One form for the adjectives, not four: in Egyptian colloquial the adjective stays
                // singular after a number, so «2 جديد» and «11 جديد» are both right and the agreement
                // problem disappears instead of being encoded in a table. صف keeps the full rule
                // (Counts.rows) because it genuinely has a dual.
                if (fresh > 0) parts.add(if (fresh == 1) "واحد جديد" else "$fresh جديد")
                // [Marks.UNSURE], not [Marks.UNCONFIRMED]: this count is about which row it is, and nothing was
                // played here - there is no ending to confirm. The adjective stays singular after a number, the rule
                // the line above follows.
                if (unclear > 0) parts.add(if (unclear == 1) "واحد " + Marks.UNSURE else "$unclear " + Marks.UNSURE)
                return parts.joinToString("، ")
            }
    }

    /**
     * One sweep, frame by frame.
     *
     * It is given a frame and the run's own tap, and it answers whether it took the frame. A frame it takes is one
     * the run does not act on: the queue is empty when it starts, and it stays empty while it looks.
     */
    class Pass(private val entries: List<Pair<String, Bitmap>>) {

        var done = false
            private set

        var result: Result? = null
            private set

        private var settle = 0
        private val reads = ArrayList<RowRead>()
        private var tabsRead = 0
        private var stopped: String? = null

        /** The tab the last press was made from, or null when no press is waiting to be confirmed. */
        private var pressedFrom: Int? = null

        /** The settle was already extended once for this press: a slow tab is not a broken one, a stuck one is. */
        private var settleExtended = false

        /** Presses this pass has made. Never more than there are tabs. */
        private var presses = 0

        /** The tab the pass first read, and whether the one press back onto it has been made. */
        private var startTab: Int? = null
        private var restoring = false

        /** Once per run, and only on the hub. */
        fun wanted(queueEmpty: Boolean, frame: Bitmap): Boolean =
            queueEmpty && !done && hubSeen(frame)

        fun onFrame(frame: Bitmap, tap: (Float, Float) -> Boolean): Boolean {
            if (done) return false
            if (settle > 0) {
                settle--
                if (settle > 0) return true
                // The settle is over, so the tab the press was made from has had its frames: if the same tab is still
                // the open one, the press did not switch anything. It is given one longer settle first, because a tab
                // that fetches from the server is slow and not broken - but a tab that never changes ends the pass
                // instead of pressing the same band every five frames until the run's ceiling fires.
                val from = pressedFrom
                if (from != null) {
                    val now = activeTab(frame)
                    if (now == null || now == from) {
                        if (!settleExtended) {
                            settleExtended = true
                            settle = SETTLE_FRAMES
                            return true
                        }
                        return stop("التاب مش اتغيّر")
                    }
                    pressedFrom = null
                    settleExtended = false
                }
                return true
            }
            val tab = activeTab(frame)
            if (tab == null) return stop("مش عارف أنهي تاب مفتوح")
            val geometry = geometry(frame, null, tab)
            if (geometry == null) return stop("الصفوف مش متقاسة")
            tabsRead++
            for (row in geometry.rows()) {
                // The selected row is the maroon banner. It is counted - it is on the screen - but nothing is cut
                // from it and nothing is classified: a picture of the banner matches only while it is selected.
                if (selectedRow(frame, row)) {
                    reads.add(RowRead(row, tab, Verdict.Selected, null))
                    continue
                }
                val verdict = classify(row, frame, entries)
                val picture = if (verdict is Verdict.Recognised) null else crop(row, frame)
                reads.add(RowRead(row, tab, verdict, picture))
            }
            // The tab this pass started on, remembered the first time a tab is read. The pass walks
            // forward and never back, so without this it ends on the last category and leaves the hub
            // there - and the queue is filled only from entry pictures found on the frame, so every run
            // after it scans a category his events are not in, finds nothing, and the sweep is already
            // spent for that run.
            if (startTab == null) startTab = tab
            if (restoring) return finish(null)
            if (tab < TABS.size - 1) {
                // The only press this pass makes, and it is a tab band. Never more of them than there are tabs: that
                // cap is the belt behind the two checks above, so a frame sequence nobody foresaw cannot turn into a
                // band pressed until the run's ceiling.
                if (presses >= TABS.size) return stop("التاب مش اتغيّر")
                val band = TABS[tab + 1]
                val sx = frame.width.toFloat() / CAPTURE_WIDTH
                val sy = frame.height.toFloat() / CAPTURE_HEIGHT
                // The answer is read, not thrown away: a refused press - the gate, the ticket guard, a tap the
                // service could not dispatch - is the end of the pass, not a retry every five frames.
                if (!tap(((band.first + band.second) / 2f) * sx, ((BAND_TOP + BAND_BOTTOM) / 2f) * sy)) {
                    return stop("الدوسة اترفضت")
                }
                presses++
                pressedFrom = tab
                settleExtended = false
                settle = SETTLE_FRAMES
                return true
            }
            // The last band is read, so the walk is done and the screen goes back to where he left it.
            // One press, charged to the same counter the forward presses are bounded by: four tabs allow
            // three forward presses and this one. A pass that stopped - a refused press, an unread tab -
            // never reaches here, so it presses nothing back, which is the rule stop() keeps.
            val home = startTab
            if (home != null && home != tab && presses < TABS.size) {
                val band = TABS[home]
                val sx = frame.width.toFloat() / CAPTURE_WIDTH
                val sy = frame.height.toFloat() / CAPTURE_HEIGHT
                if (tap(((band.first + band.second) / 2f) * sx, ((BAND_TOP + BAND_BOTTOM) / 2f) * sy)) {
                    presses++
                    pressedFrom = tab
                    restoring = true
                    settleExtended = false
                    settle = SETTLE_FRAMES
                    return true
                }
            }
            return finish(null)
        }

        /** Ends the pass. A stopped pass has no count: half a screen is not a count of anything. */
        fun stop(reason: String): Boolean = finish(reason)

        private fun finish(reason: String?): Boolean {
            stopped = reason
            done = true
            result = Result(tabsRead, reads.toList(), reason)
            return true
        }

        /**
         * Gives back what this pass allocated.
         *
         * [keepCrops] is for a pass that finished and is being handed to the store: the store encodes the row crops
         * on its own worker thread, so recycling them here handed the writer recycled bitmaps, its encode threw, and
         * the catch swallowed it - no summary, and the rows folder already emptied, which is the opposite of what a
         * pass exists to produce. A stopped pass keeps nothing, because nothing is written from it.
         */
        fun release(keepCrops: Boolean = false) {
            for ((_, picture) in entries) runCatching { picture.recycle() }
            if (keepCrops) return
            for (read in reads) runCatching { read.picture?.recycle() }
        }
    }
}
