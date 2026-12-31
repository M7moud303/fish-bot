package com.fishbot.record

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * The run ledger, handed to the system share sheet.
 *
 * Every run writes evidence - the score a step got, the best score elsewhere, the size that found
 * it - and until now there was no way to get that file off the phone, so the calibration loop was
 * blocked on a file nobody could read. This is a share intent on a file that already exists: no new
 * screen, no new copy of the data.
 *
 * A content URI, never a file path: `file://` is refused by the receiver on a modern target. The
 * provider is not exported and grants a read for the one URI that is shared.
 */
object LedgerShare {

    /** The authority this app's ledger provider answers on. */
    const val AUTHORITY = "com.fishbot.ledger"

    /** The report's ceiling in characters, and how much of the header is always kept. */
    private const val CAP = 1_500_000
    private const val HEADER_KEEP = 4_000

    /**
     * What the header and the events section say when the rows could not be read.
     *
     * Reading the rows is the one thing in this report that can fail, and it used to fall back to an empty list:
     * the file he sends when something is wrong printed «rows 0 · done 0 · partial 0 · benched 0» and drew the
     * events heading with nothing under it. A report that says he has no rows when he has twelve, in the one place
     * the problem was meant to show, is worse than a report with a hole in it - so the hole is named, and no number
     * is invented for it.
     */
    private const val ROWS_UNREAD = "rows — القراءة فشلت"

    /** The same sentence shape for the play budget: a read that failed is not a day that played nothing. */
    private const val PLAYED_UNREAD = "played today — القراءة فشلت"

    /**
     * How much of each of the two reason logs travels with the report.
     *
     * The ledger says what was attempted; these two say why anything stopped. log.txt carries the stop
     * line «وقف آمن: …» and safety.log carries the refusals and the service's own notes - and neither
     * could leave the phone, so a report arrived with fourteen hundred attempt lines and no sentence
     * saying why a run ended. Forty thousand characters of each is the tail of a day, and both fit inside
     * the cap that already exists rather than raising it.
     */
    private const val REASON_CHARS = 40_000

    /**
     * The day, as one file.
     *
     * A day of use has to be readable afterwards without a computer and without a second control:
     * this is that file. It carries a header (version, device, the day's span and the counts), one
     * line per event (its steps, whether it finished today, whether it is benched and why, whether
     * it is محل نظر), every ledger line, and the crash record. It is capped and rotated, because a
     * heavy day must never produce a file the share sheet cannot hand over.
     */
    fun report(context: Context): File? {
        val dir = File(context.filesDir, "runledger").apply { mkdirs() }
        val ledger = RunLedger.file(context)
        val ledgerLines = if (ledger.isFile) ledger.readLines() else emptyList()
        // Read here because the header counts them: the ledger says what was attempted, these two say why
        // anything stopped, and until now neither could leave the phone.
        val logFile = File(context.filesDir, "log.txt")
        val logText = if (logFile.isFile) runCatching { logFile.readText() }.getOrDefault("") else ""
        val safetyText = runCatching { com.fishbot.safety.SafetyLog.read(context) }.getOrDefault("")
        // The mechanism lens, which until now was the one file he could open but never send: the orphan
        // picture count - the number that decides whether the cleanup can be switched on at all - is
        // written there once per sweep, and a number that never leaves the phone cannot decide anything.
        val appLogFile = File(context.filesDir, "app.log")
        val appLogText = if (appLogFile.isFile) runCatching { appLogFile.readText() }.getOrDefault("") else ""
        // A session with no run - a teach, and nothing else - writes no ledger line and no crash file, and
        // it used to get no report at all («مفيش سجل تشغيل لسه») while the mechanism lens held the one
        // number that session produces: the orphan picture count. The file exists when any of the three
        // has something in it.
        if (ledgerLines.isEmpty() && !File(context.filesDir, "last-crash.txt").isFile && appLogText.isBlank()) {
            return null
        }

        // The day the app is on, not the calendar date of this instant. Formatted from the clock, the head said the
        // 1st at 02:00 while the file's own «today» window - which now starts at the hour he set - started on the 31st,
        // so the file contradicted itself two hundred lines apart.
        val dayKeyToday = TodaySource.dayKey(context)
        val day = dayKeyToday.replace("-", "")
        val todayFull = dayKeyToday
        val todayShort = dayKeyToday.substringAfter("-", dayKeyToday)
        // Both reason logs carry a date per line and were read whole: their counts sat beside «ledger lines N
        // today», so a whole history read as one day, and on a quiet morning the printed tail was all
        // yesterday's under a heading that said today.
        // The same boundary the ledger below is split by, not the day's name. A line stamped 01-02 at 01:30 is
        // yesterday's day when the day starts at 06:00, and comparing the stamp's date to the day's name put it
        // under «earlier» while the ledger counted the run it came from as today.
        val zone = java.time.ZoneId.systemDefault()
        val dayStart = dayStartMs(context)
        val logToday = splitLogByDay(logText, dayStart, zone, todayFull, todayShort)
        val safetyToday = splitLogByDay(safetyText, dayStart, zone, todayFull, todayShort)
        // The lens word is a field of the line, and app.log carries the faults lens as well - SafetyLog
        // writes every safety line into both files. Counting the whole file under a «mechanism» heading
        // printed safety lines twice, once in each block, and made the number and the name disagree.
        val mechanismToday = splitLogByDay(
            appLogText.lines().filter { it.contains(" " + com.fishbot.record.AppLog.Lens.MECHANISM.word + " ") }
                .joinToString("\n"),
            dayStart, zone, todayFull, todayShort
        )
        val head = StringBuilder()
        head.appendLine("fishbot 303 · " + versionName(context))
        head.appendLine(
            "device " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL +
                " · Android " + android.os.Build.VERSION.RELEASE +
                " (sdk " + android.os.Build.VERSION.SDK_INT + ")"
        )
        // The hour the day began at, beside its name: the two windows in this file - the ledger's and the
        // reason logs' - are the same boundary only if the file says where that boundary is.
        head.appendLine(
            "day " + day + " · from " + String.format(java.util.Locale.US, "%02d:00", FlowPrefs.dayStartHour(context)) +
                " · now " + System.currentTimeMillis()
        )
        // Which account this file describes. The rows section below reads the active account's rows,
        // and until now nothing in the file said which one that was.
        val accountLabel = runCatching {
            com.fishbot.store.AccountStore.activeLabel(context)
        }.getOrDefault("?")
        val accountId = runCatching { com.fishbot.store.AccountStore.active(context) }.getOrDefault("")
        head.appendLine("account " + accountLabel + (if (accountId.isBlank()) "" else " · " + accountId))

        // The Result, not its default: a read that failed is not an account with no rows, and the two printed the
        // same before this.
        val rowsRead = runCatching { com.fishbot.store.EventRows.list(context) }
        val rowsOrNull = rowsRead.getOrNull()
        val rows = rowsOrNull ?: emptyList()
        val rowsFailed = rowsOrNull == null
        val now = System.currentTimeMillis()
        var done = 0
        var partial = 0
        var benched = 0
        var review = 0
        // Today's runs, from the run's own record and never from a row's modified time: finished is a
        // run that got through every step, stopped is one that did not, and a row that has not run
        // today counts in none of them.
        var runs = 0
        var finished = 0
        // A run that walked past a step reached the end and did not play the path in full. It is not
        // finished and it is not stopped - nothing stopped on it - so without a count of its own it fell
        // into «rows stopped», which is the number he reads as «the bot broke».
        var skipped = 0
        // A run that played and could not be confirmed is neither finished nor stopped, and it used to be
        // counted as one or the other here: the header's own arithmetic said a day had finished every run
        // it ran.
        var unconfirmed = 0
        // A run that walked the row from its first step to its last and pressed nothing: nothing
        // stopped it and it played nothing, so it is neither finished nor stopped. It counted as
        // finished while the run's own record was never written for it - and «rows stopped» is the
        // number he reads as «the bot broke», which this ending is not.
        var noPress = 0
        val state = FlowState(context)
        val events = StringBuilder()
        events.appendLine("rows for " + accountLabel)
        // The same sentence as the header, where the rows would have been listed: a heading with nothing under it
        // reads as "no rows", and this file must not say that when it does not know.
        if (rowsFailed) events.appendLine(ROWS_UNREAD)
        for (row in rows) {
            val status = state.status(row.id)
            if (status == FlowState.DONE) done++
            // A row that was started and not finished is a fourth state, and until now it counted nowhere: not
            // done, not skipped, and the header had no word for it. It is the one state where the bot knows
            // exactly where it stopped.
            if (status.startsWith(FlowState.IN_PROGRESS + ":")) partial++
            val streak = com.fishbot.store.EventStore.consecutiveFailures(context, row.id)
            // The run's own rule, not a copy of it. This counted a row as out of the rotation at three
            // while EventStore.FAILS_TO_BENCH has been six since 2ad2240 - so the file that leaves the
            // phone said a row was benched while the runner kept playing it, and one row could read
            // "streak 3" in its own line and be counted as benched in the header above it.
            val benchedRow = com.fishbot.store.EventStore.isBenched(context, row.id)
            if (benchedRow) benched++
            val reason = com.fishbot.store.EventStore.reviewReason(context, row.id)
            if (reason.isNotBlank()) review++
            // Why the last run stopped, in the same words the ledger's `run=end ... why=` carries. The row
            // line said the row stopped and never said why, so a ceiling that ran out, a screen that
            // stopped being safe and a row that broke on its fourth step read the same in the file he
            // sends - and each one wants a different thing from him. The killed marker is not a reason a
            // person reads, and the line already says «interrupted» for it.
            val why = row.lastRunWhy.trim()
            val of = if (row.lastRunOf > 0) row.lastRunOf else row.path.size + row.play.size
            // Which step it stopped at, beside the reason. The sentences from StopWhy are generic by design
            // («الخطوة مش ظهرت في وقتها»), so the one reader who has to act on them could not tell which step to
            // open - and that number is written on the row at every stop, blamed or not. Only for a run that
            // actually stopped: a run that reached the end of its path is not a stop, and its pointer is
            // whatever the last stop before it left behind, which would put an old step beside a fresh finish.
            val stoppedRun = row.lastRunAt > 0L && of > 0 && row.lastRunDone < of
            val whyLine =
                (if (why.isEmpty() || why == com.fishbot.store.LastRun.KILLED) "" else " · وقف: " + why) +
                    if (stoppedRun) {
                        stopMark(
                            com.fishbot.store.EventStore.stopStep(context, row.id),
                            com.fishbot.store.EventStore.stopOfSteps(context, row.id)
                        )
                    } else ""
            // The same run the row's card shows, in the shape a person reads: the clock, how far it got,
            // how long it took, and the first-try count through the rule the card uses. The raw fields
            // used to go into the file - an epoch, a millisecond count, and a bare zero for a run that
            // never scored a step, which reads as "no step was clean" in a file with no card beside it.
            // The day's own word first, and the run's flag when the day has moved on since: a row that ran
            // unconfirmed and then ran again has a newer state, and its last run is the one this line
            // describes - so the flag is the fallback, not the other way round.
            val unconfirmedRow = status == FlowState.UNCONFIRMED || row.lastRunUnconfirmed
            val lastRun = if (row.lastRunAt > 0L) {
                if (sameDay(row.lastRunAt, dayStart, now)) {
                    // Counted where the run is counted, so the three words always add up to it.
                    runs++
                    if (unconfirmedRow) unconfirmed++
                    // A run that walked past a step reached the end of the path and did not play it
                    // in full, and the card calls that DONE_SKIPPED rather than a clean finish. It is
                    // not counted here: this file is the evidence he sends about what the bot did, and
                    // a generous reading of a run the app itself knows was not played in full is the
                    // one thing it must not contain.
                    // A finished run is one that got through every step AND pressed: a walk with no
                    // press reached the end without playing anything, and the card says so in its own
                    // word rather than «تمام».
                    else if (of > 0 && row.lastRunDone >= of && row.lastRunSkipped == 0 &&
                        row.lastRunTries > 0
                    ) finished++
                    else if (of > 0 && row.lastRunDone >= of && row.lastRunSkipped == 0) noPress++
                    else if (of > 0 && row.lastRunDone >= of) skipped++
                }
                RunLine.of(
                    at = row.lastRunAt, now = now, done = row.lastRunDone, of = of,
                    ms = row.lastRunMs, first = row.lastRunFirst,
                    // The parts the row knows, so this number and the header's played-today add up instead of
                    // one of them counting the time the phone was away.
                    awayMs = row.lastRunAway, teachMs = row.lastRunTeach
                )
            } else {
                "last none"
            }
            // The card's cut-off state, said here too, and only while it is newer than the run that
            // ended: an interrupted marker older than a clean run is history, not the row's state.
            val interrupted = if (row.interruptedAt > row.lastRunAt && row.interruptedAt > 0L) {
                " · interrupted " + RunLine.clock(row.interruptedAt, now, dayStart) +
                    (if (row.interruptedStep > 0) " step " + row.interruptedStep else "")
            } else ""
            // The bench state beside the streak, so a benched row and a row with a streak cannot be
            // read as the same thing: the reason a row is out is the count against the rule, and
            // reviewReason below is a different state - محل نظر - that a benched row may not have.
            // The marks the header counts, on the line that owns them. Only for a run that is today's,
            // which is the set the header counts - otherwise the line would mark a run the header never
            // counted, and the two would disagree in the other direction.
            val runMarks = if (row.lastRunAt > 0L && sameDay(row.lastRunAt, dayStart, now)) {
                runMarks(
                    done = row.lastRunDone, of = of, skipped = row.lastRunSkipped,
                    tries = row.lastRunTries, unconfirmed = unconfirmedRow,
                    statusUnconfirmed = status == FlowState.UNCONFIRMED
                )
            } else ""
            val benchState = if (benchedRow) {
                " · محبوس " + streak + "/" + com.fishbot.store.EventStore.FAILS_TO_BENCH
            } else ""
            events.appendLine(
                "row " + row.name + " · path " + row.path.size + " · play " + row.play.size +
                    " · today " + status + " · streak " + streak + benchState + interrupted +
                    " · " + lastRun + runMarks + whyLine +
                    reviewNote(reason, row.reviewedAt, now, dayStart)
            )
        }
        // The file is named for today and the rows above it are today's, but the ledger block used to
        // be everything still in the file - today, yesterday and whatever KEEP had not rotated out -
        // with no boundary, so two halves of one file disagreed about what «today» means. Every line
        // carries its own epoch in t=, so the day is knowable per line and is used now: today's lines
        // are pasted, anything older is summarised in one line instead.
        val (todayLines, earlierLines) = split(ledgerLines, dayStartMs(context))
        // Then by account, within the day: the capture track writes acct= on every new line, and an
        // attempt under one account read beside another's is the mix-up this file exists to avoid.
        // Every line already on his phone has no acct=, so those land in one unnamed block instead of
        // being dropped, and the count is said per account.
        val groups = groupByAccount(todayLines)
        val perAccount = groups.joinToString(", ") { (acct, lines) ->
            (if (acct.isBlank()) "بدون حساب" else acct) + " " + lines.size
        }
        // The ledger half of this line is counted from the file and stays true whatever the rows did; the row half
        // is printed only when the rows were actually read.
        val ledgerCounts = " · ledger lines " + todayLines.size + " today" +
            (if (perAccount.isBlank()) "" else ", " + perAccount) + " · " + earlierLines.size + " earlier"
        head.appendLine(rowsLine(rowsOrNull, done, partial, benched, review, ledgerCounts))
        // The counts here are rows, not runs: `runs` above is incremented inside the per-row loop, and
        // `finished` only when that row's last run got through every step. A farm of thirty rounds on one
        // row read «runs 1 · finished 1», and a row that finished four times and failed the fifth read
        // «runs 1 · stopped 1». The day's real run count is the seam arithmetic below, printed once, under
        // the word runs.
        // The three add up to the runs: finished + stopped + unconfirmed = runs, and a run that is none of
        // them would be a run this file has no word for.
        // Not printed when the rows could not be read: every number in it is counted inside the per-row loop, so
        // all of them would be zero - a day with no runs, in a day the rows were never seen. The line above says
        // why the numbers are missing.
        if (!rowsFailed) {
            head.appendLine(
                "rows run today " + runs + " · rows finished " + finished + " · rows stopped " +
                    (runs - finished - skipped - unconfirmed - noPress) + " · skipped " + skipped +
                    " · unconfirmed " + unconfirmed + " · no press " + noPress
            )
        }
        // Which build the day's attempts ran on, and how many lines under each. A day with an install in
        // the middle of it used to read as one build - the header's own version, read when he taps share -
        // so every finding of the form «did the new build make it worse» was attributed to whichever
        // build happened to be installed at export time.
        // Seeded with the build of the last seam before today. A run that spans midnight has its run=start -
        // the seam that carries build= - in the before-today block, and its attempt lines after 00:00 in
        // today's, so those lines had no seam before them and landed on UNKNOWN_BUILD: the largest block of
        // an ordinary night was attributed to «؟», and because that made two builds the header printed
        // «more than one build today: ? first, 1.9.20(275) last» - a warning about an install that did not
        // happen, on the night run that is the longest of his day. The seed is only an inheritance from the
        // run already open; a start with no build still starts a run nobody can name.
        val seedBuild = earlierLines.lastOrNull {
            seamKind(it).isNotBlank() && buildOf(it).isNotBlank()
        }?.let { buildOf(it) }.orEmpty()
        val builds = groupByBuild(todayLines, seedBuild)
        if (builds.size > 1) {
            head.appendLine(
                "more than one build today: " + builds.first().first + " first, " +
                    builds.last().first + " last"
            )
        }
        head.appendLine(
            "builds " + builds.joinToString(" · ") { (build, lines) -> build + " " + lines.size }
        )
        // Counted, not just pasted: a reader has to know whether the section below is a day of lines or
        // the last thirty seconds of one.
        head.appendLine(
            "log lines " + logToday.first.count { it.isNotBlank() } + " today · " +
                logToday.second.count { it.isNotBlank() } + " earlier · safety lines " +
                safetyToday.first.count { it.isNotBlank() } + " today · " +
                safetyToday.second.count { it.isNotBlank() } + " earlier · mechanism lines " +
                mechanismToday.first.count { it.isNotBlank() } + " today · " +
                mechanismToday.second.count { it.isNotBlank() } + " earlier" +
                // The cut, said the way the ledger says its own: a rotation deletes the older file, so a
                // day whose mechanism section starts at a rollover marker is a window and not the day.
                (com.fishbot.record.AppLog.rolloverCount(
                    mechanismToday.first + mechanismToday.second
                ).let { if (it > 0) " · rolled over " + it + "×" else "" })
        )
        // How long the bot played today, and how many events it played. PlayBudget has measured both, per
        // account and per day, since it was written - and nothing read them back, so the number was written
        // on every run and shown nowhere, while the object's own header said it was "measured and shown".
        // The account is the active one, and PlayBudget keeps its minutes per account - so this number is
        // one account's day while the ledger above it is every account's: the header already prints a count
        // per account a few lines up, and a day with two of them read one account's minutes as the day's.
        // Named when the day really holds more than one, because with one account the number is the day's.
        //
        // Printed even when it is zero. A header that drops a field when its value is zero reads as a fault,
        // and «0 min · 0 credited» is the truth about a day that has not played yet - the same reason the log
        // and safety counts are printed as counts rather than left out when they are small.
        // The Results, not their defaults: a failed read and a day that has not played yet both printed
        // «0 min · 0 credited», and a zero there is a number he acts on - four lines above an events count it would
        // contradict. Null is a read that failed; a read that worked and found nothing is a real zero and prints as
        // one.
        val playedMinutes = runCatching { PlayBudget.minutesToday(context) }.getOrNull()
        val playedEvents = runCatching { PlayBudget.eventsToday(context) }.getOrNull()
        // «credited», not «events»: this number is the credit PlayBudget counts for a run that played, and the
        // ledger's own event count twelve lines below counts event=done lines - a failed event writes one and earns
        // no credit. Two numbers both called «events» and four apart in the same header is a pair he tries to
        // reconcile and cannot. Each says what it counts now: credited runs beside the minutes, event runs below.
        val playedWho = if (groups.size > 1) {
            " (" + runCatching { com.fishbot.store.AccountStore.activeLabel(context) }.getOrDefault("") + ")"
        } else {
            ""
        }
        head.appendLine(playedLine(playedMinutes, playedEvents, playedWho))
        // Runs, and how many of them the phone ended rather than the app. A killed run writes no end
        // line, and without this count the file reads as a day of clean runs.
        //
        // Counted by the seams that carry an id, not by the word. One run writes two beginnings - markRunBegin's
        // `run=begin` and noteRunPosition's `run=start` - and two endings - markRunEnd's `run=end` and
        // closeRunRecord's seam `run=end ... id=...`. Counting the words made a clean flow run read
        // «unaccounted 1» and a mode end read begun 1 ended 2, so the line alarmed on clean days and was
        // quiet on the day it exists to catch. The plain markers are still counted, and printed only when
        // they disagree with the seams, because that difference is the signal.
        // A run that was open at midnight begins in "before today" and ends today. Counted by its own
        // begin line it read «runs begun 0 · ended 1» - a run that finished without starting, the shape
        // that sends him looking for a fault - every night, which is when he plays. A run counts on the
        // day it closed, the same rule the finished-event count follows, so its begin is carried in.
        // A dry pass is not a run here either. A row review walks the row and presses nothing, and its two
        // seams were counted with the runs' - so a day with one real run and two reviews read «runs begun 3
        // · ended 3» and «run presses 40 · runs counted 3», his own presses divided across three runs, two
        // of which cannot press. The seams that carry pass= are counted on their own line instead, in the
        // same shape eventPresses uses for the event line.
        runsLines(
            todayLines, earlierLines,
            liveRun = runCatching { com.fishbot.safety.TapGate.runActive }.getOrDefault(false)
        ).forEach { head.appendLine(it) }
        // When the newest cut-off run actually died, and when it began.
        //
        // A killed seam carries three moments and they are not the same one: `began=` is the run's
        // start, `last=` is the newest thing it wrote before it died, and `at=` is the launch that
        // noticed. Without this line the report could only count cut-off runs, and the two fields
        // written for exactly this question had no reader at all - a field nobody reads is the same
        // shape as a value written on one side and never read on the other.
        cutOffLine(todayLines, System.currentTimeMillis(), dayStart)?.let { head.appendLine(it) }
        // The press count, read back. The runner writes one event=done line per event with presses= on
        // it precisely so this file can answer «did that event actually do anything» without opening
        // log.txt: a line that ended with no press is not a success, and a day of them is a day of the
        // app walking through his events and touching nothing.
        head.appendLine(eventPresses(todayLines))
        // And what the runs cost: one seam per run, carrying the presses that left the app while it ran.
        head.appendLine(runPresses(todayLines))
        // What the presses were proven to have done. The runner writes one effect= line per press - changed,
        // unchanged or unchecked - and until now nothing read them, so a day of steps nobody could check and
        // a day of steps whose presses were all seen to work read the same in the file he sends.
        head.appendLine(effectHealth(todayLines))
        // The presses that were measured and changed nothing. They write `press=nothing` and no `effect=` line, so
        // every line above this one is blind to them: the run he is chasing - a floor raised by a bad sample, every
        // press reading as nothing - filed itself under `unchecked ... ended`, which means "we did not measure this
        // press", when the app measured it and that measurement is what stopped the run.
        deadTaps(todayLines).takeIf { it.isNotEmpty() }?.let { head.appendLine(it) }
        // The same reading as the row's sentence, said once for the whole day: which events' last three
        // watched presses did nothing. A flag for him to look at, never a decision.
        // Skipped when the rows could not be read: with no rows to name, a flagged id would be reported as
        // «صف اتشال» - a row deleted after the ledger wrote it - and no flags at all would read as «flags —». Both
        // are claims about rows this file never saw.
        if (!rowsFailed) head.appendLine(effectFlags(todayLines, rows))
        head.appendLine(captureHealth(todayLines))
        // The pairs of prints, counted - a measurement of its own, kept away from the effect line above it
        // because they answer different questions and a reader would take one as corroborating the other.
        // The number the learning layer is meant to be built on, said before anything is built on it.
        head.appendLine(printPairs(todayLines))

        val tail = StringBuilder()
        if (groups.isEmpty()) tail.appendLine("--- ledger (today) ---")
        for ((acct, lines) in groups) {
            tail.appendLine(
                "--- ledger (today" + (if (acct.isBlank()) "" else ", " + acct) + ") ---"
            )
            lines.forEach { tail.appendLine(it) }
        }
        tail.appendLine("--- earlier ---")
        tail.appendLine(earlierSummary(earlierLines))
        // The two reason logs, after the ledger and before the crashes: the trim below drops from the
        // front, so the reasons survive it and the oldest attempt lines are what go.
        // The cap is on today's lines, not on the file: what he sends is evidence about the phone now, and
        // yesterday's tail crowding it out was the same defect as the heading.
        val logTail = tailFromLine(logToday.first.joinToString("\n"), REASON_CHARS)
        val safetyTail = tailFromLine(safetyToday.first.joinToString("\n"), REASON_CHARS)
        tail.appendLine(
            "--- log (today, last " + logTail.length + " of " + logToday.first.joinToString("\n").length +
                " · " + logToday.second.size + " earlier lines) ---"
        )
        tail.appendLine(logTail.ifBlank { "none" })
        tail.appendLine(
            "--- safety (today, last " + safetyTail.length + " of " + safetyToday.first.joinToString("\n").length +
                " · " + safetyToday.second.size + " earlier lines) ---"
        )
        tail.appendLine(safetyTail.ifBlank { "none" })
        // The mechanism lens, capped the same way and on today's lines for the same reason. This is where
        // «pictures: N unnamed in row-x/path» arrives, which is the count the cleanup switch waits on.
        // Capped through tailFromLine like the two above it: this section was added after that fix and
        // copied the takeLast it replaced, so its first printed line could be the tail of a line - and a
        // mechanism line whose stamp is gone cannot be dated, which is what the heading promises it is.
        val mechanismTail = tailFromLine(mechanismToday.first.joinToString("\n"), REASON_CHARS)
        tail.appendLine(
            "--- mechanism (today, last " + mechanismTail.length + " of " +
                mechanismToday.first.joinToString("\n").length + " · " +
                mechanismToday.second.size + " earlier lines) ---"
        )
        tail.appendLine(mechanismTail.ifBlank { "none" })
        val crash = File(context.filesDir, "last-crash.txt")
        // Its own date beside the heading: a crash from three installs ago pasted under a report about today
        // reads as today's.
        val crashDate = if (crash.isFile) {
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                .format(java.util.Date(crash.lastModified()))
        } else ""
        tail.appendLine(if (crash.isFile) "--- crashes (last-crash.txt, " + crashDate + ") ---" else "--- crashes (none) ---")
        if (crash.isFile) tail.append(crash.readText().take(20000)) else tail.appendLine("none")

        var body = head.toString() + events + tail
        body = trimmed(body)
        val out = File(dir, "share-" + day + ".txt")
        return try {
            out.writeText(body)
            rotate(dir, out)
            out
        } catch (e: Throwable) {
            null
        }
    }

    /**
     * The report cut to its ceiling, on line boundaries.
     *
     * Both cuts used to land on a character count. On a heavy day the header was cut mid-line - possibly
     * through the capture/cost/age line itself, so the summary he reads was incomplete - and the first
     * line after the marker was the tail of an attempt line, starting at something like `temp=31.5` with
     * no `t=`. A reader that takes lines as records read a mangled record or dropped it, while the
     * header's own counts had been computed from whole lines.
     *
     * The header now ends on a line boundary and the tail starts at the beginning of a line. Pure, so
     * both edges are checked off a phone.
     */
    internal fun trimmed(body: String, cap: Int = CAP, headerKeep: Int = HEADER_KEEP): String {
        if (body.length <= cap) return body
        val headerEnd = lineStartAtOrBefore(body, headerKeep)
        val marker = "\n… " + (body.length - cap) + " characters trimmed …\n"
        // The marker costs room too: subtracting only the header from the ceiling let the file run over
        // it by the marker's own length, which is what the old trim did as well.
        val keep = (cap - headerEnd - marker.length).coerceAtLeast(1)
        val tailFrom = lineStartAfter(body, body.length - keep).coerceIn(headerEnd, body.length)
        return body.substring(0, headerEnd) + marker + body.substring(tailFrom)
    }

    /** Just after the last line end at or before [at]; 0 when the text has none that early. */
    private fun lineStartAtOrBefore(text: String, at: Int): Int {
        if (at <= 0 || text.isEmpty()) return 0
        val nl = text.lastIndexOf('\n', (at - 1).coerceAtMost(text.length - 1))
        return if (nl < 0) 0 else nl + 1
    }

    /** Just after the first line end at or after [at]; [at] itself when the text has none after it. */
    private fun lineStartAfter(text: String, at: Int): Int {
        val from = at.coerceIn(0, text.length)
        val nl = text.indexOf('\n', from)
        return if (nl < 0) from else nl + 1
    }

    /**
     * Today's ledger lines and how many are older, from each line's own `t=`.
     *
     * Pure and Context-free so the day boundary can be tested without a phone: the caller passes the
     * local midnight it means. A line whose `t=` will not read is counted as earlier, never silently
     * kept - a line of unknown age in a section labelled today is the same lie the split removes.
     */
    fun splitByDay(lines: List<String>, dayStartMs: Long): Pair<List<String>, Int> {
        val (today, earlier) = split(lines, dayStartMs)
        return today to earlier.size
    }

    private fun split(lines: List<String>, dayStartMs: Long): Pair<List<String>, List<String>> {
        val today = ArrayList<String>()
        val earlier = ArrayList<String>()
        for (line in lines) {
            val at = lineTime(line)
            if (at != null && at >= dayStartMs) today.add(line) else earlier.add(line)
        }
        return today to earlier
    }

    /**
     * The line's own time, from the first field [RunLedger.line] writes, or null when it has none.
     *
     * Falls back to the `at=` field for a line whose first field is not the time. The stage-closed line
     * was written "stage=closed at=..." and read as a line with no date: it was counted into "before
     * today" and never printed, on every event that finished, and the file he shares has no other line
     * that says whether a stage closed or the app decided it had. The writer is fixed too; this is for
     * the lines already on his phone, written by the older build.
     */
    /**
     * Nothing before this can be a clock this app wrote: 2020-01-01, and a monotonic reading is not a date.
     */
    private const val EARLIEST_SANE_MS = 1_577_836_800_000L

    private fun lineTime(line: String): Long? {
        val first = line.substringBefore(' ')
        if (first.startsWith("t=")) return first.removePrefix("t=").toLongOrNull()
        val at = line.split(' ').firstOrNull { it.startsWith("at=") } ?: return null
        // A value no wall clock could be is not a date: the memory line was stamped with the monotonic
        // clock, and read back as one it put the line in 1970 and moved the whole older block's range
        // there. Undated is the honest reading of a number like that.
        return at.removePrefix("at=").toLongOrNull()?.takeIf { it >= EARLIEST_SANE_MS }
    }

    /**
     * The instant the app's day began, for a clock reading [nowMillis], with the day starting at [hour].
     *
     * The most recent time that hour came round, not the next one. The day starting at 06:00 means a file written at
     * 02:00 belongs to the day that began yesterday at 06:00 - the day [TodayClock] names, because it shifts the
     * instant back by the same hours before taking the date. Taking today's 06:00 instead is an instant in the
     * future: every line of the running day then falls on the «before today» side, and the file says the day holds
     * nothing while the page still marks those rows «تم» and the cap counts them.
     */
    internal fun dayStartMs(nowMillis: Long, hour: Int, zone: java.time.ZoneId): Long =
        java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone(zone)).apply {
            timeInMillis = nowMillis
            set(java.util.Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
            // Only the boundary that has already happened is this day's: an hour still to come today belongs to the
            // day that began yesterday at the same hour.
            if (timeInMillis > nowMillis) add(java.util.Calendar.DAY_OF_MONTH, -1)
        }.timeInMillis

    /** The same boundary for this phone: the hour he set, and the clock reading now. */
    private fun dayStartMs(context: android.content.Context): Long =
        dayStartMs(System.currentTimeMillis(), FlowPrefs.dayStartHour(context), java.time.ZoneId.systemDefault())

    /** What the older lines were, in one line: how many, and the span they cover. */
    private fun earlierSummary(earlier: List<String>): String {
        if (earlier.isEmpty()) return "none before today"
        val times = earlier.mapNotNull { lineTime(it) }
        val undated = earlier.size - times.size
        val said = if (undated > 0) " · " + undated + " with no date" else ""
        val oldest = times.minOrNull() ?: return earlier.size.toString() + " lines before today" + said
        val newest = times.maxOrNull() ?: oldest
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        return earlier.size.toString() + " lines before today, oldest " +
            fmt.format(java.util.Date(oldest)) + ", newest " + fmt.format(java.util.Date(newest)) + said
    }

    /**
     * The day's lines split by the account each one was run under, in the order the accounts first
     * appear. Pure and Context-free so the grouping can be tested without a phone.
     *
     * A line with no acct= - every line written before the capture track added it - lands in one
     * unnamed group rather than being dropped, and one account keeps one group however the file is
     * ordered.
     */
    fun groupByAccount(lines: List<String>): List<Pair<String, List<String>>> {
        val order = ArrayList<String>()
        val byAccount = LinkedHashMap<String, MutableList<String>>()
        for (line in lines) {
            val acct = accountOf(line)
            val bucket = byAccount.getOrPut(acct) {
                order.add(acct)
                ArrayList<String>()
            }
            bucket.add(line)
        }
        return order.map { it to (byAccount[it] ?: emptyList()) }
    }

    /**
     * The words the card already uses for a run that did not finish cleanly, on the row's own line.
     *
     * The header counts four states - finished, no press, skipped, unconfirmed - and the lines under it
     * carried none of them, so a row that stepped over steps printed 5/7 as though it finished, a row that
     * ran without a single press printed 7/7 as though all was well, and a row that ran unconfirmed carried
     * no word at all. A count with no line under it reads as a statistic with no owner.
     *
     * [statusUnconfirmed] is the day's own state: the mark is suppressed when the line already says
     * «محل نظر» through that state, so it is not said twice.
     */
    internal fun runMarks(
        done: Int,
        of: Int,
        skipped: Int,
        tries: Int,
        unconfirmed: Boolean,
        statusUnconfirmed: Boolean
    ): String {
        if (of <= 0 || done < of) return if (unconfirmed && !statusUnconfirmed) " · " + Marks.UNCONFIRMED else ""
        val marks = StringBuilder()
        if (skipped > 0) marks.append(" · عدّى ").append(skipped).append(" خطوة")
        else if (tries == 0) marks.append(" · من غير دوس")
        if (unconfirmed && !statusUnconfirmed) marks.append(" · " + Marks.UNCONFIRMED)
        return marks.toString()
    }

    /** The line's own account, from the acct= field RunLedger.line writes, or "" when it has none. */
    /** The build label for a line that belongs to no run this app can name. */
    const val UNKNOWN_BUILD = "?"

    /**
     * The day's lines split by the build of the run each one belongs to, in the order the builds first
     * appear. Pure and Context-free so the grouping can be tested without a phone.
     *
     * The build is written once per seam, on the `run=start` line, so a line's build is the build of the
     * last run that began before it. A line before any seam - every line already on his phone, and every
     * line of a build that did not write the field - lands in one [UNKNOWN_BUILD] group and is never
     * dropped. A seam with no build starts a run nobody can name, so the lines under it are unknown
     * rather than inherited from the run before: that is what stops the first run after an install being
     * silently attributed to the build that ran before it.
     */
    fun groupByBuild(lines: List<String>, seed: String = ""): List<Pair<String, List<String>>> {
        val order = ArrayList<String>()
        val byBuild = LinkedHashMap<String, MutableList<String>>()
        // The build of the run that was already open when this block began. Empty for a day that starts
        // clean, which is every line already on his phone and every day that follows an install.
        var current = seed
        for (line in lines) {
            val own = buildOf(line)
            // A start begins a run, so a start with no build starts a run nobody can name. An end or a
            // killed belongs to the run that is already open: one that names no build keeps the build of
            // that run, because the alternative is to file a run's own ending under «unknown» and split
            // the run across two groups.
            val kind = seamKind(line)
            if (kind == RunLedger.BOUNDARY_START || kind == "begin") {
                current = own
            } else if (own.isNotBlank()) {
                current = own
            }
            val key = if (own.isNotBlank()) own else current
            val label = key.ifBlank { UNKNOWN_BUILD }
            byBuild.getOrPut(label) {
                order.add(label)
                ArrayList()
            }.add(line)
        }
        return order.map { it to (byBuild[it] ?: emptyList()) }
    }


    /**
     * The day's run counts, as the lines the report prints: begun, ended, cut off, and the dry passes.
     *
     * Pure and Context-free so the arithmetic can be tested without a phone - which is what the run seam's
     * own defect needed: reading the pass word after the gate closed made every ordinary run's end seam say
     * «monitor», the two seams of one run disagreed, and this block then printed «runs begun 1 · ended 0 ·
     * unaccounted 1 · passes 1» on a clean run.
     */
    internal fun runsLines(
        todayLines: List<String>,
        earlierLines: List<String>,
        liveRun: Boolean
    ): List<String> {
        val out = ArrayList<String>(3)
        val passSeams = todayLines.filter {
        it.contains("run=end ") && it.contains("id=") && field(it, "pass=") != null
        }
        val endedSeams = todayLines.filter {
        it.contains("run=end ") && it.contains("id=") && field(it, "pass=") == null
        }
        val killedSeams = todayLines.filter { it.contains("run=killed ") }
        val closedIds = (endedSeams + killedSeams).mapNotNull { field(it, "id=") }.toSet()
        val beganToday = todayLines.count {
        it.contains("run=start ") && it.contains("id=") && field(it, "pass=") == null
        }
        val carriedIn = earlierLines.count { line ->
        line.contains("run=start ") && line.contains("id=") && field(line, "pass=") == null &&
            field(line, "id=") in closedIds
        }
        val began = beganToday + carriedIn
        val ended = endedSeams.size
        val plainBegins = todayLines.count { it.contains("run=begin ") }
        val plainEnds = todayLines.count { it.contains("run=end ") && !it.contains("id=") }
        val killed = killedSeams.size
        // And the gap stated rather than left to be noticed: a begin that is neither ended nor marked
        // is a run this file cannot account for, and a report that can say so cannot quietly certify a
        // clean day.
        // A run that is running right now has a begin and no end yet, and it is not a run the file
        // cannot account for: the line said «unaccounted 1» on every report taken during a run, which
        // is when he takes one - the same alarm on a clean day this block was rewritten to stop. Asked
        // here rather than passed in, because every door that builds a report wants the same answer.
        // A run that is open, not a session that is up. CaptureService.running is the session: it is
        // true for a whole teach, between two rounds of a farm, and in the idle minute after a run ends -
        // so the one unmatched begin this line exists to catch was subtracted away in exactly the state
        // a report is usually built in, and the file said nothing. TapGate.runActive is set where a run
        // is armed and cleared where it ends, which is the question this line asks.
        val unaccounted = began - ended - killed - (if (liveRun && began > 0) 1 else 0)
        // How much of the day the file no longer holds. RunLedger.trim keeps the newest 750 lines once the
        // file passes 1500 and marks the cut with a run=trim line; without this the counts on this line read
        // as the whole day when they are a window, and a reader of the file cannot tell.
        val trimMarks = todayLines.mapNotNull { line ->
            if (field(line, "run=") == "trim") field(line, "dropped=")?.toIntOrNull() ?: 0 else null
        }
        out.add(
        "runs begun " + began + " · ended " + ended + " · cut off " + killed +
            (if (carriedIn > 0) " · " + carriedIn + " carried in from before today" else "") +
            (if (unaccounted > 0) " · unaccounted " + unaccounted else "") +
            // A negative count is a number the reader has to see: it means ends this block has no
            // begin for, which the line above used to hide by printing only the positive.
            (if (unaccounted < 0) " · " + (-unaccounted) + " ends with no begin" else "") +
            (if (passSeams.isNotEmpty()) " · passes " + passSeams.size else "") +
            (if (trimMarks.isNotEmpty()) {
                " · trimmed " + trimMarks.size + "× (" + trimMarks.sum() + " lines dropped)"
            } else "")
        )
        // Printed only when a legacy marker is actually in the day's lines. The app writes seams only now,
        // so a day with a run has plainBegins 0 and plainEnds 0, and the difference is not two readers
        // disagreeing - it is one reader that no longer writes. The line is worth having exactly in the
        // case it was built for: a day where both formats exist and their counts differ.
        if (plainBegins > 0 && plainBegins != began) {
            out.add("begin markers " + plainBegins + " · seam begins " + began)
        }
        if (plainEnds > 0 && plainEnds != ended) {
            out.add("end markers " + plainEnds + " · seam ends " + ended)
        }
        return out
    }

    /** Which kind of seam this line is - start, end, killed, or the older begin - or "" when it is not one. */
    private fun seamKind(line: String): String {
        val kind = line.split(' ').firstOrNull { it.startsWith("run=") }?.removePrefix("run=") ?: return ""
        return if (kind in SEAMS) kind else ""
    }

    /** The four kinds of seam this app has written: start and end are current, begin is older. */
    private val SEAMS = listOf("start", "end", "killed", "begin")

    /** The line's own build, from the build= field RunLedger.boundaryLine writes, or "" when it has none. */
    private fun buildOf(line: String): String =
        field(line, "build=") ?: ""

    private fun accountOf(line: String): String =
        field(line, "acct=") ?: ""

    /**
     * The day's capture health, from the ledger lines themselves: the spread of the frame rate, the
     * screen it was captured at, and what a frame cost.
     *
     * A line with no fps is skipped - an attempt that never got a frame is not evidence about the
     * frame rate - and a day with no such line at all prints a dash, never a zero, because a zero
     * there reads as a measurement that was taken. This is the line that lets a report answer «was the
     * step missing or was the phone slow» without asking him anything.
     *
     * Pure, so it can be tested without a phone. The three keys are the ones the capture track writes
     * on each line: fps=, screen= (WxH) and cost= (ms per frame).
     */
    /**
     * «محل نظر» and its reason, dated the way every other stamp in this file is.
     *
     * The reason stays until a run succeeds, so an undated note from three days ago read as the last thing that
     * happened - the row's own card was fixed for exactly this and the report was not. [reviewedAt] is NOT_KNOWN
     * on a row written before the key existed, and then nothing is printed: no brackets, no 1970.
     *
     * Pure, so the three readings are asserted without a Context.
     */
    /**
     * « · وقف عند الخطوة 3 من 7», or nothing.
     *
     * Nothing when no stop was recorded, because a mark about the step a run stopped at must never print 0 -
     * that reads as the first step. The total is printed only when the row knows it: «من» with no number after
     * it is a sentence cut in half, and the step alone still says which one to open.
     */
    internal fun stopMark(step: Int, of: Int): String = when {
        step <= 0 -> ""
        of > 0 -> " · وقف عند الخطوة " + step + " من " + of
        else -> " · وقف عند الخطوة " + step
    }

    fun reviewNote(reason: String, reviewedAt: Long, now: Long, dayStart: Long? = null): String {
        if (reason.isBlank()) return ""
        if (reviewedAt <= 0L) return " · محل نظر: " + reason
        return " · محل نظر: " + reason + " · " + RunLine.clock(reviewedAt, now, dayStart)
    }

    fun captureHealth(lines: List<String>): String {
        val fps = ArrayList<Double>()
        val cost = ArrayList<Double>()
        val age = ArrayList<Double>()
        // The phone's own temperature, from the begin line. It is written on every run=begin and nothing
        // read it, so the question it exists to answer - a throttled phone or a stuck bot - could not be
        // read at a glance from the report. Integer.MIN_VALUE is what the writer puts for "unknown", so
        // anything absurd is dropped rather than printed as a reading.
        // Two readings now, and they mean different things: the begin seam's, taken before anything was
        // played, and the end seam's, taken as the run closed. One list printed as a spread read as a
        // range of one thing when it was the first minute and the last minute of a run.
        val tempBegin = ArrayList<Double>()
        val tempEnd = ArrayList<Double>()
        // How many seams said temp=unknown: a phone that never answers the battery must not read the same as
        // a build that never wrote the field.
        var tempUnknown = 0
        // Every size the day was captured at, with how many lines each, not the first one seen. A
        // rotation mid-day makes two sizes, and naming one of them mixed the numbers from both: a
        // `cost 40-300 ms` range reads as a phone slowing down when the 300 is a frame at the other
        // size, about double the pixels - which is the question this line exists to answer.
        val screens = LinkedHashMap<String, Int>()
        for (line in lines) {
            // A missing reading and a reading of zero are different facts, and the ledger writes
            // both: "-" or -1 for "nothing was measured", a real 0.0 for a capture that was stopped.
            // Only the negative and the dash are unknown. A zero stays, because a phone that
            // measured no frames per second is exactly what this line exists to show.
            field(line, "fps=")?.toDoubleOrNull()?.let { if (it >= 0.0) fps.add(it) }
            field(line, "cost=")?.toDoubleOrNull()?.let { if (it >= 0.0) cost.add(it) }
            // The number the press budget actually decides on. It was written on every line and read
            // by nothing, so a session where every press was refused for a 400-600 ms frame could
            // still report healthy fps and a low cost - the reason was on every line and nobody summed
            // it. -1 means "nothing was measured", so it is filtered out rather than printed as a zero.
            field(line, "age=")?.toDoubleOrNull()?.let { if (it >= 0.0) age.add(it) }
            // A seam that carries temp=unknown is not a build without the field: batteryTemp writes that
            // word when the phone does not answer, and dropping it silently made the two look identical.
            val rawTemp = field(line, "temp=")
            if (rawTemp != null && rawTemp != "unknown") {
                rawTemp.toDoubleOrNull()?.let { t ->
                    if (t > -100.0 && t < 150.0) {
                        when (field(line, "run=")) {
                            "begin" -> tempBegin.add(t)
                            "end" -> tempEnd.add(t)
                        }
                    }
                }
            } else if (rawTemp == "unknown") {
                tempUnknown++
            }
            field(line, "screen=")?.let { size ->
                if (size.isNotBlank() && size != "-") screens[size] = (screens[size] ?: 0) + 1
            }
        }
        if (fps.isEmpty()) return "capture —"
        val spent = if (cost.isEmpty()) "—" else spread(cost)
        val aged = if (age.isEmpty()) "—" else spread(age)
        // No reading at all is a dash, never a zero: a temperature the phone did not report is not 0°.
        // And the two readings are named by where they come from, so a cool begin and a hot end read as
        // what they are instead of as one number that happens to be the lowest of the day.
        val warmth = (if (tempBegin.isEmpty() && tempEnd.isEmpty()) "—" else
            "begin " + (if (tempBegin.isEmpty()) "—" else spread(tempBegin) + "°") +
                " → end " + (if (tempEnd.isEmpty()) "—" else spread(tempEnd) + "°")) +
            (if (tempUnknown > 0) " · " + tempUnknown + " unknown" else "")
        // One size is named as it is; two are named with their counts, so the reader can see which
        // numbers belong to which screen instead of subtracting two sizes himself.
        val geometry = if (screens.isEmpty()) "—" else screens.entries.joinToString(" · ") { (size, n) ->
            if (screens.size == 1) size else size + " " + n
        }
        return "capture " + spread(fps) + " fps · " + geometry + " · cost " + spent +
            " ms · age " + aged + " ms · temp " + warmth
    }

    /**
     * How many events ended today, how many of those finished, and how many failed.
     *
     * Two lines make up the day: `event=done`, written for every event that reached its end and carrying
     * its own `presses=` and `done=`, and `event=fail`, written when an event stopped before its end with
     * the step it stopped on and how many steps there were. A day with neither is written as a dash,
     * never as zeros: the fields only exist on builds that write them, and «events 0» on a ledger that
     * cannot say would be a measurement that was never taken.
     *
     * `done=` is not a verdict on the event. It is true for a real run that pressed at least once, so it
     * separates an event that pressed from one that pressed nothing; it never separated a run that
     * finished from one that broke, and a broken run wrote no done line at all - which is why a day of
     * twelve events where eight failed read as a day of four. That is what the fail line answers.
     *
     * `pressed` counts the events that pressed, finished or failed: the bot did press, and whether the
     * event then finished is the count beside it. Before the fail line existed only finished events
     * could be in it, so this number reads higher on a day with failures than the old line would have.
     *
     * A day from a build that wrote no fail line prints no failed count rather than «failed 0»: it
     * cannot say, and this file does not answer a question it did not measure.
     *
     * Pure, so it is tested without a phone.
     */
    fun eventPresses(lines: List<String>): String {
        val done = lines.filter { field(it, "event=") == "done" }
        val fails = lines.filter { field(it, "event=") == "fail" }
        if (done.isEmpty() && fails.isEmpty()) return "event runs —"
        // A dry pass that stopped is not a failed event: a monitor pass and a rehearsal press nothing by
        // construction, so counting their stops turned a day of him inspecting rows into a day the bot
        // walked its events and broke on them - the same reason the done half excludes them.
        val realFails = fails.filter { field(it, "pass=") == null }
        // A stop the phone caused is written on the line and counted as stopped, not as failed: it is a
        // fact of the night, and it is not a row he should go looking for.
        val blamedFails = realFails.filter { field(it, "blame=") != "no" }
        val stopped = realFails.size - blamedFails.size
        // A dry pass is not a run. A monitor pass and a rehearsal both walk the row and press nothing by
        // construction, so counting them here turned a day of him inspecting rows into a day the bot
        // walked its events and touched nothing. Lines from older builds carry no pass= and are counted
        // as they were.
        val passes = done.count { field(it, "pass=") != null } +
            fails.count { field(it, "pass=") != null }
        val real = done.filter { field(it, "pass=") == null }
        // Two partitions of the same total, and each has to sum to it or the line reads as a day that
        // cannot account for its own events: finished + failed + stopped, and pressed + zero-press.
        // Counting zero-press over the done lines alone left an event that failed before its first press
        // - the commonest way a row fails - inside `events` and in none of the three buckets.
        val ended = real + realFails
        val finished = real.size
        val failed = blamedFails.size
        val zero = ended.count { field(it, "presses=")?.toIntOrNull() == 0 }
        val pressed = ended.count { (field(it, "presses=")?.toIntOrNull() ?: 0) > 0 }
        // «event runs», because that is what it counts: every event=done line of the day, failed ones included.
        // The header's «credited» counts what he earned, and this counts what the day did.
        val head = "event runs " + ended.size + " · finished " + finished +
            (if (failed > 0) " · failed " + failed else "") +
            (if (stopped > 0) " · stopped " + stopped else "") +
            " · pressed " + pressed + " · zero-press " + zero
        return if (passes > 0) head + " · passes " + passes else head
    }

    /**
     * What the day's runs cost in presses, read off the seams that close them.
     *
     * The event=done lines above say what each event did; this says what the day did, and it is the only
     * place a run that pressed and then stopped before finishing an event is counted at all - a run
     * writes one seam when it ends, and the run's own count is on it.
     *
     * Only the seams that carry the field are summed, and how many runs that covers is printed with the
     * total. A run the phone killed writes its seam on the next launch, when the count it held in memory
     * is gone, so that seam has no presses= - summing the day as if it were zero would print a total
     * that quietly leaves out the night's last run, which is the shape this file exists to avoid.
     *
     * Pure, so it is tested without a phone.
     */
    fun runPresses(lines: List<String>): String {
        // A review's end seam carries pass= and its count is always 0: including it would say the day
        // pressed nothing, which is the number this line exists to get right.
        val seams = lines.filter {
            field(it, "run=") == "end" && field(it, "id=") != null && field(it, "pass=") == null
        }
        // A run the phone killed writes a killed seam and no end seam, and its count died with the
        // process. It is one of the day's runs and it has no number, so it is counted here as one the
        // total does not cover - and the run that was cut off is the long one, which is the one he asks
        // about. The «cut off N» line above still counts it as a run; this line stops reading as if the
        // total covered every run of the day.
        val killed = lines.count { field(it, "run=") == "killed" }
        val counted = seams.mapNotNull { field(it, "presses=")?.toIntOrNull() }
        if (counted.isEmpty()) return "run presses —"
        val silent = seams.size - counted.size + killed
        // The three numbers the press line carries, on the seams that carry them. A seam from an older
        // build has no asked= or cancelled=, and that is said rather than counted as a zero: the whole
        // point of the third number is that "asked and nothing left", "asked and all left" and "cancelled"
        // are three different answers, and a zero invented for an old line would erase the difference.
        val asked = seams.mapNotNull { field(it, "asked=")?.toIntOrNull() }
        val cancelled = seams.mapNotNull { field(it, "cancelled=")?.toIntOrNull() }
        val askedPart = if (asked.isEmpty()) "" else " · asked " + asked.sum()
        val cancelledPart = if (cancelled.isEmpty()) "" else " · cancelled " + cancelled.sum()
        val missingAsked = if (asked.isEmpty() || asked.size == counted.size) "" else
            " · " + (counted.size - asked.size) + " with no asked"
        // The ticket refusals the end seam has carried since it was written, and that nothing read: the
        // count of near-misses on a ticket went into the ledger on every run and no line of the report
        // printed it, so the question it was added to answer - once tonight, or fifty times - was still
        // answered by nothing. A seam without the field (an older build, a killed run) is said rather than
        // summed as zero, the same rule the asked count above follows.
        val refusals = seams.mapNotNull { field(it, "refusals=")?.toIntOrNull() }
        val refusalsPart = if (refusals.isEmpty()) "" else " · refusals " + refusals.sum()
        val missingRefusals = if (refusals.isEmpty() || refusals.size == counted.size) "" else
            " · " + (counted.size - refusals.size) + " with no refusals"
        return "run presses " + counted.sum() + " · runs counted " + counted.size +
            askedPart + cancelledPart + refusalsPart +
            (if (silent > 0) " · " + silent + " with no count" else "") + missingAsked + missingRefusals
    }

    /**
     * What the day's presses were proven to have done.
     *
     * Three words, and the difference between them is the whole point: «changed» is a press the app saw land,
     * «unchanged» is one it watched and did not see do anything, and «unchecked» is a press it did not look at -
     * which is not a pass, and must never be counted as one. It used to be described here as a step that
     * declared no effect at all, and that never happens: a declared-less press that is seen is written
     * saw-change or saw-same. The four ways a press goes unlooked are counted beside it now, because three of
     * them are the capture and one is the run ending, and a report that called them all "no effect declared"
     * sent him to re-teach rows while the camera was the fault. A refusal to guess between two
     * identical controls is counted too, and only when there was one: a zero there would claim a measurement
     * that an older build could not take.
     *
     * Pure, so it is tested without a phone.
     */
    /**
     * How the pairs of frame prints in the ledger fell, as counts.
     *
     * The measurement the learning layer needs before anything is built on it: near enough to be the same
     * screen, clearly apart, and how many presses had no touch frame at all. The third is a hole, not a
     * pair, and it is counted so it can never be read as a same-screen reading - which is what a fabricated
     * pair said before [FlowRunner.effectPrints] stopped copying the current screen in for a missing one.
     *
     * Pure, so the reading is tested without a phone. The buckets are [com.fishbot.capture.PrintBuckets]'s.
     */
    fun printPairs(lines: List<String>): String {
        var identical = 0
        var tiny = 0
        var mid = 0
        var big = 0
        var none = 0
        for (line in lines) {
            val ham = field(line, "ham=")?.toIntOrNull()
            if (ham != null) {
                when (com.fishbot.capture.PrintBuckets.of(ham)) {
                    com.fishbot.capture.PrintBuckets.Bucket.IDENTICAL -> identical++
                    com.fishbot.capture.PrintBuckets.Bucket.TINY -> tiny++
                    com.fishbot.capture.PrintBuckets.Bucket.MID -> mid++
                    com.fishbot.capture.PrintBuckets.Bucket.BIG -> big++
                }
                continue
            }
            // A print line with no pair: the frame the press landed on was never kept.
            if (field(line, "from=") == "0") none++
        }
        if (identical + tiny + mid + big + none == 0) return "prints —"
        // Counts and no verdict: this is a gradient difference over the whole screen, not the effect
        // tolerance, and a number that carried a word like "near" would be read as agreeing with the
        // effect line beside it. The clustering work sets its own threshold from these.
        return "prints ham 0:" + identical + " · 1-" + com.fishbot.capture.PrintBuckets.TINY_MAX + ":" + tiny +
            " · " + (com.fishbot.capture.PrintBuckets.TINY_MAX + 1) + "-" + com.fishbot.capture.PrintBuckets.MID_MAX + ":" + mid +
            " · " + (com.fishbot.capture.PrintBuckets.MID_MAX + 1) + "+:" + big + " · none " + none
    }

    fun effectHealth(lines: List<String>): String {
        val effects = lines.filter { field(it, "effect=") != null && field(it, "step=") != null }
        // The refusal is written as two fields - outcome=rejected route=ambiguous - so a counter that
        // reads the outcome token alone reads "rejected" and counts nothing. Both shapes are read: the
        // route for every line since the split, the word for a line from before it.
        val refused = lines.count {
            field(it, "outcome=") == RunLedger.AMBIGUOUS || field(it, "route=") == RunLedger.AMBIGUOUS
        }
        val tail = if (refused > 0) " · ambiguous " + refused else ""
        if (effects.isEmpty()) return "effects —" + tail
        fun count(word: String) = effects.count { field(it, "effect=") == word }
        // The undeclared kind is named only when it is there: every press is watched now, and a report
        // that always carried two zeroes would read as a change in the app rather than in the rows.
        val saw = (if (count(StepEffect.SAW_CHANGE_WORD) > 0) " · saw-change " + count(StepEffect.SAW_CHANGE_WORD) else "") +
            (if (count(StepEffect.SAW_SAME_WORD) > 0) " · saw-same " + count(StepEffect.SAW_SAME_WORD) else "")
        // Why each unlooked press went unlooked. Four of the five are capture or the run's own end, and the fifth -
        // `overlapped` - is neither: the next press landed before this one's window closed, so it never got a
        // verdict at all. That is the ordinary case on a fast row, and reading it as a run that stopped sends him
        // after a bug that is not there - while `unchanged`, the word that would accuse the row, can never be said
        // about a press nobody judged.
        fun whyCount(word: String) = effects.count { field(it, "effect=") == "unchecked" && field(it, "why=") == word }
        val blind = whyCount("blind")
        val whys = (if (whyCount("ended") > 0) " · ended " + whyCount("ended") else "") +
            (if (whyCount("overlapped") > 0) " · overlapped " + whyCount("overlapped") else "") +
            (if (whyCount("moved") > 0) " · moved " + whyCount("moved") else "") +
            // Printed at zero on purpose: it is the only one that says the capture was blind, and a
            // capture fault that goes silent on the day it stops is the thing this line is for.
            " · blind " + blind +
            (if (whyCount("cancelled") > 0) " · cancelled " + whyCount("cancelled") else "") +
            (if (whyCount("spread") > 0) " · spread " + whyCount("spread") else "")
        return "effects " + effects.size +
            " · changed " + count("changed") +
            " · unchanged " + count("unchanged") +
            " · unchecked " + count("unchecked") + saw + whys + tail
    }

    /**
     * The presses that changed nothing, counted beside the effect line.
     *
     * A press that changed nothing writes `press=nothing` - every time, not only at the abort - and no `effect=`
     * line, so the head, which summarises from `event=done` presses, the seams and the effect lines, said nothing
     * about it at all. A bad-floor run therefore read as a timing accident: `unchecked N` with `overlapped` and
     * `ended` under it, both of which mean the app never measured the press.
     *
     * The base is the judged presses - the population [effectHealth] counts - and never smaller than the count it is
     * a base for: a nothing line whose press got no effect verdict was still a press that was judged.
     *
     * The noise value is the largest the nothing lines carried, because the highest bar is the one that swallowed
     * them. `fix` when any of them carried no `noise=` at all: since fcea88e2 an absent `noise=` means the floor was
     * never measured, and a bar nobody measured is the defect itself, not a number to average.
     */
    fun deadTaps(lines: List<String>): String {
        val nothing = lines.filter { field(it, "press=") == "nothing" && field(it, "event=") != null }
        if (nothing.isEmpty()) return ""
        val judged = lines.count { field(it, "effect=") != null && field(it, "step=") != null }
        val base = maxOf(judged, nothing.size)
        val noises = nothing.map { field(it, "noise=")?.toIntOrNull() }
        val noise = if (noises.any { it == null }) "fix" else noises.filterNotNull().max().toString()
        return "dead-taps " + nothing.size + " of " + base + " judged presses · noise " + noise
    }

    /** Which events' last three watched presses came to nothing: «flags —» when none, never a zero. */
    /**
     * The header line that counts the rows, or says they could not be read.
     *
     * [rows] is null when the read failed. Pure, so the failed case is pinned by a test that needs no phone: these
     * numbers are what a reader takes as "what is on the phone", and a zero there is a claim about his rows.
     */
    /**
     * The header line that says how long the bot played today, or that the budget could not be read.
     *
     * Pure, so the failed case is pinned without a phone. A null is a read that failed and carries no number; a read
     * that worked and found nothing prints «0 min · 0 credited», which is a measurement and the truth about a day that
     * has not played yet.
     */
    fun playedLine(minutes: Int?, events: Int?, who: String = ""): String =
        if (minutes == null || events == null) {
            PLAYED_UNREAD + who
        } else {
            "played today " + minutes + " min · " + events + " credited" + who
        }

    fun rowsLine(
        rows: List<com.fishbot.store.EventRow>?,
        done: Int,
        partial: Int,
        benched: Int,
        review: Int,
        ledgerCounts: String = ""
    ): String = (if (rows == null) {
        ROWS_UNREAD
    } else {
        "rows " + rows.size + " · done " + done + " · partial " + partial + " · benched " + benched +
            " · review " + review
    }) + ledgerCounts

    fun effectFlags(
        lines: List<String>,
        rows: List<com.fishbot.store.EventRow> = emptyList()
    ): String {
        // Named the way he sees them, not by storage id: this is the one line whose whole job is to
        // point him at the rows whose presses stopped landing, and it printed «rowpath:01J8XQ…».
        // And read the way the card reads it: the two ids of one row are folded before the question is
        // asked, so a row flagged on its card is flagged here. Grouped on the raw id, rowpath:X and
        // rowplay:X were two buckets, and a row could be flagged in the file and not on its card.
        // The sentence is the code's own, not a new wording: a declared press that kept coming to
        // nothing is a promise broken and a re-teach, and an undeclared one is an observation. The
        // file used to print names only, so the one distinction EffectWatch went out of its way to make
        // was lost in the report he sends.
        val broken = ArrayList<String>()
        val saw = ArrayList<String>()
        val covered = HashSet<String>()
        for (row in rows) {
            val ids = listOf("rowpath:" + row.id, "rowplay:" + row.id)
            covered.addAll(ids)
            when (EffectWatch.flagFor(ids, lines)) {
                EffectWatch.SENTENCE -> broken.add(row.name)
                EffectWatch.SENTENCE_SAW -> saw.add(row.name)
                else -> {}
            }
        }
        // Ids the row list does not know: a row deleted after the ledger wrote it. Still said, because
        // the presses happened, and the name is the one this line has always used for them.
        for (id in EffectWatch.flagged(lines)) {
            if (id in covered) continue
            when (EffectWatch.flagFor(listOf(id), lines)) {
                EffectWatch.SENTENCE -> broken.add("صف اتشال")
                EffectWatch.SENTENCE_SAW -> saw.add("صف اتشال")
                else -> {}
            }
        }
        // The press the floor judged and found nothing. A `press=nothing` line carries no `effect=` word, so the two
        // flags above cannot see it however many of them there are: the run whose every press changed nothing was the
        // one run this line stayed silent about. Read on the latest press line only - a row that pressed nothing
        // earlier and lands now has recovered, and flagging it sends him after a fault that is gone.
        val deadIds = EffectWatch.deadLatest(lines).toSet()
        val dead = ArrayList<String>()
        for (row in rows) {
            val ids = listOf("rowpath:" + row.id, "rowplay:" + row.id)
            if (ids.none { it in deadIds }) continue
            if (row.name in broken || row.name in saw) continue
            dead.add(row.name)
        }
        for (id in deadIds) {
            if (id in covered) continue
            if ("صف اتشال" in broken || "صف اتشال" in saw || "صف اتشال" in dead) continue
            dead.add("صف اتشال")
        }
        val named = broken.distinct().size + saw.distinct().size + dead.distinct().size
        if (named == 0) return "flags —"
        val parts = ArrayList<String>()
        if (broken.isNotEmpty()) {
            parts.add(EffectWatch.SENTENCE + ": " + broken.distinct().joinToString(", "))
        }
        if (saw.isNotEmpty()) {
            parts.add(EffectWatch.SENTENCE_SAW + ": " + saw.distinct().joinToString(", "))
        }
        if (dead.isNotEmpty()) {
            parts.add(EffectWatch.SENTENCE_DEAD + ": " + dead.distinct().joinToString(", "))
        }
        return "flags " + named + " · " + parts.joinToString(" · ")
    }

    /**
     * The newest run the phone ended, with the three moments its seam carries.
     *
     * A killed seam holds `began=` (the run's start), `last=` (the newest thing it wrote before it
     * died) and `at=` (the launch that noticed). This read all three through [field] with the key given
     * without its `=`, and [field] removes exactly the key it is handed - so every value came back as
     * "=123", which parses as no number at all, and the line said "unknown" three times for a seam that
     * carried all three. The newest run was chosen by the same broken read, so every seam compared
     * equal and the first of the day was the one described.
     *
     * Pure, so the reading is tested without a phone: what it returns is a line of the report.
     */
    fun cutOffLine(lines: List<String>, now: Long, dayStart: Long? = null): String? {
        val cutOff = lines.filter { it.contains("run=killed ") }
        if (cutOff.isEmpty()) return null
        val newest = cutOff.maxByOrNull { field(it, "t=")?.toLongOrNull() ?: 0L } ?: return null
        val beganAt = field(newest, "began=")?.toLongOrNull() ?: 0L
        val diedAt = field(newest, "last=")?.toLongOrNull() ?: 0L
        val noticedAt = field(newest, "at=")?.toLongOrNull() ?: 0L
        // Read as times, not as the epoch the seam stores them in. Every other moment in this file goes
        // through RunLine.clock - the row lines, interrupted, LastRun.line - so this line was the one
        // place a reader met two 13-digit numbers and had to subtract them to learn anything, on the
        // question anyone asks first about a cut-off run.
        val late = noticedAt > 0L && diedAt > 0L && noticedAt - diedAt > 10L * 60_000L
        return "cut off — newest began " + (if (beganAt > 0L) RunLine.clock(beganAt, now, dayStart) else "unknown") +
            " · last activity " + (if (diedAt > 0L) RunLine.clock(diedAt, now, dayStart) else "unknown") +
            " · noticed " + (if (noticedAt > 0L) RunLine.clock(noticedAt, now, dayStart) else "unknown") +
            // The gap between the last thing the run wrote and the launch that found it is what
            // separates «الموبايل قتله» from «التطبيق كان مقفول الليل كله», so it is measured and said.
            (if (late) " (noticed late)" else "")
    }

    /** One field of a line by its key, or null when the line does not carry it. */
    /**
     * One field's value, read the way [com.fishbot.learn.AttemptHistory] reads a step id.
     *
     * Splitting the line on spaces cut every value that holds one. The account's default label is
     * «حساب 1», so accountOf answered «حساب» for both «حساب 1» and «حساب 2», groupByAccount put two
     * accounts in one bucket and the header printed one count for them. The review page reads the same
     * lines correctly through AttemptHistory's own rule, so the page he sees and the report he sends
     * disagreed about the same day - and the report is what decisions get taken on.
     *
     * A value may hold a space; a line's keys may not. Same rule, one place.
     */
    // The key class is mixed case: pressAgeLine writes `frameAge=`, and with a lowercase-only class
    // the lookahead took `frame` from it, then needed `=` and found `A`, so the match failed and
    // step= and frameAge= both read null on a line that plainly carries them. A wider key class can
    // only turn a non-match into a match, and a value with a space still reads whole.
    private val FIELD = Regex("([a-zA-Z]+)=([^=]*?)(?=\\s[a-zA-Z]+=|$)")

    /**
     * The last [cap] characters of [text], starting at a line boundary.
     *
     * The cap used to be applied with takeLast to a join of the day's lines, and a cut at a character cuts
     * a line in half: on a day whose log passed the cap, the first thing printed under
     * «--- log (today, last 40000 of N) ---» was the tail of a line whose stamp had gone - and a line
     * without its stamp is a line with no date, which is the reading this whole section was rebuilt to
     * give. A cut that lands inside a line now moves forward to the next one, so the section always opens
     * on a whole line; the partial line it drops is the price, and it is cheaper than a section whose
     * first line cannot be dated.
     */
    internal fun tailFromLine(text: String, cap: Int): String {
        if (cap <= 0) return ""
        if (text.length <= cap) return text
        val start = text.length - cap
        // The cut already falls on a line start: nothing to drop.
        if (start > 0 && text[start - 1] == '\n') return text.substring(start)
        val next = text.indexOf('\n', start)
        return if (next < 0) "" else text.substring(next + 1)
    }

    /** The two shapes the reason logs stamp a line with: log.txt is MM-dd, SafetyLog is yyyy-MM-dd. */
    private val STAMP = Regex("^(\\d{4}-\\d{2}-\\d{2}|\\d{2}-\\d{2})$")

    /**
     * A reason log's lines, split into today's and everything before it.
     *
     * log.txt stamps MM-dd HH:mm:ss and SafetyLog stamps yyyy-MM-dd HH:mm:ss, so both carry a date - and the
     * report read both files whole and printed the count beside «ledger lines N today», so a reader took a
     * whole history for one day. The ledger was built the other way round and the reason is in its code: two
     * halves of one file disagreed about what "today" means. These two never got it.
     *
     * A line with no stamp of its own - a stack trace, a continuation - belongs to the day of the line above
     * it, which is why this walks instead of filtering. Pure, so the split is checked without a phone.
     */
    fun splitLogByDay(
        text: String,
        dayStart: Long,
        zone: java.time.ZoneId,
        todayFull: String = "",
        todayShort: String = ""
    ): Pair<List<String>, List<String>> {
        val today = ArrayList<String>()
        val earlier = ArrayList<String>()
        var isToday: Boolean? = null
        for (line in text.lines()) {
            if (line.isBlank() && isToday == null) continue
            val tokens = line.trimStart().split(' ')
            val first = tokens.firstOrNull() ?: ""
            if (STAMP.matches(first)) {
                // The instant the line was written, against the instant this day began - the comparison the
                // ledger's own window makes. The date on the stamp is not the day: at 02:00 with the day starting
                // at 06:00, a line stamped 01-02 belongs to the day that began on the 1st, and only the hour says
                // so. The date alone still answers by its own date, as it always did.
                val at = stampMillis(if (tokens.size > 1) first + " " + tokens[1] else first, dayStart, zone)
                isToday = if (at != null) at >= dayStart else first == todayFull || first == todayShort
            }
            // Before any stamp: not known to be today, so it is not counted as today.
            if (isToday == true) today.add(line) else earlier.add(line)
        }
        return today to earlier
    }

    /**
     * A stamp's instant, or null when it cannot be read as one.
     *
     * Two shapes are in the files: SafetyLog writes yyyy-MM-dd HH:mm:ss and log.txt writes MM-dd HH:mm:ss. The short
     * one carries no year, so it takes the year the day boundary falls in - and a date more than a day past that
     * boundary is the year before, which is what a 31 December line read on 1 January is.
     */
    internal fun stampMillis(stamp: String, dayStart: Long, zone: java.time.ZoneId): Long? {
        val parts = stamp.split(' ')
        if (parts.size != 2) return null
        val date = parts[0].split('-')
        val time = parts[1].split(':')
        if (time.size < 2) return null
        return try {
            val hour = time[0].toInt()
            val minute = time[1].toInt()
            // app.log writes HH:mm:ss.SSS, so the seconds carry a fraction and a stamp that reads as no instant at
            // all would fall back to the date-name comparison this function exists to replace.
            val second = time.getOrNull(2)?.substringBefore('.')?.toIntOrNull() ?: 0
            if (date.size == 3) {
                java.time.LocalDateTime.of(date[0].toInt(), date[1].toInt(), date[2].toInt(), hour, minute, second)
                    .atZone(zone).toInstant().toEpochMilli()
            } else if (date.size == 2) {
                val startYear = java.time.Instant.ofEpochMilli(dayStart).atZone(zone).year
                val sameYear = java.time.LocalDateTime.of(
                    startYear, date[0].toInt(), date[1].toInt(), hour, minute, second
                ).atZone(zone).toInstant().toEpochMilli()
                if (sameYear > dayStart + 86_400_000L) {
                    java.time.LocalDateTime.of(
                        startYear - 1, date[0].toInt(), date[1].toInt(), hour, minute, second
                    ).atZone(zone).toInstant().toEpochMilli()
                } else {
                    sameYear
                }
            } else {
                return null
            }
        } catch (e: Throwable) {
            null
        }
    }

    /** Internal because it is the one function every count in this file goes through. */
    internal fun field(line: String, key: String): String? {
        val name = key.removeSuffix("=")
        for (match in FIELD.findAll(line)) {
            if (match.groupValues[1] == name) return match.groupValues[2]
        }
        return null
    }

    /** Smallest–largest, with whole numbers written whole so «30–60» does not read «30.0–60.0». */
    private fun spread(values: List<Double>): String {
        val lo = values.minOrNull() ?: return "—"
        val hi = values.maxOrNull() ?: lo
        // One reading is one number: «0–0» reads as a range nobody measured.
        if (lo == hi) return trim(lo)
        return trim(lo) + "–" + trim(hi)
    }

    private fun trim(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString()
        else String.format(java.util.Locale.US, "%.1f", value)

    private fun versionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    /**
     * Whether a moment is in the day this file is about: at or after the boundary its header names, and not a moment
     * still to come.
     *
     * The rows said «اشتغل النهاردة» and printed the day's marks by comparing YEAR and DAY_OF_YEAR, so with the hour
     * at 06:00 a run at 02:00 was yesterday for the marks, the budget and the header, and today on the row beneath
     * that header - one file, two answers, on the run he is asking about.
     *
     * The upper bound is the other half. The calendar test was wrong at the boundary but it did exclude other dates;
     * the boundary alone excludes only what is before it, so a stamp in the future - a clock set forward and back, a
     * row restored from another phone's backup, a corrupt number - counted as today and the file said «اشتغل
     * النهاردة» about a run that has not happened.
     */
    private fun sameDay(at: Long, dayStart: Long, now: Long): Boolean = at >= dayStart && at <= now

    /** Keeps the newest three day files: a heavy day must not fill the disk with reports. */
    private fun rotate(dir: File, keep: File) {
        runCatching {
            dir.listFiles { f -> f.name.startsWith("share-") && f.name.endsWith(".txt") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(3)
                ?.forEach { it.delete() }
        }
    }

    /** What the share sheet is given, or null when there is nothing worth sharing. */
    fun uri(context: Context): Uri? {
        val file = report(context) ?: return null
        return Uri.Builder()
            .scheme("content")
            .authority(AUTHORITY)
            .appendPath(file.name)
            .build()
    }

    /**
     * Hands an already-built day file to the share sheet.
     *
     * The build reads the whole ledger and two files per row, so it happens on a worker and only
     * this part - one intent - comes back to the main thread. A share button that froze the page
     * for a second was the same defect the stop paths had.
     */
    /** The content URI the provider serves one shared file on. */
    fun uriFor(file: File): Uri = Uri.Builder()
        .scheme("content")
        .authority(AUTHORITY)
        .appendPath(file.name)
        .build()

    fun shareFile(context: Context, file: File): Boolean = try {
        val uri = uriFor(file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "fishbot run ledger")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "شارك سجل التشغيل"))
        true
    } catch (e: Throwable) {
        false
    }

    /** Returns false when there is no ledger to share, so the caller can say so instead of sharing nothing. */
    fun share(context: Context): Boolean {
        val file = report(context) ?: return false
        return shareFile(context, file)
    }
}

/**
 * Serves one file out of `files/runledger` and nothing else.
 *
 * A provider rather than a dependency: this app has no androidx core, and a FileProvider would mean
 * adding one to hand over a single file. Read-only, one directory, no path traversal, not exported.
 */
class LedgerProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "application/octet-stream"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("read only")
        val name = uri.lastPathSegment ?: throw FileNotFoundException("no name")
        if (name.contains('/') || name.contains("..")) throw FileNotFoundException("bad name")
        val dir = File(context?.filesDir ?: throw FileNotFoundException("no context"), "runledger")
        val file = File(dir, name)
        if (!file.isFile) throw FileNotFoundException(name)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = 0
}
