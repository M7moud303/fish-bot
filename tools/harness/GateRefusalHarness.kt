import com.fishbot.safety.TapGate

var failures = 0
fun check(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

fun fresh() {
    TapGate.reset()
    TapGate.monitorOnly = true
    TapGate.runActive = false
}

fun main() {
    // ---- a closed gate is not a rehearsal -----------------------------------------------------
    fresh()
    check("a closed gate says NOT_ARMED", TapGate.allowWhy(1_000L) == TapGate.Refusal.NOT_ARMED,
        TapGate.allowWhy(1_000L).toString())

    // a rehearsal: monitorOnly, and the run is live
    fresh()
    TapGate.runActive = true
    TapGate.monitorOnly = true
    check("a rehearsal says MONITOR_ONLY", TapGate.allowWhy(1_000L) == TapGate.Refusal.MONITOR_ONLY,
        TapGate.allowWhy(1_000L).toString())
    // The counter that stood here (refusedInMonitor) was removed with 0066: nothing read it, no test
    // asserted it, and it counted gate calls rather than frames. The refusal itself is what the
    // callers act on, and that is what the line above checks.

    // an armed run presses
    fresh()
    TapGate.runActive = true
    TapGate.monitorOnly = false
    check("an armed run may press", TapGate.allowWhy(1_000L) == TapGate.Refusal.NONE)
    check("and the press is counted", TapGate.dispatched == 1, TapGate.dispatched.toString())

    // ---- too soon is a rate limit, not a stop -------------------------------------------------
    check("a second press inside the gap is a rate limit",
        TapGate.allowWhy(1_000L + TapGate.MIN_GAP_MS - 1) == TapGate.Refusal.RATE_LIMIT,
        TapGate.allowWhy(1_000L + TapGate.MIN_GAP_MS - 1).toString())
    check("and it did not spend the slot", TapGate.dispatched == 1, TapGate.dispatched.toString())
    check("past the gap it presses again",
        TapGate.allowWhy(1_000L + TapGate.MIN_GAP_MS) == TapGate.Refusal.NONE)
    check("a repeat step gets the shorter gap",
        TapGate.allowWhy(1_000L + TapGate.MIN_GAP_MS + TapGate.REPEAT_GAP_MS, repeatStep = true) == TapGate.Refusal.NONE)

    // a stamp from another clock is cleared rather than trusted
    fresh()
    TapGate.runActive = true
    TapGate.monitorOnly = false
    TapGate.allowWhy(50_000L)
    check("a press older than the stamp is not refused for ever",
        TapGate.allowWhy(1_000L) == TapGate.Refusal.NONE, TapGate.allowWhy(1_000L).toString())

    // close() is what a stop path does
    fresh()
    TapGate.runActive = true
    TapGate.monitorOnly = false
    TapGate.close("stopped")
    check("after close the gate is not armed", TapGate.allowWhy(9_000L) == TapGate.Refusal.NOT_ARMED,
        TapGate.allowWhy(9_000L).toString())

    println(if (failures == 0) "ALL PASS" else "$failures FAILED")
    if (failures != 0) System.exit(1)
}
