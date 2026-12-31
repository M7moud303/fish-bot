package com.fishbot.record

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * One line per attempt, so a threshold or a timeout can be argued from evidence later.
 *
 * Nothing reads this to decide anything. It exists because the numbers that matter - the score a
 * step got, the best score somewhere else, the size that found it, how long it was waited for - are
 * all computed during a run and then thrown away, and without them every constant in the runner is
 * a number someone picked.
 *
 * The second-best score is the important one. A bright screen lifts every placement at once, so the
 * winner alone cannot say whether the right thing was found; the gap to the best placement
 * elsewhere can. And with the search now trying the picture at several sizes, a score without the
 * size that produced it cannot be compared with any other attempt.
 */
object RunLedger {

    private const val DIR = "runledger"
    private const val FILE = "attempts.jsonl"

    /**
     * A look that found the step's picture and was not pressed on yet, because one frame is not
     * enough evidence. Its own word, never a miss: a wait that reads as a failure is a step the app
     * would raise a threshold on for waiting.
     */
    /**
     * How old the frame was when the attempt was reported, and the colour separation the look was accepted on.
     *
     * Both are set by the runner just before it reports an attempt and read by the writer of the line. They travel as a
     * handoff rather than as more parameters because the attempt callback is already ten fields wide, and every extra
     * one makes a test that builds a runner carry a value it does not use.
     */
    @Volatile
    var lastAttemptAgeMs: Long = -1L
        private set

    @Volatile
    var lastAttemptSeparation: Double = -1.0
        private set

    fun noteAttemptReadings(ageMs: Long, separation: Double) {
        lastAttemptAgeMs = if (ageMs < 0L) -1L else ageMs
        lastAttemptSeparation = if (separation.isNaN()) -1.0 else separation
    }

    const val HELD_UNSETTLED = "held:unsettled"

    /**
     * A look right after the game came back, read but not acted on.
     *
     * A run that has just returned from a call does not know what screen it came back to, and the
     * first frame after a resume is often the screen still drawing itself. Its own reason, so a
     * settle reads as a settle and never as a miss.
     */
    const val HELD_RESYNC = "held:resync"

    /**
     * A look that scored clearly on a control he taught while it was moving, and was not pressed on yet.
     *
     * Its own word, beside held:unsettled, because the two holds ask for different fixes: a weak score
     * wants a re-cut picture, a sliding control wants a stiller moment to teach from.
     */
    const val HELD_MOVING = "held:moving"

    /**
     * The step's control was on the screen twice and nothing said which one to press.
     *
     * Two placements that both pass the line are a coin flip, and a wrong press costs more than a step
     * that did not run: it taps whatever else is under the picture, on a screen nobody chose. So the
     * attempt is written with this word and the run stops with the step named, instead of pressing.
     *
     * Not a miss. A miss means the picture was not there - evidence that the line is too high or the
     * picture is stale, which is what a threshold is argued from. This one means the picture was there
     * twice, which is evidence about the screen, so it may never raise a line or bench a row.
     */
    const val AMBIGUOUS = "ambiguous"

    /**
     * A press held back because the last one changed nothing, and the wait it is climbing to.
     *
     * The number is in the reason on purpose: a run that stopped after climbing to four seconds and a
     * run that pressed three times at 700ms and stopped must not read the same in the log.
     */
    fun heldDeadGap(gapMs: Long): String = "held:dead-gap:$gapMs"

    /** Lines kept before the file is halved. A ledger nobody prunes becomes a second bug. */
    private const val KEEP = 1500

    /** A queue this deep means the disk cannot keep up; dropping a line is the cheaper failure. */
    private const val MAX_QUEUED = 500

    private val lock = Any()

    fun file(context: Context): File =
        File(File(context.filesDir, DIR).apply { mkdirs() }, FILE)

    /** One attempt, as a single line. Pure, so what gets written can be tested without a file. */
    fun line(
        at: Long,
        event: String,
        step: String,
        attempt: Int,
        match: Match?,
        threshold: Double,
        waitedMs: Long,
        outcome: String,
        frames: Int = -1,
        how: String = "",
        /**
         * The account this attempt ran on, as he named it.
         *
         * The line carried the event but not the account, so a review could narrow by event and never by
         * account: two accounts playing the same row produce lines nobody can tell apart, and a day's
         * numbers read as the row's when they were one account's. Same key as the run markers use, so the
         * reader groups the whole file by the same field.
         */
        acct: String = "",
        /**
         * The colour agreement of the placement this attempt pressed, 0..1, or -1 when it was not read.
         *
         * Beside outcome= because it is read against it: a hit with a low colour is the floor being too
         * low, a refusal with a high one is the floor being too high, and neither is visible from the
         * score. -1 is a fact too - nothing was measured - and must never be written as 0.
         */
        colour: Double = -1.0,
        /**
         * The mirror's callback rate while this attempt ran, in its own field.
         *
         * `fps=` is the rate the app processed frames at, which is what decides whether a step got a fair look.
         * This one only proves the capture was alive: the two are the same number on a phone that keeps up and
         * thirty times apart on one that does not, and reading one as the other is how a starved run looked fine.
         */
        cb: Double = -1.0,
        /**
         * The capture's own numbers while this attempt ran: frames a second, the frame's size, and
         * what processing a frame cost. Written as `fps=` (one decimal), `screen=` (WxH) and
         * `cost=` (milliseconds), which is the shape the interface track's report header reads.
         *
         * A ledger that says what the bot matched and never what the capture was doing reads the same
         * for a step that was missing and for a phone feeding 0.7 frames a second. They are read per
         * attempt, not once per run, because they are the condition that attempt ran under - and a
         * stopped capture writing 0 is a fact, not an unknown. -1 means the caller had no number,
         * which is different from a real zero.
         */
        fps: Double = -1.0,
        capW: Int = 0,
        capH: Int = 0,
        costMs: Long = -1L,
        blame: Boolean? = null,
        /**
         * How old the frame was when this attempt was reported, in milliseconds, or -1 when nothing measured it.
         *
         * age= is the frame, cost= is the work: a press aimed where the control used to be is either a slow frame or a
         * slow search, and without this the two read the same.
         */
        age: Long = -1L,
        /**
         * The colour separation the look was accepted on, 0..2, or -1 when the colour gate did not decide it.
         *
         * Not the same number as [colour]: that one is how well the placement agrees with the picture, 0..1. This one is
         * how far apart the winner's colour is from the runner-up's, which is what says whether two same-shape
         * placements are two different things. A separation set too low does not show up as a refusal - it shows up
         * later as a wrong press with nothing behind it - so it gets its own field rather than sharing one.
         */
        sep: Double = -1.0
    ): String {
        val score = match?.score?.let { round(it) } ?: "-"
        val second = match?.runnerUp?.takeIf { it >= 0.0 }?.let { round(it) } ?: "-"
        val ratio = if (match != null && match.runnerUp > 0.0 && match.score > 0.0) {
            round(match.score / match.runnerUp)
        } else {
            "-"
        }
        val size = match?.templateScale?.let { round(it.toDouble()) } ?: "-"
        val at_ = if (match != null) "${match.x},${match.y}" else "-"
        // The outcome word and the route it took are two facts, and welding them into one token
        // ("found:exact") made every reader that compares the token to "found" call a real hit a
        // miss: the step read as never found, and the proposal was to replace a picture that had
        // matched on three frames. They are written as two fields now. Lines already on his phone
        // carry the welded form, so the reader splits them rather than the writer only fixing new
        // ones.
        val (outcomeWord, outcomeRoute) = splitOutcome(outcome)
        return listOf(
            "t=$at",
            "event=${clean(event)}",
            "acct=${clean(acct)}",
            "step=${clean(step)}",
            "attempt=$attempt",
            "score=$score",
            "second=$second",
            "ratio=$ratio",
            "size=$size",
            "at=$at_",
            "threshold=${round(threshold)}",
            "waited=$waitedMs",
            "outcome=${clean(outcomeWord)}",
            "route=${if (outcomeRoute.isBlank()) "-" else clean(outcomeRoute)}",
            "colour=${if (colour < 0.0) "-" else String.format(Locale.US, "%.2f", colour)}",
            "frames=${if (frames < 0) "-" else frames}",
            "how=${clean(how)}",
            // One decimal and a dot whatever his phone's language is: an Arabic locale writes
            // «٢٫٤», and the reader parses these lines with ASCII.
            "fps=${if (fps < 0.0) "-" else String.format(Locale.US, "%.1f", fps)}",
            "cb=${if (cb < 0.0) "-" else String.format(Locale.US, "%.1f", cb)}",
            "screen=${if (capW > 0 && capH > 0) "${capW}x$capH" else "-"}",
            "cost=${if (costMs < 0L) "-" else costMs.toString()}",
            // blame= and the two readings beside it. They were written here once and ended up inside the comment
            // below, which compiles and emits nothing - so the attempt lines carried neither age= nor sep=, and the
            // test that looks for them failed on a green build.
            "blame=${when (blame) { true -> "1"; false -> "0"; null -> "-" }}",
            "age=${if (age < 0L) "-" else age.toString()}",
            "sep=${if (sep < 0.0) "-" else String.format(Locale.US, "%.2f", sep)}"
        ).joinToString(" ")
    }

    /**
     * A run that started and has not ended.
     *
     * A low-memory kill, an OEM cleaner, a force-stop, a reboot, or accessibility being taken away
     * all end a run without throwing anything, so nothing gets written and the page shows the last
     * run's «تمام» for a run that was killed at step 2. One line when the run starts and one when
     * it stops is enough to tell those apart: a begin with no end after it is a run that was cut
     * off, and that is what the page can say.
     */
    data class RunStart(
        val at: Long,
        val loop: Int,
        val event: String,
        /**
         * The account the begin line named, or empty on a line written before the field existed.
         *
         * The killed seam and the no-record line are written at the next launch, where the active
         * account is whatever the resolver picked by then - so the line that says the run was cut landed
         * in the unnamed block while the begin it closes sat under the account that played.
         */
        val acct: String = ""
    )

    /**
     * The first line of a run. The event name is last, because it can hold spaces.
     *
     * t= comes first and acct= is carried, the same shape the attempt lines use. The report's day filter
     * reads a line's first field as t= and groups by acct=, so a marker written any other way lands in
     * «lines before today» and in the unnamed account block - which is exactly what happened while these
     * markers were only ever written by tests.
     */
    fun beginLine(at: Long, event: String, loop: Int, acct: String = "", temp: String = "unknown"): String =
        "t=$at run=begin at=$at loop=$loop acct=${clean(acct)} temp=$temp event=${clean(event)}"

    /**
     * The battery's temperature in degrees, read once at the start of a run, or "unknown".
     *
     * Tenths of a degree from the platform, divided by ten. [Integer.MIN_VALUE] is what the property returns when it
     * cannot answer, and it is written as "unknown" rather than as a zero: a zero reads as a cold phone and would be
     * trusted. Nothing reads this - it is here so that a run that stalls on his phone can be told apart from a
     * throttled one.
     */
    fun batteryTemp(context: Context): String = try {
        // There is no BATTERY_PROPERTY_TEMPERATURE on BatteryManager - the property list is capacity, charge
        // counter, current and energy - and the first version of this asked for it and did not compile. Temperature
        // arrives on the ACTION_BATTERY_CHANGED broadcast as EXTRA_TEMPERATURE, in tenths of a degree; a null
        // receiver reads the sticky intent without registering anything.
        val sticky = context.registerReceiver(
            null,
            android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
        )
        val tenths = sticky?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE)
            ?: Integer.MIN_VALUE
        if (tenths == Integer.MIN_VALUE) "unknown"
        else String.format(Locale.US, "%.1f", tenths / 10.0)
    } catch (e: Throwable) {
        "unknown"
    }

    /**
     * A run the system ended: it began, and no end line was ever written.
     *
     * Its own marker rather than an end line, because the two are different facts: an end says the app
     * stopped the run and why, and this says nobody did - a low-memory kill, an OEM cleaner, a
     * force-stop, a reboot. The report counts these, and until one was written the count was of a line
     * that never existed: a day the phone killed three runs read as a clean day.
     */
    fun killedLine(at: Long, beganAt: Long, event: String, acct: String = ""): String =
        "t=$at run=killed began=$beganAt acct=${clean(acct)} event=${clean(event)}"

    /**
     * A stop that belongs to no run: the farm's ceiling reached on a restart, before any runner existed.
     *
     * Its own kind rather than an end line. The report pairs an end with the begin it closes, so an end
     * written here would close the previous round's begin and the day would read as one round shorter
     * than it was. A day line is counted as neither, and it carries the reason the app stopped.
     */
    fun dayLine(at: Long, why: String, acct: String = ""): String =
        "t=$at run=day at=$at acct=${clean(acct)} why=${clean(why)}"

    /** The last line of a run: which run ended, when, and why. */
    /**
     * The plain end marker, and it carries no press count on purpose.
     *
     * Every run that has a record also writes a seam - closeRunRecord writes one from every door that
     * closes a run - and the seam is where the count is read ([com.fishbot.record.LedgerShare.runPresses]).
     * A count here as well would be the same number written twice for the same run, and a reader that
     * summed both would double it; a reader that summed only the seams left this one with no reader at
     * all, which is the shape this file keeps having to fix. One writer, one reader.
     */
    fun endLine(at: Long, why: String, acct: String = ""): String =
        "t=$at run=end at=$at acct=${clean(acct)} why=${clean(why)}"

    /**
     * The game left the front and the run is waiting, not failing.
     *
     * One line when the wait starts and one when it ends, so a run that took longer than its steps
     * should have can be read afterwards as the call it was. Without them a run that waited three
     * minutes and a run whose steps were slow read the same, and the step gets the blame for a phone
     * call. A blank foreground reading writes nothing: "the app cannot tell" is not "he left".
     */
    fun pauseLine(at: Long, app: String, step: String, acct: String = ""): String =
        "t=$at run=pause at=$at acct=${clean(acct)} app=${clean(app)} step=${clean(step)}"

    /** The game is back: how long it was away, and which step starts its clock again. */
    fun resumeLine(at: Long, afterMs: Long, step: String, acct: String = ""): String =
        "t=$at run=resume at=$at acct=${clean(acct)} after=$afterMs step=${clean(step)}"

    /** Queues the start of a wait. Same queue and same file as every other line. */
    fun paused(context: Context, at: Long, app: String, step: String): Boolean =
        append(context, pauseLine(at, app, step, accountOf(context)))

    /** Queues the end of a wait. */
    fun resumed(context: Context, at: Long, afterMs: Long, step: String): Boolean =
        append(context, resumeLine(at, afterMs, step, accountOf(context)))

    /**
     * The run deleted some of his pictures to make room.
     *
     * A day whose frames are gone otherwise reads as a clean day: the capture writes the count to log.txt, which is
     * itself trimmed, and nothing else says it happened. This line is the one place a report can find it.
     */
    fun spaceLine(at: Long, freed: Long, bytes: Long, acct: String = ""): String =
        "t=$at run=space at=$at acct=${clean(acct)} freed=$freed mb=${bytes / (1024 * 1024)}"

    /** Queues the deletion line. */
    fun space(context: Context, at: Long, freed: Long, bytes: Long): Boolean =
        append(context, spaceLine(at, freed, bytes, accountOf(context)))

    /**
     * A press that landed somewhere other than the control it was aimed at.
     *
     * The box is the control's own, in capture pixels, and the share is how much of the screen moved -
     * together they are what a re-cut needs, and what tells a wrong picture apart from a page opening.
     * [popup] is "yes", "no" or "unknown": on this game the accessibility tree carries no text, so
     * "unknown" is the honest answer most of the time, and it is written rather than guessed at.
     */
    fun pressElsewhereLine(
        at: Long,
        event: String,
        step: String,
        box: String,
        share: Float,
        popup: String,
        /**
         * 1 when the step's own picture was gone from the screen after the press.
         *
         * The change being away from the press is not proof either way, but the control disappearing is:
         * the press landed. Written as a field rather than folded into popup, because the two answer
         * different questions and a reader must be able to tell a landed press from a missed one.
         */
        gone: Int = 0,
        /**
         * How many of the control's own cells changed, how many it covers, and how many of them had to.
         *
         * `share=` is the whole screen, so it cannot tell two cells of forty from ten of four hundred - the same
         * share and two different presses. Written when the caller has them, so a line keeps the shape it had.
         *
         * `floor=` is a count of cells, not the screen's noise threshold: it is 1 on a one-cell box and 2 on
         * anything bigger, because that is how many of the box's own cells must change for the press to count as
         * landed. The number that decides whether a cell changed at all is `noise=` below, and the two are different
         * questions - a line that read `floor=2` as "the noise floor was measured at 2" was reading the wrong field.
         */
        changed: Int = -1,
        cells: Int = -1,
        floor: Int = -1,
        /**
         * The account this press was made on, written after t= so the report files the line beside the run it explains.
         *
         * Without it every press line landed in the report's «بدون حساب» block, apart from its own run=begin,
         * run=end and attempt= lines - and the run whose presses all read as nothing is exactly the run those lines
         * exist to explain. press=age has written acct= since it was added; this family did not.
         */
        acct: String = "",
        /**
         * The screen's own noise threshold at the moment of the press, or -1 when it was not measured.
         *
         * [com.fishbot.capture.NoiseFloor.threshold] is what every cell comparison is judged against, and until this
         * field existed no line carried it: the decision was made from it at four call sites and written nowhere, so
         * the number a press was judged by could not be read out of the log at all. -1 means the fixed floor stood in
         * for a measurement - below eight samples that is the answer by construction - so a quiet screen that really
         * measured 26 and a run whose first presses were judged by the constant are not the same line.
         */
        noise: Int = -1
    ): String = "t=$at press=elsewhere acct=${clean(acct)} event=${clean(event)} step=${clean(step)} " +
        "box=${clean(box)} share=${String.format(Locale.US, "%.3f", share)} popup=${clean(popup)} gone=$gone" +
        (if (changed >= 0 && cells >= 0 && floor >= 0) " changed=$changed cells=$cells floor=$floor" else "") +
        (if (noise >= 0) " noise=$noise" else "")

    /**
     * A press that changed nothing, with the same numbers the elsewhere line carries.
     *
     * That is the press the whole floor exists to judge, and it was the one press that wrote no line at all: the
     * nothing branch counted the dead taps and aborted at the limit, so a run whose presses all read as "changed
     * nothing" - a floor raised by a bad sample, which is the failure he is running to test - left a log with no
     * share, no noise and no cell counts to read. [dead] is how many in a row have now changed nothing, so the
     * sequence is visible and not only the abort at the end of it.
     */
    fun pressNothingLine(
        at: Long,
        event: String,
        step: String,
        box: String,
        share: Float,
        dead: Int,
        changed: Int = -1,
        cells: Int = -1,
        floor: Int = -1,
        acct: String = "",
        noise: Int = -1
    ): String = "t=$at press=nothing acct=${clean(acct)} event=${clean(event)} step=${clean(step)} " +
        "box=${clean(box)} share=${String.format(Locale.US, "%.3f", share)} dead=$dead" +
        (if (changed >= 0 && cells >= 0 && floor >= 0) " changed=$changed cells=$cells floor=$floor" else "") +
        (if (noise >= 0) " noise=$noise" else "")

    /**
     * A teach, as one line: the bar the fresh step was written with, and the bar that step had before it.
     *
     * The file had no line for a teach at all, so it could show a bar rising and a step missing and could not say a
     * re-teach happened between them - the query could only ever report a coincidence. `from` and `threshold` on one
     * line are the answer: equal means the carry kept the raise, different means the bar went back to the number he
     * taught, which is what ThresholdPolicy.afterNewPicture does when the picture is a new one.
     *
     * [controlKept] is StepCarry.keepsHistory's answer: the same control pressed the same way, so the history
     * travelled with it. `-` for a bar there was none of, never a zero that would read as a measured number.
     */
    fun teachLine(
        at: Long,
        event: String,
        acct: String,
        step: String,
        threshold: Double,
        controlKept: Boolean,
        from: Double
    ): String = "t=$at teach=1 event=${clean(event)} acct=${clean(acct)} step=${clean(step)} " +
        "threshold=${bar(threshold)} control=${if (controlKept) "kept" else "new"} from=${bar(from)}"

    /**
     * Whether a teach moved the bar, which is the only teach worth a line.
     *
     * A step whose bar came back at the number it had says nothing the query can use, and a twenty-step teach wrote
     * twenty lines into a file with a front trim - a re-teach pushed the run's own lines out of the window being
     * read. A bar there was none of before (`-`) did not move either: the step is new, not raised.
     */
    fun barMoved(from: Double, threshold: Double): Boolean =
        from >= 0.0 && kotlin.math.abs(from - threshold) > 1e-9

    /** Queues a teach. Same queue and same shape as [pressElsewhere]. */
    fun teach(
        context: Context,
        at: Long,
        event: String,
        acct: String,
        step: String,
        threshold: Double,
        controlKept: Boolean,
        from: Double
    ): Boolean = append(
        context, teachLine(at, event, acct, step, threshold, controlKept, from)
    )

    /** A bar on a ledger line: three places, or `-` when there was no bar to state. */
    private fun bar(value: Double): String =
        if (value < 0.0) "-" else String.format(Locale.US, "%.3f", value)

    /** Queues a press that changed nothing. Same queue and same shape as [pressElsewhere]. */
    fun pressNothing(
        context: Context,
        at: Long,
        event: String,
        step: String,
        box: String,
        share: Float,
        dead: Int,
        changed: Int = -1,
        cells: Int = -1,
        floor: Int = -1,
        noise: Int = -1
    ): Boolean = append(
        context, pressNothingLine(at, event, step, box, share, dead, changed, cells, floor, accountOf(context), noise)
    )

    /**
     * A seam in the ledger: where a run began, where it ended, or where one was found to have been killed.
     *
     * Without these the last forty lines are forty attempts with nothing saying which run they belong to,
     * so "the run before this one stopped at step 3" cannot be read out of the file at all.
     */
    fun boundaryLine(
        at: Long,
        runId: String,
        kind: String,
        event: String,
        step: String,
        note: String,
        acct: String = "",
        /**
         * The build that run ran on, written once per seam rather than once per attempt: a build cannot
         * change inside a run, and a file that keeps 1500 lines should not carry the same string 1500
         * times. It is what lets the report answer «did the new build make it worse» for a day with an
         * install in the middle of it - the header's own version is read when he taps share, so without
         * this every attempt of the day is attributed to whatever is installed at export time.
         *
         * Blank writes no field at all, so a line keeps the shape it had before this existed.
         */
        build: String = "",
        /**
         * When the run began, for a seam that closes a run nobody ended.
         *
         * A killed run writes no begin of its own into this seam, and its length is the first thing
         * anyone asks about a run that was cut off. Written only when the caller has it, so a line
         * keeps its shape otherwise.
         */
        began: Long = 0L,
        /**
         * The last moment the app heard from the run, for a seam that closes a run nobody ended.
         *
         * The kill is written when the app comes back, and `at=` is that launch. This is the run's own
         * last activity, so the line and the card name the same moment instead of one of them naming
         * the morning after.
         */
        last: Long = 0L,
        /**
         * How many presses left the app during that run, for a seam that closes one.
         *
         * The presses are counted as they leave and nothing wrote the number anywhere that outlives the
         * process, so "what did the run cost him" was answered only by minutes and attempts - and a step
         * that presses three times a second costs three times as much as one that presses once, on the
         * same clock. Null is "this door has no count" - a run the phone killed writes its seam at the
         * next launch, with nothing in memory left to count. Zero is a measurement: a run that walked the
         * row and pressed nothing, which this ledger already has a word for. Written only when the caller
         * has it, so a line keeps its shape otherwise.
         */
        presses: Int? = null,
        /**
         * Which dry pass this seam belongs to: "monitor" or "rehearsal", or "" for a real run.
         *
         * A row review walks the row and presses nothing by construction, so its two seams were
         * indistinguishable from a run's - a day with one real run and two reviews read «runs begun 3 ·
         * ended 3» and «run presses 40 · runs counted 3», his real presses divided across three "runs",
         * two of which cannot press. The event line has carried the same word since eventPresses; this is
         * the run seam catching up. Blank writes no field at all, so a real run's line keeps its shape and
         * every line already on his phone reads as what it was: a run.
         */
        pass: String = "",
        /**
         * How many presses the ticket guard refused during that run.
         *
         * Its twin `presses` is wired: the count is reset where a run's clock is armed and written on the
         * seam that closes it. The guard's count was incremented on every refusal, had a reset called from
         * nowhere, and appeared in no line - so he could see the last refusal but not whether it happened
         * once tonight or fifty times, which is the same question presses answers. Null is "this door has
         * no count"; written only when the caller has it, so a line keeps its shape otherwise.
         */
        refusals: Int? = null,
        /**
         * What the run asked for, and how many of those presses the phone abandoned.
         *
         * The three numbers on the runner's own press line, on the line that outlives the run: the report
         * could only say how many gestures left, and the question he opens it to answer - did the bot press
         * or stand still - needs all three. A seam from an older build has none, and null says that rather
         * than a zero it never measured.
         */
        asked: Int? = null,
        cancelled: Int? = null,
        /**
         * The battery's temperature when this seam was written, or empty when the door has none.
         *
         * The begin seam has carried one since it was written, and the end seam did not - so a phone that
         * heats up twenty minutes into a run showed only its coolest reading, and the one reader who should
         * have looked at the phone instead of the bot was pointed away from it. Worst on a night with one
         * long run: one reading for the whole day.
         */
        temp: String = ""
    ): String = "t=$at run=$kind at=$at id=${clean(runId)} acct=${clean(acct)}" +
        (if (temp.isBlank()) "" else " temp=" + clean(temp)) +
        (if (build.isBlank()) "" else " build=${clean(build)}") +
        (if (began <= 0L) "" else " began=$began") +
        (if (last <= 0L) "" else " last=$last") +
        (if (presses == null) "" else " presses=$presses") +
        (if (refusals == null) "" else " refusals=$refusals") +
        (if (asked == null) "" else " asked=$asked") +
        (if (cancelled == null) "" else " cancelled=$cancelled") +
        (if (pass.isBlank()) "" else " pass=" + clean(pass)) +
        " event=${clean(event)} step=${clean(step)} note=${clean(note)}"

    /** Queues a seam. Same queue and same file as every other line. */
    fun boundary(
        context: Context,
        at: Long,
        runId: String,
        kind: String,
        event: String,
        step: String,
        note: String,
        acct: String = "",
        began: Long = 0L,
        last: Long = 0L,
        presses: Int? = null,
        pass: String = "",
        /**
         * The build this seam is about, when the caller knows better than the process does.
         *
         * Null fills it now, which is what every seam written by the process that ran wants. The killed
         * seam is the exception: it is written at the next launch, so the build in hand is the one
         * installed since - and a run that died on the old build would be filed under the new one, which
         * is the case he actually asks about. That door passes the build the record carries.
         *
         * An empty string is the third answer, and it is not the same as null: the caller knows the
         * record has no build - it was written before the field existed - so the seam names none, and
         * [LedgerShare.groupByBuild] keeps it with the run it closes, whose begin seam does name one.
         * Filling it with the build in hand instead files the death of a run that never ran this build
         * under this build, and then every later line of the day inherits it: a run that was killed by
         * the install itself - the record stays open, the next launch closes it - is the first data
         * point after every update, and the one he reads to judge the update.
         */
        build: String? = null,
        /**
         * How many presses the ticket guard refused during that run.
         *
         * Its twin `presses` is wired: the count is reset where a run's clock is armed and written on the
         * seam that closes it. The guard's count was incremented on every refusal, had a reset called from
         * nowhere, and appeared in no line - so he could see the last refusal but not whether it happened
         * once tonight or fifty times, which is the same question presses answers. Null is "this door has
         * no count"; written only when the caller has it, so a line keeps its shape otherwise.
         */
        refusals: Int? = null,
        asked: Int? = null,
        cancelled: Int? = null,
        /** The phone's temperature at this seam; empty when the caller has none. */
        temp: String = ""
    ): Boolean = append(
        context,
        boundaryLine(
            at, runId, kind, event, step, note, acct,
            build ?: buildTag(context),
            began, last, presses, pass, refusals, asked, cancelled, temp
        )
    )

    /**
     * The build this app is, as one token: the version name and the version code, `1.9.20(275)`.
     *
     * One reader of the build, so a seam in the ledger, the row's last run and the safety gate cannot
     * name different builds: the token is SafetyCheck's own, and it carries the code as well as the name
     * because a rebuild with the same name and a new code is a different build - which the gate needs
     * for its stored pass as much as the ledger needs it for a seam. It is
     * filled inside [boundary] and inside [com.fishbot.store.EventStore.noteSuccess] rather than passed
     * in by the runner: both of those already hold the Context, and a caller that has to remember to
     * pass it is a caller that will one day forget. Empty when the package manager will not say, which
     * reads as unknown everywhere rather than as a version nobody shipped.
     */
    fun buildTag(context: Context): String {
        return try {
            // One reader, and one format: the safety gate's own token is the name AND the code, because a
            // rebuild with the same name and a new code is a different build - the gate needs that as much
            // as the ledger does, and it used to compare the name alone. So this adds nothing and the two
            // cannot name two different builds.
            val tag = com.fishbot.safety.SafetyCheck.buildTag(context)
            if (tag == "?") "" else tag
        } catch (e: Throwable) {
            ""
        }
    }

    /** The three kinds of seam. */
    const val BOUNDARY_START = "start"
    /**
     * Which verdict ended a stage wait, and how many frames hinted at a change before it.
     *
     * One line per event end, because the question it answers is "why did this event finish" and a second
     * line would be another thing to read. by=list is the events list really being back, by=moved is a
     * stage that advanced without returning to it, by=timeout is the not-sure exit that never counts as a
     * failure. hints is what makes the old "something moved" behaviour countable rather than gone.
     */
    /**
     * One line per event end, carrying how many presses the event actually made.
     *
     * The press count is what tells a finished event from one that walked through without touching
     * anything, and it was only readable in log.txt. With it on a ledger line, the day report can count a
     * line's zero-press events without opening anything else.
     */
    /**
     * How much of the app's own picture was on the screen when a step timed out.
     *
     * One line per timeout, written before anything is blamed. Zero hits is the screen saying it is not the
     * game's own, and that is a different fact from "the step was not there" - the first must never bench a row.
     * `best` is the highest score any known picture reached, or - when none was measured.
     */
    fun censusLine(
        at: Long,
        event: String,
        step: String,
        hits: Int,
        best: Double,
        seen: String = ""
    ): String {
        val score = if (best.isNaN() || best < 0.0) "-" else String.format(Locale.US, "%.2f", best)
        val what = if (seen.isBlank()) "" else " seen=${clean(seen)}"
        return "t=$at census=$hits best=$score event=${clean(event)} step=${clean(step)}$what"
    }

    /** Queues that line. */
    fun census(
        context: Context,
        at: Long,
        event: String,
        step: String,
        hits: Int,
        best: Double,
        seen: String = ""
    ): Boolean = append(context, censusLine(at, event, step, hits, best, seen))

    /**
     * What a press did to the region its control sat in.
     *
     * One line per press, with the word this build could prove: «changed» when the region moved past
     * [MatchThreshold.EFFECT], «unchanged» when the window ran out, «unchecked» when no frame could be read
     * where the control sat. A step that declared nothing is watched too, and its two words are
     * «saw-change»/«saw-same»: the same reading, marked as an observation because nothing was promised.
     * Unchecked is not a pass - a press nobody could measure is not a claim about what happened next - and a
     * day of unchecked steps must not read as a day of good ones.
     *
     * `delta` is the measured difference, or - when nothing was measured. The line has no `outcome=`, so
     * AttemptHistory ignores it: a press's effect is not an attempt at finding a picture, and counting it as
     * one would put an unreadable word into a threshold's history.
     */
    fun effectLine(
        at: Long,
        event: String,
        step: String,
        effect: String,
        delta: Double,
        waited: Long,
        /**
         * The screen's fingerprint before the press and on the frame the effect was judged on, or 0 when the caller
         * has none.
         *
         * Instrumentation, and only that: nothing reads these back to decide anything. They are here because the
         * `delta` beside them is compared against ScreenDiff's 0.25 tolerance, and nothing in the code says where
         * that number came from - so a couple of real runs give the distribution of same-screen and
         * different-screen pairs on his own device instead of a guess. The Hamming distance is the same question
         * asked a second way.
         */
        from: Long = 0L,
        to: Long = 0L,
        /**
         * Why a press was not measured, for the lines that say unchecked.
         *
         * `unchecked` means "we did not look", and the report counted them as one thing - which read as
         * a row whose steps declare no effect, a row to re-teach, when the cause was the capture. Five kinds are
         * named now, and only one of them is neither a capture fault nor the run ending: `ended` (the run ended
         * before the window closed), `moved` (our own window moved off the press), `blind` (the frame at the
         * control's place was blind), `cancelled` (the phone cancelled the gesture), and `overlapped` (the next
         * press landed before this one's window closed, so it never got a verdict at all - the ordinary case on a
         * fast row, and the one that must not be read as a run that stopped).
         */
        why: String = ""
    ): String {
        val measured = if (delta.isNaN() || delta < 0.0) "-" else String.format(Locale.US, "%.2f", delta)
        // No touch frame means no pair: the distance from 0 is the bit count of the other print, which
        // reads as a measurement and is not one. from=0 with no ham= is the honest shape, and the report
        // counts those lines as a hole rather than as a pair.
        val prints = when {
            from == 0L && to == 0L -> ""
            from == 0L -> " from=0 to=${com.fishbot.capture.FramePrint.hex(to)}"
            else -> " from=${com.fishbot.capture.FramePrint.hex(from)} to=${com.fishbot.capture.FramePrint.hex(to)}" +
                " ham=${com.fishbot.capture.FramePrint.distance(from, to)}"
        }
        // -1 is "no window ever opened", and 0 is a measured zero wait: the same distinction `delta` already draws
        // with `-`, because a zero on this line reads as a measurement of how long the screen was given.
        val waitedText = if (waited < 0L) "-" else waited.toString()
        return "t=$at effect=${clean(effect)} event=${clean(event)} step=${clean(step)} " +
            "delta=$measured waited=$waitedText" + (if (why.isBlank()) "" else " why=${clean(why)}") + prints
    }

    /** Queues that line. */
    fun effect(
        context: Context,
        at: Long,
        event: String,
        step: String,
        effect: String,
        delta: Double,
        waited: Long,
        from: Long = 0L,
        to: Long = 0L,
        why: String = ""
    ): Boolean = append(context, effectLine(at, event, step, effect, delta, waited, from, to, why))

    /**
     * [pass] is the kind of dry pass that ended the event - a monitor pass or a rehearsal - or empty for
     * a real run.
     *
     * Without it the two dry passes wrote the same shape as a real run that pressed nothing: presses=0,
     * done=false. The day's line then counted a day of him inspecting rows as a day the bot walked its
     * events and touched nothing. Named only when it is one, like the effect line.
     */
    fun eventDoneLine(at: Long, event: String, presses: Int, done: Boolean, pass: String = ""): String =
        "t=$at event=done id=${clean(event)} presses=$presses done=$done" +
            (if (pass.isBlank()) "" else " pass=" + clean(pass))

    /**
     * The event that stopped before its end.
     *
     * Without this line a failed event was not counted anywhere in the ledger: the day's event count read
     * only the `event=done` lines, and a run that pressed twenty times and broke on the sixth step wrote
     * none of those - so a day of twelve events where eight failed read as a day of four. The step it
     * stopped on and how many there were are on the line because «failed» without «where» is a fact he
     * cannot act on.
     *
     * [pass] is the kind of dry pass that stopped - a monitor pass or a rehearsal - or empty for a real
     * run, the same field the done line carries. Both press nothing by construction, so a day of him
     * inspecting rows would otherwise gain «failed» lines for rows that were never being played.
     *
     * [blamed] is whether the stop counts against the row, the same flag the note on the event already
     * carries: a phone that could not keep up, a service that went away and an app that broke are stops
     * that are not the row's fault, and the day must not send him looking for a broken row that is fine.
     * Written only when it is not: « blame=no».
     */
    fun eventFailLine(
        at: Long,
        event: String,
        presses: Int,
        step: Int,
        of: Int,
        why: String,
        pass: String = "",
        blamed: Boolean = true
    ): String = "t=$at event=fail id=${clean(event)} presses=$presses step=$step of=$of why=${clean(why)}" +
        (if (pass.isBlank()) "" else " pass=" + clean(pass)) +
        (if (blamed) "" else " blame=no")

    /** Queues the fail line. Same queue and same file as every other. */
    fun eventFailed(
        context: Context,
        at: Long,
        event: String,
        presses: Int,
        step: Int,
        of: Int,
        why: String,
        pass: String = "",
        blamed: Boolean = true
    ): Boolean = append(context, eventFailLine(at, event, presses, step, of, why, pass, blamed))

    /** Queues that line. Same queue and same file as every other. */
    fun eventDone(
        context: Context,
        at: Long,
        event: String,
        presses: Int,
        done: Boolean,
        pass: String = ""
    ): Boolean = append(context, eventDoneLine(at, event, presses, done, pass))

    /**
     * The line that says a stage closed, and why it closed.
     *
     * The only line in this file that did not open with `t=`: it read "stage=closed at=..." and every
     * reader of the file takes the first field as the time - [com.fishbot.record.LedgerShare]'s day
     * split, which then put it in "before today", where the older lines are only counted and never
     * printed. So the one line that answers «did the stage close, or did the app decide it had» was
     * written on every event and never shown. It opens with `t=` now, like the rest.
     */
    fun stageLine(at: Long, event: String, by: String, hints: Int): String =
        "t=$at stage=closed at=$at event=${clean(event)} by=${clean(by)} hints=$hints"

    /** Queues that line. Same queue and same file as every other. */
    fun stageClosed(context: Context, at: Long, event: String, by: String, hints: Int): Boolean =
        append(context, stageLine(at, event, by, hints))

    const val BOUNDARY_END = "end"
    const val BOUNDARY_KILLED = "killed"

    /**
     * A frame the run lost because the phone was short of memory.
     *
     * Written into the same file as the presses so that a run which later fails has this in its record:
     * a step that missed while frames were being skipped for want of memory is not a step that broke, and
     * the row must not be read as one.
     */
    fun memoryLine(at: Long, why: String): String = "t=$at run=memory at=$at why=${clean(why)}"

    /** Queues that line. Same queue and same file as every other. */
    fun memoryShort(context: Context, at: Long, why: String): Boolean =
        append(context, memoryLine(at, why))

    /**
     * How old the frame was when the press left, in milliseconds.
     *
     * A press on a frame that old lands where the control used to be, and the number this file writes is the
     * only evidence there is about how old a frame gets on his phone: the comment here used to say 30 to 80ms
     * on a cool phone and 300 to 600ms after ten minutes of play on a hot one, which was a belief written in
     * the same voice as the measurements beside it and taken from nothing. What the app knows is what his own
     * presses write, and the press budget is read against the phone's own frame gap for that reason.
     *
     * Written per press rather than per attempt, because it is the press that pays for it.
     *
     * The two numbers are named apart on purpose: [at] is the monotonic clock the press happened on, and
     * frameAge is how old the picture was when it left. A bare "age" beside a timestamp read as the same
     * number twice.
     */
    fun pressAgeLine(at: Long, step: String, frameAgeMs: Long, acct: String = ""): String =
        "t=$at press=age at=$at acct=${clean(acct)} step=${clean(step)} frameAge=$frameAgeMs"

    /** Queues the frame age of one press. */
    fun pressAge(context: Context, at: Long, step: String, frameAgeMs: Long): Boolean =
        append(context, pressAgeLine(at, step, frameAgeMs, accountOf(context)))

    /** Queues that line. Same queue and same file as every other. */
    fun pressElsewhere(
        context: Context,
        at: Long,
        event: String,
        step: String,
        box: String,
        share: Float,
        popup: String,
        gone: Int = 0,
        changed: Int = -1,
        cells: Int = -1,
        floor: Int = -1,
        /** The screen's measured noise floor at this press, or -1 when it was not measured. See the line builder. */
        noise: Int = -1
    ): Boolean = append(
        context,
        pressElsewhereLine(at, event, step, box, share, popup, gone, changed, cells, floor, accountOf(context), noise)
    )

    /** Queues the start of a run. Same queue and same trim as an attempt: one kind of line, one file. */
    fun begin(context: Context, at: Long, event: String, loop: Int, acct: String = ""): Boolean =
        append(context, beginLine(at, event, loop, acct, batteryTemp(context)))

    /** Queues the marker for a run the system ended. See [killedLine]. */
    fun killed(context: Context, at: Long, beganAt: Long, event: String, acct: String = ""): Boolean =
        append(context, killedLine(at, beganAt, event, acct))

    /** Queues a stop that belongs to no run. See [dayLine]. */
    fun day(context: Context, at: Long, why: String, acct: String = ""): Boolean =
        append(context, dayLine(at, why, acct))

    /** Queues the end of a run. Every stop path that closes a run writes one. */
    fun end(context: Context, at: Long, why: String, acct: String = ""): Boolean =
        append(context, endLine(at, why, acct))

    /**
     * When the newest line in the ledger was written, or null when there is nothing to read.
     *
     * Every line carries t=, so the last one is the last moment the app heard from whatever was
     * running. It is what dates a killed run honestly: the launch is when the death was noticed, not
     * when it happened.
     */
    fun lastLineTime(context: Context): Long? =
        read(context, OPEN_SCAN)
            // The death notice is the app hearing the run is gone, not the run writing anything. It
            // is written first on the next launch, so without this filter the newest line is the
            // launch itself: a run killed at 22:40 and reopened at 09:00 was dated 09:00, and the gap
            // the sentence exists to say was the one thing it could not say.
            //
            // The newest, not the first: read() hands back the file in the order it was written, so
            // firstOrNull took the oldest line still in the ledger - and that one is older than the
            // run, so LastRun's floor check threw it away and every killed run was dated by the launch
            // it was noticed on.
            .lastOrNull { !isMarker(it, "killed") }
            ?.let { field(it, "t")?.toLongOrNull() }

    /**
     * How long the ledger says the run was paused for, between [from] and [to].
     *
     * The only record of a run that never closed: a process killed by the OEM cleaner or a force-stop
     * never runs onDestroy, so the pause totals the runner holds in memory are gone with it, and the
     * record that survives says the run took its whole wall span. The lines are already on disk - a
     * pause when the wait began and a resume carrying its own length - so the answer is read rather
     * than guessed. An unpaired pause counts to [to], which is where the run actually ended.
     *
     * The teach is not in here: [pauseLine] is written by the world-away door only, and a teach has no
     * line of its own. A killed run that sat through a teach is still short by those minutes, and that
     * is said rather than invented.
     */
    fun pausedMs(context: Context, from: Long, to: Long): Long {
        if (from <= 0L || to <= from) return 0L
        var open = 0L
        var total = 0L
        for (line in read(context, OPEN_SCAN)) {
            val at = field(line, "t")?.toLongOrNull() ?: continue
            if (at < from || at > to) continue
            when {
                isMarker(line, "pause") -> open = at
                isMarker(line, "resume") -> {
                    val after = field(line, "after")?.toLongOrNull() ?: 0L
                    total += if (after > 0L) after else (at - open).coerceAtLeast(0L)
                    open = 0L
                }
            }
        }
        if (open > 0L) total += (to - open).coerceAtLeast(0L)
        return total
    }

    /**
     * The newest run that began and never ended, or null when the last thing in the ledger is an
     * end (or there is nothing to read).
     *
     * Read backwards and stop at the first marker of either kind: attempts between the two are
     * skipped, so a run's own attempts can never be mistaken for its ending.
     */
    fun unfinished(context: Context): RunStart? {
        for (line in read(context, OPEN_SCAN).asReversed()) {
            // The kind is no longer the first field: t= is, so the whole line is looked at.
            // A killed run is closed too: without this the scan walked past its own marker and found
            // the same begin again, so every start would re-kill a run that was already accounted for.
            if (isMarker(line, "end") || isMarker(line, "killed")) return null
            if (isMarker(line, "begin")) {
                // t= first on new lines, at= on the ones written before the shape changed: both are the
                // same instant, and a reader that only knew one would call every old run unfinished.
                val at = field(line, "t")?.toLongOrNull()
                    ?: field(line, "at")?.toLongOrNull() ?: return null
                val loop = field(line, "loop")?.toIntOrNull() ?: 0
                return RunStart(
                    at = at, loop = loop, event = field(line, "event").orEmpty(),
                    acct = field(line, "acct").orEmpty()
                )
            }
        }
        return null
    }

    /**
     * Closes the newest run that began and never ended, and answers what it was.
     *
     * A begin with no end after it is the system having killed the process - a low-memory kill, an OEM cleaner, a
     * force-stop, a reboot, accessibility taken away - none of which throw anything, so nothing else in the app
     * ever learns it happened. The marker pair was written for exactly this and nothing read it, which left the
     * page showing the last run's «تمام» for a run that died at step two.
     *
     * Only a recent one is closed. A ledger kept for days holds runs from builds before the end marker existed,
     * and closing one of those tonight would write a lie about a night it did not happen in.
     */
    fun closeCutRun(
        context: Context,
        now: Long,
        maxAgeMs: Long = CUT_RUN_MAX_AGE_MS,
        /**
         * Whether this call writes the marker itself.
         *
         * False when the caller will write the run's one cut line a moment later, with the fields it
         * has and this one does not. Two writers for one run is how a single kill read as two in the
         * report, and how `unaccounted` could go negative.
         */
        write: Boolean = true
    ): RunStart? {
        val open = unfinished(context) ?: return null
        val age = now - open.at
        // Only a run younger than a day is this build's. A ledger kept for days holds runs from before
        // the end marker existed, and closing one of those would write a lie about a night it did not
        // happen in - so an older one is left open on purpose.
        if (age < 0L || age > maxAgeMs) return null
        if (write) killed(context, now, open.at, open.event)
        return open
    }

    /** How old an unfinished run may be and still be this build's: a day, so yesterday's is left alone. */
    private const val CUT_RUN_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    /**
     * Whether this line is the marker of a run's [kind] - begin, end, killed or day.
     *
     * The shape of a marker line lives here and nowhere else. It is not at the start of the line - t= is -
     * and three readers each wrote their own version of that fact, one of them as a startsWith that could
     * never match.
     */
    private fun isMarker(line: String, kind: String): Boolean = line.contains(" run=$kind ")

    /** One field of a ledger line. The value runs to the next `key=` or the end of the line. */
    private fun field(line: String, key: String): String? {
        // Every line this build writes opens with t=, and the search below wants a space before the
        // key - so t=, the one field every line has, was the one field this could never read.
        val start = if (line.startsWith("$key=")) {
            0
        } else {
            line.indexOf(" $key=").let { if (it < 0) return null else it + 1 }
        }
        val from = start + key.length + 1
        val rest = line.substring(from)
        val end = Regex(" [a-z]+=").find(rest)?.range?.first ?: return rest
        return rest.substring(0, end)
    }

    /** How far back a run's start is looked for: a run writes an end, so this is a wide margin. */
    private const val OPEN_SCAN = KEEP

    /** One thread for the file work, so the capture thread never waits on a disk. */
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "run-ledger").apply { isDaemon = true }
    }

    /** Lines written since the last trim, and how many are queued: both cheap, both atomic. */
    private val written = java.util.concurrent.atomic.AtomicInteger(-1)
    private val queued = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Queues one line. Returns immediately: the write happens on the ledger's own thread.
     *
     * It used to write on the caller's thread and read the whole file back on every append to
     * decide whether to trim - on the thread taking frames, once per attempt. The line count is
     * remembered now and the file is only read when that count says the limit was crossed. A full
     * queue drops the line rather than growing without bound; a diagnostic ledger is worth less
     * than a frame.
     */
    fun append(context: Context, text: String): Boolean {
        if (queued.get() > MAX_QUEUED) return false
        val app = context.applicationContext
        val line = text.replace('\n', ' ') + "\n"
        queued.incrementAndGet()
        try {
            worker.execute {
                try {
                    write(app, line)
                } finally {
                    queued.decrementAndGet()
                }
            }
            return true
        } catch (e: Exception) {
            queued.decrementAndGet()
            return false
        }
    }

    private fun write(context: Context, line: String) {
        val target = file(context)
        try {
            synchronized(lock) {
                FileOutputStream(target, true).use { out ->
                    out.write(line.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                if (written.get() < 0) written.set(countLines(target))
                val now = written.incrementAndGet()
                if (now > KEEP) {
                    trim(target)
                    written.set(KEEP / 2)
                }
            }
        } catch (e: Exception) {
            // A ledger that cannot be written is a missing diagnostic, not a failed run.
        }
    }

    private fun countLines(target: File): Int = try {
        if (!target.isFile) 0 else target.readLines().size
    } catch (e: Exception) {
        0
    }

    /** How many lines are waiting to be written, for tests and for the status page. */
    fun pending(): Int = queued.get()

    /** The last [limit] lines, oldest first. For reading back what happened, never for a decision. */
    fun read(context: Context, limit: Int = 200): List<String> = try {
        val target = file(context)
        if (!target.isFile) emptyList() else target.readLines().takeLast(limit.coerceAtLeast(1))
    } catch (e: Exception) {
        emptyList()
    }

    /** Keeps the newest half once the file is too long, in one write. */
    private fun trim(target: File) {
        val lines = try {
            target.readLines()
        } catch (e: Exception) {
            return
        }
        if (lines.size <= KEEP) return
        var kept = lines.takeLast(KEEP / 2)
        // The kept half starts wherever the cut fell, which can be the middle of a run: the markers
        // exist to say where a run began and ended, and a block that starts mid-run makes both
        // answers wrong. Start at the first run boundary instead - and if there is none in the kept
        // half, leave it, because a trim that empties the file is worse than an uneven one.
        // The marker is not at the start of the line: every line begins with t= since the markers took
        // that shape, so startsWith matched nothing, boundary was always -1, and the trim kept the cut
        // wherever it fell - the one case this block exists to prevent. One reader for the shape, so a
        // future change to it cannot leave one of these three behind.
        val boundary = kept.indexOfFirst { isMarker(it, "end") }
        if (boundary >= 0 && boundary < kept.size - 1) kept = kept.drop(boundary + 1)
        // The cut is said out loud, on the first line of what is left. Without it the report read the
        // surviving window as the day: «ledger lines 750 today», runs begun · ended · cut off, events and
        // run presses all computed over the last 750 lines, with the block below starting mid-day and
        // nothing saying why. A day over KEEP is ordinary - one attempt writes an attempt line, an effect
        // line and a census line, so a seven-step run at thirty loops passes 1500 by itself.
        //
        // run=trim is not one of the seam kinds (start, end, killed, begin), so it cannot disturb the run
        // counts; the leading t= keeps the day split working on it, and dropped= carries how much went.
        val dropped = lines.size - kept.size
        val mark = "t=" + System.currentTimeMillis() + " run=trim kept=" + kept.size +
            " dropped=" + dropped + "\n"
        try {
            target.writeJsonAtomicRaw(mark + kept.joinToString("\n", postfix = "\n"))
        } catch (e: Exception) {
            // A ledger that cannot be trimmed is still a ledger; the next attempt tries again.
        }
    }

    private fun File.writeJsonAtomicRaw(text: String) {
        val tmp = File(parentFile, "${name}.${System.nanoTime()}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(this)) {
            tmp.delete()
            writeText(text)
        }
    }

    private fun round(value: Double): String = String.format(java.util.Locale.US, "%.3f", value)

    /** An outcome as its word and its route, from either shape: "found" or "found:exact". */
    private fun splitOutcome(outcome: String): Pair<String, String> {
        val at = outcome.indexOf(':')
        return if (at < 0) outcome to "" else outcome.substring(0, at) to outcome.substring(at + 1)
    }

    /**
     * A name he typed can hold anything; a line with a newline in it is not one line.
     *
     * `=` goes too: every reader splits a line on `key=value`, and a name holding one would make the rest
     * of the line look like a different field - an account he called «حساب =١» would swallow the fields
     * after it. A dash in the name is worth less than a line that still reads.
     */
    /**
     * The active account's label for a line that has no other way to know it.
     *
     * Four writers used to leave the two leading fields off - `t=` and `acct=` - and the report reads
     * both: a line without `t=` is counted as older than today, and one without `acct=` lands in a
     * nameless bucket in the per-account section. The press-age lines alone outnumber the real ones,
     * since one is written per press. A label that cannot be read is written empty rather than thrown:
     * a line is worth more than a crash in the ledger's own writer.
     */
    private fun accountOf(context: Context): String =
        runCatching { com.fishbot.store.AccountStore.activeLabel(context) }.getOrDefault("")

    private fun clean(value: String): String =
        value.replace('\n', ' ').replace('\r', ' ').replace('=', '-').trim()
}
