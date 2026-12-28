import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger

var failures = 0
fun check(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

fun attempt(t: Long, acct: String = "acc1") =
    "t=$t event=rowpath:x step=s1 attempt=1 score=0.97 second=0.61 ratio=1.5 size=1 at=10,20 " +
        "threshold=0.86 waited=300 outcome=found frames=3 how=exact fps=4.0 screen=1080x2400 cost=42 acct=$acct"

fun start(t: Long, id: String, build: String) =
    RunLedger.boundaryLine(t, id, RunLedger.BOUNDARY_START, "rowpath:x", "s1", "", "acc1", build)

fun main() {
    val a = start(1000L, "run-1000", "1.9.20(275)")
    val b = RunLedger.boundaryLine(1000L, "run-1000", RunLedger.BOUNDARY_START, "rowpath:x", "s1", "", "acc1")
    check("the seam carries the build", a.contains("build=1.9.20(275)"), a)
    check("a seam with no build keeps the old shape", !b.contains("build="), b)
    check("the seam still starts with t= and carries its kind", a.startsWith("t=1000 run=start at=1000"), a)
    check("the account is still there", a.contains("acct=acc1"), a)

    // one build in the day
    val one = listOf(a, attempt(1100), attempt(1200), RunLedger.endLine(1300, "done", "acc1"))
    val oneGroups = LedgerShare.groupByBuild(one)
    check("one build makes one group", oneGroups.size == 1 && oneGroups[0].first == "1.9.20(275)", oneGroups.toString())
    check("and it holds every line of the block", oneGroups[0].second.size == one.size, oneGroups[0].second.size.toString())

    // two builds in one day
    val two = listOf(
        start(1000L, "run-1", "1.9.19(274)"), attempt(1100), attempt(1200),
        RunLedger.endLine(1300, "done", "acc1"),
        start(2000L, "run-2", "1.9.20(275)"), attempt(2100), attempt(2200), attempt(2300)
    )
    val twoGroups = LedgerShare.groupByBuild(two)
    check("two builds make two groups in order",
        twoGroups.map { it.first } == listOf("1.9.19(274)", "1.9.20(275)"), twoGroups.toString())
    check("each holds its own run's lines",
        twoGroups[0].second.size == 4 && twoGroups[1].second.size == 4,
        twoGroups.map { it.first + "=" + it.second.size }.toString())
    check("the counts add up to the block", twoGroups.sumOf { it.second.size } == two.size)

    // every line already on his phone
    val old = listOf(attempt(1100), attempt(1200))
    val oldGroups = LedgerShare.groupByBuild(old)
    check("lines with no seam land in one unknown group",
        oldGroups.size == 1 && oldGroups[0].first == LedgerShare.UNKNOWN_BUILD, oldGroups.toString())
    check("and none is dropped", oldGroups[0].second.size == old.size)

    // a seam with no build starts a run nobody can name
    val mixed = listOf(
        start(1000L, "run-1", "1.9.20(275)"), attempt(1100),
        RunLedger.boundaryLine(2000L, "run-2", RunLedger.BOUNDARY_START, "rowpath:x", "s1", "", "acc1"),
        attempt(2100)
    )
    val mixedGroups = LedgerShare.groupByBuild(mixed)
    check("a seam with no build does not inherit the build before it",
        mixedGroups.map { it.first } == listOf("1.9.20(275)", LedgerShare.UNKNOWN_BUILD), mixedGroups.toString())

    // a killed seam and an end seam both resolve to the build of their own run
    val seams = listOf(
        start(1000L, "run-1", "1.9.20(275)"), attempt(1100),
        RunLedger.boundaryLine(1200L, "run-1", RunLedger.BOUNDARY_KILLED, "rowpath:x", "s1", "kill", "acc1", "1.9.20(275)"),
        attempt(1300)
    )
    val seamGroups = LedgerShare.groupByBuild(seams)
    check("a killed seam keeps its run's build", seamGroups.size == 1 && seamGroups[0].first == "1.9.20(275)", seamGroups.toString())

    // the invariant over a mixed day
    val day = old + two + one + listOf("a line that is not a ledger line at all")
    val groups = LedgerShare.groupByBuild(day)
    check("every line of the day is in exactly one group", groups.sumOf { it.second.size } == day.size,
        groups.sumOf { it.second.size }.toString() + " of " + day.size)
    check("the builds named are the ones the seams carry",
        groups.map { it.first }.filter { it != LedgerShare.UNKNOWN_BUILD }.toSet() == setOf("1.9.19(274)", "1.9.20(275)"),
        groups.map { it.first }.toString())

    println(if (failures == 0) "ALL PASS" else "$failures FAILED")
    if (failures != 0) System.exit(1)
}
