import com.fishbot.record.AutoRecord

/**
 * A farm and a teach must not read the screen at the same time.
 *
 * Automatic teaching is on by default and starts when the game comes to the front. During a run the
 * projection is already reading the screen for the matcher; starting a recording puts the
 * accessibility screenshot path on the same screen as well - 340 ms apart, each one a full-resolution
 * copy before it is scaled down - for a session that has no target and that the farm never asked for.
 *
 * The rule is one pure function, so it can be asked here without a phone: a live run refuses an
 * automatic session, and a session he started himself is still allowed through.
 */

var bad = 0

fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

fun main() {
    // 1. The case this exists for: a farm is running and the game comes to the front.
    val duringRun = AutoRecord.autoStartRefusal(runLive = true, target = false)
    ck("an automatic session is refused while a run is live", duringRun != null, "refusal=$duringRun")
    ck(
        "and the reason says which of the two capture paths is the problem",
        duringRun?.contains("run is live") == true && duringRun.contains("screen"),
        "refusal=$duringRun"
    )

    // 2. Nothing running: the automatic session starts exactly as it always did.
    ck(
        "with no run, an automatic session is allowed",
        AutoRecord.autoStartRefusal(runLive = false, target = false) == null
    )

    // 3. A teach he started from a page carries a target, and stays allowed even mid-run: it is his
    //    own decision and it knows what it is recording.
    ck(
        "a session with a target is allowed even while a run is live",
        AutoRecord.autoStartRefusal(runLive = true, target = true) == null
    )

    // 4. A refusal is never blank: a line with no reason is the defect this replaces.
    val everyCase = listOf(false to false, false to true, true to false, true to true)
    val refusals = everyCase.map { (live, target) -> AutoRecord.autoStartRefusal(live, target) }
    ck(
        "a refusal always carries a reason, and an allowance carries none",
        refusals.all { it == null || it.isNotBlank() },
        "refusals=$refusals"
    )
    ck("only the live-run automatic case refuses", refusals.count { it != null } == 1, "refusals=$refusals")

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
