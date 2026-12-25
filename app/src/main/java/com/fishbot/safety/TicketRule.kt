package com.fishbot.safety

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
     * What the guard's own store says about whether it can judge a press at all.
     *
     * These are four different facts, and two of them used to arrive as the same empty list. A guard
     * that was never seeded and a guard whose file cannot be read both looked like "no pictures",
     * and no pictures is the one case that allows a press - so deleting or corrupting the guard's
     * own file turned it off without a word. Only the first of the four is safe to allow.
     */
    enum class Store {
        /** No file at all: nothing has ever been seeded. A first run, and the app has to work. */
        NEVER_SEEDED,

        /** A file that names pictures, at least one of which is really on disk. */
        READY,

        /** A file that exists and cannot be read as a guard: unparsable, no list, or emptied. */
        UNREADABLE,

        /** A file that parses and names pictures, and none of them is on disk any more. */
        GONE
    }

    /**
     * What the element slots look like on the screen: how many are in use, and whether the reader is
     * sure. Unknown is the honest answer until something can actually read them.
     */
    data class Slots(val used: Int?, val confident: Boolean) {
        companion object {
            val UNKNOWN = Slots(null, false)
        }
    }

    /**
     * What the guard could see where the tap is about to land.
     *
     * It used to be a picture of that exact spot, compared cell by cell with the button's picture.
     * That only ever recognised a press within a few pixels of the point the picture was cut at: a
     * press on the edge of the same button, or a step whose crop had the button off-centre, scored
     * nowhere near it and was allowed. The question the guard asks is "is the ticket button here,
     * near this press", and the answer is found by looking for the picture, not by comparing one
     * fixed crop.
     */
    data class Look(val seen: Boolean, val button: Boolean) {
        companion object {
            /** The screen could not be read at the press point. */
            val NOT_SEEN = Look(seen = false, button = false)

            /** The screen was read and the button is not near the press. */
            val NOT_BUTTON = Look(seen = true, button = false)

            /** The button is at or beside the press. */
            val BUTTON = Look(seen = true, button = true)
        }
    }

    data class Verdict(val refused: Boolean, val reason: String = "") {
        companion object {
            val ALLOW = Verdict(false)
        }
    }

    /** One refusal sentence, the same wherever the tap came from. */
    const val REASON = "زرار التذاكر — مش هدوس عليه"

    /** The guard's own file will not parse: it cannot judge anything, so it presses nothing. */
    const val REASON_UNREADABLE = "ملف صور التذاكر مش مقروء — مش هدوس"

    /** The guard's file names pictures that are not on the device any more. */
    const val REASON_GONE = "صور التذاكر مش موجودة على الجهاز — مش هدوس"

    /** The guard holds pictures and cannot read them: blind, which is not the same as empty. */
    const val REASON_BLIND = "صور التذاكر موجودة ومش مقروءة — مش هدوس"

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
        look: Look,
        slots: Slots = Slots.UNKNOWN,
        /** What the guard's own store says. Everything except READY refuses. */
        store: Store = Store.READY
    ): Verdict {
        // The state of the guard's own file comes before anything else. A guard that cannot read
        // itself is not a guard with nothing to do, and it must never be mistaken for one.
        when (store) {
            Store.UNREADABLE -> return Verdict(true, REASON_UNREADABLE)
            Store.GONE -> return Verdict(true, REASON_GONE)
            Store.NEVER_SEEDED -> return Verdict(false, "أول تشغيل — لسه مفيش صور للتذاكر")
            Store.READY -> Unit
        }
        // Pictures on disk and none of them usable: blind. The old empty case allowed a press
        // because refusing everything would take the app away from him; that reasoning belongs to a
        // first run, not to a guard that holds pictures it cannot read.
        if (pictures.isEmpty()) return Verdict(true, REASON_BLIND)
        if (!look.seen) return Verdict(true, "مش قادر أشوف الشاشة عند نقطة الدوس — مش هدوس")
        if (!look.button) return Verdict.ALLOW
        if (ELEMENT_EXCEPTION_ENABLED && slots.confident && (slots.used ?: 0) >= ELEMENTS_REQUIRED) {
            return Verdict(false, "التلات عناصر مستخدمة — مسموح")
        }
        return Verdict(true, REASON)
    }
}
