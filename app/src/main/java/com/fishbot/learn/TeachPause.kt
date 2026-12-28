package com.fishbot.learn

/**
 * The pause he left before a step, said on the row in his own words.
 *
 * A step taught after three seconds of waiting is a step that runs three seconds after the one before
 * it, and nothing on the row ever said so. He reads the row and sees steps in the order he pressed them,
 * with no sign that one of them waits - so a run that looks slow has no visible reason, and a pause he
 * never meant to teach cannot be spotted at all.
 *
 * This says it and changes nothing: the pause is what the recorder measured, and this line is the only
 * place it can be read.
 */
object TeachPause {

    /** Below this the gap is how fast he plays, not a pause he chose. */
    const val SHOWN_FROM_MS = 3_000L

    /**
     * The ceiling the loader already applies to a taught pause ([com.fishbot.record.Flow] clamps it to
     * 60 s), repeated here so a number shown is a number the runner would use.
     */
    const val MAX_MS = 60_000L

    /** The line for a pause of [waitedMs], or null when the pause is too short to be worth a sentence. */
    fun line(waitedMs: Long): String? {
        val ms = waitedMs.coerceIn(0L, MAX_MS)
        if (ms < SHOWN_FROM_MS) return null
        val seconds = ms / 1000.0
        val text = if (seconds == Math.floor(seconds)) {
            seconds.toInt().toString()
        } else {
            String.format(java.util.Locale.US, "%.1f", seconds)
        }
        return "بستنى $text ثانية قبل الخطوة دي — الوقت اللي سيبته وإنت بتعلّم"
    }
}
