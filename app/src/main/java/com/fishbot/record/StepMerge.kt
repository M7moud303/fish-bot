package com.fishbot.record

/**
 * Deciding which taught steps are really the same step, so the shared ones are learned once.
 *
 * Every row he teaches carries its own copy of the steps that are the same for all of them: the
 * press that opens the events window, the one that goes to the profile centre, the one that comes
 * back. Those copies are the same picture of the same button in the same place in the path, and
 * teaching the eleventh event means pressing them for the eleventh time.
 *
 * This is the judgement that lets one copy serve all of them, and it is deliberately strict: a
 * wrong merge would make one event's step tap where another event's step should have, which is
 * worse than a duplicate. Two steps are only ever the same step when all of this holds:
 *  - they come from two different rows (a step used by one row is not shared),
 *  - they sit in the same place in the path - both first, both last, or the same index between
 *    (a shared step keeps its role: the way in is always the way in),
 *  - they belong to the same side of a row: a step inside the event is never the way into it,
 *  - they do the same thing (tap, wait or finished) and repeat the same way,
 *  - and their pictures are near-identical: at most [MAX_DISTANCE] of 64 bits apart.
 *
 * Nothing here reads or writes a file: it takes what was measured and says what it would merge, so
 * the decision can be checked without a phone, and so a refusal to merge is visible as a number
 * rather than as a feeling.
 */
data class StepCandidate(
    /** The row or event the step was taught in. Two candidates in one owner are never one step. */
    val owner: String,
    /** Which side of the row it belongs to: the way in, or the steps inside. */
    val side: String,
    /** Its place in that side, and how many steps the side has. */
    val index: Int,
    val count: Int,
    /** The step's own id, kept so the row can be rewritten without losing it. */
    val id: String,
    /** The 64-bit average hash of the step's picture. Zero means no picture: never merged. */
    val hash: Long,
    /** tap, wait or finished, as stored. */
    val action: String,
    val repeat: Boolean
) {
    /** Where the step sits in its path, which is half of what makes two steps the same step. */
    val role: String get() = role(index, count)

    companion object {
        fun role(index: Int, count: Int): String = when {
            index == 0 -> "first"
            index == count - 1 -> "last"
            else -> "at-$index"
        }
    }
}

/** One shared step: the id every row will reference, and the steps that agreed on it. */
data class SharedCluster(
    val ref: String,
    /** The step whose picture the shared entry keeps. */
    val seed: StepCandidate,
    val members: List<StepCandidate>
) {
    /** How many different rows rely on this step. Two is the minimum for it to be shared at all. */
    val uses: Int get() = members.map { it.owner }.distinct().size
}

object StepMerge {

    /**
     * How far two pictures may be and still be the same button. Four of sixty-four bits leaves room
     * for a badge or a tint that changed, and nothing like room for a different button.
     */
    const val MAX_DISTANCE = 4

    /** Bits that differ between two average hashes. */
    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** True when these two steps are the same step, by every test above. */
    fun sameStep(a: StepCandidate, b: StepCandidate): Boolean =
        a.owner != b.owner &&
            a.side == b.side &&
            a.role == b.role &&
            a.action == b.action &&
            a.repeat == b.repeat &&
            a.hash != 0L && b.hash != 0L &&
            distance(a.hash, b.hash) <= MAX_DISTANCE

    /**
     * Groups candidates into shared steps.
     *
     * Each group is grown from one seed and compared to that seed only, never chained through its
     * members: two pictures can each be close to a third and still be far from each other, and a
     * chain would quietly merge the two ends. A step belongs to at most one group, so the result is
     * a decision, not a suggestion. Order is by owner and then index, so the same input always
     * gives the same groups and the same refs.
     */
    fun clusters(candidates: List<StepCandidate>): List<SharedCluster> {
        val ordered = candidates
            .filter { it.hash != 0L }
            .sortedWith(compareBy({ it.owner }, { it.side }, { it.index }))
        val taken = HashSet<Int>()
        val out = ArrayList<SharedCluster>()
        for (i in ordered.indices) {
            if (i in taken) continue
            taken.add(i)
            val seed = ordered[i]
            val members = arrayListOf(seed)
            for (j in i + 1 until ordered.size) {
                if (j in taken) continue
                if (!sameStep(seed, ordered[j])) continue
                taken.add(j)
                members.add(ordered[j])
            }
            if (members.map { it.owner }.distinct().size < 2) continue
            out.add(SharedCluster(ref = ref(seed.hash), seed = seed, members = members))
        }
        return out
    }

    /** The stable id of a shared step: the same picture always earns the same ref. */
    fun ref(hash: Long): String = "lib-" + java.lang.Long.toHexString(hash)
}
