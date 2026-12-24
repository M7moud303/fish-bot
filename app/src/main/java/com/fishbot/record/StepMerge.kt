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

/**
 * The second look at a merge: the pictures themselves, not their fingerprints.
 *
 * A 64-bit hash is a filter, not a proof. Two different buttons of the same colour, in the same
 * place in two paths, can land within a few bits of each other - and a merge that passes on the
 * hash alone would leave a row playing a picture it never taught, which is the one failure worse
 * than not merging at all.
 *
 * So a merge is decided twice: the hash says "these two are worth comparing", and this says "these
 * two really are the same picture". Both crops are compared cell by cell on a 32x32 grey copy, and
 * a pair has to be nearly identical on both counts: a small mean difference and no single cell far
 * off. Anything less is not merged, and the row keeps its own picture.
 */
object StepVerify {

    /** The comparison is a [SIZE] x [SIZE] grey copy: small enough to hold, fine enough to see an icon. */
    const val SIZE = 64

    /**
     * The mean difference per channel that still counts as the same picture, out of 255.
     *
     * The comparison runs on a 64x64 copy, so one cell is about three screen pixels: a changed icon
     * moves many cells, and a re-render of the same button moves almost none.
     */
    const val TIGHT = 4

    /** No single cell of the comparison may differ by more than this, out of 255. */
    const val MAX_CELL = 24

    /**
     * True only when the two 32x32 grey copies are the same picture within [TIGHT] on average and
     * [MAX_CELL] at their worst cell. A wrong length is never the same picture.
     */
    fun samePicture(a: IntArray, b: IntArray): Boolean {
        if (a.size != b.size || a.isEmpty() || a.size != b.size) return false
        var total = 0L
        var worst = 0
        for (i in a.indices) {
            val diff = kotlin.math.abs(a[i] - b[i])
            total += diff
            if (diff > worst) worst = diff
        }
        val mean = total.toDouble() / a.size
        return mean <= TIGHT && worst <= MAX_CELL
    }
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

    /**
     * The 64-bit average hash of a 32x32 grey picture: one bit per 4x4 block, set when that block is
     * brighter than the picture's own average.
     *
     * A flat picture, every block on one side of the average, gives a hash that cannot tell anything
     * from anything, so it is reported as zero and never grouped.
     */
    fun hashOfGrey(grey: IntArray): Long {
        val size = StepVerify.SIZE
        if (grey.size != size * size) return 0L
        val cells = IntArray(64)
        var sum = 0L
        for (cy in 0 until 8) {
            for (cx in 0 until 8) {
                var block = 0
                for (y in 0 until 8) {
                    for (x in 0 until 8) {
                        block += grey[(cy * 8 + y) * size + (cx * 8 + x)]
                    }
                }
                cells[cy * 8 + cx] = block / 64
                sum += block / 64
            }
        }
        val average = sum / 64
        var hash = 0L
        var set = 0
        for (i in 0 until 64) {
            if (cells[i] >= average) {
                hash = hash or (1L shl i)
                set++
            }
        }
        return if (set == 0 || set == 64) 0L else hash
    }
}
