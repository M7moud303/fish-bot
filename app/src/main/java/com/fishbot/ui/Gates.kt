package com.fishbot.ui

/**
 * The four things a start needs, counted before the first one is fixed.
 *
 * Every one of them used to be discovered by pressing تشغيل and being refused, one screen at a time,
 * with nothing saying how many were left. A fresh install therefore cost four trips out of the app
 * and back with no idea how long the walk was, and the teach path goes through the same chain, so it
 * was the first thing he met either way.
 *
 * The list is in the order the gates run, so the count he is given is the count he will actually
 * meet: fixing the first one leads to the second, not to a surprise.
 */
object Gates {

    /** One gate: what it is called in a sentence, and whether it is shut right now. */
    data class Gate(val name: String, val shut: Boolean)

    /**
     * The line that goes in front of a refusal, or empty when there is nothing to count.
     *
     * One shut gate is the ordinary case: the refusal already names it and says where to fix it, and
     * a count of one would be noise on every single press. Two or more and the sentence says how
     * many, which ones, and that they go one at a time - because the press that follows opens only
     * the first of them, and he should know that before he starts.
     */
    fun summary(gates: List<Gate>): String {
        val closed = gates.filter { it.shut }
        if (closed.size < 2) return ""
        return "مقفول " + closed.size + ": " + closed.joinToString("، ") { it.name } + " — واحدة واحدة. "
    }

    /**
     * Where a press on a shut notification gate goes: the system's dialog, or the app's own page.
     *
     * The two are not interchangeable. Android 13+ draws the POST_NOTIFICATIONS dialog twice and then
     * stops drawing it - from the third ask on, requestPermissions answers «denied» without showing
     * anything - so a gate that asks every time leaves a start that cannot be made and a press that
     * opens nothing. Past the ask, and whenever the permission is held while the app's notifications
     * are still off, the app's notification page is the only place the switch lives.
     */
    enum class NotifyRoute { ASK, SETTINGS }

    /**
     * What a warning gate does on a press: open its system screen once, then let the press through.
     *
     * Both warnings - the bubble's overlay and the battery - said «البداية اتأجلت دوسة واحدة» and then
     * refused every press, so the one press they promised never came. The wall stayed up unless he
     * granted something the gate itself calls optional, and on a ROM whose overlay page will not open
     * the app could not start at all. The first press opens the screen; the second starts the run and
     * says which control he is missing.
     */
    enum class WarnRoute { OPEN, RUN }

    /**
     * The one sentence for a service the phone lists as on and the app cannot reach.
     *
     * Two surfaces say this state within one press of each other: the start button's own line, and
     * the refusal that press gets. They said it in two sets of words - «مش واصلة» on the button,
     * «لسه ما وصلتش» in the refusal - and named the screen to open two ways, «من إعداداتها» and «من
     * إعدادات Accessibility». One constant, so the button cannot promise a sentence the press does
     * not say. It names no page in Latin on purpose: the press opens that page itself, and the name
     * on his phone's list is his phone's language, not the app's.
     */
    const val SERVICE_LISTED_LINE =
        "الخدمة مفتوحة بس مش واصلة — اقفلها وافتحها من إعداداتها"

    fun warnRoute(shut: Boolean, asked: Boolean): WarnRoute? = when {
        !shut -> null
        !asked -> WarnRoute.OPEN
        else -> WarnRoute.RUN
    }

    /**
     * Whether a warning gate still belongs in the line that goes in front of a refusal.
     *
     * Only while it still refuses. Once its one press has been spent the gate lets the next press
     * through (warnRoute RUN), so a count that kept it promised a stop that was not coming: the line
     * read «مقفول 3 ... واحدة واحدة» about a gate the very next press would walk past, which is the
     * opposite of what the count is for.
     */
    fun warnCounts(shut: Boolean, asked: Boolean): Boolean = warnRoute(shut, asked) == WarnRoute.OPEN

    /**
     * The name the count uses for the service gate, in the state the refusal will name.
     *
     * The two states are one shut gate for the app: switched off, and listed as on with no connection
     * to it. The count said «الخدمة» for both, so the listed state read «مقفول 3: الخدمة، ...» and then,
     * in the same message, «الخدمة مفتوحة بس مش واصلة» - one sentence arguing with itself about the
     * thing he has to go and look at.
     */
    fun serviceName(connected: Boolean, listed: Boolean): String =
        if (!connected && listed) "الخدمة مش واصلة" else "الخدمة"

    fun notifyRoute(sdk: Int, granted: Boolean, enabled: Boolean, asked: Boolean): NotifyRoute? = when {
        enabled -> null
        sdk >= 33 && !granted && !asked -> NotifyRoute.ASK
        else -> NotifyRoute.SETTINGS
    }

    /** What the one start button does when it is pressed. */
    enum class Opens { START, STOP, SERVICE, OVERLAY, NOTIFICATIONS, BATTERY, SAFETY, TEACH, AUTOPILOT, ACCOUNT }

    /** The one start button's own words: its title, its line, and what a press on it does. */
    data class StartButton(val title: String, val subtitle: String, val opens: Opens)

    /**
     * What the page can see right now, in the order the gates ask it.
     *
     * [serviceListed] is the second state of the service gate: the system's list names the service and
     * the app has no connection to it, which is what an OEM battery saver leaves behind when it kills
     * the process. The gate says a different sentence for it, because the row in «متقدم» reads
     * «مفتوحة» at that moment and a refusal that said «مقفولة» would be the page contradicting itself.
     */
    data class StartState(
        val running: Boolean,
        val serviceUp: Boolean,
        val serviceListed: Boolean,
        val overlay: Boolean,
        val notifications: Boolean,
        val batteryFree: Boolean,
        /**
         * Safe mode, which the gates ask about after the notifications and before the battery: it is
         * entered after two abnormal returns of the service and stays until a safety check passes, so
         * a button that did not read it promised a start the press then refused.
         */
        val safeMode: Boolean,
        /**
         * Whether the safety check itself is what the press will meet.
         *
         * Since 22f5e070 the check runs on every press - live in safe mode, the stored pass everywhere else - and a
         * build whose check does not pass refuses the start wherever he is. The button had a branch for every other
         * gate in that list and none for this one, so the page showed the same «ابدأ», the press was refused, the
         * toast named the assertion and faded, and the page said nothing at all. It is the same gap accountKnown's
         * comment describes, one gate later.
         */
        val safetyFailed: Boolean = false,
        /**
         * The «مراقبة فقط» switch: a session that films and never presses.
         *
         * It is here because the autopilot gate had no idea it existed. With monitor-only on and the
         * autopilot off, the button named the autopilot and the press refused - so the session the monitor
         * switch is asking for never started at all, while before that press turned the autopilot on by
         * itself, which is the opposite of what the switch says. A run that cannot press does not need the
         * switch that lets it press.
         */
        val monitor: Boolean = false,
        val rows: Int,
        /**
         * True when the rows could not be read at all, which is not the same state as having none.
         *
         * A fresh install has no rows and the press is the teach. A read that threw has rows on disk that the app
         * could not open, and answering that with «سجّل حدث الأول» sent him to re-teach rows that are still there -
         * while the caption a few dp above said the events could not be read. The press is refused with the same
         * sentence, in startCaptureChecked, so the button and the press say one thing.
         */
        val rowsUnreadable: Boolean = false,
        /**
         * How many of those rows have anything taught on them.
         *
         * A row that exists and was never taught cannot play, so it is not a reason the start button
         * may promise a run. The count defaults to [rows] so a caller that does not know keeps the old
         * reading rather than claiming nothing is taught.
         */
        val taught: Int = rows,
        /**
         * True when the only row a teach press could open is a benched one.
         *
         * A benched row has a path and the queue drops it, so «الأحداث دي محتاجة مسار» is a sentence
         * about a row that has one. It is true only when there is no empty row and no row without a
         * path left: those are taught or entered, and their page is the one that fixes them.
         */
        val teachBenched: Boolean = false,
        /**
         * Whether each warning gate has already spent its one press.
         *
         * The gate lets the second press through (warnRoute), so a button that still said «الدوسة
         * بتفتحه» after the screen had been opened promised something the press no longer does - the
         * same drift the gate work exists to remove, one layer up. Defaults keep the older callers
         * compiling, and false is the honest first state.
         */
        val overlayAsked: Boolean = false,
        val batteryAsked: Boolean = false,
        /**
         * How many events he ticked in the list. Zero means he ticked none, which is every event.
         *
         * The button is one control over a selection he makes elsewhere, so its line has to say which
         * selection it is about to play - otherwise «ابدأ» is a promise he cannot check before the
         * bot starts pressing.
         */
        val selected: Int = 0,
        /**
         * The one row he picked by tapping it, by name, or empty.
         *
         * A tap selects and starts nothing, and the run plays that row alone - so this button, which is
         * the press that starts it, has to say so. Without it the line said «كل الأحداث» over a run that
         * played one row, which is the button promising something the run does not do.
         */
        val picked: String = "",
        /**
         * Whether the autopilot is on - the switch that decides whether a run may press at all.
         *
         * With it off every press is refused, so «ابدأ» started a session that could not touch the
         * screen and answered the press with a toast. It is the sixth gate, and the only one that lives
         * on this same page rather than on a system screen.
         */
        val autopilot: Boolean = true,
        /**
         * Whether the account the screen shows has ever been identified there.
         *
         * The session refuses to play without it and stops before it presses anything, and it is cleared every
         * time he moves to another account - so right after he adds or switches one, every other gate open, the
         * card read «ابدأ» and the press started a run that stopped a second later. It was the one precondition the
         * session refuses for that this button did not name; the default keeps the older callers starting.
         */
        val accountKnown: Boolean = true
    )

    /**
     * The sentence a start gets when the capture is paused by hand, or null when it is not.
     *
     * A paused capture is a running one - CaptureService.pause() refuses unless a session is live - so the start
     * button's first branch is «إيقاف» and a gate there could never be drawn. The doors that really can start a run
     * on a paused capture are the row and mode starts, and every one of them passes through startGates, so the
     * refusal lives there: a run begun on this state sees no frame at all and dies five seconds later on the dead man
     * with a sentence about the camera, on a state this app set itself.
     */
    const val PAUSED_START_LINE = "الالتقاط موقوف — رجّعه من مفتاح «تسجيل الصور»"

    fun pausedStartLine(paused: Boolean): String? = if (paused) PAUSED_START_LINE else null

    /**
     * The gates every start passes, in the order they are asked.
     *
     * The order is data because it has been wrong twice in one day, both times the same way: a refusal placed above
     * a gate whose whole job is to be reached by that press. The rows refusal sat above the account gate, and the
     * pause sat above the notification route - which opens a screen the button had just promised - and above the
     * safety check, which is the only thing that clears safe mode, so a phone in safe mode could not reach the check
     * the button named. [orderViolations] is the rule both of them broke, and it is asked of this list rather than of
     * a comment.
     */
    enum class StartGate {
        /** The accessibility service, which the bot acts through. */
        SERVICE,
        /** The overlay permission, a warning: it costs the bubble, not the run. */
        OVERLAY_WARNING,
        /** The run's own notification, which is also its stop control. It opens a screen. */
        NOTIFICATIONS,
        /** Safe mode: a check that passes is the only thing that clears it. It runs on this press. */
        SAFETY,
        /** A capture paused by hand, which gives a run no frame at all. */
        PAUSED,
        /** Battery optimisation, a warning: it costs the guarantee that the phone will not end the run. */
        BATTERY_WARNING
    }

    /** The order every start asks them in, and the only place that order is written. */
    val START_GATE_ORDER: List<StartGate> = listOf(
        StartGate.SERVICE,
        StartGate.OVERLAY_WARNING,
        StartGate.NOTIFICATIONS,
        StartGate.SAFETY,
        StartGate.PAUSED,
        StartGate.BATTERY_WARNING
    )

    /** Whether this gate can stop the press on its own account, or only says what is missing. */
    fun refuses(gate: StartGate): Boolean = when (gate) {
        StartGate.OVERLAY_WARNING, StartGate.BATTERY_WARNING -> false
        else -> true
    }

    /**
     * Whether the press is meant to reach this gate whatever else is shut.
     *
     * The notification gate opens a system screen and the safety check is the only thing that clears safe mode, so a
     * refusal above either one refuses the press the button promised - and, for safe mode, leaves the phone unable to
     * reach the check at all.
     */
    fun mustBeReached(gate: StartGate): Boolean =
        gate == StartGate.NOTIFICATIONS || gate == StartGate.SAFETY

    /**
     * Every refusing gate that sits above a gate the press must reach, in order.
     *
     * Empty is the only correct answer: a refusal above a reachable gate is a press the button promised and the
     * funnel refused.
     */
    fun orderViolations(order: List<StartGate> = START_GATE_ORDER): List<StartGate> {
        val lastReached = order.indexOfLast { mustBeReached(it) }
        if (lastReached < 0) return emptyList()
        // The service is exempt: without it no screen opens and nothing is read, so it is the one refusal that has to
        // be asked before the rest - and the button names it first for the same reason. Every other refusing gate that
        // is not itself a gate the press must reach belongs below them.
        return order.take(lastReached).filter { refuses(it) && !mustBeReached(it) && it != StartGate.SERVICE }
    }

    /** One row, as the teach press sees it: what it has, and whether the queue drops it. */
    data class TeachRow(
        val id: String,
        val pathTaught: Boolean,
        val playTaught: Boolean,
        val benched: Boolean
    )

    /**
     * The row a teach press opens, decided in one place and by the same order the sentence uses.
     *
     * The sentence and the press were written apart: the button could say «الأحداث دي موقوفة — افتح
     * الحدث واعتمده» and the press still looked for an empty row first, so it landed on a row with
     * nothing on it and no «اعتمده» - and the benched row the sentence named was never opened, while the
     * button went on saying the same thing. One function, both callers.
     *
     * The order: a row with nothing on it is what «علّم حدث» is about; then a row with steps but no path
     * in; then a benched row, which is the only thing left when every other row can already be entered.
     */
    fun teachTarget(rows: List<TeachRow>): TeachRow? =
        rows.firstOrNull { !it.pathTaught && !it.playTaught }
            ?: rows.firstOrNull { !it.pathTaught }
            ?: rows.firstOrNull { it.benched && (it.pathTaught || it.playTaught) }

    /**
     * The verdict of the one start button, in one place.
     *
     * He asked for one button to be the judgement: it starts the run when nothing stands in the way,
     * and when something does, the button itself names it and opens the one screen that fixes it -
     * not a helper line under a row of switches, and not six switches he has to read as a checklist.
     *
     * The order is the order the gates themselves run in, and every gate that refuses a press is in
     * this list. It used to stop at the notifications: the overlay and the battery were counted by the
     * gates and missing here, so on a fresh install the button read «التشغيل والتسجيل يبدأوا على طول»
     * and the press opened a system screen instead - the button's one promise, broken on the first
     * press of the app he had just installed.
     */
    fun startButton(state: StartState): StartButton = when {
        state.running -> StartButton("إيقاف", "الالتقاط شغال — دوسة واحدة تقفله", Opens.STOP)
        // Two states wear the same gate and need two sentences: off is a switch he can turn on, and
        // listed-but-not-connected is a service the system says is on that the app cannot reach.
        !state.serviceUp && state.serviceListed ->
            StartButton("ابدأ", SERVICE_LISTED_LINE, Opens.SERVICE)
        !state.serviceUp -> StartButton("ابدأ", "ناقص: الخدمة — الدوسة بتفتح مكانها", Opens.SERVICE)
        // The overlay costs the bubble, not the run, and the gate still refuses one press so the
        // consent prompt cannot land on top of the system's own page. The line says both things: what
        // is missing, and that the press is the one that opens it.
        !state.overlay && !state.overlayAsked ->
            StartButton("ابدأ", "إذن الظهور فوق التطبيقات مقفول، من غيره مفيش فقاعة — الدوسة بتفتحه", Opens.OVERLAY)
        // Notifications before the spent overlay, because that is the order the gates run in: startGates
        // asks the overlay block and then the notification route, and both notification branches refuse
        // and open a screen. With the spent-overlay line first, the button promised a start and named
        // the notification as the stop control at the exact moment the notification was what was off.
        !state.notifications -> StartButton("ابدأ", "ناقص: الإشعارات — الدوسة بتفتح مكانها", Opens.NOTIFICATIONS)
        // Safe mode refuses the press until a check that actually passes clears it.
        state.safeMode ->
            StartButton("ابدأ", "الوضع الآمن شغال — الدوسة بتعمل فحص الأمان", Opens.SAFETY)
        // And the check itself, which is not the same state as safe mode: safe mode is armed by crashes, this is an
        // assertion the phone just failed. The press re-runs the check, which is the only thing that clears it, and
        // the sentence points at the log the toast names. Opens.START, not SAFETY: this refusal opens no screen.
        state.safetyFailed ->
            StartButton("ابدأ", "فحص الأمان مش عدّى — الدوسة بتعيده، والسجل من «متقدم»", Opens.START)
        // Nothing taught comes before the battery warning: a run with no event cannot start at all,
        // while the battery only threatens to end one half way. The other order sent a fresh install
        // to a system screen first and only then told him to record an event - two system trips for
        // one start, and the first one fixed nothing he could not run without.
        // Before the rows gate: a failed read is not an empty store, and teaching over it is the wrong press.
        state.rowsUnreadable ->
            StartButton("ابدأ", "الأحداث مش مقروءة — اقفل الصفحة وافتحها تاني", Opens.START)
        state.rows <= 0 -> StartButton("سجّل حدث الأول", "مفيش حدث متعلّم — الدوسة بتفتح التسجيل", Opens.TEACH)
        // A row that exists with nothing taught is the same dead press as no row at all: the session
        // starts, plays nothing, and logs one line. He has two of those on his phone, and the button
        // told him both times that the run and the recording start straight away.
        state.taught <= 0 && state.teachBenched ->
            StartButton("افتح الحدث", "الأحداث دي موقوفة — افتح الحدث واعتمده", Opens.TEACH)
        state.taught <= 0 -> StartButton("علّم حدث", "الأحداث دي محتاجة مسار — علّم واحد منهم", Opens.TEACH)
        !state.batteryFree && !state.batteryAsked ->
            StartButton("ابدأ", "توفير الطاقة شغال، ممكن يقطع التشغيل في نصه — الدوسة بتفتحه", Opens.BATTERY)
        // Nothing ticked plays everything, and the line says so: a run over all of them and a run
        // over two of them are the same press, and the only thing that tells them apart is this line.
        // Named like the other five, and last before the selection lines because it is the only one
        // whose press opens a switch on this page rather than a screen. The line says what the press
        // does, so turning the switch on is his press and not the app's.
        // Only when the run would really press: with «مراقبة فقط» on, the session films and never presses,
        // so the switch this gate is about has nothing to do with it.
        // Before the autopilot hint and before every branch that promises a start: this one is a session that
        // stops before its first press, and its press opens the page whose button teaches the account from the
        // screen - the same page the stop sentence names.
        !state.accountKnown ->
            StartButton("ابدأ", "الحساب مش معروف — الدوسة بتفتح صفحة الحساب", Opens.ACCOUNT)
        !state.autopilot && !state.monitor ->
            // The press no longer opens the switch: a primary button that turns a switch on behind
            // him is the one thing on the page he did not press. The line says what the press does
            // now, which is to point at the switch he has to press himself.
            StartButton("ابدأ", "الأوتوبايليت مقفول — شغّله من مفتاحه تحت، وبعدها ابدأ", Opens.AUTOPILOT)
        // The two warnings that no longer refuse, and only now: both are lines over a press that really
        // starts, so every gate that still refuses has to be asked first. They sat above safe mode, the
        // rows, the account and the autopilot, and the button then promised a start on a phone that had
        // none of them open. The overlay one is the common case - the press that declines the bubble
        // spends it - and under that line the press walked past the rows gate and started a session with
        // nothing to play, which is the dead session the rows gate exists to stop.
        !state.overlay ->
            StartButton("ابدأ", "الفقاعة مش هتظهر، والإيقاف من الإشعار", Opens.START)
        // Durability, not capability: the run plays without it, and what is lost is the guarantee
        // that the phone will not end it half way.
        !state.batteryFree ->
            StartButton("ابدأ", "توفير الطاقة شغال — ممكن يقطع التشغيل في نصه", Opens.START)
        state.picked.isNotBlank() ->
            StartButton("ابدأ", "هيشغّل «" + state.picked + "» بس", Opens.START)
        state.selected <= 0 ->
            StartButton("ابدأ", "التشغيل والتسجيل يبدأوا على طول — كل الأحداث", Opens.START)
        else ->
            StartButton("ابدأ", "هيشغّل " + Counts.events(state.selected) + " علّمت عليهم", Opens.START)
    }
}
