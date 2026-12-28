import com.fishbot.store.EventRows

var failures = 0
fun check(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

fun main() {
    val taught = 15000L

    // no override: the taught number is in force, exactly as before this existed
    check("no override keeps the taught timeout", EventRows.timeoutInForce(0L, taught) == taught,
        EventRows.timeoutInForce(0L, taught).toString())

    // his own number wins
    check("his own number is in force", EventRows.timeoutInForce(30000L, taught) == 30000L,
        EventRows.timeoutInForce(30000L, taught).toString())
    check("the bounds themselves are usable",
        EventRows.timeoutInForce(EventRows.MIN_TIMEOUT_MS, taught) == EventRows.MIN_TIMEOUT_MS &&
            EventRows.timeoutInForce(EventRows.MAX_TIMEOUT_MS, taught) == EventRows.MAX_TIMEOUT_MS)

    // an unusable number is not a decision: the taught one stays
    check("below the floor is not in force",
        EventRows.timeoutInForce(1000L, taught) == taught, EventRows.timeoutInForce(1000L, taught).toString())
    check("above the ceiling is not in force",
        EventRows.timeoutInForce(120000L, taught) == taught, EventRows.timeoutInForce(120000L, taught).toString())
    check("a negative is not in force", EventRows.timeoutInForce(-5L, taught) == taught)

    // the taught value is clamped the way it always was
    check("a taught value under a second is clamped up", EventRows.timeoutInForce(0L, 10L) == 1000L,
        EventRows.timeoutInForce(0L, 10L).toString())
    check("a taught value over two minutes is clamped down",
        EventRows.timeoutInForce(0L, 999_999L) == 120_000L, EventRows.timeoutInForce(0L, 999_999L).toString())

    println(if (failures == 0) "ALL PASS" else "$failures FAILED")
    if (failures != 0) System.exit(1)
}
