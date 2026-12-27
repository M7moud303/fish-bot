package com.fishbot.record

/**
 * When a step's picture should be replaced with the one the screen actually showed.
 *
 * A step fails because its picture stopped looking like the control: the game was reskinned, or the
 * same screen is drawn a little differently on his phone. The app already cuts a candidate crop out of
 * the frame the step failed on and scores it, and it already offers that crop to him. Offering is not
 * enough at the rate this game repeats: a row that needs a fresh picture every time the art shifts is a
 * row he has to babysit, and the whole point is that the app gets better on its own.
 *
 * So this is the decision to repair without him - and it is deliberately strict, because a picture
 * nobody checked is a picture that can tap the wrong thing:
 *
 *  - never the entry step. The entry picture is how the whole row is recognised; a wrong one queues the
 *    wrong event, and that is his decision, not the app's;
 *  - the step must have failed twice. One failure is a screen that was busy; two is the picture;
 *  - the candidate must look enough like the old picture to be the same control (the band the recut
 *    already uses) and must carry real contrast - a flat crop matches everything and means nothing;
 *  - and it must be seen on the frames that follow the failure, not only on the one it was cut from. A
 *    crop that never appears again is a crop of something that was passing through.
 *
 * The decision is separated from the frames, the files and the row so it can be proved without a phone.
 */
object AutoRepair {

    /** Failures of the same step needed before its picture may be replaced. */
    const val FAILURES = 2

    /**
     * The lowest score at which a candidate is still the same control drawn differently.
     *
     * The same number the recut proposal uses: under it the region is not the control at all, and a
     * picture cut from it would be worse than the one it replaces.
     */
    const val RECOGNISABLE = 0.45

    /** A crop with no contrast cannot be found on any screen, so it is not a picture of anything. */
    const val MIN_CONTRAST = 6.0

    /** How many frames after the failure the candidate must also be seen on. */
    const val SEEN_FRAMES = 2

    /** What the app knows when it is deciding. */
    data class Evidence(
        /** Consecutive failures of this step, counting the one that produced the candidate. */
        val failures: Int,
        /** Which step of the event this is. Index 0 is the entry picture. */
        val stepIndex: Int,
        /** The candidate crop scored against the step's current picture. */
        val candidateScore: Double,
        /** The candidate crop's own contrast. */
        val candidateContrast: Double,
        /** Frames after the failure on which the candidate was found again. */
        val seenOnFrames: Int,
        /** False when the step carries no picture at all, which nothing can be compared against. */
        val hasPicture: Boolean = true
    )

    /** What to do about it. */
    sealed class Verdict {
        /** Not enough evidence yet: keep the picture and keep watching. */
        object Wait : Verdict()

        /** This will never be repaired automatically, and why - said once, so the row can say it too. */
        data class Never(val why: String) : Verdict()

        /** Replace the picture with the candidate, keeping the old one so he can undo it. */
        data class Replace(val because: String) : Verdict()
    }

    /**
     * The decision, from what the app has watched.
     *
     * [threshold] is the step's own effective threshold: a candidate that already scores at it is not a
     * broken step at all, so there is nothing to repair.
     */
    fun decide(evidence: Evidence, threshold: Double): Verdict {
        if (evidence.stepIndex == 0) {
            return Verdict.Never("صورة البداية هي اللي الحدث بيتعرف بيها — تتغير بإيدك")
        }
        if (!evidence.hasPicture) return Verdict.Never("الخطوة ملهاش صورة أصلًا — علّمها من جديد")
        if (evidence.candidateScore >= threshold) {
            // The picture already matches at the step's own threshold: the failure was the screen, not
            // the art. Replacing a working picture would be the app undoing a good teach.
            return Verdict.Never("الصورة لسه بتطابق — الفشل كان من الشاشة مش من الصورة")
        }
        if (evidence.candidateContrast < MIN_CONTRAST) {
            return Verdict.Never("الصورة الجديدة مفيهاش تفاصيل كفاية")
        }
        if (evidence.candidateScore < RECOGNISABLE) {
            return Verdict.Never("الجزء اللي اتقطع مش هو الزرار")
        }
        if (evidence.failures < FAILURES) return Verdict.Wait
        if (evidence.seenOnFrames < SEEN_FRAMES) return Verdict.Wait
        return Verdict.Replace("الخطوة فشلت ${evidence.failures} مرات والصورة الجديدة بتتطابق على الشاشة")
    }
}
