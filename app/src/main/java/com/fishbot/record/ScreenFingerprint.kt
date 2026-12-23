package com.fishbot.record

/**
 * Which event and which account a screen is showing, read from the words on it.
 *
 * The two are independent. Events are one shared set across every account: an event owns its own
 * details and steps and is not nested inside an account. The account only says where a run happened,
 * so it is carried on the run, never used to scope the event key.
 *
 * His tree page showed that the game hands Android real text, so nothing here looks at pixels. The
 * rules are built so a count can change without changing the identity:
 *
 *  - A step count ("3 خطوات", "4 خطوات") is never part of a key.
 *  - The ordinal ("حدث 1") is an ordering hint, not the identity: it moves when an event is added
 *    above it, so it can never be the key on its own.
 *  - The key is the event's own name, normalised: alef and ya forms unified, tatweel and diacritics
 *    dropped, every digit collapsed to #, spaces collapsed. "الصيد بالرمح تحت الماء" stays the same
 *    key whatever its step count is.
 */
object ScreenFingerprint {

    /** Words that belong to the page, never to a thing on it. */
    private val HEADERS = setOf("الاحداث", "الأحداث", "العناصر", "الحساب", "الحسابات", "متعلم", "مسارات")

    // Matched on the raw label, before normalisation: normalising turns every digit into #, and
    // the ordinal has to stay readable as a number.
    private val ORDINAL = Regex("^حدث\\s*[0-9٠-٩]+$")
    private val COUNT = Regex("^[0-9٠-٩]+\\s*(خطوات|خطوة|حدث|أحداث|احداث)$")

    /**
     * Names that mean the same event. The farm is called "مزرعة نارسيا" on one screen and
     * "مزرعة الإمبراطورية" on another; one event, one key, both labels resolving to it.
     */
    private val ALIASES = mapOf(
        "مزرعة الامبراطوريه" to "مزرعة نارسيا"
    )

    /** The key with any alias resolved to its one event. */
    fun canonical(raw: String): String {
        val n = normalise(raw)
        return ALIASES[n] ?: n
    }

    fun normalise(raw: String): String {
        var s = raw.trim()
        // Diacritics and tatweel carry no identity.
        s = s.replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
        // One alef, one ya, one ta marbuta: the same word typed two ways is one key.
        s = s.replace(Regex("[أإآ]"), "ا").replace(Regex("ى"), "ي").replace(Regex("ة"), "ه")
        // A number is a count, not a name.
        s = s.replace(Regex("[0-9٠-٩]+"), "#")
        s = s.replace(Regex("\\s+"), " ").trim()
        return s
    }

    private fun usable(text: String): Boolean {
        val t = normalise(text)
        if (t.isEmpty()) return false
        if (HEADERS.contains(t) || HEADERS.contains(text.trim())) return false
        val raw = text.trim()
        if (ORDINAL.matches(raw) || COUNT.matches(raw)) return false
        // A bare number or a bare marker is never an identity.
        if (t == "#" || t.length < 3) return false
        return true
    }

    /**
     * The event's name: the longest usable label on the screen. A name is the long Arabic string;
     * counts, ordinals and page headers are filtered out first, so adding or removing a step cannot
     * change which label wins.
     */
    fun eventKey(texts: List<String>): String? =
        texts.filter { usable(it) }
            .maxByOrNull { normalise(it).length }
            ?.let { canonical(it) }

    /** The ordinal beside the name, kept apart: it says where the event sits, not which one it is. */
    fun eventOrdinal(texts: List<String>): Int? =
        texts.mapNotNull { ORDINAL.find(it.trim())?.value }
            .mapNotNull { Regex("[0-9٠-٩]+").find(it)?.value }
            .mapNotNull { arabicToInt(it) }
            .firstOrNull()

    /** His phone types Arabic-Indic digits as often as Western ones. */
    private fun arabicToInt(value: String): Int? {
        val western = value.map { c -> if (c in '٠'..'٩') ('0' + (c - '٠')) else c }.joinToString("")
        return western.toIntOrNull()
    }

    /**
     * The account's name: the first usable label that is not the account header. The account screen
     * carries the name in its own row, so the first such label is the account, not a section.
     */
    fun accountKey(texts: List<String>): String? =
        texts.dropWhile { normalise(it) != "الحساب" && normalise(it) != "الحساب#" }
            .drop(1)
            .firstOrNull { usable(it) }
            ?.let { normalise(it) }
}
