package com.fishbot.record

/**
 * What an event IS, as opposed to what it looks like this season.
 *
 * He said the same event comes back under a new name and a new look, and that the app should know
 * it is the same event from what it does: "لو لقى نفس كل حاجة مطابقة لحدث ما، يبقى هو الحدث". The
 * pictures cannot be that test - a reskin changes every one of them - so the test is the shape of
 * the run: how many steps, what each one does in order, and where each one presses.
 *
 * The press point is rounded to eight pixels, because a teach is a finger on a screen and not a
 * measurement. A side with no press point on any step is not compared at all: two old rows would
 * both read as a run of taps at zero, and a wrong match is worse than no match.
 */
object EventShape {

    private const val GRID = 8f

    /** The signature, or null when this side cannot be compared. */
    fun of(steps: List<FlowStep>): String? {
        if (steps.isEmpty()) return null
        if (steps.none { it.pressX != 0f || it.pressY != 0f }) return null
        return steps.joinToString("|") { step ->
            val x = (step.pressX / GRID).toInt()
            val y = (step.pressY / GRID).toInt()
            "${step.action}${if (step.repeat) "+" else ""}@$x,$y"
        }
    }

    /** True only when both sides have a shape and the shapes are the same. */
    fun same(a: List<FlowStep>, b: List<FlowStep>): Boolean {
        val left = of(a) ?: return false
        val right = of(b) ?: return false
        return left == right
    }
}
