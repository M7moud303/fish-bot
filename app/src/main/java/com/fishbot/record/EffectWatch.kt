package com.fishbot.record

/**
 * When the presses of one event stop doing anything the app can see.
 *
 * The runner writes one `effect=` line per press: «changed» when it watched the control's own region move,
 * «unchanged» when the window ran out, «unchecked» when the step declared nothing. Three unchanged presses in
 * a row on one event is the shape of a path whose taps have stopped landing where they used to - a reskin, a
 * screen that moved, a step that now presses the background.
 *
 * It flags. It does not decide. A bench, a failure count or a stop taken from this reading would be a
 * judgement about his rows, and those are his: the row gets a sentence and the report gets a line, and
 * nothing about what runs changes.
 *
 * Unchecked presses are not counted either way: a step that declared nothing has not been watched, and
 * «we did not look» is not evidence of anything.
 */
object EffectWatch {

    /** How many presses in a row have to be watched and come to nothing. */
    const val RUNS = 3

    /** What the row says, in his words. One sentence, and it names no step id and no file. */
    const val SENTENCE = "آخر ٣ مرات الضغط مغيرش حاجة"

    /**
     * The sentence for an event, or null when its last [RUNS] watched presses did not all come to nothing.
     *
     * [eventIds] is every id that event's lines can carry - a row's path and play are two ids for one row.
     * Unchecked presses are skipped rather than counted as failures of the press.
     */
    fun flagFor(eventIds: Collection<String>, lines: List<String>): String? {
        val watched = watchedFor(eventIds, lines)
        val last = watched.takeLast(RUNS)
        return if (last.size == RUNS && last.none { it }) SENTENCE else null
    }

    /**
     * The events whose last [RUNS] watched presses all came to nothing, for the report's own line.
     *
     * The same reading as [flagFor], grouped: one id per event, in the order the ledger wrote them.
     */
    fun flagged(lines: List<String>): List<String> {
        val order = ArrayList<String>()
        val words = LinkedHashMap<String, MutableList<Boolean>>()
        for (line in lines) {
            val event = field(line, "event=") ?: continue
            val effect = field(line, "effect=") ?: continue
            if (effect != "changed" && effect != "unchanged") continue
            if (event !in words) {
                words[event] = ArrayList()
                order.add(event)
            }
            words[event]!!.add(effect == "changed")
        }
        return order.filter { id ->
            val mine = words[id]
            mine != null && mine.size >= RUNS && mine.takeLast(RUNS).none { it }
        }
    }

    /** The watched presses of these events, in the ledger's order: true when one was seen to land. */
    private fun watchedFor(eventIds: Collection<String>, lines: List<String>): List<Boolean> {
        val wanted = eventIds.toSet()
        val out = ArrayList<Boolean>()
        for (line in lines) {
            val event = field(line, "event=") ?: continue
            if (event !in wanted) continue
            when (field(line, "effect=")) {
                "changed" -> out.add(true)
                "unchanged" -> out.add(false)
            }
        }
        return out
    }

    /** One `key=value` field of a ledger line, or null when the line does not carry it. */
    private fun field(line: String, key: String): String? {
        for (part in line.trim().split(' ')) {
            if (part.startsWith(key)) return part.removePrefix(key)
        }
        return null
    }
}
