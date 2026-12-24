package com.fishbot.safety

/**
 * The small dark plate that carries a slot's numbers, found as a shape.
 *
 * Each of the four element slots shows what it costs and what he owns, on a little dark rounded
 * plate at the slot's bottom right. Reading those numbers is what decides whether the slot can be
 * used at all, and the numbers cannot be read until the plate is found.
 *
 * It is not found by looking at a fixed corner: the slot's own art runs into that corner, and a
 * corner offset lands on a shell or a purple case as often as on the plate. What tells the plate
 * apart is that it is the one small, dark, even patch in that corner, so that is what is searched
 * for - the darkest even window of about the right size, inside the bottom right of the slot.
 */
object BadgePlate {

    /** The plate as it appears on a 58 pixel slot, measured from his own screenshot. */
    private const val BASE_W = 18
    private const val BASE_H = 11
    private const val BASE_SLOT = 58f

    data class Plate(val x: Int, val y: Int, val width: Int, val height: Int)

    /**
     * The plate inside one slot, or null when the slot holds nothing that looks like one.
     *
     * [pixels] is the slot's own crop, row by row, [width] by [height]. The search covers the
     * bottom right of the slot and stops short of its edge, because the border is bright and would
     * never be mistaken for the plate but would push a window off the crop.
     */
    fun find(pixels: IntArray, width: Int, height: Int): Plate? {
        if (width < 12 || height < 12 || pixels.size < width * height) return null
        val scale = width / BASE_SLOT
        val plateW = (BASE_W * scale).toInt().coerceAtLeast(6)
        val plateH = (BASE_H * scale).toInt().coerceAtLeast(4)
        if (plateW >= width || plateH >= height) return null
        val fromX = (width * 0.5f).toInt()
        val fromY = (height * 0.5f).toInt()
        var best: Plate? = null
        var bestScore = Double.MAX_VALUE
        var y = fromY
        while (y <= height - plateH) {
            var x = fromX
            while (x <= width - plateW) {
                val score = even(pixels, width, x, y, plateW, plateH)
                if (score < bestScore) {
                    bestScore = score
                    best = Plate(x, y, plateW, plateH)
                }
                x += 1
            }
            y += 1
        }
        // A plate that is not dark is not a plate: on a slot with nothing drawn on it the darkest
        // patch is the art itself, and reading digits off that would be inventing them.
        return if (bestScore <= DARK_ENOUGH) best else null
    }

    /** How dark and how even a window is; lower is more like the plate. */
    private fun even(pixels: IntArray, width: Int, x: Int, y: Int, w: Int, h: Int): Double {
        var sum = 0.0
        var spread = 0.0
        var count = 0
        for (row in y until y + h) {
            val base = row * width
            for (col in x until x + w) {
                val p = pixels[base + col]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                sum += (r + g + b) / 3.0
                spread += (maxOf(r, g, b) - minOf(r, g, b)).toDouble()
                count++
            }
        }
        if (count == 0) return Double.MAX_VALUE
        return sum / count + 0.6 * (spread / count)
    }

    /** His frame's plates sit at 71 to 81 brightness with a little colour in them. */
    private const val DARK_ENOUGH = 120.0
}
