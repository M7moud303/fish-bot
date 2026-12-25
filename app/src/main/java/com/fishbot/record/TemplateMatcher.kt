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
    /** The multiple of the picture's own size that found it, so two attempts can be compared. */
    val templateScale: Float = 1f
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
    private const val SAMPLE_STEP = 2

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
    class Screen(private val bitmap: Bitmap) {
        private var grey: IntArray? = null
        private var grid: IntArray? = null
        val width: Int = bitmap.width
        val height: Int = bitmap.height

        /** How many screen pixels one grid pixel is. */
        val gridScale: Float = WORK_WIDTH.toFloat() / width

        /** The working grid's width: [WORK_WIDTH], whatever the capture's own size. */
        val gridWidth: Int = WORK_WIDTH

        /** The grid's height, so the screen's aspect is kept rather than stretched. */
        val gridHeight: Int = (height * gridScale).toInt().coerceAtLeast(1)

        /** The screen as brightness, read on first use so a look that is never taken costs nothing. */
        fun brightness(): IntArray {
            grey?.let { return it }
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val out = TemplateMatcher.brightness(pixels)
            grey = out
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
            grid?.let { return it }
            val out = average(brightness(), width, height, gridWidth, gridHeight)
            grid = out
            return out
        }
    }

    fun findTolerant(screen: Bitmap, template: Bitmap, threshold: Double, mask: Bitmap? = null): Match? =
        findTolerant(Screen(screen), template, threshold, mask)

    fun findTolerant(screen: Screen, template: Bitmap, threshold: Double, mask: Bitmap? = null): Match? {
        findIn(screen, template, threshold, mask)?.let { return it }
        val side = (minOf(template.width, template.height) * 0.6f).toInt()
        if (side < 16 || side >= template.width || side >= template.height) return null
        val left = (template.width - side) / 2
        val top = (template.height - side) / 2
        val centre = try {
            Bitmap.createBitmap(template, left, top, side, side)
        } catch (e: Throwable) {
            return null
        }
        // The centre is a different picture, so it has no mask: the step's mask belongs to the whole
        // picture and its size would not match this one anyway.
        val match = findIn(screen, centre, threshold, null)
        centre.recycle()
        return match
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
    fun find(screen: Bitmap, template: Bitmap, threshold: Double, mask: Bitmap? = null): Match? =
        find(Screen(screen), template, threshold, mask)

    fun find(screen: Screen, template: Bitmap, threshold: Double, mask: Bitmap? = null): Match? {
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
        return findIn(screen, template, threshold, mask)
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
        mask: Bitmap?
    ): Match? {
        findAtScale(screen, template, threshold, mask, 1f)?.let { return it }
        for (tryScale in TEMPLATE_SCALES) {
            findAtScale(screen, template, threshold, mask, tryScale)?.let { return it }
        }
        return null
    }

    /** One route of the chain: the picture at one size, over the grid the screen already has. */
    private fun findAtScale(
        screen: Screen,
        template: Bitmap,
        threshold: Double,
        mask: Bitmap?,
        templateScale: Float
    ): Match? = findAt(
        screen.grid(), screen.gridWidth, screen.gridHeight, screen.gridScale,
        template, threshold, templateScale, mask
    )

    /** Which route found the step. The log says it, so a flow that only works one way is visible. */
    enum class Route(val label: String) {
        /** The picture at its own size, at the step's threshold. The answer when it hits. */
        EXACT("exact"),

        /** The same picture at one of the sizes a capture can be cut at. */
        SCALED("scaled"),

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
        targets: (() -> List<Target>)? = null
    ): Found? {
        findAtScale(screen, template, threshold, mask, 1f)?.let { return Found(it, Route.EXACT) }
        for (tryScale in TEMPLATE_SCALES) {
            findAtScale(screen, template, threshold, mask, tryScale)?.let {
                return Found(it, Route.SCALED)
            }
        }
        if (!label.isNullOrBlank() && targets != null) {
            val wanted = normaliseLabel(label)
            if (wanted.isNotEmpty()) {
                val hit = targets().firstOrNull { sameLabel(normaliseLabel(it.text), wanted) }
                if (hit != null) {
                    // A control's own rectangle, with no score to argue about: the tree said this is
                    // the label, and the score is what a picture match would have given a perfect one.
                    return Found(
                        Match(hit.left, hit.top, hit.width, hit.height, 1.0, -1.0, 1f),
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
        mask: Bitmap?
    ): Match? {
        val tw = (template.width * templateScale * scale).toInt().coerceAtLeast(3)
        val th = (template.height * templateScale * scale).toInt().coerceAtLeast(3)
        if (tw >= sw || th >= sh) return null

        val t = shrink(template, tw, th)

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
        if (keep != null) {
            var kept = 0
            for (k in keep.indices) if (keep[k]) kept++
            // A mask that ignores nearly everything would match anything: it is not used.
            if (kept < MIN_KEPT_SAMPLES) {
                return findAt(s, sw, sh, scale, template, threshold, templateScale, null)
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

        // The best score per coarse cell, written during the one walk. The runner-up is then the
        // best cell that is not the winner's own neighbourhood, read out of this array instead of
        // walking the grid a second time: a second walk cost most of another scan on the capture
        // thread for a number nothing reads yet.
        val coarse = DoubleArray(COARSE_COLS * COARSE_ROWS) { -1.0 }
        var best = -1.0
        var bestX = 0
        var bestY = 0
        for (y in 0..(sh - th) step SAMPLE_STEP) {
            for (x in 0..(sw - tw) step SAMPLE_STEP) {
                val score = scoreAt(s, sw, sampled, tMean, tEnergy, tw, th, x, y, keep)
                if (score > best) {
                    best = score
                    bestX = x
                    bestY = y
                }
                val cell = (y * COARSE_ROWS / sh) * COARSE_COLS + (x * COARSE_COLS / sw)
                if (score > coarse[cell]) coarse[cell] = score
            }
        }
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
        for (cy in 0 until COARSE_ROWS) {
            for (cx in 0 until COARSE_COLS) {
                val x0 = (cx * cellW).toInt()
                val y0 = (cy * cellH).toInt()
                val x1 = x0 + cellW.toInt()
                val y1 = y0 + cellH.toInt()
                val overlaps = kotlin.math.abs(x0 - bestX) < clearX + cellW.toInt() &&
                    kotlin.math.abs(y0 - bestY) < clearY + cellH.toInt() &&
                    kotlin.math.abs(x1 - bestX) < clearX + cellW.toInt() &&
                    kotlin.math.abs(y1 - bestY) < clearY + cellH.toInt()
                if (overlaps) continue
                val score = coarse[cy * COARSE_COLS + cx]
                if (score > second) second = score
            }
        }
        val inverse = 1f / scale
        return Match(
            x = (bestX * inverse).toInt(),
            y = (bestY * inverse).toInt(),
            width = (tw * inverse).toInt(),
            height = (th * inverse).toInt(),
            score = best,
            runnerUp = second,
            templateScale = templateScale
        )
    }

    /** The template's pixels on the sampling grid, in the order the window walk visits them. */
    fun sample(template: IntArray, tw: Int, th: Int): IntArray {
        val out = ArrayList<Int>((tw / SAMPLE_STEP + 1) * (th / SAMPLE_STEP + 1))
        var y = 0
        while (y < th) {
            var x = 0
            while (x < tw) {
                out.add(template[y * tw + x])
                x += SAMPLE_STEP
            }
            y += SAMPLE_STEP
        }
        return out.toIntArray()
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
        val out = ArrayList<Boolean>((tw / SAMPLE_STEP + 1) * (th / SAMPLE_STEP + 1))
        var y = 0
        while (y < th) {
            var x = 0
            while (x < tw) {
                out.add(small[y * tw + x] >= 128)
                x += SAMPLE_STEP
            }
            y += SAMPLE_STEP
        }
        return out.toBooleanArray()
    }

    /** Below this many kept samples a mask is too holey to be believed, and is not used. */
    private const val MIN_KEPT_SAMPLES = 24

    /**
     * Normalised cross-correlation of one placement, 1.0 when the window is the template.
     *
     * Pure, and taking plain brightness arrays, so the arithmetic can be tested without a bitmap -
     * which is exactly what was missing when the normaliser was wrong.
     */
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
        keep: BooleanArray? = null
    ): Double {
        if (sampled.isEmpty() || templateEnergy <= 0.0) return -1.0
        val wanted = if (keep == null) sampled.size else keep.count { it }
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        var ti = 0
        var y2 = 0
        while (y2 < th) {
            var x2 = 0
            while (x2 < tw) {
                if (keep == null || keep[ti]) {
                    val v = screen[(y + y2) * screenWidth + (x + x2)].toDouble()
                    sum += v
                    sumSq += v * v
                    count++
                }
                ti++
                x2 += SAMPLE_STEP
            }
            y2 += SAMPLE_STEP
        }
        if (count == 0 || count != wanted) return -1.0
        val mean = sum / count
        val variance = sumSq / count - mean * mean
        if (variance <= 1.0) return -1.0
        var dot = 0.0
        ti = 0
        y2 = 0
        while (y2 < th) {
            var x2 = 0
            while (x2 < tw) {
                if (keep == null || keep[ti]) {
                    dot += (screen[(y + y2) * screenWidth + (x + x2)] - mean) * (sampled[ti] - templateMean)
                }
                ti++
                x2 += SAMPLE_STEP
            }
            y2 += SAMPLE_STEP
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
        val count = LongArray(dw * dh)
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
                    count[k] += (x1 - x0).toLong()
                }
            }
        }
        for (k in out.indices) out[k] = (sum[k] / maxOf(count[k], 1L)).toInt()
        return out
    }
}
