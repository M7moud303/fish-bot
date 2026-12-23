package com.fishbot.record

/**
 * A condition he taught: something to watch on the screen, and what to do when it is true.
 *
 * A watch is only ever something the text on the screen can answer - a label appearing, a count
 * reaching a number, the screen changing to another one. There is deliberately no watch that needs
 * a pixel or a guess: if a condition cannot be evaluated from text it is rejected when it is built,
 * not discovered to be unanswerable halfway through a run.
 */
sealed class Watch {
    /** A label he named is on the screen. */
    data class LabelAppears(val text: String) : Watch()

    /** A label carrying a number reaches a threshold - "خطوات" at 3, an item count at 10. */
    data class CountAtLeast(val label: String, val threshold: Int) : Watch()

    /** The screen is now a different one, identified by the same normalised key the recogniser uses. */
    data class ScreenChanged(val key: String) : Watch()
}

data class Condition(
    val watch: Watch,
    val action: Step,
    /** Said out loud when the run stops without the condition ever being true. */
    val name: String
)

object Conditions {

    /** A watch with nothing to look for is not a condition, it is a guess. */
    fun valid(condition: Condition): Boolean = when (val w = condition.watch) {
        is Watch.LabelAppears -> w.text.isNotBlank()
        is Watch.CountAtLeast -> w.label.isNotBlank() && w.threshold > 0
        is Watch.ScreenChanged -> w.key.isNotBlank()
    }

    fun require(condition: Condition) {
        require(valid(condition)) { "a condition has to say what it watches" }
    }

    /**
     * True when the condition holds, from the text on the screen and nothing else. A label watch is
     * a containment test on the normalised label; a count watch reads the number beside the label.
     */
    fun holds(condition: Condition, texts: List<String>): Boolean {
        if (!valid(condition)) return false
        val normalised = texts.map { ScreenFingerprint.normalise(it) }
        return when (val w = condition.watch) {
            is Watch.LabelAppears -> {
                val wanted = ScreenFingerprint.normalise(w.text)
                normalised.any { it.contains(wanted) }
            }
            is Watch.CountAtLeast -> {
                val wanted = ScreenFingerprint.normalise(w.label)
                texts.any { raw ->
                    val n = ScreenFingerprint.normalise(raw)
                    if (!n.contains(wanted)) return@any false
                    val digits = raw.filter { it.isDigit() || it in '٠'..'٩' }
                    digits.isNotEmpty() && digits.toIntOrNull()?.let { it >= w.threshold } == true
                }
            }
            is Watch.ScreenChanged -> {
                val key = ScreenFingerprint.normalise(w.key)
                ScreenFingerprint.eventKey(texts) == key
            }
        }
    }

    /** The first condition that holds, so a taught order decides which one wins when two do. */
    fun firstTrue(conditions: List<Condition>, texts: List<String>): Condition? =
        conditions.firstOrNull { holds(it, texts) }
}
