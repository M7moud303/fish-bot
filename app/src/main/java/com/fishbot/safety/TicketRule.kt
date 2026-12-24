package com.fishbot.safety

import com.fishbot.record.StepVerify

/**
 * The gold-ticket rule, as a decision.
 *
 * He set one rule above every other: the bot never spends a gold ticket. Until now that held only
 * because a tap lands where a taught picture was matched, which is protection by accident - one bad
 * taught step, one wrong merge, or one flow that simply has the ticket button in it, and a ticket is
 * gone. This is the rule in code instead: a picture of the button that is never part of a flow, and
 * a check of the screen under the tap before the touch leaves.
 *
 * The decision is separated from the picture store and from the screen so it can be proved without a
 * phone: given the pictures the guard holds, the picture under the finger, and whether he started
 * this run by hand, does the tap happen?
 */
object TicketRule {

    /**
     * Whether the ticket button may be pressed when three elements are in use.
     *
     * That is his rule: a gold ticket is spent only when the bot is using three elements. Off, and
     * it stays off until the three slots can be read from the screen with confidence - a refusal
     * costs him one step he can do himself, a wrongly allowed press costs him something real. This
     * constant is the one place the exception can be turned on, so it cannot drift on by accident.
     */
    const val ELEMENT_EXCEPTION_ENABLED = false

    /** How many element slots have to be in use for the exception to apply. */
    const val ELEMENTS_REQUIRED = 3

    /**
     * What the element slots look like on the screen: how many are in use, and whether the reader is
     * sure. Unknown is the honest answer until something can actually read them.
     */
    data class Slots(val used: Int?, val confident: Boolean) {
        companion object {
            val UNKNOWN = Slots(null, false)
        }
    }

    data class Verdict(val refused: Boolean, val reason: String = "") {
        companion object {
            val ALLOW = Verdict(false)
        }
    }

    /** One refusal sentence, the same wherever the tap came from. */
    const val REASON = "زرار التذاكر — مش هدوس عليه"

    /**
     * The decision.
     *
     * A picture under the finger that matches one of the guard's pictures is refused in every flow,
     * every mode and every way of starting a run: nothing he taught can reach this check to turn it
     * off. The one exception is his own: three elements in use, and only once [ELEMENT_EXCEPTION_ENABLED]
     * is on and [Slots.confident] is true.
     *
     * Fail closed: once the guard holds a picture of the button, a tap it cannot judge - because the
     * screen could not be read at that point - does not happen. The only case that allows a tap it
     * cannot judge is a guard with no pictures at all, where refusing everything would take the app
     * away from him instead of protecting anything.
     */
    fun decide(
        pictures: List<IntArray>,
        tap: IntArray?,
        slots: Slots = Slots.UNKNOWN
    ): Verdict {
        if (pictures.isEmpty()) return Verdict(false, "مفيش صورة محفوظة لزرار التذاكر")
        if (tap == null) return Verdict(true, "مش قادر أشوف الشاشة عند نقطة الدوس — مش هدوس")
        if (!pictures.any { StepVerify.samePicture(it, tap) }) return Verdict.ALLOW
        if (ELEMENT_EXCEPTION_ENABLED && slots.confident && (slots.used ?: 0) >= ELEMENTS_REQUIRED) {
            return Verdict(false, "التلات عناصر مستخدمة — مسموح")
        }
        return Verdict(true, REASON)
    }
}
