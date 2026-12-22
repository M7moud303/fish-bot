package com.fishbot

import android.content.Context

/**
 * Works out which account the screen is showing, from the text the accessibility tree gives, and
 * falls back to the taught identity crop when the tree gives nothing.
 *
 * The rules it keeps, in order:
 *  - one decision per screen change, never per frame;
 *  - the same key must be seen twice in a session before an account is created for it;
 *  - keys are normalised, so spacing and Arabic digits cannot fork one account into two;
 *  - volatile text (counters, timers) is never a key;
 *  - an uncertain reading never files anything anywhere: it keeps the active account, marks the
 *    run «محل نظر» and says why;
 *  - a manual choice outranks an automatic one, and a new account starts unconfirmed.
 */
object AccountResolver {

    /** What the last reading did, for the page and the log. */
    data class Outcome(
        val accountId: String?,
        val key: String?,
        val note: String,
        val certain: Boolean
    )

    private val sightings = HashMap<String, Int>()
    private var lastSignature: String? = null

    @Volatile
    var lastNote: String = ""
        private set

    @Volatile
    var lastKey: String? = null
        private set

    /** Called when the page needs to show what the resolver last decided. */
    fun reset() {
        sightings.clear()
        lastSignature = null
        lastNote = ""
        lastKey = null
    }

    /** Normalises a candidate key: spacing, case and digit style cannot fork an account. */
    fun normalise(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim().replace(Regex("\\s+"), " ")
        if (trimmed.isEmpty()) return null
        val asciiDigits = trimmed.map { ch ->
            if (ch in '٠'..'٩') ('0' + (ch - '٠')) else ch
        }.joinToString("")
        return asciiDigits.lowercase().take(48).ifBlank { null }
    }

    /** Timers and counters change every second and must never become a key. */
    fun isVolatile(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        if (Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(t)) return true
        if (Regex("^\\d+(\\.\\d+)?$").matches(t) && t.length <= 4) return true
        if (Regex("^[\\d\\s.,:%/+-]+$").matches(t)) return true
        return false
    }

    /**
     * One reading of the screen. [texts] is everything the tree offered on this screen. Returns
     * what it decided, and never guesses: an unclear screen keeps the active account.
     */
    fun observe(context: Context, texts: List<String>): Outcome {
        val candidates = texts
            .mapNotNull { normalise(it) }
            .filter { it.length in 2..48 && !isVolatile(it) }
            .distinct()
        if (candidates.isEmpty()) return uncertain(context, "مفيش نص على الشاشة")

        // A key already bound to an account wins outright.
        for (key in candidates) {
            val bound = AccountStore.byKey(context, key)
            if (bound != null) {
                // A choice he made by hand outranks anything read off the screen.
                val active = AccountStore.active(context)
                if (active != bound && AccountStore.isConfirmed(context, active)) {
                    val note = "الحساب متأكد يدويًا — مش هغيّره لـ${AccountStore.label(context, bound)}"
                    SafetyLog.write(context, "account kept: $note (screen said $key)")
                    lastNote = note
                    return Outcome(active, key, note, false)
                }
                if (active != bound) {
                    AccountStore.setActive(context, bound)
                    SafetyLog.write(context, "account from screen: $key -> ${AccountStore.label(context, bound)}")
                }
                lastKey = key
                lastNote = ""
                return Outcome(bound, key, "", true)
            }
        }

        // A key seen twice in this session is a real account, not a passing string.
        for (key in candidates) {
            val seen = (sightings[key] ?: 0) + 1
            sightings[key] = seen
            if (seen >= 2) {
                val id = AccountStore.addNamed(context, key)
                AccountStore.bindKey(context, id, key)
                AccountStore.setActive(context, id)
                SafetyLog.write(context, "new account from screen: $key -> ${AccountStore.label(context, id)}")
                lastKey = key
                lastNote = ""
                return Outcome(id, key, "", true)
            }
        }

        // Seen once: plausible, not yet trustworthy. Keep the active account and say so.
        return uncertain(context, "الحساب لسه مش متأكد — شوفته مرة واحدة")
    }

    private fun uncertain(context: Context, why: String): Outcome {
        val active = AccountStore.active(context)
        val note = "الحساب مش متأكد — الأحداث على ${AccountStore.label(context, active)}"
        if (lastNote != note) SafetyLog.write(context, "account uncertain: $why")
        lastNote = note
        TapGate.stopReason = note
        return Outcome(active, null, note, false)
    }

    /** True when this screen was already read, so nothing is decided twice for one screen. */
    fun isNewScreen(signature: String): Boolean {
        if (signature == lastSignature) return false
        lastSignature = signature
        return true
    }
}
