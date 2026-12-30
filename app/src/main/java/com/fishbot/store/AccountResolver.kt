package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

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
    /** See [AccountMatch]: read only, on a full-resolution screenshot. */
    private const val MATCH_FLOOR = AccountMatch.SCREENSHOT

    /**
     * How far under the floor a crop may score and still be worth a line.
     *
     * A crop that drifted - a reskin, a dialog over the pill - scores just under the floor, and the app
     * went silent in exactly the way it goes silent when there is no crop at all. This band is the
     * distance that is still the account and no longer a match, and it only ever writes a log line.
     */
    private const val DRIFT_BAND = 0.10
    private const val MATCH_MARGIN = AccountMatch.SCREENSHOT_MARGIN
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

        // The name is read first; the id is the tiebreak and the recovery path.
        val names = candidates.filter { !idShaped(it) }
        val ids = candidates.filter { idShaped(it) }
        val nameAccount = names.firstNotNullOfOrNull { AccountStore.byKey(context, it) }
        val idAccount = ids.firstNotNullOfOrNull { AccountStore.byKey(context, it) }

        // A known name is the answer immediately, unless a known id says otherwise: the id is what
        // separates two accounts that share a display name.
        val chosen = when {
            nameAccount != null && idAccount != null && nameAccount != idAccount -> idAccount
            nameAccount != null -> nameAccount
            idAccount != null -> idAccount
            else -> null
        }
        if (chosen != null) {
            // An id we have not seen before, on a screen whose name we know, is learned as this
            // account's id so the next screen can decide by it.
            if (nameAccount != null && idAccount == null) {
                ids.firstOrNull { AccountStore.byKey(context, it) == null }?.let { freshId ->
                    AccountStore.bindKey(context, nameAccount, freshId)
                    SafetyLog.write(context, "id learned for ${AccountStore.label(context, nameAccount)}: $freshId")
                }
            }
            if (AccountStore.active(context) != chosen && AccountStore.identityKnown(context)) {
                val note = "الحساب متأكد يدويًا — مش هغيّره لـ${AccountStore.label(context, chosen)}"
                SafetyLog.write(context, "account kept: $note")
                lastNote = note
                return Outcome(AccountStore.active(context), null, note, false)
            }
            if (AccountStore.active(context) != chosen) {
                AccountStore.setActive(context, chosen)
                SafetyLog.write(context, "account from screen: ${AccountStore.label(context, chosen)}")
            }
            lastKey = ids.firstOrNull() ?: names.firstOrNull()
            lastNote = ""
            LiveStatus.onAccount(context, true, "")
            return Outcome(chosen, lastKey, "", true)
        }

        // Nothing known yet: the same candidate must be read on two screens before it is a key,
        // and it must look like an id or be the only text on the screen.
        for (key in candidates) sightings[key] = (sightings[key] ?: 0) + 1
        val idCandidate = ids.firstOrNull { (sightings[it] ?: 0) >= 2 }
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
        // already has stay where they are. A new account is only ever made when the active one is
        // a different, empty account; never beside an account that holds events.
        val active = AccountStore.active(context)
        val activeKey = AccountStore.key(context, active)
        if (activeKey == null) {
            AccountStore.bindKey(context, active, key)
            names.firstOrNull()?.let { AccountStore.bindAlias(context, active, it) }
            SafetyLog.write(context, "key bound to ${AccountStore.label(context, active)}: $key")
            lastKey = key
            lastNote = ""
            LiveStatus.onAccount(context, true, "")
            return Outcome(active, key, "", true)
        }
        if (activeKey == key) {
            lastKey = key
            lastNote = ""
            LiveStatus.onAccount(context, true, "")
            return Outcome(active, key, "", true)
        }
        if (AccountStore.hasEvents(context, active)) {
            return uncertain(context, "الشاشة بتقول حساب تاني والمفعّل فيه أحداث — مش هغيّره")
        }
        val created = AccountStore.addNamed(context, key)
        AccountStore.bindKey(context, created, key)
        names.firstOrNull()?.let { AccountStore.bindAlias(context, created, it) }
        AccountStore.setActive(context, created)
        SafetyLog.write(context, "new account from screen: $key -> ${AccountStore.label(context, created)}")
        lastKey = key
        lastNote = ""
        LiveStatus.onAccount(context, true, "")
        return Outcome(created, key, "", true)
    }

    /**
     * The sentence for a screen that is on another account while this one was confirmed by hand.
     *
     * The generic «الحساب مش متأكد» pointed him at teaching the account from the screen, which is the
     * one action that cannot fix this: the account is confirmed, and the game is simply on the other
     * one. So the line names both - the account on the screen and the one in force - and says why it is
     * not being changed. Pure, so the words can be checked without a frame and a Context.
     */
    internal fun mismatchNote(screenLabel: String, activeLabel: String): String =
        "الشاشة على $screenLabel — مش هغيّر $activeLabel لأنه متأكد يدويًا"

    private fun uncertain(context: Context, why: String, note: String? = null): Outcome {
        val active = AccountStore.active(context)
        // The reason used to be thrown away for the reader and only reached the log: every stop wore
        // the same generic sentence, so a stop whose cause was known read as a guess. A caller that
        // knows what happened says it; the rest keep the generic line.
        val line = note ?: "الحساب مش متأكد — الأحداث على ${AccountStore.label(context, active)}"
        LiveStatus.onAccount(context, false, why)
        if (lastNote != line) SafetyLog.write(context, "account uncertain: $why")
        lastNote = line
        TapGate.stopReason = line
        return Outcome(active, null, line, false)
    }

    /** Ids look like this: letters, digits, underscore, dash, no spaces. */
    fun idShaped(text: String): Boolean =
        Regex("^[a-z0-9_.\\-]{3,32}$").matches(text) && text.any { it.isDigit() }

    /**
     * Whether any account has an identity crop to match against, so a caller knows whether the frame
     * is needed at all.
     *
     * The caller takes a full-resolution copy of the screen to hand to [observeFrame] - two and a
     * half megabytes on his phone, up to two and a half times a second, on the accessibility thread -
     * and when no account has a taught crop that copy is thrown away immediately: the loop below
     * skips every account and the answer is null. This is the question that has to be asked first,
     * because the copy is the expensive half and it happens before anything here can refuse.
     */
    fun needsFrame(context: Context): Boolean {
        val count = runCatching { AccountStore.count(context) }.getOrDefault(0)
        for (n in 1..count) {
            if (runCatching { AccountStore.identityFromScreen(context, "acc$n") }.getOrDefault(false)) {
                return true
            }
        }
        return false
    }

    /**
     * The crop fallback: when the tree offers no text at all, each account's taught identity crop
     * is matched against the frame, only in the area where it was taught. A close call between two
     * accounts is not a win: it is uncertain.
     */
    fun observeFrame(context: Context, frame: android.graphics.Bitmap): Outcome? {
        val scores = ArrayList<Triple<String, Double, android.graphics.Bitmap>>()
        for (n in 1..AccountStore.count(context)) {
            val id = "acc$n"
            if (!AccountStore.identityFromScreen(context, id)) continue
            val crop = android.graphics.BitmapFactory.decodeFile(AccountStore.identityFile(context, id).path)
                ?: continue
            val at = AccountStore.identityAt(context, id)
            val screen = if (at == null) frame else windowAround(frame, at.first, at.second, crop)
            val match = try {
                // Measured, not decided: a search made at MATCH_FLOOR can only report scores at or above
                // it, so a crop that drifted to 0.84 returned nothing and the log could not tell "this is
                // not the account" from "there is no crop at all". AccountMatch says the same thing about
                // AccountIdentity, which searches at MEASURE_FLOOR and records the real score.
                TemplateMatcher.find(screen, crop, AccountMatch.MEASURE_FLOOR)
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
        // A crop that is close but under the floor is its own fact: the account is there and the picture
        // drifted, which is what a reskin or a dialog over the pill does. Said once, with the number, and
        // still a null - nothing acts on it and nothing he sees changes.
        if (best.second < MATCH_FLOOR && best.second >= MATCH_FLOOR - DRIFT_BAND) {
            runCatching {
                SafetyLog.write(
                    context,
                    "account crop drifted: best=" + best.first +
                        " score=" + String.format(java.util.Locale.US, "%.3f", best.second) +
                        " gap=" + (second?.let { String.format(java.util.Locale.US, "%.3f", best.second - it.second) } ?: "-") +
                        " floor=$MATCH_FLOOR band=$DRIFT_BAND path=screenshot"
                )
            }
            return null
        }
        // The floor clause that stood first here could never be true: the search was made at the same
        // floor, so nothing could come back below it. What is left is the one real question.
        if (second != null && best.second - second.second < MATCH_MARGIN) {
            // The scores were in hand and the sentence carried none of them. Best account, its score, the gap and the
            // floor: that is what turns "not clear" into a number.
            runCatching {
                SafetyLog.write(
                    context,
                    "account unclear: best=" + best.first +
                        " score=" + String.format(java.util.Locale.US, "%.3f", best.second) +
                        " gap=" + (second?.let { String.format(java.util.Locale.US, "%.3f", best.second - it.second) } ?: "-") +
                        " floor=$MATCH_FLOOR margin=$MATCH_MARGIN path=screenshot"
                )
            }
            return uncertain(context, "الحساب مش واضح في الصورة")
        }
        if (AccountStore.active(context) != best.first) {
            if (AccountStore.identityKnown(context)) {
                return uncertain(
                    context,
                    "الحساب متأكد يدويًا — مش هغيّره",
                    mismatchNote(
                        AccountStore.label(context, best.first),
                        AccountStore.label(context, AccountStore.active(context))
                    )
                )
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
