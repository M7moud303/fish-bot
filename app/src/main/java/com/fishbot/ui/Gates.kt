package com.fishbot.ui

/**
 * The four things a start needs, counted before the first one is fixed.
 *
 * Every one of them used to be discovered by pressing تشغيل and being refused, one screen at a time,
 * with nothing saying how many were left. A fresh install therefore cost four trips out of the app
 * and back with no idea how long the walk was, and the teach path goes through the same chain, so it
 * was the first thing he met either way.
 *
 * The list is in the order the gates run, so the count he is given is the count he will actually
 * meet: fixing the first one leads to the second, not to a surprise.
 */
object Gates {

    /** One gate: what it is called in a sentence, and whether it is shut right now. */
    data class Gate(val name: String, val shut: Boolean)

    /**
     * The line that goes in front of a refusal, or empty when there is nothing to count.
     *
     * One shut gate is the ordinary case: the refusal already names it and says where to fix it, and
     * a count of one would be noise on every single press. Two or more and the sentence says how
     * many, which ones, and that they go one at a time - because the press that follows opens only
     * the first of them, and he should know that before he starts.
     */
    fun summary(gates: List<Gate>): String {
        val closed = gates.filter { it.shut }
        if (closed.size < 2) return ""
        return "مقفول " + closed.size + ": " + closed.joinToString("، ") { it.name } + " — واحدة واحدة. "
    }

    /**
     * Where a press on a shut notification gate goes: the system's dialog, or the app's own page.
     *
     * The two are not interchangeable. Android 13+ draws the POST_NOTIFICATIONS dialog twice and then
     * stops drawing it - from the third ask on, requestPermissions answers «denied» without showing
     * anything - so a gate that asks every time leaves a start that cannot be made and a press that
     * opens nothing. Past the ask, and whenever the permission is held while the app's notifications
     * are still off, the app's notification page is the only place the switch lives.
     */
    enum class NotifyRoute { ASK, SETTINGS }

    fun notifyRoute(sdk: Int, granted: Boolean, enabled: Boolean, asked: Boolean): NotifyRoute? = when {
        enabled -> null
        sdk >= 33 && !granted && !asked -> NotifyRoute.ASK
        else -> NotifyRoute.SETTINGS
    }
}
