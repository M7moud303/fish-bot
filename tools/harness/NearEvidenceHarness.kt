import com.fishbot.record.AdaptiveThreshold
import com.fishbot.store.StepRecord

/**
 * One timeout is one attempt.
 *
 * At a timeout the runner counts the attempt itself, then probes the frame for the best placement.
 * Folding that probe through foldMiss counted the same timeout twice, and only when the probe found
 * something near the taught position - so a step's attempts depended on what was on the screen rather
 * than on how often it ran, and the rules that read attempts saw half again as many failures.
 *
 * foldNearEvidence adds the evidence and no attempt. foldMiss keeps its own meaning for the caller
 * that has one fact to report: the store, when a run tells it about a miss.
 */

var bad = 0

fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

fun main() {
    // 1. The runner's sequence, done right: count the attempt, then add the probe's evidence.
    var record: StepRecord? = null
    record = AdaptiveThreshold.fold(record, null, firstTry = false)
    ck("the timeout counts one attempt", record?.attempts == 1, "attempts=${record?.attempts}")
    ck("and no hit", record?.hits == 0)
    record = AdaptiveThreshold.foldNearEvidence(record, 0.80, atTaughtPosition = true)
    ck("the probe does not count a second attempt", record?.attempts == 1, "attempts=${record?.attempts}")
    ck("but its score is kept as evidence", record?.scores == listOf(0.80), "scores=${record?.scores}")

    // 2. The pairing this replaces, for the record: two attempts for one timeout.
    var doubled: StepRecord? = null
    doubled = AdaptiveThreshold.fold(doubled, null, firstTry = false)
    doubled = AdaptiveThreshold.foldMiss(doubled, 0.80, atTaughtPosition = true)
    ck("fold then foldMiss counted the same timeout twice", doubled?.attempts == 2, "attempts=${doubled?.attempts}")

    // 3. foldMiss counts its attempt whether or not it has a placement to add. That is its contract,
    //    and it is why the runner must not call it after counting the attempt itself: a timeout whose
    //    probe found a placement was counted twice, and one whose probe found nothing was counted once.
    val noPlacement = AdaptiveThreshold.foldMiss(StepRecord(attempts = 1), null, atTaughtPosition = false)
    ck("foldMiss counts an attempt even with no placement", noPlacement.attempts == 2, "attempts=${noPlacement.attempts}")

    // 4. foldMiss keeps its own contract for the store's caller.
    val store = AdaptiveThreshold.foldMiss(null, 0.80, atTaughtPosition = true)
    ck("foldMiss still counts its own attempt", store.attempts == 1, "attempts=${store.attempts}")
    ck("and keeps the score", store.scores == listOf(0.80), "scores=${store.scores}")

    // 5. Evidence that is not evidence adds nothing, and does not count.
    val weak = AdaptiveThreshold.foldNearEvidence(StepRecord(attempts = 1), 0.71, atTaughtPosition = true)
    ck("a placement under the floor adds no score", weak.scores.isEmpty(), "scores=${weak.scores}")
    ck("and does not touch the attempt count", weak.attempts == 1, "attempts=${weak.attempts}")
    val away = AdaptiveThreshold.foldNearEvidence(StepRecord(attempts = 1), 0.95, atTaughtPosition = false)
    ck("a placement away from the taught spot adds no score", away.scores.isEmpty(), "scores=${away.scores}")

    // 6. And a real sequence of timeouts adds one attempt each.
    var run: StepRecord? = null
    repeat(3) {
        run = AdaptiveThreshold.fold(run, null, firstTry = false)
        run = AdaptiveThreshold.foldNearEvidence(run, 0.80, atTaughtPosition = true)
    }
    ck("three timeouts are three attempts", run?.attempts == 3, "attempts=${run?.attempts}")
    ck("and three pieces of evidence", run?.scores?.size == 3, "scores=${run?.scores}")

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
