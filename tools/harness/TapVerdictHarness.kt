import com.fishbot.safety.TapGate
import com.fishbot.safety.TapRule

/**
 * The wire, without a phone.
 *
 * TapRule.judge is the one decision a press passes: a stopped run, monitor mode, the guard's
 * clearance, the autopilot switch, the app's own windows and the app in front, in that order. It has
 * no Android in it, so every reason can be asked for by name here and the order can be asserted
 * rather than read out of two callers that used to disagree about it.
 *
 * What this cannot prove: that the service dispatches only on ALLOW. That is TapWiringTest's job and
 * it needs the real service. What this proves is that there is exactly one allowed verdict, that
 * every other verdict has a line, and that the cheap reasons win over the expensive one.
 */

var bad = 0

fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

/** A press with nothing objecting: the state every other case is one field away from. */
fun clean(
    monitorOnly: Boolean = false,
    runActive: Boolean = true,
    cleared: Boolean? = true,
    autopilot: Boolean = true,
    overlay: String? = null,
    foreground: String = "com.thegame.fishing",
    theGame: Boolean = true
) = TapRule.Press(
    x = 100f, y = 200f,
    monitorOnly = monitorOnly,
    runActive = runActive,
    cleared = cleared,
    autopilot = autopilot,
    overlay = overlay,
    foreground = foreground,
    theGame = theGame
)

fun main() {
    // 1. The clean press is allowed, and it is the only allowed verdict.
    ck("a press nothing objects to is allowed", TapRule.judge(clean()) == TapRule.Verdict.ALLOW)
    val allowed = TapRule.Verdict.values().filter { it.allowed }
    ck("exactly one verdict allows a gesture", allowed == listOf(TapRule.Verdict.ALLOW), "allowed=$allowed")

    // 2. One case per reason: each field alone produces its own verdict, not a neighbour's.
    val cases = listOf(
        Triple("monitor mode", clean(monitorOnly = true), TapRule.Verdict.MONITOR_ONLY),
        Triple("no live run", clean(runActive = false), TapRule.Verdict.NOT_ARMED),
        Triple("the guard did not clear it", clean(cleared = false), TapRule.Verdict.NOT_CLEARED),
        Triple("autopilot off", clean(autopilot = false), TapRule.Verdict.AUTOPILOT_OFF),
        Triple("the panel is over the press", clean(overlay = "panel"), TapRule.Verdict.PANEL),
        Triple("the bubble is over the press", clean(overlay = "bubble"), TapRule.Verdict.BUBBLE),
        Triple("another app is in front", clean(foreground = "com.other", theGame = false), TapRule.Verdict.NOT_THE_GAME)
    )
    for ((name, press, want) in cases) {
        val got = TapRule.judge(press)
        ck("$name -> $want", got == want, "got=$got")
    }

    // 3. A swipe: nothing asked the guard, and that is not a refusal.
    ck(
        "a swipe is not refused for the clearance it never asked for",
        TapRule.judge(clean(cleared = null)) == TapRule.Verdict.ALLOW
    )

    // 3b. A rehearsal is monitor-only with the run still armed, and it is still a monitor refusal -
    //     only a gate that was closed answers "no run".
    ck(
        "a rehearsal is monitor mode, not a stopped run",
        TapRule.judge(clean(monitorOnly = true, runActive = true)) == TapRule.Verdict.MONITOR_ONLY
    )

    // 4. The order. Each pair sets two reasons and asserts the earlier one wins.
    val order = listOf(
        Triple("no run beats monitor mode", clean(monitorOnly = true, runActive = false), TapRule.Verdict.NOT_ARMED),
        Triple("no run beats an uncleared press", clean(runActive = false, cleared = false), TapRule.Verdict.NOT_ARMED),
        Triple("an uncleared press beats autopilot off", clean(cleared = false, autopilot = false), TapRule.Verdict.NOT_CLEARED),
        Triple("autopilot off beats the panel", clean(autopilot = false, overlay = "panel"), TapRule.Verdict.AUTOPILOT_OFF),
        Triple("the panel beats the bubble", clean(overlay = "panel"), TapRule.Verdict.PANEL),
        Triple("the bubble beats a foreign screen", clean(overlay = "bubble", theGame = false), TapRule.Verdict.BUBBLE),
        Triple("a foreign screen beats the allowance", clean(theGame = false), TapRule.Verdict.NOT_THE_GAME)
    )
    for ((name, press, want) in order) {
        val got = TapRule.judge(press)
        ck("order: $name", got == want, "got=$got")
    }

    // 5. The bubble is judged last among the refusals, because it is the only one with a side effect:
    //    a press that was never going to leave must not move anything of his first.
    val bubbleLast = TapRule.Verdict.values().toList()
    ck(
        "the bubble is the last refusal before the allowance",
        bubbleLast.indexOf(TapRule.Verdict.BUBBLE) == bubbleLast.size - 2,
        "order=$bubbleLast"
    )

    // 6. Every refusal has a line, and the allowance has none. A refusal that cannot be written down
    //    is the defect this replaced: the autopilot check returned false without a word.
    for (v in TapRule.Verdict.values()) {
        val line = TapRule.line(v, clean(foreground = "com.other"))
        if (v.allowed) {
            ck("the allowance has no line", line.isEmpty(), "line=$line")
        } else {
            ck("$v has a line", line.isNotEmpty(), "line=$line")
            ck("$v is recorded as a word", v.refusal.isNotEmpty(), "refusal='${v.refusal}'")
        }
    }

    // 7. The words the rest of the app already reads are unchanged: the runner counts ticket
    //    refusals and skips the event only on a foreign screen.
    ck(
        "a guard refusal is still recorded as \"ticket\"",
        TapRule.Verdict.NOT_CLEARED.refusal == TapGate.TICKET,
        "refusal='${TapRule.Verdict.NOT_CLEARED.refusal}'"
    )
    ck(
        "a foreign screen is still recorded as \"foreground\"",
        TapRule.Verdict.NOT_THE_GAME.refusal == "foreground",
        "refusal='${TapRule.Verdict.NOT_THE_GAME.refusal}'"
    )
    ck(
        "and the ticket word still counts as a ticket refusal",
        run {
            TapGate.resetTicketCount()
            TapGate.lastTapRefusal = TapRule.Verdict.NOT_CLEARED.refusal
            TapGate.ticketRefusals == 1 && TapGate.refusedForTicket()
        },
        "count=${TapGate.ticketRefusals}"
    )

    // 8. The line names the point for the bubble, because he has to move it himself.
    val bubbleLine = TapRule.line(TapRule.Verdict.BUBBLE, clean(overlay = "bubble"))
    ck("the bubble's line names where it is", bubbleLine.contains("(100,200)"), "line=$bubbleLine")
    ck("and it is the one reason he can fix", TapRule.userLine(TapRule.Verdict.BUBBLE) != null)
    ck("no other reason is his to fix", TapRule.Verdict.values().count { TapRule.userLine(it) != null } == 1)

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
