package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.Bitmap

/** Where a reference image was found, in the screen bitmap's own pixels. */
data class Match(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val score: Double,
    /**
     * The best score anywhere that is not this placement, or -1 when there is nowhere else to look.
     *
     * The best score on its own says little: a bright screen lifts every placement at once. What
     * separates a real find from a lucky one is the gap between this and [score] - and a score
     * without the size that produced it cannot be compared with any other attempt, so the size is
     * kept beside it.
     */
    val runnerUp: Double = -1.0,
    /** Where that runner-up was, in the screen's own pixels, or -1 when it is not known. */
    val runnerUpX: Int = -1,
    val runnerUpY: Int = -1,
    /** The multiple of the picture's own size that found it, so two attempts can be compared. */
    val templateScale: Float = 1f,
    /**
     * How much the found placement agrees with the picture in colour alone, 0..1, or -1 when colour was
     * never read for this placement.
     *
     * Carried on the match because it is the only measurement of whether [MatchThreshold.CHROMA] is set
     * where it should be: a floor that is too high refuses the right control on a reskin, and one that is
     * too low lets a same-shape, same-brightness neighbour through. Neither can be argued from the
     * scores, because the score cannot see colour at all.
     */
    val chroma: Double = -1.0,
    /**
     * True when this placement came from the centre crop rather than the whole picture.
     *
     * The centre crop is the middle 60% of the picture, so the box this match describes is not the box
     * the step's press fraction was measured against: applying the fraction to it aims a press up to
     * ~46 screen pixels off near an edge, silently, on the route that exists for screens where the
     * whole picture is not found. The runner asks this and presses the centre instead, which is what
     * the comment above that call has always promised.
     */
    val fromCentreCrop: Boolean = false
) {
    val centerX: Float get() = x + width / 2f
    val centerY: Float get() = y + height / 2f
}

/**
 * Finds a small reference image inside a screenshot without any library: both are averaged down to
 * a small working width, turned into brightness, and compared with a normalised difference score on
 * a subsampled grid. It runs at most once per processed frame on the capture thread.
 */
object TemplateMatcher {

    private const val WORK_WIDTH = 180

    /**
     * The smallest a centre crop may be, in grid cells, before the fallback refuses to cut one.
     *
     * A picture is scored on a grid [WORK_WIDTH] cells wide, and below this many cells the score is
     * a similarity between two blurred patches rather than a match: see the refusal at the centre
     * crop. Sixteen is the width of a taught crop itself, so on his geometry the fallback is never
     * attempted for a step's picture and is kept for the bigger ones.
     */
    private const val CENTRE_MIN_CELLS = 16

    /**
     * The fewest cells a guessed size may shrink a picture to before the walk refuses it.
     *
     * The ladder below is tried exactly when the exact routes missed - the case where the picture is
     * genuinely not on screen - and at 0.34 a 17-cell crop becomes 3x3 samples, where a handful of
     * brightness values can score near 1.0 on something that is not the control. Measured on five of
     * his crops at their own size: four found themselves at 1.0 (0.85 to 0.97), and at 0.34 five of
     * five found something else, four of them above the step line, up to 0.9973. So the ladder's
     * answer to "it is not there" could be a confident match 500 px away, and the runner tapped it.
     *
     * It bites on the guessed sizes only, never on the size he taught or on 1.0: a small control -
     * a tiny icon, a narrow button edge - taught at eight cells must still match at its own size, or
     * the step silently never matches again and the row benches itself.
     */
    private const val MIN_SCORE_CELLS = 12
    private const val SAMPLE_STEP = 2

    /** The floor at [WORK_WIDTH]: below this many pixels wide, a picture is not a picture. */
    private const val MIN_PICTURE_AT_WORK = 24

    /**
     * The smallest picture worth keeping, in pixels of the capture it was taken from.
     *
     * A picture is scored at [WORK_WIDTH] wide, so one narrower than [MIN_PICTURE_AT_WORK] there has
     * been shrunk to a handful of samples and scores on noise: it will "match" that colour anywhere
     * on the screen. The floor is a length at the working width, and the capture it is stored from is
     * wider - 540, 720 and 640 are the three his phone has taken.
     *
     * The arithmetic was inlined at the call site as ceil(24 * captureWidth / 180), the same number
     * written where nothing could test it. It is here, beside the width it is a fraction of, so the
     * teaching side and the reader cannot drift apart by a pixel.
     */
    /**
     * One search cell, in capture pixels.
     *
     * A picture is scored on a grid [WORK_WIDTH] cells wide whatever the capture's size, so a cell is
     * captureWidth/180. A taught crop has to be a whole number of these: its length in cells is
     * otherwise fractional, the matcher truncates it and stretches the template to fit, and a three
     * per cent stretch on a sixteen-cell template costs about a third of the correlation - an exact
     * crop of a frame scored 0.677 against this app's own 0.86 threshold.
     */
    fun cellPx(captureWidth: Int): Float = captureWidth.toFloat() / WORK_WIDTH

    fun minPicturePx(captureWidth: Int): Int {
        if (captureWidth <= 0) return 0
        return (MIN_PICTURE_AT_WORK * captureWidth + WORK_WIDTH - 1) / WORK_WIDTH
    }

    /**
     * Best match of [template] inside [screen], trying the whole anchor and then its centre only.
     * A badge or a counter sitting on a corner of what he pressed changes between sessions; the
     * centre of the same press does not, so a corner that changed cannot lose the step.
     */
    /**
     * One screen, read as brightness at most once.
     *
     * A scan asks about every event on the same frame. Without this, each of those questions read
     * the whole capture again - its pixels copied, its brightness computed, both thrown away - so a
     * scan with eight taught events read the same screen eight times for eight answers about it.
     */
    class Screen(bitmap: Bitmap) {

        private var bitmap: Bitmap = bitmap

        /** The capture this screen was read from, for the one check that has to see colour. */
        fun bitmap(): Bitmap = bitmap

        private var grey: IntArray? = null
        private var grid: IntArray? = null
        private var lattice: Lattice? = null

        /** False until this frame has been read into [grey]: a rebind clears it. */
        private var read = false

        /** False until the lattice has been filled from this frame's grid. */
        private var latticeReady = false

        /**
         * The frame's raw pixels, kept for the next read of the same screen.
         *
         * getPixels needs somewhere to put a whole frame - 648,000 ints on a 1080-wide capture, 2.6 MB
         * - and this used to be a fresh array on every read, so every frame of a run handed the
         * collector 2.6 MB of nothing on the thread that also feeds the bot its next picture. It is
         * scratch and never handed out: [brightness] copies out of it into [grey] and nothing else
         * sees it. Kept across [rebind] deliberately - it is checked against the frame's size on every
         * use, so a rotation replaces it and a same-size frame does not.
         */
        private var framePixels: IntArray? = null

        /** The grid as edges, read on first use and dropped on every rebind. */
        private var edge: IntArray? = null

        var width: Int = bitmap.width
            private set
        var height: Int = bitmap.height
            private set

        /** How many screen pixels one grid pixel is. */
        var gridScale: Float = WORK_WIDTH.toFloat() / width
            private set

        /** The working grid's width: [WORK_WIDTH], whatever the capture's own size. */
        var gridWidth: Int = WORK_WIDTH
            private set

        /** The grid's height, so the screen's aspect is kept rather than stretched. */
        var gridHeight: Int = (height * gridScale).toInt().coerceAtLeast(1)
            private set

        /**
         * Points this screen at the next frame, keeping every array it already has.
         *
         * A run reads a frame every 200ms or so, and each look built a new Screen: a screen-sized
         * brightness array, a grid array and a lattice, all thrown away one frame later. On a
         * 1080x2400 capture that is megabytes a frame and tens of megabytes a second of garbage on
         * the capture thread, which comes back as a collection pause every few seconds and as frames
         * that are 200 to 400ms old by the time a press leaves. Rebound, the arrays are the same
         * arrays and only their contents change.
         *
         * Two things this must not get wrong. The lattice is sums of this frame's pixels, so it is
         * dropped on every rebind: a lattice that survived a rebind would answer with the last
         * frame's sums and raise nothing anywhere. And nothing may key on the bitmap's identity - the
         * capture reuses one scratch bitmap for every frame, so next === bitmap is true for a frame
         * that has nothing in common with the one before it. Only the size is compared.
         */
        fun rebind(next: Bitmap) {
            bitmap = next
            if (next.width != width || next.height != height) {
                width = next.width
                height = next.height
                gridScale = WORK_WIDTH.toFloat() / width
                gridHeight = (height * gridScale).toInt().coerceAtLeast(1)
                grey = null
                grid = null
            }
            // Same size or not, the pixels are new: nothing read from the last frame may be kept.
            read = false
            latticeReady = false
            edge = null
        }

        /** The screen as brightness, read on first use so a look that is never taken costs nothing. */
        fun brightness(): IntArray {
            val cached = grey
            if (cached != null && read) return cached
            val need = width * height
            val px = framePixels?.takeIf { it.size == need } ?: IntArray(need).also { framePixels = it }
            bitmap.getPixels(px, 0, width, 0, 0, width, height)
            val out = if (cached != null && cached.size == px.size) {
                for (i in px.indices) cached[i] = greyOf(px[i])
                cached
            } else {
                TemplateMatcher.brightness(px)
            }
            grey = out
            read = true
            return out
        }

        /**
         * The screen averaged down to the working grid, computed once and then kept.
         *
         * Every size a picture is tried at is compared against this same grid, and the grid does not
         * depend on the size. It used to be rebuilt inside the loop over sizes, so one lookup
         * averaged the whole capture up to seven times to get the same array back each time: seven
         * passes over a 2.6 million pixel screen for a picture the size of a button. The tolerant
         * search looks twice at one screen and now pays for the grid once for both looks.
         */
        fun grid(): IntArray {
            val g = grid
            if (g != null && read && g.size == gridWidth * gridHeight) return g
            val out = average(brightness(), width, height, gridWidth, gridHeight)
            grid = out
            return out
        }

        /**
         * The grid's sums, taken once for the whole search.
         *
         * The walk compares a patch at every position, and until this it made two passes over the
         * patch's pixels: one for the sum and the sum of squares, one for the dot product. On a
         * 180x400 grid with a 110x110 picture that was 98 million inner iterations for one frame
         * that had not found its step yet, on the thread that also feeds the bot its next picture.
         * With the sums precomputed, the first pass becomes four reads, and only the dot product is
         * left.
         */
        /**
         * The grid as edges: how fast the brightness changes from one pixel to the next, with the
         * fills thrown away.
         *
         * A reskin changes colours and fills and keeps the outline, so after one the luma score falls
         * to 0.53-0.59 on art the app shipped - below any threshold worth having - while the shape is
         * still there. This is the shape, taken once per frame and shared by every lookup, the way the
         * grid and its sums are.
         */
        fun edges(): IntArray {
            edge?.let { return it }
            val out = edgeOf(grid(), gridWidth, gridHeight)
            edge = out
            return out
        }

        fun lattice(): Lattice? {
            if (latticeReady) return lattice
            val g = grid()
            val kept = lattice
            val out = if (kept != null && kept.fits(gridWidth, gridHeight)) kept
            else Lattice.of(g, gridWidth, gridHeight) ?: return null
            // Reused or new, it is filled from this frame: the sums belong to the pixels they were
            // taken from, and a lattice that outlived its frame would answer with the last one.
            out.fill(g, gridWidth, gridHeight)
            lattice = out
            latticeReady = true
            return out
        }
    }

    /**
     * Running sums of the grid on the sampling lattice, so any patch's sum and sum of squares are
     * four reads each instead of a pass over the patch.
     *
     * The walk only ever samples every [SAMPLE_STEP]-th pixel of the grid, so the lattice is built
     * from those pixels alone: (cols + 1) x (rows + 1) sums, which for a 180x400 grid is 91 by 201
     * and 150 KB, built once per screen and reused by every size the search tries.
     *
     * The arithmetic is the same arithmetic in a different order, so a score is the same score: the
     * test that matters compares this against the plain loop on random grids and requires the same
     * answer to 1e-9.
     */
    class Lattice(
        /** How many lattice points across, which is half the grid's width rounded up. */
        val cols: Int,
        val rows: Int
    ) {
        private val stride = cols + 1
        private val sum = DoubleArray((rows + 1) * stride)
        private val square = DoubleArray((rows + 1) * stride)

        /**
         * Fills this lattice from one grid, in place.
         *
         * The arrays are the same arrays every time: a frame's lattice is rebuilt from the new
         * pixels rather than allocated again, which is the difference between a hundred kilobytes of
         * garbage per frame and none.
         */
        fun fill(grid: IntArray, gridWidth: Int, gridHeight: Int) {
            for (r in 0 until rows) {
                var rowSum = 0.0
                var rowSquare = 0.0
                val gy = r * SAMPLE_STEP
                for (c in 0 until cols) {
                    val v = grid[gy * gridWidth + c * SAMPLE_STEP].toDouble()
                    rowSum += v
                    rowSquare += v * v
                    sum[(r + 1) * stride + c + 1] = sum[r * stride + c + 1] + rowSum
                    square[(r + 1) * stride + c + 1] = square[r * stride + c + 1] + rowSquare
                }
            }
        }

        /** True when this lattice has exactly the shape a grid of that size needs. */
        fun fits(gridWidth: Int, gridHeight: Int): Boolean {
            val size = sizeFor(gridWidth, gridHeight) ?: return false
            return size.first == cols && size.second == rows
        }

        /** Sum of the lattice patch that starts at ([x0], [y0]) and covers [nx] by [ny] points. */
        fun sum(x0: Int, y0: Int, nx: Int, ny: Int): Double =
            sum[y0 * stride + x0] + sum[(y0 + ny) * stride + x0 + nx] -
                sum[y0 * stride + x0 + nx] - sum[(y0 + ny) * stride + x0]

        /** The same rectangle, of squares. */
        fun square(x0: Int, y0: Int, nx: Int, ny: Int): Double =
            square[y0 * stride + x0] + square[(y0 + ny) * stride + x0 + nx] -
                square[y0 * stride + x0 + nx] - square[(y0 + ny) * stride + x0]

        companion object {
            /** The lattice over one grid, or null when the grid is too small to be worth it. */
            fun of(grid: IntArray, gridWidth: Int, gridHeight: Int): Lattice? {
                val size = sizeFor(gridWidth, gridHeight) ?: return null
                val out = Lattice(size.first, size.second)
                out.fill(grid, gridWidth, gridHeight)
                return out
            }

            /** How many lattice points across and down a grid of that size needs, or null. */
            fun sizeFor(gridWidth: Int, gridHeight: Int): Pair<Int, Int>? {
                if (gridWidth < 2 || gridHeight < 2) return null
                val cols = (gridWidth + 1) / SAMPLE_STEP
                val rows = (gridHeight + 1) / SAMPLE_STEP
                if (cols < 1 || rows < 1) return null
                return cols to rows
            }
        }
    }

    fun findTolerant(
        screen: Bitmap,
        template: Bitmap,
        threshold: Double,
        mask: Bitmap? = null,
        expectFx: Float = 0f,
        expectFy: Float = 0f,
        expectedScale: Float = 0f,
        colourMin: Double = 0.0,
        fullSearch: Boolean = true,
        anchorFx: Float = 0f,
        anchorFy: Float = 0f
    ): Match? = findTolerant(
        Screen(screen), template, threshold, mask, expectFx, expectFy, expectedScale, colourMin,
        fullSearch, anchorFx, anchorFy
    )

    fun findTolerant(
        screen: Screen,
        template: Bitmap,
        threshold: Double,
        mask: Bitmap? = null,
        expectFx: Float = 0f,
        expectFy: Float = 0f,
        expectedScale: Float = 0f,
        colourMin: Double = 0.0,
        fullSearch: Boolean = true,
        anchorFx: Float = 0f,
        anchorFy: Float = 0f
    ): Match? {
        lastRefusedMatch = null
        val found = findTolerantRaw(screen, template, threshold, mask, expectFx, expectFy, expectedScale, colourMin, fullSearch, anchorFx, anchorFy)
            ?: return null
        // A route that measured colour already carries it. The ones that did not - the search without a
        // colour floor - get one reading here, so every attempt line can say what the colour was.
        return if (found.chroma >= 0.0) found else found.copy(chroma = colourScore(screen.bitmap(), template, found))
    }

    private fun findTolerantRaw(
        screen: Screen,
        template: Bitmap,
        threshold: Double,
        mask: Bitmap? = null,
        expectFx: Float = 0f,
        expectFy: Float = 0f,
        expectedScale: Float = 0f,
        colourMin: Double = 0.0,
        fullSearch: Boolean = true,
        anchorFx: Float = 0f,
        anchorFy: Float = 0f
    ): Match? {
        lastRefusal = ""
        lastColourSeparation = -1.0
        // Where he pressed when he taught the step, as a fraction of the frame. A game screen holds
        // two identical copies more often than it looks: a school of the same fish, two near-identical
        // cream rows. The walk goes y then x and keeps the first best, so the winner was the top-left
        // copy and never the one he taught - and the run then noticed the wrong thing had been picked
        // and stopped with WRONG_SELECTION, which is the app catching its own mistake after the tap.
        // Searching near where he pressed first is the fix, and the full search stays behind it for
        // the day the layout really did move.
        if (expectFx > 0f && expectFy > 0f) {
            findIn(
                screen, template, threshold, mask, expectFx, expectFy, expectedScale, colourMin, fullSearch,
                anchorFx, anchorFy
            )?.let { return it }
        }
        findIn(
            screen, template, threshold, mask, expectedScale = expectedScale,
            colourMin = colourMin, fullSearch = fullSearch, anchorFx = anchorFx, anchorFy = anchorFy
        )?.let { return it }
        // Two of the same thing on the screen is not a picture problem, it is a decision problem, and
        // a smaller crop of the same picture is a weaker way to decide it - the twins are twins in
        // their middle too. So the refusal stands instead of being retried against the centre.
        if (lastRefusal == AMBIGUITY_REFUSAL || lastRefusal == NO_ANCHOR_REFUSAL) return null
        val side = (minOf(template.width, template.height) * 0.6f).toInt()
        if (side < 16 || side >= template.width || side >= template.height) return null
        // And not when the centre would be a picture too small to mean anything. A taught crop is
        // about seventeen cells across, so its centre is ten; at ten cells the score measures how
        // alike two blurry patches are, and game art is very alike. Measured on his own frame, that
        // ten-cell centre matched four places at 0.93, 0.928, 0.916 and 0.915 - all over the
        // threshold, and the place it was cut from was not one of them. The fallback then hands back
        // a confident score at the wrong place and the runner taps it. Under this many cells the
        // fallback is not attempted at all: exact match or nothing, which is the app's own rule.
        if (side * screen.gridScale < CENTRE_MIN_CELLS) return null
        val left = (template.width - side) / 2
        val top = (template.height - side) / 2
        // The centre is a different picture, so it has no mask: the step's mask belongs to the whole
        // picture and its size would not match this one anyway.
        val centre = centreCrop(template, left, top, side) ?: return null
        return findIn(
            screen, centre, threshold, null, colourMin = colourMin, fullSearch = fullSearch,
            anchorFx = anchorFx, anchorFy = anchorFy
        )?.copy(fromCentreCrop = true)
    }

    /**
     * The scratch the centre crop is filled into, and the row it is copied a line at a time.
     *
     * A look that missed used to cut a fresh bitmap here and recycle it again, so a step that was
     * waiting cut one every look: the same per-frame allocation the capture path and [Screen] had
     * already stopped doing, on the thread that feeds the bot its frames. The crop is a few kilobytes
     * rather than megabytes, but it is cut on the miss path, which is the one that repeats.
     *
     * The scratch is this object's, never the caller's: it is filled and handed straight to one
     * search, and nothing may hold it past that call. It is never recycled - a recycled bitmap throws
     * on the next read, and the next look would find it there. Grown only when the crop's side changes.
     */
    private var cropScratch: Bitmap? = null
    private var cropRow: IntArray? = null

    private fun centreCrop(template: Bitmap, left: Int, top: Int, side: Int): Bitmap? {
        val held = cropScratch
        val scratch = if (held == null || held.width != side || held.height != side) {
            val fresh = try {
                Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            } catch (t: Throwable) {
                return null
            }
            cropScratch = fresh
            cropRow = IntArray(side)
            fresh
        } else {
            held
        }
        val row = cropRow ?: IntArray(side).also { cropRow = it }
        return try {
            for (y in 0 until side) {
                template.getPixels(row, 0, side, left, top + y, side, 1)
                scratch.setPixels(row, 0, side, 0, y, side, 1)
            }
            scratch
        } catch (t: Throwable) {
            // A picture that cannot be read is not a picture that is absent, but there is nothing to
            // search either way: the look fails and the step waits another frame.
            null
        }
    }

    /**
     * Best match of [template] inside [screen], or null when nothing scores above [threshold].
     *
     * The template is sampled once, into the array the window is compared against, and that array's
     * own mean and energy are what normalise the score. It used to normalise by the energy of the
     * whole template while the comparison walked only a quarter of it in a straight line, so a
     * perfect match could not score above about 0.5 against a threshold of 0.86: nothing ever
     * matched, every tap step timed out, and the event was benched after three runs. The reason it
     * stayed invisible is that no test ever ran the matcher - every runner test injects a match.
     */
    fun find(
        screen: Bitmap,
        template: Bitmap,
        threshold: Double,
        mask: Bitmap? = null,
        expectedScale: Float = 0f,
        colourMin: Double = 0.0,
        fullSearch: Boolean = true
    ): Match? = find(Screen(screen), template, threshold, mask, expectedScale, colourMin, fullSearch)

    fun find(
        screen: Screen,
        template: Bitmap,
        threshold: Double,
        mask: Bitmap? = null,
        expectedScale: Float = 0f,
        colourMin: Double = 0.0,
        fullSearch: Boolean = true
    ): Match? {
        lastRefusal = ""
        lastColourSeparation = -1.0
        // A picture and a capture are not always the same size. The capture is half the screen
        // (CaptureService asks for size / 2), so a picture cut from a full-resolution screenshot -
        // every picture that ships with the app - is twice the size of the same thing in the
        // capture, and a search at one size can never find it. The picture is tried at the sizes it
        // is likely to appear at; the first that reaches the threshold wins, so the usual case
        // costs one search and the others cost nothing.
        // One read of the screen for the whole search. Each size used to take its own copy of it,
        // and a miss tries seven of them: on a 640-wide capture that is seven 700 KB arrays and
        // seven brightness passes per frame, thrown away, on the thread that is also feeding the
        // bot its next picture. The read itself now lives on Screen, so a scan that asks about
        // several pictures on one frame reads it once for all of them, and the averaged grid every
        // size is compared against is built there once too.
        return findIn(
            screen, template, threshold, mask, expectedScale = expectedScale,
            colourMin = colourMin, fullSearch = fullSearch
        )
    }

    /**
     * [find] over a screen that has been read and averaged down once.
     *
     * The tolerant search looks twice - the whole picture and then its centre - and it used to read
     * the screen from scratch for each look, which is two full reads of a screen it is holding. Both
     * looks and every size tried now share one grid, because the grid depends on neither.
     */
    private fun findIn(
        screen: Screen,
        template: Bitmap,
        threshold: Double,
        mask: Bitmap?,
        expectFx: Float = 0f,
        expectFy: Float = 0f,
        expectedScale: Float = 0f,
        colourMin: Double = 0.0,
        fullSearch: Boolean = true,
        anchorFx: Float = 0f,
        anchorFy: Float = 0f
    ): Match? {
        val prior = priorOf(screen, expectFx, expectFy)
        // Where the picture was found when he taught it. Read only when the screen turns out to hold
        // two of the same thing: it is what decides which of them is his.
        val anchor = priorOf(screen, anchorFx, anchorFy)
        // The size the picture really is, when the app knows it: the run's capture is a fraction of
        // the frame the step was taught on, and that fraction is an integer division of two numbers
        // the app holds. Guessing it from the list below is how a phone change broke a step that was
        // taught on another resolution: 640/540 is 1.185, and the nearest guesses are 11% and 18%
        // off, which drops the score under the step's own threshold and blames the event for a phone.
        if (expectedScale > 0f) {
            findAtScale(screen, template, threshold, mask, expectedScale, prior, colourMin, anchor)?.let { return it }
        }
        // The taught size again, and only when it is not the look above. The scale the runner passes is the
        // capture's own width over the width the step was taught on, so on the phone that taught the step it
        // is exactly 1 - and then the line below asked the same question a second time, on the same grid,
        // with the same template, the same prior, the same colour floor and the same anchor. It cannot find
        // what the look above did not: it is the same deterministic walk over the same numbers.
        //
        // What that cost: a step that is not on the screen yet is a miss on every frame it waits, and a miss
        // walks the whole grid twice - the app's own count is 12,632 placements at the taught size, and the
        // prior look above paid the same doubling for its 664. So the commonest look in a run was paying
        // double, and half of the search was a repeat of itself.
        if (expectedScale != 1f) {
            findAtScale(screen, template, threshold, mask, 1f, prior, colourMin, anchor)?.let { return it }
        }
        // The guesses for another phone's size are the expensive half of the search, and the two
        // sizes above are the ones that find a working step. Skipping them costs recall, never
        // precision: a scale is another size of the same picture, still under the same threshold and
        // the same colour check.
        if (!fullSearch) return null
        for (tryScale in TEMPLATE_SCALES) {
            // The ladder is a guess for another phone's capture, and it is where the confident wrong
            // answers live - so these are the routes the sample floor applies to.
            findAtScale(
                screen, template, threshold, mask, tryScale, prior, colourMin, anchor,
                floorShrinks = true
            )?.let { return it }
        }
        return null
    }

    /**
     * How far from where he taught a placement may be, as a fraction of the grid in each direction.
     *
     * A tenth of the screen is generous for a layout that shifted a little and tight enough to tell
     * two copies of the same picture apart.
     */
    private const val PRIOR_RADIUS = 0.10f

    /** Where the step was taught, in the grid's own pixels, and how far from it a placement may be. */
    private class Prior(val x: Int, val y: Int, val rx: Int, val ry: Int)

    /** The prior in grid pixels, or null when there is none: a zero fraction is not a position. */
    private fun priorOf(screen: Screen, fx: Float, fy: Float): Prior? {
        if (fx <= 0f || fy <= 0f) return null
        return Prior(
            x = (fx * screen.gridWidth).toInt(),
            y = (fy * screen.gridHeight).toInt(),
            rx = (screen.gridWidth * PRIOR_RADIUS).toInt().coerceAtLeast(1),
            ry = (screen.gridHeight * PRIOR_RADIUS).toInt().coerceAtLeast(1)
        )
    }

    /**
     * How many placements the last walk scored.
     *
     * Kept because "the prior costs less" is a claim that has to be measured, not asserted: a test
     * reads it before and after. One write per search, not per placement.
     */
    @Volatile
    var lastWalks: Int = 0
        private set

    /**
     * Why the last search found nothing, in one word, or empty when it simply did not find it.
     *
     * A refusal and a miss are different reports. "The picture is not on the screen" is the game
     * hiding a step; "the picture is there in another colour" is the matcher refusing what it saw,
     * and only the second is worth its own ledger line - a refusal has to read as a refusal.
     */
    @Volatile
    var lastRefusal: String = ""

    /**
     * The colour separation a winner was accepted on, or -1 when the gate did not decide it.
     *
     * The ledger counts refusals, so a separation set too low is invisible: it does not show up as a
     * refusal, it shows up later as a wrong press with nothing behind it. This is the number that makes
     * it findable - a pair accepted at 62 that should have been refused is a line in the ledger, not a
     * mystery.
     */
    @Volatile
    var lastColourSeparation: Double = -1.0
        private set

    /**
     * The placement the colour floor refused, with the colour that refused it, or null.
     *
     * A refusal returns no match, and the number that explains it was thrown away with it: the run then says
     * «مش لاقي» about a control that was on the screen the whole time, and nothing in the ledger says the
     * picture was there in another colour. Kept here rather than returned, because a non-null match from
     * [find] means "press this" to every caller in the app, and a refused placement must never be pressed.
     * Only the reader that writes the line may take it.
     */
    @Volatile
    var lastRefusedMatch: Match? = null
        private set

    /** One route of the chain: the picture at one size, over the grid the screen already has. */
    private fun findAtScale(
        screen: Screen,
        template: Bitmap,
        threshold: Double,
        mask: Bitmap?,
        templateScale: Float,
        prior: Prior? = null,
        colourMin: Double = 0.0,
        anchor: Prior? = null,
        floorShrinks: Boolean = false
    ): Match? {
        val found = findAt(
            screen.grid(), screen.gridWidth, screen.gridHeight, screen.gridScale,
            // The lattice is only ever read when there is no mask (latticeHit requires keep == null), so a
            // masked search was building 293 KB of running sums per frame to answer a question it never asks.
            template, threshold, templateScale, mask, prior,
            if (mask == null) screen.lattice() else null,
            floorShrinks = floorShrinks
        ) ?: return null
        // Colour is read on the winner and only on the winner: one small resample of the placement
        // the brightness walk already chose, not another walk. A winner whose colour is wrong is no
        // winner at all, and the next size is tried as if this one had missed - which is what keeps
        // the search honest when two items of the same shape and brightness are both on screen.
        val chroma = if (colourMin > 0.0) colourScore(screen.bitmap(), template, found) else -1.0
        if (colourMin > 0.0 && chroma < colourMin) {
            lastRefusal = COLOUR_REFUSAL
            lastRefusedMatch = found.copy(chroma = chroma)
            return null
        }
        // The screen may hold two of the same thing, and a press on the wrong one is not a miss: it
        // is a tap on the wrong control, which surfaces as the next step failing - and a repair that
        // cuts its candidate here would be offered a picture of the twin. The runner-up is the number
        // that says so, and until now nothing read it.
        if (MatchThreshold.isTwin(found.score, found.runnerUp)) {
            // Colour first, because it is the cheap answer and it settles the commonest pair: two
            // controls of one shape that are not the same colour are not two of the same thing, and
            // the brightness score cannot see the difference - that is what the chroma check exists
            // for. Read as a mean on both placements rather than as a correlation, for the reason in
            // chromaOf: a correlation abstains on flat colour and an abstention reads as agreement.
            if (colourMin > 0.0 && found.runnerUpX >= 0 && found.runnerUpY >= 0) {
                val other = Match(
                    x = found.runnerUpX, y = found.runnerUpY,
                    width = found.width, height = found.height, score = found.runnerUp
                )
                val mine = chromaOf(screen.bitmap(), found)
                val theirs = chromaOf(screen.bitmap(), other)
                if (mine != null && theirs != null) {
                    val dr = mine[0] - theirs[0]
                    val dg = mine[1] - theirs[1]
                    val separation = kotlin.math.sqrt(dr * dr + dg * dg)
                    if (separation > MatchThreshold.COLOUR_SEPARATION) {
                        // Two different things that happen to share a shape: the winner is his, and the
                        // number it was accepted on is kept for the line that records this look.
                        lastColourSeparation = separation
                        return if (chroma >= 0.0) found.copy(chroma = chroma) else found
                    }
                }
            }
            // Two of them: look again inside the window around where he taught it, and take only a
            // placement from there that clears the threshold on its own. With no taught position
            // there is nothing to decide by, and a refusal costs a run where a coin flip costs an
            // account - so it refuses.
            val near = anchor
            if (near == null) {
                // Its own word: the screen holds two of this picture and the step carries no press
                // point, so there is nothing to decide by. That is a fact about the file - a step
                // taught before press points were kept, or one borrowed from the shared library - and
                // the fix is one press on the control, not a new picture. The refusal below is a
                // measurement about the screen, where the taught point exists and nothing inside its
                // window cleared the threshold. One word for both made the advice wrong for one of them.
                lastRefusal = NO_ANCHOR_REFUSAL
                return null
            }
            val resolved = findAt(
                screen.grid(), screen.gridWidth, screen.gridHeight, screen.gridScale,
                template, threshold, templateScale, mask, near,
                if (mask == null) screen.lattice() else null
            )
            if (resolved == null) {
                lastRefusal = AMBIGUITY_REFUSAL
                return null
            }
            // The colour of the placement that was decided on, carried out with it: the line that
            // records the look reads it, and a second resample here would be the same number twice.
            val resolvedChroma = if (colourMin > 0.0) colourScore(screen.bitmap(), template, resolved) else -1.0
            if (colourMin > 0.0 && resolvedChroma < colourMin) {
                lastRefusal = COLOUR_REFUSAL
                return null
            }
            return if (resolvedChroma >= 0.0) resolved.copy(chroma = resolvedChroma) else resolved
        }
        return if (chroma >= 0.0) found.copy(chroma = chroma) else found
    }

    /**
     * The same search over the shape instead of the brightness.
     *
     * Used only after the luma search has found nothing: a reskin changes fills and colours and keeps
     * the outline, so this is what still sees a control the app shipped a picture of. It is a proposal
     * and never a press - two controls can share an outline, and a wrong press in this game costs a
     * ticket or a stage - so the caller is expected to offer the match to him rather than tap it.
     *
     * No mask and no colour check here on purpose: the mask is about fills, and the colour check is
     * exactly what a reskin breaks.
     */
    fun findEdges(
        screen: Screen,
        template: Bitmap,
        threshold: Double = MatchThreshold.EDGE,
        expectedScale: Float = 0f
    ): Match? {
        val prior = null
        if (expectedScale > 0f) {
            findEdgeAt(screen, template, threshold, expectedScale, prior)?.let { return it }
        }
        return findEdgeAt(screen, template, threshold, 1f, prior)
    }

    private fun findEdgeAt(
        screen: Screen,
        template: Bitmap,
        threshold: Double,
        templateScale: Float,
        prior: Prior?
    ): Match? {
        val gw = screen.gridWidth
        val gh = screen.gridHeight
        val tw = (template.width * templateScale * screen.gridScale).toInt().coerceAtLeast(3)
        val th = (template.height * templateScale * screen.gridScale).toInt().coerceAtLeast(3)
        if (tw >= gw || th >= gh) return null
        // The template's edges at the size being tried, so the walk compares like with like: edges of
        // the screen at the grid's resolution against edges of the picture at the same one.
        val edges = edgeOf(shrink(template, tw, th), tw, th)
        return findAt(
            screen.edges(), gw, gh, screen.gridScale,
            template, threshold, templateScale, null, prior, null, edges
        )
    }

    /** Which route found the step. The log says it, so a flow that only works one way is visible. */
    enum class Route(val label: String) {
        /** The picture at its own size, at the step's threshold. The answer when it hits. */
        EXACT("exact"),

        /** The same picture at one of the sizes a capture can be cut at. */
        SCALED("scaled"),

        /**
         * The same search over edges, after a reskin took the fills away. A proposal, never a press:
         * two controls can share an outline.
         */
        EDGE("edge"),

        /** The label of the control, read from the accessibility tree. */
        TEXT("text")
    }

    class Found(val match: Match, val route: Route)

    /** One labelled control on the screen, in screen pixels. */
    data class Target(
        val text: String,
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int
    )

    /**
     * The matcher as a chain: the exact picture first, then the sizes, then the label.
     *
     * Each route is tried once and the first that clears the step's threshold answers, so what
     * counts as a match at the top of the chain is exactly what it was - the exact picture at the
     * step's threshold - and the rest only ever add routes where it found nothing.
     *
     * [label] and [targets] are the text route. It is skipped when either is missing, which is the
     * case for every step taught today: a step records a picture, a mask and a press point, not the
     * words on the control. The route is here so the day a step carries its label it costs one scan
     * of a list the accessibility service has already read, and not a second screen pass.
     */
    fun chain(
        screen: Screen,
        template: Bitmap,
        threshold: Double,
        mask: Bitmap? = null,
        label: String? = null,
        targets: (() -> List<Target>)? = null,
        colourMin: Double = 0.0,
        fullSearch: Boolean = true
    ): Found? {
        findAtScale(screen, template, threshold, mask, 1f, null, colourMin)?.let { return Found(it, Route.EXACT) }
        if (!fullSearch) return null
        for (tryScale in TEMPLATE_SCALES) {
            findAtScale(screen, template, threshold, mask, tryScale, null, colourMin)?.let {
                return Found(it, Route.SCALED)
            }
        }
        // Last, and only when the fills have failed: the shape, which a reskin leaves alone.
        findEdges(screen, template, MatchThreshold.EDGE)?.let { return Found(it, Route.EDGE) }
        if (!label.isNullOrBlank() && targets != null) {
            val wanted = normaliseLabel(label)
            if (wanted.isNotEmpty()) {
                val hit = targets().firstOrNull { sameLabel(normaliseLabel(it.text), wanted) }
                if (hit != null) {
                    // A control's own rectangle, with no score to argue about: the tree said this is
                    // the label, and the score is what a picture match would have given a perfect one.
                    return Found(
                        Match(
                            x = hit.left, y = hit.top, width = hit.width, height = hit.height,
                            score = 1.0, runnerUp = -1.0, templateScale = 1f
                        ),
                        Route.TEXT
                    )
                }
            }
        }
        return null
    }

    /** Whitespace and case are not what tells two labels apart; the words are. */
    private fun normaliseLabel(text: String): String =
        text.trim().lowercase().replace(Regex("\\s+"), " ")

    /**
     * Whether a node's label is the one being looked for.
     *
     * Whole first, then contained - a button that says "ابدأ" and a node that says "ابدأ · زر" are
     * the same control - and only for a label long enough that containing it still means something.
     */
    private fun sameLabel(node: String, wanted: String): Boolean {
        if (node == wanted) return true
        if (wanted.length < 3) return false
        return node.contains(wanted) || wanted.contains(node)
    }

    /** The grid the runner-up is read from: fine enough to separate, coarse enough to be free. */
    private const val COARSE_COLS = 24
    private const val COARSE_ROWS = 48

    /** The sizes a picture is tried at, as a multiple of its own pixels. */
    private val TEMPLATE_SCALES = floatArrayOf(0.5f, 2f, 0.75f, 1.5f, 0.34f, 3f)

    /**
     * [find] at one size for the picture: [templateScale] is how much to shrink or grow it first.
     *
     * The averaged screen and its size are passed in because neither depends on [templateScale]:
     * every size walks the same grid, so it is built once for the whole search, not once per size.
     */
    private fun findAt(
        s: IntArray,
        sw: Int,
        sh: Int,
        scale: Float,
        template: Bitmap,
        threshold: Double,
        templateScale: Float,
        mask: Bitmap?,
        prior: Prior? = null,
        lattice: Lattice? = null,
        templatePixels: IntArray? = null,
        /** True for the guessed sizes in the ladder, false for the size he taught and for 1.0. */
        floorShrinks: Boolean = false
    ): Match? {
        lastWalks = 0
        val tw = (template.width * templateScale * scale).toInt().coerceAtLeast(3)
        val th = (template.height * templateScale * scale).toInt().coerceAtLeast(3)
        if (tw >= sw || th >= sh) return null
        // A guessed size that shrinks the picture under the sample floor is refused before it is
        // scored: at that size the score is a handful of brightness values, and it is confident about
        // places that are not the control.
        if (floorShrinks && minOf(tw, th) < MIN_SCORE_CELLS) return null

        // The edge route hands its own template here: the same walk, over a different picture.
        val t = templatePixels ?: shrink(template, tw, th)

        // The template as the window walk will see it: one array, sampled on the same grid, so the
        // dot product and the normaliser are about the same pixels.
        val sampled = sample(t, tw, th)
        if (sampled.isEmpty()) return null
        // What the mask says to ignore is left out of the mean, the energy and the dot product
        // alike, so the score is about the pixels that stayed still and nothing else. A mask of
        // another size belongs to another picture and is not used at all.
        val keep = if (mask != null && mask.width == template.width && mask.height == template.height) {
            sampleMask(mask, tw, th)
        } else {
            null
        }
        // Counted once for the attempt, not once per placement: it is the same array every time, and
        // scoreAt used to walk it again for every position it scored.
        var kept = -1
        if (keep != null) {
            kept = 0
            for (k in keep.indices) if (keep[k]) kept++
            // A mask that ignores nearly everything would match anything: it is not used.
            if (kept < MIN_KEPT_SAMPLES) {
                return findAt(s, sw, sh, scale, template, threshold, templateScale, null, prior, lattice)
            }
        }
        var tMean = 0.0
        var tCount = 0
        for (k in sampled.indices) {
            if (keep != null && !keep[k]) continue
            tMean += sampled[k]
            tCount++
        }
        tMean /= tCount
        var tEnergy = 0.0
        for (k in sampled.indices) {
            if (keep != null && !keep[k]) continue
            val d = sampled[k] - tMean
            tEnergy += d * d
        }
        // A template with no contrast cannot be found: every placement would score the same.
        if (tEnergy <= 0.0) return null

        // The template's values with its own mean taken out, once for the attempt rather than once
        // per placement: 3,025 subtractions instead of 33 million for a 55x55 picture over a 180x400
        // grid. Same numbers, same order, same score.
        val centred = DoubleArray(sampled.size)
        for (k in sampled.indices) centred[k] = sampled[k] - tMean

        // The best score per coarse cell, written during the one walk. The runner-up is then the
        // best cell that is not the winner's own neighbourhood, read out of this array instead of
        // walking the grid a second time: a second walk cost most of another scan on the capture
        // thread for a number nothing reads yet.
        val coarse = DoubleArray(COARSE_COLS * COARSE_ROWS) { -1.0 }
        // Where each cell's best placement was, so the runner-up can be scored the way the winner is.
        // A cell's best score is a score taken on the two-pixel lattice, and a picture whose twin sits
        // at a different lattice offset scores as much as 0.14 lower there - measured - so comparing a
        // refined winner with a coarse runner-up would call two identical copies different.
        val coarseX = IntArray(COARSE_COLS * COARSE_ROWS) { -1 }
        val coarseY = IntArray(COARSE_COLS * COARSE_ROWS) { -1 }
        var best = -1.0
        var bestX = 0
        var bestY = 0
        var walks = 0
        for (y in 0..(sh - th) step SAMPLE_STEP) {
            // With a prior, only the placements whose centre is near where he taught are scored. The
            // skip is on the centre, not on the corner, so a picture whose box starts outside the
            // radius but sits under it is still looked at.
            if (prior != null && kotlin.math.abs(y + th / 2 - prior.y) > prior.ry) continue
            for (x in 0..(sw - tw) step SAMPLE_STEP) {
                if (prior != null && kotlin.math.abs(x + tw / 2 - prior.x) > prior.rx) continue
                walks++
                val score = scoreAt(s, sw, sampled, tMean, tEnergy, tw, th, x, y, keep, lattice, kept, centred)
                if (score > best) {
                    best = score
                    bestX = x
                    bestY = y
                }
                val cell = (y * COARSE_ROWS / sh) * COARSE_COLS + (x * COARSE_COLS / sw)
                if (score > coarse[cell]) {
                    coarse[cell] = score
                    coarseX[cell] = x
                    coarseY[cell] = y
                }
            }
        }
        // The walk steps two pixels, so a picture that starts on an odd pixel is only ever scored
        // one pixel off it, and on a picture with detail that costs most of the score: measured on a
        // button with a line of text, the best placement at an odd offset scored 0.54 to 0.78 against
        // a step's 0.86, so a step taught at such a place could never match at all - it timed out on
        // every run and read as a bad teach. The winner's eight neighbours are scored once, eight
        // placements against the ten thousand the walk has just made, and the number the threshold
        // reads - and the position the caller presses - is then the one the picture really sits at.
        // Only the winner is refined: around a placement that is already wrong, the neighbours are
        // the same wrong thing seen a pixel over.
        if (best > 0.0) {
            val fine = refineAround(
                s, sw, sampled, tMean, tEnergy, tw, th, bestX, bestY,
                keep, lattice, kept, centred
            ) { px, py ->
                prior == null || (kotlin.math.abs(px + tw / 2 - prior.x) <= prior.rx &&
                    kotlin.math.abs(py + th / 2 - prior.y) <= prior.ry)
            }
            walks += fine.scored
            if (fine.score > best) {
                best = fine.score
                bestX = fine.x
                bestY = fine.y
            }
        }
        lastWalks = walks
        if (best < threshold) return null
        // Where else did it look good? The winner's own neighbourhood is skipped - those are the
        // same thing seen a few pixels over - and what is left is read from the coarse array. It is
        // coarser than a second walk would be, by about one cell, which is the price of not paying
        // for a second scan on every frame.
        val clearX = tw / 2
        val clearY = th / 2
        val cellW = sw.toFloat() / COARSE_COLS
        val cellH = sh.toFloat() / COARSE_ROWS
        var second = -1.0
        var secondCell = -1
        for (cy in 0 until COARSE_ROWS) {
            for (cx in 0 until COARSE_COLS) {
                val x0 = (cx * cellW).toInt()
                val y0 = (cy * cellH).toInt()
                val x1 = x0 + cellW.toInt()
                val y1 = y0 + cellH.toInt()
                // The winner's own neighbourhood as a rectangle, and a real overlap test against it.
                // It used to require all four corners of the cell to be near the winner, so a cell
                // that merely straddled the neighbourhood was counted - and its best placement is
                // usually a few pixels off the winner, i.e. the winner again. The runner-up then read
                // as nearly equal to the score on a screen where the picture was unique (measured:
                // 0.9986 against 0.9999), which is exactly the number the ledger's ratio and any
                // ambiguity gate are read from. Grown by half the picture so a placement a few pixels
                // over is the same thing, and by one cell because the array keeps a whole cell's best.
                val padX = clearX + cellW.toInt() + 1
                val padY = clearY + cellH.toInt() + 1
                val overlaps = x1 >= bestX - padX && x0 <= bestX + padX &&
                    y1 >= bestY - padY && y0 <= bestY + padY
                if (overlaps) continue
                val score = coarse[cy * COARSE_COLS + cx]
                if (score > second) {
                    second = score
                    secondCell = cy * COARSE_COLS + cx
                }
            }
        }
        // The runner-up is scored the way the winner is: nine placements around the best one that cell
        // holds. Without this the two numbers are taken on different footings - the winner at the pixel
        // it sits on, the runner-up on the lattice - and two identical copies read as far apart as
        // 0.14, which is the difference between "one control" and "two" for the gate that reads them.
        if (secondCell >= 0 && coarseX[secondCell] >= 0) {
            val other = refineAround(
                s, sw, sampled, tMean, tEnergy, tw, th, coarseX[secondCell], coarseY[secondCell],
                keep, lattice, kept, centred
            ) { px, py ->
                prior == null || (kotlin.math.abs(px + tw / 2 - prior.x) <= prior.rx &&
                    kotlin.math.abs(py + th / 2 - prior.y) <= prior.ry)
            }
            walks += other.scored
            if (other.score > second) second = other.score
            lastWalks = walks
        }
        val inverse = 1f / scale
        return Match(
            x = (bestX * inverse).toInt(),
            y = (bestY * inverse).toInt(),
            runnerUpX = if (secondCell >= 0 && coarseX[secondCell] >= 0) (coarseX[secondCell] * inverse).toInt() else -1,
            runnerUpY = if (secondCell >= 0 && coarseY[secondCell] >= 0) (coarseY[secondCell] * inverse).toInt() else -1,
            width = (tw * inverse).toInt(),
            height = (th * inverse).toInt(),
            score = best,
            runnerUp = second,
            templateScale = templateScale
        )
    }

    /**
     * One array as edges: the change in brightness to the next pixel across and down, added.
     *
     * Central differences, so a one-pixel-wide line produces two edges rather than none, and clamped
     * at 255 because the walk scores a 0..255 array either way. The edges of a picture and the edges
     * of the same picture after a reskin are close; the fills are not, and that is the whole point.
     */
    fun edgeOf(grey: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        if (w < 3 || h < 3) return out
        for (y in 0 until h) {
            val y0 = if (y > 0) y - 1 else y
            val y1 = if (y < h - 1) y + 1 else y
            for (x in 0 until w) {
                val x0 = if (x > 0) x - 1 else x
                val x1 = if (x < w - 1) x + 1 else x
                val gx = grey[y * w + x1] - grey[y * w + x0]
                val gy = grey[y1 * w + x] - grey[y0 * w + x]
                val v = kotlin.math.abs(gx) + kotlin.math.abs(gy)
                out[y * w + x] = if (v > 255) 255 else v
            }
        }
        return out
    }

    /**
     * The template's pixels on the sampling grid, in the order the window walk visits them.
     *
     * Written straight into an array of the exact size. It used to fill an ArrayList of boxed
     * Integers and copy it at the end, which for a 55x55 picture is 784 objects allocated and thrown
     * away on every size the search tries - up to seven times per frame, on the thread that also feeds
     * the bot its next picture. The numbers are the same numbers; only the garbage is gone.
     */
    fun sample(template: IntArray, tw: Int, th: Int): IntArray {
        val cols = (tw + SAMPLE_STEP - 1) / SAMPLE_STEP
        val rows = (th + SAMPLE_STEP - 1) / SAMPLE_STEP
        val out = IntArray(cols * rows)
        var i = 0
        var y = 0
        while (y < th) {
            var x = 0
            while (x < tw) {
                out[i++] = template[y * tw + x]
                x += SAMPLE_STEP
            }
            y += SAMPLE_STEP
        }
        return out
    }

    /**
     * The mask on the same grid as the picture: true where the pixel is kept.
     *
     * The mask is shrunk the same way the picture is, so a kept pixel here covers the same screen
     * area as the picture pixel it sits beside. A picture taught on a button that carries a count
     * gets a hole where the count was, and the count can be any number on a run.
     */
    private fun sampleMask(mask: Bitmap, tw: Int, th: Int): BooleanArray {
        val small = shrink(mask, tw, th)
        val cols = (tw + SAMPLE_STEP - 1) / SAMPLE_STEP
        val rows = (th + SAMPLE_STEP - 1) / SAMPLE_STEP
        // A BooleanArray is a byte array underneath, so this is one allocation rather than one per
        // kept sample plus a boxed Boolean each.
        val out = BooleanArray(cols * rows)
        var i = 0
        var y = 0
        while (y < th) {
            var x = 0
            while (x < tw) {
                out[i++] = small[y * tw + x] >= 128
                x += SAMPLE_STEP
            }
            y += SAMPLE_STEP
        }
        return out
    }

    /** Below this many kept samples a mask is too holey to be believed, and is not used. */
    private const val MIN_KEPT_SAMPLES = 24

    /**
     * How much of the picture's own contrast a window has to carry before its score means anything.
     *
     * Below this the window is being rescaled from noise: the score is normalised by the window's own
     * deviation, so a faint window reaches full contrast no matter how little of the picture it holds,
     * and a decoy ties with the truth. 0.15 in variance is about 0.39 in amplitude - a control drawn
     * nearly forty percent fainter still scores, one drawn to a tenth does not.
     */
    private const val MIN_RELATIVE_VARIANCE = 0.15

    /** How many points across the winning placement the colour check reads. */
    private const val CHROMA_GRID = 24

    /** What [lastRefusal] says when the winner was the right shape in the wrong colour. */
    const val COLOUR_REFUSAL = "colour"

    /**
     * A refusal with its own word: the picture is on the screen more than once and nothing says which
     * one is his. Not a miss - a miss says the picture is not there - so a ledger line can tell them
     * apart, and a refusal never raises a threshold or benches a row.
     */
    const val AMBIGUITY_REFUSAL = "ambiguous"

    /**
     * The same refusal with a different cause: two placements on the screen and no taught press point.
     *
     * [AMBIGUITY_REFUSAL] is a measurement - the taught point exists and nothing inside its window
     * cleared the threshold. This one is a fact about the file, and the repair it needs is a press,
     * not a new picture. Kept out of the miss statistics for the same reason.
     */
    const val NO_ANCHOR_REFUSAL = "ambiguous-no-anchor"

    /**
     * Does the winning placement have the right colour, not only the right brightness?
     *
     * [scoreAt] subtracts the mean and divides by the standard deviation, so it cannot see a change
     * of the form a*x+b: a red item and a green one of the same brightness score exactly 1.0 against
     * each other, and the winner is then decided by position instead of by being the right thing.
     * Underwater scenes and shop screens are full of same-shape, same-brightness pairs - gold beside
     * silver, an enabled button beside the greyed one, locked beside open.
     *
     * So the winning placement, and only it, is read again for colour. Both the placement and the
     * picture are resampled to a small grid, the brightness is thrown away, and the two chroma planes
     * (R-G and G-B) are correlated on their own. A global tint cancels in the mean subtraction, and a
     * plane with no variance at all is a plane with no opinion, which is a pass rather than a refusal:
     * that mirrors the variance floor in [scoreAt], where a window with no contrast cannot be a find.
     *
     * The answer is -1..1, averaged over the planes that had an opinion, and 1.0 when neither did.
     */
    fun colourScore(screen: Bitmap, template: Bitmap, match: Match): Double {
        // A placement the screen does not contain cannot be judged, and a check that cannot be made
        // must never be the reason a step is refused.
        if (match.width < 2 || match.height < 2) return 1.0
        if (match.x < 0 || match.y < 0) return 1.0
        if (match.x + match.width > screen.width || match.y + match.height > screen.height) return 1.0
        if (template.width < 1 || template.height < 1) return 1.0
        val g = CHROMA_GRID
        val n = g * g
        val screenPlanes = Array(2) { DoubleArray(n) }
        val templatePlanes = Array(2) { DoubleArray(n) }
        for (j in 0 until g) {
            val sy = match.y + ((j + 0.5) * match.height / g).toInt().coerceIn(0, match.height - 1)
            val ty = ((j + 0.5) * template.height / g).toInt().coerceIn(0, template.height - 1)
            for (i in 0 until g) {
                val sx = match.x + ((i + 0.5) * match.width / g).toInt().coerceIn(0, match.width - 1)
                val tx = ((i + 0.5) * template.width / g).toInt().coerceIn(0, template.width - 1)
                val s = screen.getPixel(sx, sy)
                val t = template.getPixel(tx, ty)
                val k = j * g + i
                screenPlanes[0][k] = ((s shr 16 and 0xFF) - (s shr 8 and 0xFF)).toDouble()
                screenPlanes[1][k] = ((s shr 8 and 0xFF) - (s and 0xFF)).toDouble()
                templatePlanes[0][k] = ((t shr 16 and 0xFF) - (t shr 8 and 0xFF)).toDouble()
                templatePlanes[1][k] = ((t shr 8 and 0xFF) - (t and 0xFF)).toDouble()
            }
        }
        var total = 0.0
        var planes = 0
        for (p in 0..1) {
            val c = correlate(screenPlanes[p], templatePlanes[p]) ?: continue
            total += c
            planes++
        }
        if (planes == 0) return 1.0
        return total / planes
    }

    /**
     * The mean colour of a placement, as the two differences the chroma check already uses: red minus
     * green, and green minus blue. Null when the placement is not wholly on the screen.
     *
     * This is not [colourScore] and it is not a replacement for it. colourScore answers "is this the
     * colour I taught", correlates the two planes, and returns 1.0 when it cannot judge - which is
     * the right rule for a veto, because a check that cannot be made must never refuse a step. But
     * that same rule reads as agreement when the question is whether two placements are the same
     * thing: a flat-coloured control has one constant chroma plane, correlate abstains on it, and two
     * placements in completely different colours both come back 1.0. Measured on the fixture: a red
     * control and a blue one of the same shape read 1.000 and 1.000 through colourScore, a separation
     * of 0.000, while their mean colours are 90 apart in red-minus-green and 90 apart the other way.
     *
     * So this answers the other question, and nothing uses it except the ambiguity gate.
     */
    fun chromaOf(screen: Bitmap, match: Match): DoubleArray? {
        if (match.width < 2 || match.height < 2) return null
        if (match.x < 0 || match.y < 0) return null
        if (match.x + match.width > screen.width || match.y + match.height > screen.height) return null
        val g = CHROMA_GRID
        var rg = 0.0
        var gb = 0.0
        var n = 0
        for (j in 0 until g) {
            val sy = match.y + ((j + 0.5) * match.height / g).toInt().coerceIn(0, match.height - 1)
            for (i in 0 until g) {
                val sx = match.x + ((i + 0.5) * match.width / g).toInt().coerceIn(0, match.width - 1)
                val s = screen.getPixel(sx, sy)
                val r = s shr 16 and 0xFF
                val gr = s shr 8 and 0xFF
                val b = s and 0xFF
                rg += (r - gr).toDouble()
                gb += (gr - b).toDouble()
                n++
            }
        }
        if (n == 0) return null
        return doubleArrayOf(rg / n, gb / n)
    }

    /** The mean colour of a whole picture, in the same two numbers [chromaOf] returns for a placement. */
    fun meanChroma(template: Bitmap): DoubleArray? {
        if (template.width < 2 || template.height < 2) return null
        val g = CHROMA_GRID
        var rg = 0.0
        var gb = 0.0
        for (j in 0 until g) {
            val y = ((j + 0.5) * template.height / g).toInt().coerceIn(0, template.height - 1)
            for (i in 0 until g) {
                val x = ((i + 0.5) * template.width / g).toInt().coerceIn(0, template.width - 1)
                val c = template.getPixel(x, y)
                rg += ((c shr 16 and 0xFF) - (c shr 8 and 0xFF)).toDouble()
                gb += ((c shr 8 and 0xFF) - (c and 0xFF)).toDouble()
            }
        }
        val n = g * g
        return doubleArrayOf(rg / n, gb / n)
    }

    /**
     * How far a placement's colour is from the picture's, as a plain distance between their mean
     * chroma: red-minus-green and green-minus-blue. -1 when either cannot be read.
     *
     * This is the reading that does not abstain. colourScore correlates the two planes and answers 1.0
     * when it cannot judge, which is right for a veto that must never refuse a step on a check it could
     * not make - but wrong for a guard deciding whether two things are the same colour, where an
     * abstention reads as "the same". Measured on the fixtures: the same colour 0 apart, a copy at 70%
     * brightness 38.2, a red face against a blue one 153.2.
     */
    fun colourDistance(screen: Bitmap, template: Bitmap, match: Match): Double {
        val mine = chromaOf(screen, match) ?: return -1.0
        val theirs = meanChroma(template) ?: return -1.0
        val dr = mine[0] - theirs[0]
        val dg = mine[1] - theirs[1]
        return kotlin.math.sqrt(dr * dr + dg * dg)
    }

    /**
     * Normalised correlation of two planes, or null when either has no contrast to correlate.
     *
     * The floor is the same shape as the one in [scoreAt]: a plane whose variance is at the noise
     * level says nothing about colour, and saying nothing is not a refusal.
     */
    private fun correlate(a: DoubleArray, b: DoubleArray): Double? {
        if (a.size != b.size || a.isEmpty()) return null
        var ma = 0.0
        var mb = 0.0
        for (k in a.indices) {
            ma += a[k]
            mb += b[k]
        }
        ma /= a.size
        mb /= b.size
        var dot = 0.0
        var ea = 0.0
        var eb = 0.0
        for (k in a.indices) {
            val da = a[k] - ma
            val db = b[k] - mb
            dot += da * db
            ea += da * da
            eb += db * db
        }
        if (ea / a.size <= 1.0 || eb / b.size <= 1.0) return null
        val denom = kotlin.math.sqrt(ea * eb)
        if (denom <= 0.0) return null
        return dot / denom
    }

    /**
     * Normalised cross-correlation of one placement, 1.0 when the window is the template.
     *
     * Pure, and taking plain brightness arrays, so the arithmetic can be tested without a bitmap -
     * which is exactly what was missing when the normaliser was wrong.
     */
    /** A placement and its score, as [refineAround] answers. */
    class Best(val score: Double, val x: Int, val y: Int, val scored: Int)

    /**
     * The best placement in the nine around one lattice point, including that point.
     *
     * The walk only visits every [SAMPLE_STEP]-th pixel, so its winner can be up to a pixel off the
     * picture in each direction. On a picture with detail that is most of the score: a button with a
     * line of text pasted at an odd offset scored 0.54 to 0.78 on the walk's best placement, against
     * 1.000 on the placement it actually sits at, and a step needs 0.86. Nine placements here against
     * the walk's ten thousand is what turns that into a find.
     *
     * [scored] is how many placements this actually cost, so the count a test reads for the walk
     * stays the count the walk really made.
     *
     * [allowed] is the prior: the same test the walk applies, so a refinement cannot walk back out
     * of the neighbourhood the search was told to stay in.
     */
    fun refineAround(
        screen: IntArray,
        screenWidth: Int,
        sampled: IntArray,
        templateMean: Double,
        templateEnergy: Double,
        tw: Int,
        th: Int,
        startX: Int,
        startY: Int,
        keep: BooleanArray? = null,
        lattice: Lattice? = null,
        wantedCount: Int = -1,
        centred: DoubleArray? = null,
        allowed: (Int, Int) -> Boolean = { _, _ -> true }
    ): Best {
        var bestScore = scoreAt(
            screen, screenWidth, sampled, templateMean, templateEnergy, tw, th, startX, startY,
            keep, lattice, wantedCount, centred
        )
        var bestX = startX
        var bestY = startY
        var scored = 0
        val maxX = screenWidth - tw
        val maxY = screen.size / screenWidth - th
        for (dy in -1..1) {
            for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val x = startX + dx
                val y = startY + dy
                if (x < 0 || y < 0 || x > maxX || y > maxY) continue
                if (!allowed(x, y)) continue
                scored++
                val score = scoreAt(
                    screen, screenWidth, sampled, templateMean, templateEnergy, tw, th, x, y,
                    keep, lattice, wantedCount, centred
                )
                if (score > bestScore) {
                    bestScore = score
                    bestX = x
                    bestY = y
                }
            }
        }
        return Best(bestScore, bestX, bestY, scored)
    }

    fun scoreAt(
        screen: IntArray,
        screenWidth: Int,
        sampled: IntArray,
        templateMean: Double,
        templateEnergy: Double,
        tw: Int,
        th: Int,
        x: Int,
        y: Int,
        keep: BooleanArray? = null,
        lattice: Lattice? = null,
        wantedCount: Int = -1,
        centred: DoubleArray? = null
    ): Double {
        if (sampled.isEmpty() || templateEnergy <= 0.0) return -1.0
        val wanted = if (keep == null) sampled.size else if (wantedCount >= 0) wantedCount else keep.count { it }
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        val nx = (tw + SAMPLE_STEP - 1) / SAMPLE_STEP
        val ny = (th + SAMPLE_STEP - 1) / SAMPLE_STEP
        // Four reads instead of a pass, when there is no mask to leave holes in the patch. The
        // lattice is built on the same lattice the walk samples, so this is the same sum.
        var ti = 0
        var y2 = 0
        // The dot product is accumulated in this same walk - see the note where it is used below.
        var dotRaw = 0.0
        var sumT = 0.0
        val sums = lattice
        val latticeHit = sums != null && keep == null && x % SAMPLE_STEP == 0 && y % SAMPLE_STEP == 0 &&
            x / SAMPLE_STEP + nx <= sums.cols && y / SAMPLE_STEP + ny <= sums.rows
        if (latticeHit) {
            sum = sums!!.sum(x / SAMPLE_STEP, y / SAMPLE_STEP, nx, ny)
            sumSq = sums.square(x / SAMPLE_STEP, y / SAMPLE_STEP, nx, ny)
            count = nx * ny
        } else {
            while (y2 < th) {
                var x2 = 0
                while (x2 < tw) {
                    if (keep == null || keep[ti]) {
                        val v = screen[(y + y2) * screenWidth + (x + x2)].toDouble()
                        val t = if (centred != null) centred[ti] else sampled[ti] - templateMean
                        sum += v
                        sumSq += v * v
                        dotRaw += v * t
                        sumT += t
                        count++
                    }
                    ti++
                    x2 += SAMPLE_STEP
                }
                y2 += SAMPLE_STEP
            }
        }
        if (count == 0 || count != wanted) return -1.0
        val mean = sum / count
        val variance = sumSq / count - mean * mean
        if (variance <= 1.0) return -1.0
        // A window carrying a fraction of the picture's contrast is not a weaker match, it is no match
        // at all: the score divides by the window's own deviation, so a window holding 3% of the
        // picture's energy is rescaled to full contrast and any two faint patterns correlate perfectly.
        // Measured by the recognition track: 1.000 at the true place and 0.998 at a decoy on a mask
        // that kept 3% of the contrast. No threshold on the score can separate those two, because the
        // score is not measuring anything - so the placement is refused before the score is computed.
        // The template's own variance is templateEnergy over the same count, so the floor is relative
        // and a step whose mask is thin today is covered without being re-taught.
        val templateVariance = templateEnergy / count
        if (variance < MIN_RELATIVE_VARIANCE * templateVariance) return -1.0
        // One walk, not two. The product is Σ (v - mean)·t = Σ v·t - mean·Σ t, and Σ t over the kept
        // cells is zero by construction: centred is sampled - tMean, and tMean is the mean over exactly
        // those cells, so the same pass that sums the window can sum the product and the template's own
        // total. Same algebra, same score - measured against the two-pass form over 12,000 placements of
        // random screens, pictures and masks, the worst difference was 8.6e-16, the last bit of a double
        // rather than anything a threshold can read - and 54% of the work: 1,512ns a placement became
        // 692ns on the JVM. A masked look is the expensive look (no four-read lattice for it), and an
        // absent step is twelve thousand of these, so this is the half of the search that was being
        // paid twice.
        //
        // The lattice path keeps its own walk: there the four reads have already answered the sum and
        // the sum of squares, so the walk is the product and nothing else.
        val dot = if (latticeHit) {
            ti = 0
            y2 = 0
            var d = 0.0
            while (y2 < th) {
                var x2 = 0
                while (x2 < tw) {
                    // The template's side of the product is the same number at every placement, so
                    // the caller can hand it over already subtracted from its own mean.
                    val t = if (centred != null) centred[ti] else sampled[ti] - templateMean
                    d += (screen[(y + y2) * screenWidth + (x + x2)] - mean) * t
                    ti++
                    x2 += SAMPLE_STEP
                }
                y2 += SAMPLE_STEP
            }
            d
        } else {
            dotRaw - mean * sumT
        }
        return dot / kotlin.math.sqrt(variance * count * templateEnergy)
    }

    /** [shrinkBright] of a whole bitmap: one read, then the same averaging pass. */
    private fun shrink(bitmap: Bitmap, dw: Int, dh: Int): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return shrinkBright(pixels, w, h, dw, dh)
    }

    /**
     * The bitmap's brightness averaged down to [dw] x [dh]: each output pixel is the mean of the
     * source pixels it covers.
     *
     * It used to go through Bitmap.createScaledBitmap(..., false), which keeps one pixel out of
     * every block and throws the rest away. At this ratio - a 640-wide capture to 180, and a 76-wide
     * picture to 21 - that is a 3.5 x 3.5 block per output pixel, and the pixel kept is a different
     * one in the screen than in the picture cut out of the same screen. Measured on his own frame,
     * an exact crop of the gold button scored 0.859 against a 0.86 threshold, so the step would have
     * failed on the frame it was taught on; averaging both sides scores 0.979. A picture of its own
     * screen has to score like one, whatever the ratio.
     *
     * Pure and taking plain pixels, so the resampling can be tested without a bitmap.
     */
    fun shrinkBright(pixels: IntArray, w: Int, h: Int, dw: Int, dh: Int): IntArray =
        reduce(pixels, w, h, dw, dh) { c -> greyOf(c) }

    /** [reduce] over values that are already brightness, which is how the screen is read once. */
    private fun average(grey: IntArray, w: Int, h: Int, dw: Int, dh: Int): IntArray =
        reduce(grey, w, h, dw, dh) { v -> v }

    /** A bitmap's pixels as brightness, one pass, so a search reads the screen once. */
    private fun brightness(pixels: IntArray): IntArray = IntArray(pixels.size) { i -> greyOf(pixels[i]) }


    private fun greyOf(c: Int): Int =
        (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 151 + (c and 0xFF) * 28) shr 8

    /** Each output value is the mean of the source values it covers, through [map]. */
    private inline fun reduce(
        pixels: IntArray,
        w: Int,
        h: Int,
        dw: Int,
        dh: Int,
        map: (Int) -> Int
    ): IntArray {
        val out = IntArray(dw * dh)
        if (w <= 0 || h <= 0 || dw <= 0 || dh <= 0) return out
        val xs = IntArray(dw + 1) { i -> (i.toLong() * w / dw).toInt() }
        val ys = IntArray(dh + 1) { j -> (j.toLong() * h / dh).toInt() }
        val sum = LongArray(dw * dh)
        // The count per cell is (how many source columns it spans) x (how many rows), and both come from xs and
        // ys alone: it was accumulated into a third LongArray on every grid build - 575 KB per frame - to hold
        // a product of two numbers the loop already had. The division below is the same division.
        val spanX = IntArray(dw) { i -> maxOf(xs[i + 1], xs[i] + 1).coerceAtMost(w) - xs[i] }
        val spanY = IntArray(dh) { j -> maxOf(ys[j + 1], ys[j] + 1).coerceAtMost(h) - ys[j] }
        for (j in 0 until dh) {
            val y0 = ys[j]
            val y1 = maxOf(ys[j + 1], y0 + 1).coerceAtMost(h)
            for (y in y0 until y1) {
                val row = y * w
                for (i in 0 until dw) {
                    val x0 = xs[i]
                    val x1 = maxOf(xs[i + 1], x0 + 1).coerceAtMost(w)
                    var add = 0
                    for (x in x0 until x1) add += map(pixels[row + x])
                    val k = j * dw + i
                    sum[k] += add.toLong()
                }
            }
        }
        for (j in 0 until dh) {
            for (i in 0 until dw) {
                val k = j * dw + i
                out[k] = (sum[k] / maxOf(spanX[i].toLong() * spanY[j].toLong(), 1L)).toInt()
            }
        }
        return out
    }
}
