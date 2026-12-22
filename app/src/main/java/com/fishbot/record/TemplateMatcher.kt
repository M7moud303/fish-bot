package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.Bitmap

/** Where a reference image was found, in the screen bitmap's own pixels. */
data class Match(val x: Int, val y: Int, val width: Int, val height: Int, val score: Double) {
    val centerX: Float get() = x + width / 2f
    val centerY: Float get() = y + height / 2f
}

/**
 * Finds a small reference image inside a screenshot without any library: both are scaled down to a
 * small working width, turned into brightness, and compared with a normalised difference score on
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
    fun findTolerant(screen: Bitmap, template: Bitmap, threshold: Double): Match? {
        find(screen, template, threshold)?.let { return it }
        val side = (minOf(template.width, template.height) * 0.6f).toInt()
        if (side < 16 || side >= template.width || side >= template.height) return null
        val left = (template.width - side) / 2
        val top = (template.height - side) / 2
        val centre = try {
            Bitmap.createBitmap(template, left, top, side, side)
        } catch (e: Throwable) {
            return null
        }
        val match = find(screen, centre, threshold)
        centre.recycle()
        return match
    }

    /** Best match of [template] inside [screen], or null when nothing scores above [threshold]. */
    fun find(screen: Bitmap, template: Bitmap, threshold: Double): Match? {
        val scale = WORK_WIDTH.toFloat() / screen.width
        val sw = WORK_WIDTH
        val sh = (screen.height * scale).toInt().coerceAtLeast(1)
        val tw = (template.width * scale).toInt().coerceAtLeast(3)
        val th = (template.height * scale).toInt().coerceAtLeast(3)
        if (tw >= sw || th >= sh) return null

        val smallScreen = Bitmap.createScaledBitmap(screen, sw, sh, false)
        val smallTemplate = Bitmap.createScaledBitmap(template, tw, th, false)
        val s = brightness(smallScreen, sw, sh)
        val t = brightness(smallTemplate, tw, th)
        if (smallScreen !== screen) smallScreen.recycle()
        smallTemplate.recycle()

        // Normalise the template so a dark or bright screen cannot inflate the score.
        var tMean = 0.0
        for (v in t) tMean += v
        tMean /= t.size
        var tEnergy = 0.0
        for (v in t) {
            val d = v - tMean
            tEnergy += d * d
        }
        if (tEnergy <= 0.0) return null

        var best = -1.0
        var bestX = 0
        var bestY = 0
        for (y in 0..(sh - th) step SAMPLE_STEP) {
            for (x in 0..(sw - tw) step SAMPLE_STEP) {
                var sum = 0.0
                var sumSq = 0.0
                var count = 0
                var ti = 0
                var y2 = 0
                while (y2 < th) {
                    var x2 = 0
                    while (x2 < tw) {
                        val v = s[(y + y2) * sw + (x + x2)].toDouble()
                        sum += v
                        sumSq += v * v
                        count++
                        ti++
                        x2 += SAMPLE_STEP
                    }
                    y2 += SAMPLE_STEP
                }
                if (count == 0) continue
                val mean = sum / count
                val variance = sumSq / count - mean * mean
                if (variance <= 1.0) continue

                var dot = 0.0
                ti = 0
                y2 = 0
                while (y2 < th) {
                    var x2 = 0
                    while (x2 < tw) {
                        dot += (s[(y + y2) * sw + (x + x2)] - mean) * (t[ti] - tMean)
                        ti++
                        x2 += SAMPLE_STEP
                    }
                    y2 += SAMPLE_STEP
                }
                val score = dot / kotlin.math.sqrt(variance * count * tEnergy)
                if (score > best) {
                    best = score
                    bestX = x
                    bestY = y
                }
            }
        }
        if (best < threshold) return null
        val inverse = 1f / scale
        return Match(
            x = (bestX * inverse).toInt(),
            y = (bestY * inverse).toInt(),
            width = (tw * inverse).toInt(),
            height = (th * inverse).toInt(),
            score = best
        )
    }

    private fun brightness(bitmap: Bitmap, w: Int, h: Int): IntArray {
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            out[i] = (r * 77 + g * 151 + b * 28) shr 8
        }
        return out
    }
}
