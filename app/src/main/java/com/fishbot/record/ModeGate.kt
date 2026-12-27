package com.fishbot.record

/**
 * Whether the autopilot may take a mode on its own.
 *
 * Seven of the modes are not solo: Torch Battle, Guild Wars, Fortress Feud, Team Dungeons, Team HBM,
 * Arid Ruins and Challenge a Boss. They sit on the guild calendar, some need real teammates in the
 * room, and a bad replay there costs other people, not just him. So a mode that is not solo is listed,
 * counted and explained, and never taken by the autopilot: he starts those himself, or teaches them
 * and runs them by hand.
 *
 * The rule is here, apart from the catalogue and the runner, for the same reason StepClock is: it is
 * a decision with two inputs, and it can be tested without a screen, a mode file or a clock.
 *
 * Both answers are stops that do not blame the mode. A guild mode is not broken and a closed window
 * is not a failure - the row must not go محل نظر for either, which is why both are [StopWhy] values
 * with blamesTheEvent false rather than a line written at a call site.
 */
object ModeGate {

    /** What a mode's party field says when it can be played alone. */
    const val SOLO = "solo"

    /** The two words the teaching side writes for a mode that needs other people. */
    const val GUILD = "guild"
    const val PARTY = "party"

    /**
     * What a mode's cadence says. [AUTO] is a mode that refills and can be taken whenever it is on
     * screen; [MANUAL] is one the autopilot never takes, however available it looks.
     *
     * The reason this exists at all: the autopilot's only rule was presence on screen, and one mode is
     * always present because it has no counter. A mode that never runs out became the mode the bot ran
     * hardest - the exact opposite of what it is for. A cadence says "this one is his to start" without
     * touching what the mode is or whether he may teach it.
     */
    const val AUTO = "auto"
    const val MANUAL = "manual"

    /**
     * What a mode can cost him. [LOSS] is a mode where a failed attempt is a real loss - a raid that
     * fails is a shield on the victim and a badge he may not get back - so a run that is going wrong
     * there should stop rather than retry. Nothing here acts on it yet: the runner's half is a
     * separate change, and the badge claim behind it is unverified, so nothing may depend on its exact
     * value.
     */
    const val LOSS = "loss"

    /**
     * Why the autopilot will not take this mode, or null when it will.
     *
     * [party] is the mode's own word, and blank means solo: the catalogue only marks the modes that
     * are not, so fourteen of the twenty-one carry nothing here and must keep running. An unknown
     * word is read as needing people rather than as solo - a wrong guess in that direction costs him
     * a mode he can start himself, and the other direction costs his guild a run.
     */
    fun refuses(party: String, windowOpen: Boolean, cadence: String = AUTO): StopWhy? {
        val p = party.trim().lowercase()
        if (p.isNotEmpty() && p != SOLO) {
            return if (p == GUILD) StopWhy.NEEDS_GUILD else StopWhy.NEEDS_PARTY
        }
        // His to start. A mode with no counter is available every hour of the day, which is exactly
        // why "it is on screen" is not a reason for the autopilot to take it.
        if (cadence.trim().lowercase() == MANUAL) return StopWhy.MANUAL_ONLY
        return if (windowOpen) null else StopWhy.OUT_OF_WINDOW
    }

    /** True when a failed attempt in this mode is a loss rather than a wasted try. */
    fun lossBearing(risk: String): Boolean = risk.trim().lowercase() == LOSS

    /** True when the autopilot may take the mode on its own. */
    fun takesItOnItsOwn(party: String, windowOpen: Boolean, cadence: String = AUTO): Boolean =
        refuses(party, windowOpen, cadence) == null

    /**
     * Whether a mode's window is open at [nowMinutes] (minutes since midnight).
     *
     * [fromMinutes] is inclusive and [toMinutes] exclusive, and a window whose end is before its
     * start wraps past midnight - a Torch Battle that opens at 23:00 and closes at 01:00 is open at
     * half past eleven at night and at half past midnight, and closed at noon. An empty window
     * (from == to) means the mode has no window and is always open, which is every mode but the
     * guild ones.
     */
    fun windowOpen(nowMinutes: Int, fromMinutes: Int, toMinutes: Int): Boolean {
        val now = ((nowMinutes % 1440) + 1440) % 1440
        val from = ((fromMinutes % 1440) + 1440) % 1440
        val to = ((toMinutes % 1440) + 1440) % 1440
        if (from == to) return true
        return if (from < to) now in from until to else now >= from || now < to
    }
}
