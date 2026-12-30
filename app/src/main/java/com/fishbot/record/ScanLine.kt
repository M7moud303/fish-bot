package com.fishbot.record

/**
 * The line a scan writes when it found the hub's events, with the size each picture was found at.
 *
 * The line is what a log from his phone is read for, and the question it has to answer is whether the sweep
 * found the row at the picture's own size or on a guessed one: a picture taught on another phone's capture is
 * found at ×2.00, and whether the sweep keeps asking there is the whole difference between one walk of the
 * frame and seven. No marker is the picture's own size, which is the ordinary case and has to keep the
 * ordinary shape of the line: «لاقيت 2 حدث: صيد, برج (×2.00)».
 *
 * Here rather than inline, because two rules in it are worth a test that needs no phone: the tolerance that
 * decides "its own size", and the decimal mark. The second one is not cosmetic - the phone is Arabic, and a
 * number formatted in the default locale prints «٢٫٠٠», which is a size the log cannot be read for.
 */
object ScanLine {

    /** How close to 1.0 a size has to be before the line calls it the picture's own. */
    const val OWN = 0.01f

    fun of(found: List<Pair<String, Float>>): String =
        found.joinToString(", ") { (name, scale) ->
            if (kotlin.math.abs(scale - 1f) < OWN) {
                name
            } else {
                // Locale.US on purpose: one decimal mark in every log, whatever the phone is set to.
                name + " (×" + String.format(java.util.Locale.US, "%.2f", scale) + ")"
            }
        }
}
