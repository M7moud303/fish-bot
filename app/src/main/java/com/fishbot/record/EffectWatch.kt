package com.fishbot.record

/**
 * When the presses of one event stop doing anything the app can see.
 *
 * The runner writes one `effect=` line per press, and the word says both what was seen and whether the step
 * had promised anything: «changed»/«unchanged» for a declared press (promise kept or broken),
 * «saw-change»/«saw-same» for an undeclared one (an observation), «unchecked» when nothing could be
 * measured. Three watched presses that changed nothing in a row on one event is the shape of a path whose
 * taps have stopped landing where they used to - a reskin, a screen that moved, a step that now presses the
 * background.
 *
 * The two kinds are read, and sentenced, apart. A taught row declares nothing, so its presses are watched
 * without a promise behind them: the same three presses still get a line, but the sentence says it was an
 * observation and not a broken promise, because a press that legitimately changes nothing is not a fault
 * in his row. A declared press that comes to nothing is the promise broken, and says so.
 *
 * It flags. It does not decide. A bench, a failure count or a stop taken from this reading would be a
 * judgement about his rows, and those are his: the row gets a sentence and the report gets a line, and
 * nothing about what runs changes.
 *
 * Unchecked presses are not counted either way: nothing was measured, and «we did not look» is not
 * evidence of anything.
 */
object EffectWatch {

    /** How many presses in a row have to be watched and come to nothing. */
    const val RUNS = 3

    /** What the row says when a declared press kept coming to nothing: the promise, broken. */
    const val SENTENCE = "آخر 3 مرات الضغط مغيرش حاجة"

    /**
     * What the row says when the presses were never promised to change anything.
     *
     * The same reading, said as what it is: an observation about the screen, not a fault in his row. Without
     * this the first flag on a taught row would read as a lie, because a taught step never declared that its
     * press would change anything.
     */
    const val SENTENCE_SAW = "آخر 3 دوسات مغيروش حاجة على الشاشة — الخطوة مش بتقول إن الدوسة المفروض تغيّر حاجة"

    /**
     * What the row says when the last press the app made there was measured and changed nothing.
     *
     * Read from `press=nothing`, the floor's own judgement of the box under the finger, not from the effect words:
     * a press that changed nothing writes no `effect=` line, so the sentence above could never reach the one run it
     * was written for - a floor raised by a bad sample, every press reading as nothing.
     */
    const val SENTENCE_DEAD = "آخر دوسة مغيرتش حاجة على الشاشة"

    /**
     * The sentence for an event, or null when its last [RUNS] watched presses did not all come to nothing.
     *
     * [eventIds] is every id that event's lines can carry - a row's path and play are two ids for one row.
     * Unchecked presses are skipped rather than counted as failures of the press.
     */
    fun flagFor(eventIds: Collection<String>, lines: List<String>): String? {
        val last = watchedFor(eventIds, lines).takeLast(RUNS)
        if (last.size != RUNS || last.any { it == StepEffect.CHANGED_WORD || it == StepEffect.SAW_CHANGE_WORD }) {
            return null
        }
        // All three came to nothing. Which sentence depends on whether anything was promised: three
        // undeclared presses are an observation, three declared ones are a promise broken.
        return if (last.all { it == StepEffect.UNCHANGED_WORD }) SENTENCE else SENTENCE_SAW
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
            val changed = when (effect) {
                StepEffect.CHANGED_WORD, StepEffect.SAW_CHANGE_WORD -> true
                StepEffect.UNCHANGED_WORD, StepEffect.SAW_SAME_WORD -> false
                else -> continue
            }
            if (event !in words) {
                words[event] = ArrayList()
                order.add(event)
            }
            words[event]!!.add(changed)
        }
        return order.filter { id ->
            val mine = words[id]
            mine != null && mine.size >= RUNS && mine.takeLast(RUNS).none { it }
        }
    }

    /**
     * The events whose latest press line is `press=nothing`, in the ledger's order.
     *
     * A press that changed nothing is written as `press=nothing` and gets no `effect=` line, so [flagFor] - which
     * reads the effect words - cannot see it at all. This reads the press lines, and only the newest one per event:
     * a press that changed nothing earlier and landed now is a row that recovered.
     */
    fun deadLatest(lines: List<String>): List<String> {
        val latest = LinkedHashMap<String, Boolean>()
        for (line in lines) {
            val event = field(line, "event=") ?: continue
            val press = field(line, "press=") ?: continue
            latest[event] = press == "nothing"
        }
        return latest.filterValues { it }.keys.toList()
    }

    /**
     * The watched presses of these events, in the ledger's order, as the words the ledger wrote.
     *
     * Unchecked presses are left out: nothing was measured, so they are not evidence either way.
     */
    private fun watchedFor(eventIds: Collection<String>, lines: List<String>): List<String> {
        val wanted = eventIds.toSet()
        val out = ArrayList<String>()
        for (line in lines) {
            val event = field(line, "event=") ?: continue
            if (event !in wanted) continue
            val effect = field(line, "effect=") ?: continue
            if (effect == StepEffect.CHANGED_WORD || effect == StepEffect.UNCHANGED_WORD ||
                effect == StepEffect.SAW_CHANGE_WORD || effect == StepEffect.SAW_SAME_WORD
            ) {
                out.add(effect)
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
