package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.Bitmap
import java.util.ArrayDeque

/**
 * Works the profile's known events the way a person would: look at the events screen, pick out the
 * events that are actually there today, play each one through its short step flow, then look again.
 *
 * It never taps blind, and it never taps forever. Every tap passes the shared gate in [TapGate],
 * which refuses everything in monitor mode, and this class carries its own watchdogs: a maximum run
 * time, a maximum number of touches per minute, a minimum gap between touches, a cap on repeated
 * steps, and a stop when the screen stops changing after a touch. Any of those ends the run, marks
 * the event محل نظر and leaves the screen to him. A step that does not appear follows its own
 * fallback (retry, skip or stop); an unknown event is left alone.
 */
class FlowRunner(
    private val context: android.content.Context,
    private val flow: Flow,
    private val state: FlowState,
    private val monitorOnly: Boolean,
    private val accountConfirmed: Boolean,
    private val onlyEventId: String?,
    /** One event to play on its own, without looking for it on any screen. */
    private val directEvent: FlowEvent? = null,
    /** Called once the direct event finished cleanly; the caller decides what comes next. */
    private val onDirectFinished: (() -> Unit)? = null,
    /**
     * True for a run he picked by hand: when the queue is empty the run is over, instead of
     * scanning for whatever else is on the screen.
     */
    private val stopWhenQueueEmpty: Boolean = false,
    /** Told the score of every match, so a step that weakens can be marked fragile. */
    private val onStepScore: ((eventId: String, stepId: String, score: Double) -> Unit)? = null,
    /**
     * Told about every attempt at a step, found or not: the score, the best score elsewhere, the
     * size that found it, the wait and what came of it. Nothing in the run reads the answer.
     */
    private val onAttempt: ((eventId: String, stepId: String, attempt: Int, match: Match?, threshold: Double, waitedMs: Long, outcome: String, frames: Int, how: String) -> Unit)? = null,
    /**
     * Told the frame a step failed on, with the best placement that was on it: where the control
     * probably is, what it scored, and the frame itself. It is handed over rather than kept because
     * what happens next is a file on disk and a proposal for him - never something this runner reads
     * back. Nothing in a run may act on a picture nobody has seen.
     */
    private val onFailedStep: ((eventId: String, stepId: String, screen: Bitmap, near: Match, threshold: Double, pressX: Float, pressY: Float) -> Unit)? = null,
    /**
     * Told the frame an event's run started on, once per event: the picture on its row.
     *
     * The frame the run is about to match against is the one it starts on, so the cover costs no
     * extra capture. Nothing in a run reads it back - it is a picture for him to look at, and a row
     * draws it only when the file is there.
     */
    private val onEventStart: ((eventId: String, screen: Bitmap) -> Unit)? = null,
    private val loadTemplate: (String) -> Bitmap?,
    private val log: (String) -> Unit,
    /**
     * Where a template was found; injectable so tests can drive the tap branch for certain. The
     * mask is the step's own, and is what keeps a count or a timer from failing the step. The
     * default is the chain, which lives in the body so it can read the label and record the route.
     */
    private val find: (TemplateMatcher.Screen, Bitmap, Bitmap?, Double) -> Match? = { screen, template, mask, threshold ->
        // The tolerant match tries the anchor and then its centre, so a badge that changed on a
        // corner of what he pressed cannot lose the step.
        TemplateMatcher.findTolerant(screen, template, threshold, mask)
    }
) {

    /**
     * Which route the default search used on the last step it looked for.
     *
     * Empty when a test injects its own [find]: the injected one is not a chain and has no route to
     * report, so the attempt log says "found" exactly as it did before.
     */
    @Volatile
    private var lastRoute: String = ""

    /**
     * The label of the step being looked for, for the chain's text route.
     *
     * It is a field rather than a parameter because the search is injectable: a test hands the
     * runner its own find, and the signature that lets it do that is not one this route can widen
     * without every runner test changing. The default search reads it; an injected one ignores it,
     * exactly as it ignores the chain.
     */
    @Volatile
    private var labelForLook: String = ""

    /**
     * The controls that answer to [label], or none at all when the answer would be a guess.
     *
     * Two buttons carrying the same word is not a match, it is a coin flip on which one gets pressed,
     * and a wrong tap on his account is worse than a step that waits. So the route only answers when
     * exactly one control says it.
     */
    /**
     * True when the accessibility tree in hand is fresh and is the game's.
     *
     * Both routes that read it - a step's label and the popup gate - trusted whatever was last
     * written. The tree is captured for any app in front, throttled to a second and a half, and
     * nothing clears it when an app leaves: a tap aimed by another app's words, or a "close" button
     * in a chat notification, is a press on his account for no reason. Two seconds and the game's
     * own package, or the tree is not used at all.
     */
    private fun treeUsable(maxAgeMs: Long = 2_000L): Boolean {
        val tree = com.fishbot.capture.TreeSnapshot
        if (tree.nodes.isEmpty() || tree.takenAt <= 0L) return false
        if (System.currentTimeMillis() - tree.takenAt > maxAgeMs) return false
        val game = runCatching { com.fishbot.record.AutoRecord.gamePackage(context) }.getOrDefault("")
        return game.isEmpty() || tree.packageName == game
    }

    private fun targetsFor(label: String): List<TemplateMatcher.Target> {
        if (label.isBlank()) return emptyList()
        if (!treeUsable()) return emptyList()
        val wanted = label.trim().lowercase()
        val nodes = TreeSnapshot.nodes.filter {
            it.width > 0 && it.height > 0 && it.text.isNotBlank()
        }
        // Exactly the word first.
        var hits = nodes.filter { it.text.trim().lowercase() == wanted }
        if (hits.isEmpty()) {
            // Then containment, but only when what the control adds is decoration: a space, a
            // punctuation mark, a number. «موافق» sits inside «غير موافق», and pressing the
            // opposite control of a purchase dialog is worse than a step that waits.
            hits = nodes.filter {
                val t = it.text.trim().lowercase()
                if (!t.contains(wanted)) return@filter false
                val rest = t.replace(wanted, "")
                rest.isEmpty() || DECORATION.matches(rest)
            }
        }
        if (hits.size != 1) return emptyList()
        return hits.map { TemplateMatcher.Target(it.text, it.left, it.top, it.width, it.height) }
    }

    /**
     * One look at the frame: the injectable search first, then the text route when the picture
     * found nothing and the step carries a label.
     *
     * The search stays injectable - the tests hand the runner their own and drive the tap branch
     * with it - so the chain is not inside that lambda. An injected find is not a chain and has no
     * route to report, which is why [lastRoute] stays empty for it and the attempt line says
     * "found" exactly as it did before.
     */
    private fun look(
        screen: TemplateMatcher.Screen,
        template: Bitmap,
        mask: Bitmap?,
        threshold: Double
    ): Match? {
        val direct = find(screen, template, mask, threshold)
        if (direct != null) {
            lastRoute = "exact"
            return direct
        }
        val label = labelForLook
        if (label.isBlank()) {
            lastRoute = ""
            return null
        }
        // Only after the picture failed, and only when exactly one control says the word: two
        // matches is not an answer, it is a coin flip.
        val targets = targetsFor(label)
        if (targets.size != 1) {
            lastRoute = ""
            return null
        }
        val target = targets.first()
        lastRoute = "text"
        // The tree reports getBoundsInScreen - real screen pixels - while a Match from the picture
        // is in capture-bitmap pixels, and every caller multiplies a Match by screenScale. Left in
        // screen pixels, a text tap at x=300 was pressed at x=600, and the "did the tap land" check
        // looked at the wrong part of the screen for the same reason.
        val s = if (screenScale > 0f) screenScale else 1f
        return Match(
            x = (target.left / s).toInt(), y = (target.top / s).toInt(),
            width = (target.width / s).toInt(), height = (target.height / s).toInt(),
            score = 1.0, runnerUp = -1.0, templateScale = 1f
        )
    }

    /** What a control may add to a label and still be that label: spacing, punctuation, digits. */
    private val DECORATION = Regex("[\\s\\p{Punct}\\d\u0660-\u0669]+")

    private enum class Phase { DISCOVER, PLAY, RESCAN }

    private val templates = HashMap<String, Bitmap?>()
    private var directStarted = false
    private var finished = false
    private var stepRetries = 0
    /** One sentence per run when monitor mode is why nothing is being pressed. */
    private var monitorSaid = false
    private var awaitingSelection = false

    /**
     * The one queue of this run: every event the profile knows, narrowed to one when he asked for
     * one, and remembering what it has already handed out. It is built once, so an event that was
     * played in this run is never offered again by a later look at the screen.
     */
    private val eventQueue: EventQueue by lazy { buildQueue() }

    /** The events the last look at the screen found, in the order they will be played. */
    private val pending = ArrayDeque<QueueMember>()
    private var phase = Phase.DISCOVER
    private var current: FlowEvent? = null
    private var stepIndex = 0
    private var stepStartedAt = 0L
    /** Frames this step has been looked at since it started. */
    private var stepFrames = 0

    /** What the step asks for, in one word for the ledger. */
    private fun howOf(step: FlowStep): String = when (step.action) {
        StepAction.TAP -> "دوس"
        StepAction.WAIT -> "استنى"
        StepAction.FINISHED -> "خلص"
        else -> step.action.name
    }
    private var lastScanAt = 0L
    private var scanRound = 0

    /** The capture bitmap is smaller than the screen, so taps are scaled back to real pixels. */
    var screenScale: Float = 1f

    /** Short line for the status area: what the bot is doing right now. */
    @Volatile
    var status: String = ""
        private set

    /** True once a watchdog or a fail-safe ended the run. Nothing acts again after this. */
    @Volatile
    var isAborted: Boolean = false
        private set

    private val idleRescanMs = 15000L

    // ---- watchdogs -------------------------------------------------------------------------
    private var stopFn: (() -> Unit)? = null
    private var runStartedAt = 0L
    private var lastTapAt = 0L
    private var repeatsThisStep = 0
    /**
     * The screen as it was when the last touch left, small, so the next frame can be asked whether
     * that touch changed anything. It is a scaled copy because the capture bitmap is reused: keeping
     * a reference to it would compare a frame with itself.
     */
    private var beforeTouch: Bitmap? = null

    /** True when the event that is starting has not had its cover taken yet. */
    private var coverWanted = false
    private var unchangedTaps = 0
    /**
     * A stage's last button has been pressed and the game has not been seen to leave that screen
     * yet. See [watchStageEnd] for why the run waits instead of ending there.
     */
    private var awaitingStageEnd = false
    private var stageEndAt = 0L
    private val actionTimes = ArrayDeque<Long>()
    private var aborted = false

    private val maxRunMs = 10 * 60_000L
    private val maxActionsPerMinute = 30
    private val repeatGapMs = 250L
    private val maxRepeatsPerStep = 12
    private val unchangedTapsToAbort = 3

    /**
     * How long the game is given to leave a stage's last screen after its last button is pressed.
     * A screen transition is not instant, and the frame rate under a capture is not a phone's.
     */
    private val stageEndMs = 3_000L

    /** How far outside the step's own picture a change still counts as that step's change. */
    private val tapRegionPad = 8f
    private val MAX_STEP_RETRIES = 3

    private fun template(path: String): Bitmap? = templates.getOrPut(path) { loadTemplate(path) }

    /** How many presses this run actually made. A run with none never counts as a success. */
    private var presses = 0

    private fun step(): FlowStep? = current?.steps?.getOrNull(stepIndex)

    /**
     * The queue's members: what the run may consider at all. Whether an event is on the screen, and
     * whether it is already done for today, are questions the queue asks as it looks, not here.
     */
    private fun buildQueue(): EventQueue = EventQueue(
        flow.events.map { event ->
            QueueMember(
                id = event.id,
                name = event.name,
                entry = event.entry,
                broken = event.broken,
                benched = EventStore.isBenched(context, event.id)
            )
        },
        onlyId = onlyEventId
    )

    /**
     * Ends the run and leaves the screen to him. The event is marked محل نظر with the reason, and
     * nothing resumes on its own: a new run has to be started by hand.
     */
    /**
     * Stops the run for a reason he can act on: [why] carries both the cause and the next action, so
     * no call site can hand him a step id or a file name, and whether the event is blamed is a
     * property of the reason rather than something each caller has to remember.
     */
    private fun abort(why: StopWhy) {
        abort(why.line(), why.blamesTheEvent)
    }

    private fun abort(reason: String, blamesTheEvent: Boolean = true) {
        if (aborted) return
        aborted = true
        isAborted = true
        TapGate.close(reason)
        current?.let { event ->
            if (blamesTheEvent) {
                EventStore.noteFailure(context, event.id, reason, stepIndex + 1, event.steps.size)
            }
            log("وقف آمن: $reason — ${event.name} اتحول لـ«محل نظر»")
        } ?: log("وقف آمن: $reason")
        status = "وقفت: $reason"
        stopFn?.invoke()
    }

    /**
     * One look at the screen: the queue says which of the events it holds are actually there, and
     * the run takes them in the order it gave. Nothing else decides what plays.
     */
    private fun discover(screen: Bitmap, now: Long) {
        lastScanAt = now
        scanRound++
        // One screen object for the whole scan: every event's entry picture is looked for on the
        // same frame, and this is what makes that one read of the frame instead of one per event.
        val look = TemplateMatcher.Screen(screen)
        val scan = eventQueue.scan(
            present = { member -> onScreen(look, member) },
            // Only the first look of a run respects the day's progress: a later look in the same
            // run still offers whatever appeared on the screen in the meantime.
            skipDoneToday = scanRound == 1,
            isDoneToday = { state.isDoneToday(it.id) }
        )
        if (scan.benched.isNotEmpty()) {
            log(
                "موقوف لحد ما تعلّمه من جديد: ${scan.benched.joinToString(", ")} — فشل " +
                    "${EventStore.FAILS_TO_BENCH} مرات ورا بعض"
            )
        }
        if (scan.broken.isNotEmpty()) {
            // A shared step the path needs is gone: the event is named, never played around.
            log("وقفان لحد ما خطوة ترجع: ${scan.broken.joinToString(", ") { "${it.name} (${it.broken})" }}")
        }
        if (scan.missing.isNotEmpty()) log("مش موجود النهارده: ${scan.missing.joinToString(", ")}")
        if (scan.nothingToTake) {
            phase = Phase.RESCAN
            status = "مفيش أحداث ظاهرة — بستنى"
            log("مفيش أحداث مطابقة على الشاشة — هعمل سكان تاني بعد ${idleRescanMs / 1000} ثانية")
            return
        }
        log("لاقيت ${scan.queue.size} حدث: ${scan.queue.joinToString(", ") { it.name }}")
        pending.clear()
        pending.addAll(scan.queue)
        nextEvent()
    }

    /**
     * Keeps a small copy of the screen the touch was made on. Small on purpose: the comparison only
     * needs to know which part of the screen moved, and a full-resolution copy per touch is 4 MB the
     * capture thread cannot spare.
     */
    private fun rememberTouch(screen: Bitmap) {
        beforeTouch?.recycle()
        beforeTouch = try {
            val w = 180
            val h = (screen.height.toFloat() * w / screen.width).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(screen, w, h, false)
        } catch (e: Throwable) {
            null
        }
    }

    /** Is this event's own picture on the screen right now? */
    private fun onScreen(screen: TemplateMatcher.Screen, member: QueueMember): Boolean {
        val entry = member.entry ?: return false
        val reference = template(entry)
        if (reference == null) {
            log("صورة الحدث مش موجودة: $entry")
            return false
        }
        return find(screen, reference, null, MatchThreshold.STEP) != null
    }

    private fun nextEvent() {
        val member = pending.poll()
        if (member != null) eventQueue.played(member)
        current = member?.let { taken -> flow.events.firstOrNull { it.id == taken.id } }
        stepIndex = 0
        stepStartedAt = 0L
        repeatsThisStep = 0
        // The watchdogs are per event, not per run: carried over, the second event inherited the
        // first one's last screen signature and its tap count, so it could abort on its first tap
        // for "the screen has not changed" when the screen had changed all along.
        unchangedTaps = 0
        awaitingStageEnd = false
        beforeTouch?.recycle()
        beforeTouch = null
        lastTapAt = 0L
        actionTimes.clear()
        // Bound once: the event is read three times below, and the !! pair used to re-read a field
        // another thread can clear between the null check and the read.
        val ev = current ?: run {
            if (stopWhenQueueEmpty) {
                // He asked for this one row: when it is done the run is done. Scanning again would
                // start playing whatever else the screen offers.
                finished = true
                status = "خلص اللي اخترته"
                log("خلص اللي اخترته — الوقفة هنا")
                onDirectFinished?.invoke()
                return
            }
            phase = Phase.RESCAN
            lastScanAt = System.currentTimeMillis()
            status = "خلصت اللي موجود — بعمل سكان"
            log("خلصت الأحداث الموجودة — بستنى سكان جديد")
            return
        }
        // A stage that teaches no end screen can never finish, so starting it would leave the game
        // holding an unfinished stage and the next entry refused. That is not a failure and it is
        // not benched: it is a recording that stops early, and it is said plainly instead.
        // A path ends after its last tap now, so a recording with no «شاشة النهاية» step is a
        // complete path, not a broken one. Only a path with nothing the bot can see is refused.
        if (ev.steps.none { !it.image.isNullOrBlank() }) {
            status = "${ev.name} • مفيش خطوة فيها صورة"
            log("${ev.name}: مفيش خطوة فيها صورة — مش هشغله")
            nextEvent()
            return
        }
        phase = Phase.PLAY
        coverWanted = true
        status = "${ev.name} • بداية"
        log("ببدأ ${ev.name}")
    }

    private fun finishEvent(event: FlowEvent) {
        if (monitorOnly) {
            // A monitor run touches nothing, so it records nothing: no done-today, no success and
            // no failure streak change. It used to do all three, so a dry run left the bot
            // believing the day was finished and every event healthy, having pressed nothing.
            log("مراقبة: خلص ${event.name} — ولا حاجة اتسجلت")
        } else if (presses == 0) {
            // A run that pressed nothing is not a success, whatever the reason. A recovered teach
            // whose steps have no pictures reaches here having tapped nothing, and calling that a
            // working event is the worst thing this log can say.
            log("خلص ${event.name} من غير أي دوسة — مش هتحسب نجاح")
            status = "خلص من غير أي دوسة"
        } else {
            state.mark(event.id, FlowState.DONE)
            EventStore.noteSuccess(context, event.id)
            log("خلص ${event.name} ✅")
        }
        if (directEvent != null) {
            // A direct run ends here, cleanly: nothing else is queued and nothing else may run.
            finished = true
            status = "خلص ${event.name}"
            onDirectFinished?.invoke()
            return
        }
        nextEvent()
    }

    private fun advanceStep() {
        val event = current ?: return
        repeatsThisStep = 0
        stepRetries = 0
        awaitingSelection = event.confirmGoneAfter == stepIndex
        if (stepIndex + 1 < event.steps.size) {
            stepIndex++
            stepStartedAt = 0L
        } else if (event.mustFinish && event.steps.lastOrNull()?.action == StepAction.TAP && !monitorOnly) {
            // A stage is not over because its last button was pressed: it is over when the game
            // leaves that screen. Ending the event on the press marked a stage finished while the
            // game still held it, and the game refuses the next entry until it is let go.
            awaitingStageEnd = true
            stageEndAt = System.currentTimeMillis() + stageEndMs
            status = "${event.name} • آخر دوسة — بستنى المرحلة تقفل"
        } else {
            finishEvent(event)
        }
    }

    /**
     * Waits for the game to leave a stage's last screen, after that stage's last button was pressed.
     *
     * This is the guard the old refusal carried, in the form the last-step change left it: a stage
     * path used to have to teach a «شاشة النهاية» step, and it was refused when it did not, because
     * a stage left half-played holds the game. The last step is pressed now, so the end screen is no
     * longer a step - it is what the screen does after the press. The run waits for that change; if
     * it does not come, the stage is still open and the run stops instead of claiming it finished.
     *
     * No picture from before the press, or no frame to compare against, means nothing was measured:
     * the event is taken as ended rather than failed on evidence that was never taken.
     *
     * The comparison is [com.fishbot.capture.ScreenDiff.anyChange], not the tap reading: leaving a
     * stage is a full-screen transition, which the tap reading refuses as ambiguous - so the tap
     * reading called a closed stage open and blamed a row that had behaved, and a small results
     * overlay closed. One predicate cannot answer both questions.
     */
    private fun watchStageEnd(screen: Bitmap) {
        val event = current ?: run { awaitingStageEnd = false; return }
        val before = beforeTouch
        if (before == null) {
            awaitingStageEnd = false
            finishEvent(event)
            return
        }
        val after = try {
            if (before.width == screen.width && before.height == screen.height) screen
            else Bitmap.createScaledBitmap(screen, before.width, before.height, false)
        } catch (e: Throwable) {
            null
        }
        if (after == null) {
            awaitingStageEnd = false
            finishEvent(event)
            return
        }
        val changed = ScreenDiff.anyChange(before, after)
        if (after !== screen) after.recycle()
        when {
            changed -> {
                awaitingStageEnd = false
                log("آخر دوسة غيّرت الشاشة — المرحلة قفلت")
                finishEvent(event)
            }
            System.currentTimeMillis() >= stageEndAt -> {
                awaitingStageEnd = false
                // A stage that did not close and a screen that simply did not move look the same
                // from one pair of frames, and a false failure streak benches a row that worked.
                // So this is said and the event ends; it is not counted as a failure.
                log("المرحلة مش متأكدة إنها قفلت — مش هحسبها فشل")
                finishEvent(event)
            }
            else -> status = "${event.name} • بستنى المرحلة تقفل"
        }
    }

    /** Called with each processed frame. */
    /** The size of the last frame, for the popup gate's idea of a small button. */
    private var lastScreenWidth: Int = 0
    private var lastScreenHeight: Int = 0

    init {
        // The dismissal budget is this run's, not the process's. PopupGate.dismissals is an object
        // field and nothing ever reset it, so after twenty dismissals in the life of the app every
        // later run met a popup it was no longer allowed to close, matched no step, timed out, and
        // stopped with a line that blames the event - three of those bench a healthy row.
        PopupGate.reset()
    }

    fun onFrame(screen: Bitmap, nowMs: Long, tap: (Float, Float) -> Boolean, stop: () -> Unit) {
        if (flow.isEmpty && directEvent == null) return
        if (aborted || finished) return
        stopFn = stop
        // Kept for the popup gate, which needs the screen's own size to know what "small" means.
        lastScreenWidth = screen.width
        lastScreenHeight = screen.height
        if (awaitingStageEnd) {
            // Nothing else may look at this frame: the step is done, and the only question left is
            // whether the game left the stage.
            watchStageEnd(screen)
            return
        }
        if (runStartedAt == 0L) runStartedAt = nowMs
        // Watchdog: a run has a ceiling, so a stuck screen can never become an all-night session.
        if (nowMs - runStartedAt > maxRunMs) {
            abort(StopWhy.RUN_TOO_LONG)
            return
        }
        // Fail safe: an unconfirmed account is never acted on. Stopping costs a run; acting on the
        // wrong account costs him real progress on five of them.
        if (!accountConfirmed) {
            // A stop, not a line repeated on every frame: this used to return without aborted or
            // finished, so a mode run - whose stop lambda is empty - kept going until RUN_TOO_LONG
            // ten minutes later, and a row run reported a timeout instead of the account it was
            // waiting on.
            abort(StopWhy.ACCOUNT_UNCONFIRMED)
            return
        }
        // The event that just started gets its picture from the first frame it is played on: the run
        // is about to match against this same frame, so nothing extra is captured for it.
        if (coverWanted) {
            coverWanted = false
            val starting = current
            if (starting != null) onEventStart?.invoke(starting.id, screen)
        }
        // A direct run is one sequence, played as it was taught: no scanning, no other event.
        if (directEvent != null && !directStarted) {
            directStarted = true
            current = directEvent
            phase = Phase.PLAY
            coverWanted = true
            stepIndex = 0
            stepStartedAt = 0L
            status = "${directEvent.name} • بداية"
            log("ببدأ ${directEvent.name}")
        }
        when (phase) {
            Phase.DISCOVER -> {
                discover(screen, nowMs)
                return
            }
            Phase.RESCAN -> {
                if (nowMs - lastScanAt >= idleRescanMs) {
                    scanRound++
                    phase = Phase.DISCOVER
                } else {
                    return
                }
                return
            }
            Phase.PLAY -> Unit
        }

        val event = current ?: run { phase = Phase.DISCOVER; return }
        // Before the step that follows a tapped row: that row must be gone, or it never got selected.
        if (awaitingSelection) {
            val stillThere = event.confirmGoneAfter?.let { index ->
                event.steps.getOrNull(index)?.image?.let { path ->
                    template(path)?.let { reference ->
                        find(TemplateMatcher.Screen(screen), reference, null, MatchThreshold.STEP) != null
                    }
                }
            }
            if (stillThere == true) {
                abort(StopWhy.WRONG_SELECTION)
                return
            }
            awaitingSelection = false
        }
        // A popup is not a step. Before matching, one small clickable close or skip node is
        // dismissed, the touch and the time are remembered, and the step clock restarts so the
        // dismissal cannot be read as a step that timed out. Never in DISCOVER, awaitingStageEnd or
        // awaitingSelection - those are the states where a tap means something else, and this
        // returns before them above.
        if (PopupGate.canDismiss() && treeUsable()) {
            // Node bounds are screen pixels and the frame is the screen divided by screenScale, so
            // the gate is given the screen: with the frame's own size the "quarter of the screen"
            // cap came out at an eighth, and a wide «لاحقا» was never dismissed.
            val popup = PopupGate.find(
                com.fishbot.capture.TreeSnapshot.nodes,
                (lastScreenWidth * screenScale).toInt(),
                (lastScreenHeight * screenScale).toInt()
            )
            if (popup != null) {
                val (px, py) = PopupGate.centreOf(popup)
                // The same gate a step's tap goes through: the minimum gap, the per-minute budget
                // and the dispatch stamp. Twenty dismissals back to back at a 200ms frame gap were
                // invisible to the dead-tap watchdog and to the budget, and the frame the next step
                // was read against still had the popup in it.
                if (TapGate.allow(nowMs, repeatStep = true) && tap(px, py)) {
                    rememberTouch(screen)
                    PopupGate.landed(nowMs)
                    stepStartedAt = nowMs
                    status = "قفلت نافذة (${PopupGate.dismissals})"
                    log("قفلت نافذة: ${popup.text.trim()}")
                    return
                }
            }
        }
        var step = step() ?: run { finishEvent(event); return }
        // A step recovered from a cut-off teach has no picture: it cannot be matched, so the run
        // passes over it rather than counting it as a failure and benching the row.
        // The whole path, not the first 64 steps: a long recovered teach must not hand a
        // picture-less step to the matcher as if it were real.
        while (step.image.isNullOrBlank()) {
            // advanceStep has exits that do not move the index: the stage-end branch waits for the
            // game to leave the screen, and finishEvent ends the event. Looping on the index alone
            // meant the last picture-less step of a sequence returned itself for ever and onFrame
            // never came back - the bot froze mid-run with nothing thrown for a caller to catch.
            val at = stepIndex
            advanceStep()
            if (stepIndex == at || current?.id != event.id) return
            step = step() ?: run { finishEvent(event); return }
        }
        if (stepStartedAt == 0L) {
            stepStartedAt = nowMs
            stepFrames = 0
        }

        val image = step.image
        if (image == null) {
            if (nowMs - stepStartedAt >= step.timeoutMs) advanceStep()
            status = "${event.name} • ${step.id}"
            return
        }

        val reference = template(image)
        if (reference == null) {
            log("صورة الخطوة مش موجودة: $image")
            abort(StopWhy.STEP_IMAGE_GONE)
            return
        }
        val mask = step.mask?.let { template(it) }
        // The chain's text route needs the words on the control, which the step carries from teach
        // time. A step taught where the tree had nothing carries "" and the route is skipped.
        labelForLook = step.label
        // How many frames this step has been looked at: the ledger's «بكم فريم», which is the
        // difference between a step that missed once and one that missed for two seconds.
        stepFrames++
        val match = look(TemplateMatcher.Screen(screen), reference, mask, step.threshold)
        if (match != null) {
            onStepScore?.invoke(event.id, step.id, match.score)
            onAttempt?.invoke(
                event.id, step.id, stepRetries + 1, match, step.threshold, nowMs - stepStartedAt,
                // Which route found it: "exact" and "scaled" say the picture worked, "text" says the
                // tree did. A flow that only ever reads "scaled" is one that will miss at another
                // resolution, and now the log says so instead of it being a coin flip.
                if (lastRoute.isEmpty()) "found" else "found:$lastRoute",
                stepFrames, howOf(step)
            )
            val x = match.centerX * screenScale
            val y = match.centerY * screenScale
            status = "${event.name} • ${step.id}"
            when (step.action) {
                StepAction.WAIT -> {
                    log("شفت ${step.id} — بستنى")
                    advanceStep()
                }
                StepAction.FINISHED -> finishEvent(event)
                StepAction.TAP -> {
                    if (monitorOnly) {
                        // Monitor mode: this line is the only thing that happens. No touch leaves.
                        // Said out loud once per run: the silent version is what left him watching
                        // a run that matched, logged and moved nothing, with no sentence anywhere.
                        if (!monitorSaid) {
                            monitorSaid = true
                            com.fishbot.ui.Say.show(
                                context, "مراقبة فقط شغالة — مش هيدوس"
                            )
                        }
                        log("مراقبة: كان هيدوس ${step.id} عند (${x.toInt()}, ${y.toInt()})")
                        if (!step.repeat) advanceStep()
                        return
                    }
                    if (step.repeat) {
                        if (nowMs - lastTapAt < repeatGapMs) {
                            status = "${event.name} • ${step.id} (مستني)"
                            return
                        }
                        repeatsThisStep++
                        if (repeatsThisStep > maxRepeatsPerStep) {
                            abort(StopWhy.STEP_REPEATED)
                            return
                        }
                    }
                    // Rate limit: touches per minute, counted only when one actually leaves.
                    while (actionTimes.isNotEmpty() && nowMs - actionTimes.first() > 60_000L) {
                        actionTimes.removeFirst()
                    }
                    if (actionTimes.size >= maxActionsPerMinute) {
                        abort(StopWhy.TOO_MANY_TAPS)
                        return
                    }
                    // Did the last touch change anything? Judged on where the screen changed, not
                    // on a hash of sixty-four pixels spread over the whole screen: a game that
                    // redraws its background moved the hash with nothing happening, and a small
                    // button changing under a busy screen left the hash alone. Both readings were
                    // wrong in opposite directions, and neither said where.
                    val before = beforeTouch
                    // The copy kept for the comparison is 180 pixels wide; the frame it is compared
                    // with is the full capture. Comparing them directly answers "different
                    // dimensions" every time, and the code below reads that as "nothing changed" -
                    // so every tap counted as dead and a run stopped itself after three of them.
                    // The frame is brought down to the copy's size first.
                    val after = if (before == null) {
                        null
                    } else if (before.width == screen.width && before.height == screen.height) {
                        screen
                    } else {
                        try {
                            Bitmap.createScaledBitmap(screen, before.width, before.height, false)
                        } catch (e: Throwable) {
                            // The comparison below needs this frame at the size of the one before
                            // the tap. Without it the "did the tap land" evidence silently does not
                            // happen, so the failure is said out loud rather than read as "no
                            // change".
                            log("frame could not be scaled for the tap check: " +
                                "${e.javaClass.simpleName}: ${e.message}")
                            null
                        }
                    }
                    if (lastTapAt != 0L && before != null && after != null) {
                        val diff = ScreenDiff.changedCentre(before, after)
                        // Where the change was, as well as whether there was one. A change that
                        // happened somewhere other than the thing this step tapped is not proof the
                        // tap landed, and it is not proof it did not either: a page that opens
                        // changes everywhere. It is written down and nothing acts on it yet.
                        // The region is the step's own picture, as it was found on this frame:
                        // the box the matcher reported, which is in the capture's own pixels and
                        // needs nothing new stored with the step. A step taught before any of this
                        // existed has a picture, so it has a region too - which is why there is no
                        // exemption path and no step that silently skips the reading.
                        // The box the matcher reports is in the capture's own pixels; the copy the
                        // comparison runs on is smaller by a known factor.
                        val k = after.width.toFloat() / screen.width
                        val atTap = ScreenDiff.changedIn(
                            before, after,
                            ((match.x - tapRegionPad) * k).toInt(), ((match.y - tapRegionPad) * k).toInt(),
                            ((match.x + match.width + tapRegionPad) * k).toInt(),
                            ((match.y + match.height + tapRegionPad) * k).toInt()
                        )
                        onAttempt?.invoke(
                            event.id, step.id, stepRetries + 1, null, step.threshold,
                            nowMs - stepStartedAt,
                            when {
                                diff.changed == 0 -> "tap-no-change"
                                atTap -> "tap-changed-where-tapped"
                                else -> "tap-changed-elsewhere"
                            },
                            stepFrames, howOf(step)
                        )
                        when {
                            diff.ok -> unchangedTaps = 0
                            diff.changed == 0 -> {
                                unchangedTaps++
                                if (unchangedTaps >= unchangedTapsToAbort) {
                                    abort(StopWhy.SCREEN_STILL)
                                    return
                                }
                            }
                            // It changed, but not in one place: a screen transition is a change,
                            // and stopping there would end a run on a page that did move.
                            else -> unchangedTaps = 0
                        }
                        if (after !== screen) after.recycle()
                    }
                    if (!TapGate.allow(nowMs, repeatStep = step.repeat)) {
                        status = "${event.name} • ${step.id} (مستني)"
                        return
                    }
                    if (tap(x, y)) {
                        presses++
                        lastTapAt = nowMs
                        rememberTouch(screen)
                        actionTimes.addLast(nowMs)
                        log("دوس ${step.id} (${match.score.toString().take(4)})")
                        if (!step.repeat) advanceStep()
                    } else {
                        // A gold-ticket refusal is not this event failing: it stops the run and
                        // says so, and the row is not counted towards being benched.
                        if (TapGate.refusedForTicket()) {
                            abort(StopWhy.TICKETS)
                        } else {
                            abort(StopWhy.TAP_REFUSED)
                        }
                    }
                }
            }
            return
        }

        if (nowMs - stepStartedAt >= step.timeoutMs) {
            // One scan at the timeout, never per frame, and it runs whatever the fallback is: the
            // line written below cannot calibrate the case it exists for - a step that has started
            // failing - without a score. The threshold is zero because the question is what the best
            // placement scored, not whether it was good enough.
            var probeFailed = false
            val near = try {
                find(TemplateMatcher.Screen(screen), reference, mask, 0.0)
            } catch (e: Throwable) {
                // A probe that throws measured nothing. Recording it as "timeout" would count as a
                // miss in AttemptHistory and push a good step's threshold up, or bench it, on
                // evidence that was never taken - so it says so instead.
                probeFailed = true
                log("the timeout probe could not run: ${e.javaClass.simpleName}: ${e.message}")
                null
            }
            // The frame goes out with the placement that was on it, for whoever keeps failed frames.
            // Handed over, never acted on here: a picture the app cut is a proposal until he taps.
            if (near != null && onFailedStep != null) {
                val scale = if (screenScale > 0f) screenScale else 1f
                onFailedStep.invoke(
                    event.id, step.id, screen, near, step.threshold,
                    step.pressX / scale, step.pressY / scale
                )
            }
            // A step that cannot be matched with confidence ends the run and says which one it was.
            // Skipping or retrying for ever would mean acting on a screen nobody verified.
            when (step.fallback) {
                StepFallback.RETRY -> {
                    onAttempt?.invoke(
                        event.id, step.id, stepRetries + 1, near, step.threshold,
                        nowMs - stepStartedAt, if (probeFailed) "unmeasured" else "timeout",
                        stepFrames, howOf(step)
                    )
                    stepRetries++
                    if (stepRetries > MAX_STEP_RETRIES) {
                        abort(StopWhy.STEP_NOT_MATCHED)
                        return
                    }
                    // A retry starts the step again, so the frame count starts with it: the two
                    // numbers on one ledger line have to measure the same window.
                    stepStartedAt = nowMs
                    stepFrames = 0
                    // The best score the probe found, on the line that says the step was not
                    // found: "nothing matched" and "the closest thing scored 0.71 against a 0.86
                    // threshold" are different reports, and only one of them tells him whether the
                    // art moved a little or the screen is somewhere else entirely. The number was
                    // already computed for the probe; it just was not written down.
                    val best = near?.score?.toString()?.take(4) ?: "—"
                    log("مش لاقي ${step.id} (أحسن $best) — محاولة ${stepRetries + 1}")
                    // And on the page, not only in the file. A stop that is only in log.txt is the
                    // defect that was fixed on the page hours ago; this is the same door, and the
                    // number is what tells him whether the art moved a little or the screen is
                    // somewhere else entirely.
                    status = "${event.name} • ${step.id} (مش لاقي · أحسن $best)"
                }
                StepFallback.SKIP, StepFallback.STOP -> {
                    abort(StopWhy.STEP_TIMEOUT)
                    return
                }
            }
        }
        status = "${event.name} • ${step.id}"
    }
}
