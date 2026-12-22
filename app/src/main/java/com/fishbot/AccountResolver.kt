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

    /** A crop match has to be this good, and this far ahead of the next account. */
    private const val MATCH_FLOOR = 0.86
    private const val MATCH_MARGIN = 0.04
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
        // (d) An id-shaped string is preferred over a heading or a label, and the order is stable
        // so the same screen always offers the same candidate first.
        val candidates = texts
            .mapNotNull { normalise(it) }
            .filter { it.length in 2..48 && !isVolatile(it) }
            .distinct()
            .sortedByDescending { idShaped(it) }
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
                LiveStatus.onAccount(context, true, "")
                return Outcome(bound, key, "", true)
            }
        }

        // (d) A candidate is only a key once the same one has been read on two different screens,
        // and only if it looks like an id or is the only text on the screen. A heading on a busy
        // menu can never become a key, however often it is seen.
        for (key in candidates) sightings[key] = (sightings[key] ?: 0) + 1
        val idCandidate = candidates.firstOrNull { idShaped(it) && (sightings[it] ?: 0) >= 2 }
        val loneCandidate = candidates.singleOrNull()?.takeIf { (sightings[it] ?: 0) >= 2 }
        val key = idCandidate ?: loneCandidate
            ?: return uncertain(
                context,
                if (candidates.any { (sightings[it] ?: 0) >= 2 }) {
                    "الشاشة فيها نص كتير ومفيش آي دي — مش هخمّن"
                } else {
                    "الحساب لسه مش متأكد — شوفته مرة واحدة"
                }
            )

        // (b) A key belongs to the account that is active when it is first read, so the events he
        // already has stay exactly where they are. A new account is only ever made when the active
        // one is a different, empty account; never beside an account that holds events.
        val active = AccountStore.active(context)
        val activeKey = AccountStore.key(context, active)
        if (activeKey == null) {
            AccountStore.bindKey(context, active, key)
            SafetyLog.write(context, "key bound to ${AccountStore.label(context, active)}: $key")
            lastKey = key
            lastNote = ""
            return Outcome(active, key, "", true)
        }
        if (activeKey == key) {
            lastKey = key
            lastNote = ""
            return Outcome(active, key, "", true)
        }
        if (AccountStore.hasEvents(context, active)) {
            return uncertain(context, "الشاشة بتقول حساب تاني والمفعّل فيه أحداث — مش هغيّره")
        }
        val created = AccountStore.addNamed(context, key)
        AccountStore.bindKey(context, created, key)
        AccountStore.setActive(context, created)
        SafetyLog.write(context, "new account from screen: $key -> ${AccountStore.label(context, created)}")
        lastKey = key
        lastNote = ""
        return Outcome(created, key, "", true)
    }

    private fun uncertain(context: Context, why: String): Outcome {
        val active = AccountStore.active(context)
        val note = "الحساب مش متأكد — الأحداث على ${AccountStore.label(context, active)}"
        LiveStatus.onAccount(context, false, why)
        if (lastNote != note) SafetyLog.write(context, "account uncertain: $why")
        lastNote = note
        TapGate.stopReason = note
        return Outcome(active, null, note, false)
    }

    /** Ids look like this: letters, digits, underscore, dash, no spaces. */
    fun idShaped(text: String): Boolean =
        Regex("^[a-z0-9_.\\-]{3,32}$").matches(text) && text.any { it.isDigit() }

    /**
     * The crop fallback: when the tree offers no text at all, each account's taught identity crop
     * is matched against the frame, only in the area where it was taught. A close call between two
     * accounts is not a win: it is uncertain.
     */
    fun observeFrame(context: Context, frame: android.graphics.Bitmap): Outcome? {
        val scores = ArrayList<Triple<String, Double, android.graphics.Bitmap>>()
        for (n in 1..AccountStore.count(context)) {
            val id = "acc$n"
            if (!AccountStore.hasIdentity(context, id)) continue
            val crop = android.graphics.BitmapFactory.decodeFile(AccountStore.identityFile(context, id).path)
                ?: continue
            val at = AccountStore.identityAt(context, id)
            val screen = if (at == null) frame else windowAround(frame, at.first, at.second, crop)
            val match = try {
                TemplateMatcher.find(screen, crop, MATCH_FLOOR)
            } catch (t: Throwable) {
                null
            } finally {
                if (screen !== frame) screen.recycle()
            }
            if (match != null) scores.add(Triple(id, match.score, crop)) else crop.recycle()
        }
        if (scores.isEmpty()) return null
        scores.sortByDescending { it.second }
        val best = scores[0]
        val second = scores.getOrNull(1)
        scores.forEach { it.third.recycle() }
        if (best.second < MATCH_FLOOR || (second != null && best.second - second.second < MATCH_MARGIN)) {
            return uncertain(context, "الحساب مش واضح في الصورة")
        }
        if (AccountStore.active(context) != best.first) {
            if (AccountStore.isConfirmed(context)) {
                return uncertain(context, "الحساب متأكد يدويًا — مش هغيّره")
            }
            AccountStore.setActive(context, best.first)
            SafetyLog.write(context, "account from identity crop: ${AccountStore.label(context, best.first)}")
        }
        lastNote = ""
        return Outcome(best.first, null, "", true)
    }

    private fun windowAround(
        frame: android.graphics.Bitmap,
        x: Int,
        y: Int,
        crop: android.graphics.Bitmap
    ): android.graphics.Bitmap {
        val halfW = (crop.width * 1.4f).toInt().coerceAtLeast(60)
        val halfH = (crop.height * 1.4f).toInt().coerceAtLeast(40)
        val left = (x - halfW).coerceIn(0, (frame.width - 1).coerceAtLeast(0))
        val top = (y - halfH).coerceIn(0, (frame.height - 1).coerceAtLeast(0))
        val w = (halfW * 2).coerceAtMost(frame.width - left).coerceAtLeast(1)
        val h = (halfH * 2).coerceAtMost(frame.height - top).coerceAtLeast(1)
        return android.graphics.Bitmap.createBitmap(frame, left, top, w, h)
    }

    /** True when this screen was already read, so nothing is decided twice for one screen. */
    fun isNewScreen(signature: String): Boolean {
        if (signature == lastSignature) return false
        lastSignature = signature
        return true
    }
}
