package com.fishbot.capture

/**
 * Whether a delivered frame is one the app is going to process.
 *
 * One predicate, because two copies of this decision is how the numbers stopped meaning anything: the frame rate
 * counted every callback the mirror delivered, while the app dropped most of them here, so the page said thirty to
 * sixty a second for a bot working at three. A frame is processed exactly when this returns true, and that same
 * answer is what counts it.
 *
 * A snapshot request is always served, whatever the gap says, because «صورة الآن» is him asking for one frame and
 * a rate limit is not an answer. A recording save that is due is served for the same reason: recording has its own
 * timer and a slow preview must never starve it.
 */
object FrameGate {

    fun willProcess(shot: Boolean, now: Long, lastSave: Long, gapMs: Long, recordingDue: Boolean): Boolean =
        shot || now - lastSave >= gapMs || recordingDue
}
