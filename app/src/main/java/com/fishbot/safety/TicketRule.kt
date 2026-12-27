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

    /*
     * The element exception, and the rule that governs it. 25 December 2026.
     *
     * His rule: a gold ticket may be spent only when the bot is using three elements. That exception
     * shipped closed, and it used to be closed by a constant in this file - which was the wrong shape
     * for it in both directions. Dead, the constant read like a live policy nobody could see was
     * inert; live, it would have been a decision made by whoever edited the file, spending his
     * tickets on a screen he never saw.
     *
     * So the source may only ever OFFER the exception, never spend. It is armed by two things at
     * once, and neither of them is here:
     *   - a switch he turns on himself in the app, off unless he sets it (BotConfigLoader
     *     .elementExceptionOn, read together with the marker that says he set it);
     *   - a confident reading of three slots in use from the screen, which nothing can do yet.
     *
     * What this forbids: a build, a patch, a restored config or a hand-edited config.json turning the
     * exception on. The key alone does not arm it; only the switch he flips writes the marker that
     * does. With no switch and no reading, three elements in use is refused like everything else.
     */

    /**
     * Whether the stored switch arms the exception: the key is set, and so is the marker that says he
     * set it.
     *
     * Two booleans rather than a Context, so the decision is testable without a file and so nobody
     * reading this can pass the key alone and believe it is a decision. A config restored from a
     * backup, hand-edited, or written by a build that never asked him has the first without the
     * second, and reads as off.
     */
    fun armed(keySet: Boolean, heSetIt: Boolean): Boolean = keySet && heSetIt

    /** How many element slots have to be in use for the exception to apply. */
    const val ELEMENTS_REQUIRED = 3

    /**
     * How far a press may be from the marked picture's colour and still be that button.
     *
     * The guard matched on brightness alone, and the brightness score cannot see colour: a picture of
     * a gold button against a blue one of the same shape scores 0.865, over the guard's own 0.80, so it
     * refused a press on a button he never marked. That false refusal costs him one tap, which is why
     * it was never dangerous - but it is also why the guard needs a colour reading, and the reading has
     * to be one that does not abstain.
     *
     * Calibrated on the fixtures in MatcherAmbiguityTest: the same colour 0 apart, a copy at 70%
     * brightness - a shadow, or a panel over it - 38.2 apart, and a red face against a blue one 153.2
     * apart. 80 sits above the shadow with room to spare and well under a change of hue.
     *
     * Where it cannot tell - the colour could not be read at all, which comes back as -1 - the guard
     * refuses. Its asymmetry decides every ambiguous case: a false refusal costs one tap, a false pass
     * presses a purchase button he never marked.
     */
    const val COLOUR_FLOOR = 80.0

    /**
     * What he is told when the guard will not press because the colour under the press is not the
     * colour of the button he marked.
     *
     * A refusal he cannot explain reads as the app being broken, and this is the guard that will
     * refuse most often of any of them. So the line says what the guard could not tell him, not that
     * something failed.
     */
    const val REFUSAL_COLOUR = "مش عارف أتأكد إن الزرار ده هو اللي علّمته — مش هدوس"

    /**
     * True when this colour distance still means "the same button". A distance that could not be
     * measured is not one of those: a guard that cannot see the colour of the thing under the press
     * must refuse it, because the false pass is the one that presses a button he never marked.
     */
    fun sameColour(distance: Double): Boolean = distance >= 0.0 && distance <= COLOUR_FLOOR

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
     * off. The one exception is his own, and it needs all three: [exception] - the switch he turned
     * on himself - a confident reading, and three slots in use. Any of the three missing refuses.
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
        store: Store = Store.READY,
        /** True only when he turned the exception on himself in the app. */
        exception: Boolean = false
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
        if (exception && slots.confident && (slots.used ?: 0) >= ELEMENTS_REQUIRED) {
            return Verdict(false, "التلات عناصر مستخدمة — مسموح")
        }
        return Verdict(true, REASON)
    }
}
