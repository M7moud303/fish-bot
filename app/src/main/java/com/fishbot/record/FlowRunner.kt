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
    /**
     * One attempt, as it happened. [colour] is the separation the ambiguity gate accepted a hit on, or
     * -1 when the gate did not decide it - its own field rather than a suffix on [outcome], because a
     * suffix does not survive a change of wording and this number is read, not parsed.
     */
    private val onAttempt: ((eventId: String, stepId: String, attempt: Int, match: Match?, threshold: Double, waitedMs: Long, outcome: String, frames: Int, how: String, colour: Double) -> Unit)? = null,
    /**
     * Told the frame a step failed on, with the best placement that was on it: where the control
     * probably is, what it scored, and the frame itself. It is handed over rather than kept because
     * what happens next is a file on disk and a proposal for him - never something this runner reads
     * back. Nothing in a run may act on a picture nobody has seen.
     */
    private val onFailedStep: ((eventId: String, stepId: String, screen: Bitmap, near: Match, threshold: Double, pressX: Float, pressY: Float) -> Unit)? = null,
    /**
     * The outline found the step where its fills could not: a reskin, and a question for him.
     *
     * Called instead of a press, with the frame the shape was found on and where it was found, so the
     * page can offer «الصورة دي شكلها اتغيرت. أحدّثها من الشاشة؟» and, if he says yes, replace the
     * step's picture with the crop from that frame. Null in every caller that does not offer it.
     */
    private val onPictureChanged: ((eventId: String, stepId: String, screen: Bitmap, shape: Match) -> Unit)? = null,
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
     * Where the step being looked for was taught, as a fraction of the frame, for the matcher's prior.
     *
     * Constructor parameters rather than fields for one reason: the default search below reads them,
     * and a default argument cannot read a member of an object that does not exist yet. Declared here,
     * they are parameters like any other and the default can see them.
     */
    private var priorFx: Float = 0f,
    private var priorFy: Float = 0f,
    /**
     * Where the step's picture was found when he taught it, set on every look.
     *
     * The prior above is a cost saving and only runs on a schedule; this one is not. It is what
     * decides which control is his when the screen turns out to hold two that look the same, so it
     * has to be there on the frame that finds the ambiguity, not one frame in five.
     */
    private var anchorFx: Float = 0f,
    private var anchorFy: Float = 0f,
    /**
     * The size the picture really is, for the matcher, or 0 when the step does not carry one. Same
     * reason as the two above for living in the constructor.
     */
    private var expectedScaleForLook: Float = 0f,
    /**
     * Whether this frame is worth trying every size at, or only the two that find a working step.
     *
     * Set per look from [SearchBudget] and read by the default search below. It is a field for the
     * same reason the two above are: the search is a default argument and cannot read a member of an
     * object that does not exist yet. A test that injects its own find never reads it.
     */
    private var fullSearchForLook: Boolean = true,
    /**
     * Where a template was found; injectable so tests can drive the tap branch for certain. The
     * mask is the step's own, and is what keeps a count or a timer from failing the step. The
     * default is the chain, which lives in the body so it can read the label and record the route.
     */
    private val find: (TemplateMatcher.Screen, Bitmap, Bitmap?, Double) -> Match? = { screen, template, mask, threshold ->
        // The search itself lives in RunnerSearch so that the exact call a run makes - the colour
        // floor, the anchor the ambiguity gate decides with, the step's expected size - can be
        // driven by a test. Inlined here it could only be covered by building a runner, so nothing
        // caught the runner ceasing to ask for the gate.
        RunnerSearch.find(
            screen = screen,
            template = template,
            mask = mask,
            threshold = threshold,
            priorFx = priorFx,
            priorFy = priorFy,
            expectedScale = expectedScaleForLook,
            // Not a schedule: this is the position the ambiguity gate reads when two controls look
            // the same, so it is passed on every look and used only when there are two.
            anchorFx = anchorFx,
            anchorFy = anchorFy,
            // The guessed sizes are the expensive half of the search. The step's own size and the
            // size the app knows are tried on every look, so this can only find a step later, never
            // press the wrong one.
            fullSearch = fullSearchForLook
        )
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

    private enum class Phase { DISCOVER, PLAY, RESCAN, SUSPENDED }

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

    /**
     * What the sweep in progress has already learned about each event, and whether one is in progress.
     *
     * Looking for one event's picture is a full walk of the frame - 10,899 placements and 8.5M samples,
     * 9.5ms on my box, several times that on a phone - so a sweep of eight events on one frame was
     * about 76ms of the thread that feeds frames, and it grew with every event he taught. The looks are
     * spread over frames instead; the answers are kept here so a frame does not pay for the same look
     * twice, and the cache belongs to one sweep and is dropped with it.
     */
    private val sweepSeen = HashMap<String, Boolean>()
    private var sweeping = false

    /** How many events one frame of a sweep may look for, and how long it may spend doing it. */
    private val sweepPerFrame = 2
    private val sweepGuardMs = 60L

    /** The capture bitmap is smaller than the screen, so taps are scaled back to real pixels. */
    var screenScale: Float = 1f

    /**
     * Whether the run is waiting for the step it is on, and for how long.
     *
     * The one thing this class knows that nothing upstream of it does: a picture that is not on the
     * screen yet. Read-only from outside - the runner is the only thing that can say a wait began or
     * ended - so a capture path can consult it without being able to lie with it.
     */
    val stepWait = StepWait()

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

    /** When the run started waiting for the world, or 0 while it is not waiting. */
    private var suspendStartedAt = 0L

    /** The phase the run was in before it started waiting, so it resumes into the same one. */
    private var phaseBeforeSuspend = Phase.DISCOVER

    /** When the last frame arrived. A long gap is the world being away, not a slow frame. */
    private var lastFrameMs = 0L

    /** Consecutive frames that were one flat colour: one is a hiccup, two is the screen being off. */
    private var flatFrames = 0

    private val maxRunMs = 10 * 60_000L

    /**
     * A gap between frames longer than this is the world being away, not a slow frame.
     *
     * The capture runs at a few frames a second, so a second and a half is several missed frames: a
     * call, a pause on the bubble, a rotation. The time it covered is not the step's time.
     */
    private val frameGapMs = 1_500L

    /** How long the run waits for the game to come back before it gives up on it. */
    private val suspendLimitMs = 180_000L

    /** Below this brightness range across the sample, a frame is one flat colour and nothing else. */
    private val blankRange = 12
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

    /**
     * This step's record: what the row already holds, or what has been folded in since the look.
     *
     * Read once per step per run, so a look costs a map read and never a file read.
     */
    private fun recordFor(event: FlowEvent, step: FlowStep): StepRecord? {
        stepRecords[step.id]?.let { return it }
        val key = "${event.id}/${step.id}"
        if (key in recordSeeded) return null
        recordSeeded.add(key)
        val read = try {
            val (rowId, kind) = rowAndKind(event.id) ?: return null
            EventRows.stepRecord(context, rowId, kind, step.id)
        } catch (e: Throwable) {
            // A record that cannot be read is no record: the step runs at its configured threshold.
            null
        }
        if (read != null) stepRecords[step.id] = read
        return read
    }

    /**
     * Writes this step's record back, once per visit.
     *
     * One call per visit and not per frame: the row's file is the app's own state, and a write on every
     * frame of a wait would be a write per 200ms for a step that has not changed.
     */
    private fun saveRecord(event: FlowEvent, step: FlowStep) {
        // Once per visit, whoever gets here first: advanceStep and the paths that end an event without
        // it both want to write, and a step recorded twice for one visit would learn twice from one
        // round.
        if (visitWritten) return
        if (stepRecords[step.id] == null && !visitHit) return
        val (rowId, kind) = rowAndKind(event.id) ?: return
        // The store wants this visit, not the lifetime: the best score this visit got, whether it hit,
        // and whether it hit on the first look. The lifetime is what comes back out of the file.
        runCatching {
            EventRows.recordStepAttempt(
                context, rowId, kind, step.id,
                score = visitBest,
                hit = visitHit,
                firstTry = visitFirstTry
            )
        }
        visitWritten = true
    }

    /** A new visit to a step starts with nothing scored and nothing found. */
    private fun resetVisit() {
        visitBest = -1.0
        visitHit = false
        visitFirstTry = false
        visitWritten = false
    }

    /**
     * The row an event id belongs to, and which side of it: the same two pieces the score notes use,
     * because an event id is `rowpath:<row>` / `rowplay:<row>` for a taught row and `path-<mode>` /
     * `play-<mode>` for a mode.
     */
    private fun rowAndKind(eventId: String): Pair<String, String>? = when {
        eventId.startsWith("rowpath:") -> eventId.removePrefix("rowpath:") to ModeCatalogue.KIND_PATH
        eventId.startsWith("rowplay:") -> eventId.removePrefix("rowplay:") to ModeCatalogue.KIND_PLAY
        eventId.startsWith("path-") -> eventId.removePrefix("path-") to ModeCatalogue.KIND_PATH
        eventId.startsWith("play-") -> eventId.removePrefix("play-") to ModeCatalogue.KIND_PLAY
        else -> null
    }

    /** True while the run is waiting for the world instead of playing the event. */
    val isSuspended: Boolean get() = phase == Phase.SUSPENDED

    /**
     * Whether this frame is a picture of the game, now.
     *
     * A call, a pause on the bubble, a rotation or a blank capture is not the event failing. Without
     * this gate every one of them was charged to the step: 4x12s of retries, STEP_NOT_MATCHED - which
     * blames the event - and three of those bench a row that was working and needs a fresh teach.
     *
     * Three questions, and each is skipped when the app cannot answer it:
     *
     *  - did this frame arrive late? A second and a half between frames is the capture having been
     *    away, and the time it covered belongs to nobody;
     *  - is the game the app in front? Only when a game is known and something is known to be in
     *    front: with neither, a run is allowed to start rather than suspended for ever;
     *  - is the frame one flat colour? A black frame is the screen off or a capture that came back
     *    empty, and no step can be on it. This one is only judged when the app knows what is in
     *    front, because a flat frame with no foreground information at all is just a frame the app
     *    cannot judge.
     */
    private fun worldReady(screen: Bitmap, gapMs: Long): Boolean {
        if (gapMs > frameGapMs) return false
        val game = runCatching { AutoRecord.gamePackage(context) }.getOrDefault("")
        val front = com.fishbot.capture.ForegroundApp.current
        if (game.isNotEmpty() && front.isNotEmpty() && front != game) return false
        // One flat frame is a capture that came back empty and the next one is usually fine; a flat
        // screen that stays flat is the screen being off. Two in a row is what makes the difference,
        // and one is deliberately not enough: a single blank frame must never stop a run.
        if (front.isNotEmpty() && flat(screen)) {
            flatFrames++
            if (flatFrames >= 2) return false
        } else {
            flatFrames = 0
        }
        return true
    }

    /**
     * True when the frame is one flat colour, read on the same 180-pixel sample the tap check uses.
     *
     * A game screen is never flat: the sky, the water and the buttons span a wide brightness range
     * between them. A range this small is a screen that is off, an all-white splash, or a capture
     * that came back empty.
     */
    private fun flat(screen: Bitmap): Boolean {
        val sample = try {
            ScreenDiff.sampleFrame(screen)
        } catch (e: Throwable) {
            // A sample that cannot be read is not evidence of a blank screen.
            return false
        }
        if (sample.isEmpty()) return true
        var min = Int.MAX_VALUE
        var max = Int.MIN_VALUE
        for (p in sample) {
            val l = (((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 151 + (p and 0xFF) * 28) shr 8
            if (l < min) min = l
            if (l > max) max = l
        }
        return max - min < blankRange
    }

    /**
     * Stops playing without stopping the run, and keeps every clock where it is.
     *
     * The step's start time, its retries, the dead-tap count and the tap budget are all left alone:
     * the run is not failing, it is waiting, and the waiting is not charged to the step. Past
     * [suspendLimitMs] the game is gone rather than busy, and the run stops saying so.
     */
    private fun enterSuspend(nowMs: Long) {
        if (phase != Phase.SUSPENDED) {
            phaseBeforeSuspend = phase
            phase = Phase.SUSPENDED
            // A sweep is about one screen. The game going away ends it, so a look taken before the
            // suspension is never carried into the screen that comes back.
            sweepSeen.clear()
            sweeping = false
            suspendStartedAt = nowMs
            status = "مستني اللعبة ترجع"
            log("مستني اللعبة ترجع")
            return
        }
        if (nowMs - suspendStartedAt >= suspendLimitMs) {
            abort(StopWhy.WORLD_GONE)
        }
    }

    /** The first frame that is the game again: the step starts its clock over, from here. */
    private fun resume(nowMs: Long) {
        phase = phaseBeforeSuspend
        suspendStartedAt = 0L
        stepStartedAt = nowMs
        stepFrames = 0
        status = current?.let { "${it.name} • رجعنا" } ?: ""
        log("رجعت اللعبة — الخطوة من أولها")
    }

    /** How many presses this run actually made. A run with none never counts as a success. */
    private var presses = 0

    /**
     * What the app has watched each step do, keyed by step id: the store's own per-step record, so the
     * threshold learns across runs instead of starting from nothing every time.
     *
     * Seeded from the row's record the first time a step is looked at, folded in memory while the step
     * is played, and written back once per visit rather than per frame.
     */
    private val stepRecords = HashMap<String, StepRecord>()

    /** Steps whose record has been read from the row already, so a look does not read a file. */
    private val recordSeeded = HashSet<String>()

    /** How many times each step has failed, across runs of this process: ten is a defect, not data. */
    private val stepFails = HashMap<String, Int>()

    /**
     * Steps whose recorded size has already found them, in this process.
     *
     * A step whose picture was cut at a known size is found at that size; once it has been, the five
     * guesses for another phone's size are dead weight on every look, and they were most of what a
     * search cost. Only a hit at the recorded size puts a step in here - a hit from a guess does not,
     * because that is exactly the case where the recorded size is wrong and the guesses are what is
     * working.
     */
    private val sizeFound = HashSet<String>()

    /**
     * How many looks a step with a recorded size has missed, in this process.
     *
     * A recorded size that stops finding its step is a fact worth a number: the step falls to the
     * repair path either way, but a picture that keeps missing must be visible as one that keeps
     * missing, not as a step that quietly stops being mentioned.
     */
    private val sizeMisses = HashMap<String, Int>()

    /** How many looks [stepId] has missed with a recorded size, for a page or a ledger to read. */
    fun sizeMissesOf(stepId: String): Int = sizeMisses[stepId] ?: 0

    /** The best score this visit to the current step got, -1.0 when it was never scored. */
    private var visitBest = -1.0

    /** Whether this visit found the picture at all, and whether it found it on the first look. */
    private var visitHit = false
    private var visitFirstTry = false

    /** True once this visit has been written, so a step cannot be recorded twice for one round. */
    private var visitWritten = false

    /** How many events in a row have failed a step. Reset by every event that finishes. */
    private var eventFailures = 0

    /** Two events failing in a row is the screen, not the events: the run stops there. */
    private val MAX_EVENT_FAILURES = 2

    /**
     * How long the app waits before offering the same event to a fresh run again.
     *
     * This is the app's own pacing and nothing else. It used to be a per-day boolean on the event
     * that made the first look of an evening run skip everything the app had already played, which
     * is a claim about the game's counter the app cannot make: the game renews attempts and gives
     * more than one. A cooldown says only what this bot did, and it still stops a restart walking
     * straight back into the event it just finished.
     */
    private val COOLDOWN_MS = 30 * 60_000L

    /** How many misses with a recorded size before the log says so out loud. */
    private val SIZE_MISSES_BEFORE_SAID = 3

    /**
     * Steps this run walked past because their picture was not there.
     *
     * Read by [finishEvent]: a run that skipped is not a clean run and must not be reported as one,
     * and it is not a failure either - nothing was wrong with the row. Exposed read-only so a test
     * can see the decision instead of inferring it from a log line.
     */
    var skippedSteps: Int = 0
        private set

    private fun step(): FlowStep? = current?.steps?.getOrNull(stepIndex)

    /**
     * The queue's members: what the run may consider at all. Whether an event is on the screen, and
     * whether the app played it minutes ago, are questions the queue asks as it looks, not here.
     */
    private fun buildQueue(): EventQueue = EventQueue(
        flow.events.map { event ->
            QueueMember(
                id = event.id,
                name = event.name,
                entry = event.entry,
                broken = event.broken,
                benched = EventStore.isBenched(context, event.id),
                lastRunAt = state.playedAt(event.id)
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
        stepWait.end()
        // The note is written here, once, and the stop is a separate call: an event that fails and a
        // run that stops must never both count the same failure.
        if (blamesTheEvent) {
            current?.let { event ->
                EventStore.noteFailure(context, event.id, reason, stepIndex + 1, event.steps.size)
            }
        }
        stopNow(reason)
    }

    /** The stop itself: the gate closes, the status says why, and the caller's stop runs. */
    private fun stopNow(reason: String) {
        if (aborted) return
        // Nothing is being waited for once the run is over.
        stepWait.end()
        aborted = true
        isAborted = true
        TapGate.close(reason)
        current?.let { event ->
            log("وقف آمن: $reason — ${event.name} اتحول لـ«محل نظر»")
        } ?: log("وقف آمن: $reason")
        status = "وقفت: $reason"
        stopFn?.invoke()
    }

    /**
     * One event's step did not appear, and there may be other events behind it.
     *
     * The retry unit used to be the whole run: one unexpected screen at step 3 of the first event
     * aborted, TapGate closed, and CaptureService's stop lambda is stopSelf() - so the other events he
     * queued were thrown away with it. The queue can hold every event whose entry picture is on
     * screen and [nextEvent] already resets the per-event watchdogs, so the run carries on.
     *
     * A run of one event is the event: by hand, by name, or with nothing behind it, the failure is the
     * run's exactly as before. And [MAX_EVENT_FAILURES] failures in a row stops the run, because a
     * screen that is not what any event expects is not something to keep pressing through.
     */
    private fun failEvent(why: StopWhy) {
        val event = current
        if (event == null || directEvent != null || onlyEventId != null || stopWhenQueueEmpty) {
            abort(why)
            return
        }
        eventFailures++
        // The visit that failed is written too: a step that only ever misses must still be counted, and
        // the record is what stops its bar being lowered later.
        step()?.let { failing -> saveRecord(event, failing) }
        resetVisit()
        EventStore.noteFailure(context, event.id, why.line(), stepIndex + 1, event.steps.size)
        log("فشل ${event.name}: ${why.line()} — بكمل على غيره")
        if (eventFailures >= MAX_EVENT_FAILURES) {
            stopNow(why.line())
            return
        }
        current = null
        // Reset with the event: finishEvent credits a run as a success on presses > 0, so a carried
        // count would credit the next event for presses the failed one made.
        presses = 0
        // The screen just proved it is not what the scan expected, so the next look starts from
        // nothing rather than from a queue built for a screen that is gone.
        pending.clear()
        phase = Phase.DISCOVER
        lastScanAt = 0L
        status = "بكمل بعد ${event.name}"
    }

    /**
     * One look at the screen: the queue says which of the events it holds are actually there, and
     * the run takes them in the order it gave. Nothing else decides what plays.
     */
    private fun discover(screen: Bitmap, now: Long) {
        // A sweep can span frames. Looking for one event's picture is a full walk of the frame, so
        // sweeping every event on one frame was a stall that grew with every event he taught - on the
        // thread that feeds frames, which is why the reader drops looks and the fps counter collapses
        // exactly while the bot is looking for work. A frame looks at a few events and answers the rest
        // from what the sweep already learned; only the frame that finishes the sweep decides.
        if (!sweeping) {
            sweepSeen.clear()
            sweeping = true
        }
        // One screen object for the whole sweep: every event's entry picture is looked for on the
        // same frame it was read from, and this is what makes that one read of the frame per event
        // instead of one per look.
        val look = TemplateMatcher.Screen(screen)
        val beganAt = System.nanoTime()
        var looked = 0
        val scan = eventQueue.scan(
            present = { member ->
                val known = sweepSeen[member.id]
                when {
                    // Already answered in this sweep: no second walk of the same frame.
                    known != null -> known
                    // Out of budget for this frame: the sweep carries on next frame, and this member
                    // is left unanswered rather than called missing.
                    looked >= sweepPerFrame ||
                        (System.nanoTime() - beganAt) / 1_000_000L >= sweepGuardMs -> null
                    else -> {
                        looked++
                        val there = onScreen(look, member)
                        // A refusal for two twins is not an answer: the member stays unanswered so
                        // the sweep asks again next frame instead of caching a "no" it cannot know.
                        if (there != null) sweepSeen[member.id] = there
                        there
                    }
                }
            },
            // The app's own pacing, never the game's counter: an event the screen shows is offered,
            // and the only thing that can hold one back is that this bot walked into it a few
            // minutes ago. A named event is his pick, and the queue never holds that back.
            // Wall clock, not the frame clock: the stamp it is compared against is the app's own
            // record of when it last played an event, and that has to survive a restart, so it is
            // written with System.currentTimeMillis(). Handed the frame clock here, the difference
            // came out as minus a year and a half, which read as "played a moment ago" for ever.
            now = System.currentTimeMillis(),
            skipIfPlayedWithin = COOLDOWN_MS,
            // A run that failed is not held back at all. The cooldown exists so the bot does not walk
            // straight back into something it has just done well; an event that failed did not do
            // well, and making it wait half an hour is how a broken step got to look like an event
            // that was never offered. The queue does not know any of this - the answer comes from the
            // record of how the last run of that event went.
            holdFor = { member ->
                if (EventStore.consecutiveFailures(context, member.id) > 0) 0L else COOLDOWN_MS
            }
        )
        if (!scan.complete) {
            // Not a decision. Said on the page so a sweep that is taking a while reads as work, not
            // as a run that has stopped: nothing here is logged, because a line per frame would bury
            // the log the rest of the app writes.
            status = "بدور على الأحداث (${sweepSeen.size}/${eventQueue.size})"
            return
        }
        // The sweep is finished: this is the one frame that decides, exactly as it always did.
        sweeping = false
        // The rescan timer is anchored to the frame the sweep finished on, not the one it started on:
        // a sweep that took four frames would otherwise have its next one due one frame earlier.
        lastScanAt = now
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
        if (scan.cooling.isNotEmpty()) {
            log(
                "لسه متلعب من قريب: ${scan.cooling.joinToString(", ")} — " +
                    "هستنى ${COOLDOWN_MS / 60_000} دقيقة قبل ما أرجعلهم"
            )
        }
        if (scan.missing.isNotEmpty()) log("مش موجود النهارده: ${scan.missing.joinToString(", ")}")
        if (scan.nothingToTake) {
            phase = Phase.RESCAN
            // Said as what it is. The screen can hold nothing of his, or the only thing on it can be
            // an event this bot played minutes ago: the old line called both an empty screen.
            status = if (scan.missing.isEmpty() && scan.cooling.isNotEmpty()) {
                "لسه متلعب من قريب — هستنى"
            } else {
                "مفيش أحداث ظاهرة — بستنى"
            }
            log("مفيش حاجة ألعبها دلوقتي — هعمل سكان تاني بعد ${idleRescanMs / 1000} ثانية")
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

    /**
     * Is this event's own picture on the screen right now?
     *
     * Null is "cannot tell": the screen holds two of the same picture and the gate refused to decide
     * which is his. That is not the same answer as "not here" - a sweep that read it as absent would
     * drop the event for the whole sweep, and one that read it as present would offer an event it
     * cannot see. The sweep leaves the member unanswered and asks again on the next frame.
     */
    private fun onScreen(screen: TemplateMatcher.Screen, member: QueueMember): Boolean? {
        val entry = member.entry ?: return false
        val reference = template(entry)
        if (reference == null) {
            log("صورة الحدث مش موجودة: $entry")
            return false
        }
        val found = find(screen, reference, null, MatchThreshold.STEP)
        if (found == null && RunnerSearch.refusedAsAmbiguous()) return null
        return found != null
    }

    private fun nextEvent() {
        // A different event is a different wait: carrying the old one over would say the next event's
        // first step had already been missing for however long the last one took.
        stepWait.end()
        val member = pending.poll()
        if (member != null) {
            eventQueue.played(member)
            // The app's own record of what it walked into, kept across runs so a restart a minute
            // later waits out the cooldown instead of replaying the same event. It is not a claim
            // about the game's attempts, and nothing reads it as one.
            state.notePlayed(member.id, System.currentTimeMillis())
        }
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
        // Per event, like the other watchdogs: a step skipped in one event must not make the next
        // event's run read as a run that walked past something.
        skippedSteps = 0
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
            // The frame clock, which is what the rescan timer measures against: onFrame is handed
            // SystemClock.elapsedRealtime(). This used to stamp the wall clock here, so the
            // comparison at the rescan was always negative and the sweep never came back.
            lastScanAt = lastFrameMs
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
        stepWait.end()
        // The event got through: whatever failed before it, the run is not on a failing screen.
        eventFailures = 0
        // The step that ended the event is the one path that never passes through advanceStep - the
        // FINISHED action, and the last step of a direct run - so without this the final step of every
        // good run is the one step that learns nothing. The guard inside saveRecord makes it a no-op
        // when advanceStep already wrote this visit.
        step()?.let { ending -> saveRecord(event, ending) }
        resetVisit()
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
        } else if (skippedSteps > 0) {
            // A run that walked past steps did not play everything he taught, so it is not called
            // clean. It is not a failure either - nothing was wrong with the row - so no streak is
            // touched and no review reason is written.
            state.mark(event.id, FlowState.DONE)
            // Played, and counted as one: the event got through the run, which is the only thing this
            // number claims. It is the app's own record of what it did - not the game's counter, which
            // renews and gives more than one - and the day it lands in is the day of the run, because
            // PlayBudget keys it by day.
            PlayBudget.addEvent(context)
            log("خلص ${event.name} — بس عدّى $skippedSteps خطوة")
            status = "خلص — عدّى $skippedSteps خطوة"
        } else {
            state.mark(event.id, FlowState.DONE)
            EventStore.noteSuccess(context, event.id)
            // One more event played today, for the account that is active now. Counted here, where
            // the event actually got through, and not on the frames that keep a run going: a farm
            // that repeats the same event five times played five, and a monitor run that touched
            // nothing played none.
            PlayBudget.addEvent(context)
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
        stepWait.end()
        val event = current ?: return
        // The step is being left, so this is where its visit is written: one call, not one per frame.
        step()?.let { leaving -> saveRecord(event, leaving) }
        resetVisit()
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
        // How long the world was away between the last frame and this one. Measured at arrival, before
        // any decision, so a wait inside one phase is not read as a late frame later.
        val gapMs = if (lastFrameMs == 0L) 0L else nowMs - lastFrameMs
        lastFrameMs = nowMs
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
        // Is this frame a picture of the game, now? If it is not, the run waits instead of charging
        // the time to the step. Before the cover is taken, so an event's row is never given a
        // picture of a call screen as its own.
        if (!worldReady(screen, gapMs)) {
            enterSuspend(nowMs)
            return
        }
        if (phase == Phase.SUSPENDED) resume(nowMs)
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
                    phase = Phase.DISCOVER
                } else {
                    return
                }
                return
            }
            Phase.PLAY -> Unit
            // Never reached: the frame that is the game again resumes into the phase it came from
            // above. Written out so the compiler and the next reader both see every phase named.
            Phase.SUSPENDED -> return
        }

        val event = current ?: run { phase = Phase.DISCOVER; return }
        // Before the step that follows a tapped row: that row must be gone, or it never got selected.
        if (awaitingSelection) {
            // Read straight after the look that produced it: the matcher's refusal is one fact about
            // the last search, so asking it later would answer about some other look on this frame.
            var refusedToTell = false
            val stillThere = event.confirmGoneAfter?.let { index ->
                event.steps.getOrNull(index)?.image?.let { path ->
                    template(path)?.let { reference ->
                        val look = find(TemplateMatcher.Screen(screen), reference, null, MatchThreshold.STEP)
                        refusedToTell = look == null && RunnerSearch.refusedAsAmbiguous()
                        look != null
                    }
                }
            }
            if (stillThere == true) {
                abort(StopWhy.WRONG_SELECTION)
                return
            }
            // Two twins and the gate refused to say which is his: "cannot tell" is not "gone". The
            // check stays armed and is asked again next frame, until the step's own clock runs out -
            // a run that stops here would be the app blaming a selection it never saw.
            if (refusedToTell) return
            awaitingSelection = false
        }
        // A popup is not a step. Before matching, one small clickable close or skip node is
        // dismissed, the touch and the time are remembered, and the step clock restarts so the
        // dismissal cannot be read as a step that timed out. Never in DISCOVER, awaitingStageEnd or
        // awaitingSelection - those are the states where a tap means something else, and this
        // returns before them above.
        if (treeUsable()) {
            val nodes = com.fishbot.capture.TreeSnapshot.nodes
            // The gate presses things he never taught, and it cannot tell a reward from a challenge:
            // both are a small «تم» in the same corner. So the dialog's own words are read before
            // anything is pressed. A screen that asks him to prove himself is neither dismissed nor
            // acknowledged - the run stops and says what it saw, because a bot that taps through an
            // account challenge and carries on farming is the one behaviour that reads as contempt.
            // Deliberately outside the dismissal budget below: a challenge that arrives as the
            // twenty-first dialog is the one that matters most, and this check presses nothing, so
            // there is nothing to ration. Money is the next check down and keeps its own sentence.
            val notice = PopupGate.notice(nodes)
            if (notice != null) {
                log("اللعبة طلبت حاجة: $notice")
                abort(StopWhy.NOTICE)
                return
            }
            if (PopupGate.canDismiss()) {
                // A sheet that asks for money is not a popup to dismiss. «تم» on it is the confirm, and
                // a run that pressed it bought the next entry with his gems. The gate refuses such a
                // screen too; this is where the refusal becomes a stop with a reason he can act on,
                // instead of a run that waits for a step that will never come.
                if (PopupGate.purchaseOffered(nodes)) {
                    abort(StopWhy.PURCHASE_OFFER)
                    return
                }
                // Node bounds are screen pixels and the frame is the screen divided by screenScale, so
                // the gate is given the screen: with the frame's own size the "quarter of the screen"
                // cap came out at an eighth, and a wide «لاحقا» was never dismissed.
                val popup = PopupGate.find(
                    nodes,
                    (lastScreenWidth * screenScale).toInt(),
                    (lastScreenHeight * screenScale).toInt()
                )
                // A confirm word that was on screen beside other clickables: the gate refused it on
                // purpose, and the log says so rather than letting a stopped run look like a mystery.
                if (popup == null && PopupGate.blockedConfirm.isNotEmpty()) {
                    log("شفت «${PopupGate.blockedConfirm}» ومعاها زراير تانية — مش هدوس عليها")
                }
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
            // The pause he left before pressing this step is waited out before the step's own clock
            // starts, and a miss inside it is not a miss against the step: the screen was still
            // loading, and nothing about it has been learned yet. The matcher keeps looking while
            // the pause passes, so a picture that is already there is pressed at once.
            stepStartedAt = StepClock.startsAt(nowMs, lastTapAt, step.waitedMs)
            stepFrames = 0
        }

        val image = step.image
        if (image == null) {
            if (StepClock.expired(nowMs, stepStartedAt, step.timeoutMs)) advanceStep()
            status = "${event.name} • ${step.id}"
            return
        }

        val reference = template(image)
        if (reference == null) {
            log("صورة الخطوة مش موجودة: $image")
            failEvent(StopWhy.STEP_IMAGE_GONE)
            return
        }
        val mask = step.mask?.let { template(it) }
        // The chain's text route needs the words on the control, which the step carries from teach
        // time. A step taught where the tree had nothing carries "" and the route is skipped.
        labelForLook = step.label
        // How many frames this step has been looked at: the ledger's «بكم فريم», which is the
        // difference between a step that missed once and one that missed for two seconds.
        stepFrames++
        // The prior is the first look of a step and every fifth look after it: the looks in between
        // search the whole screen, so a layout that really moved still gets today's search, and a
        // step that is waiting costs about a fifth of what it did.
        // The prior is passed on every look, not on one look in five. It used to be throttled on the
        // reasoning that the looks in between must search the whole screen so a layout that really
        // moved still gets today's search - but that is already how findTolerant works: the cheap look
        // near the prior runs first and the full search runs on the same frame when it misses. So the
        // throttle never protected recall; it only made four frames in five pay for a full walk of a
        // screen where the step had not moved. Measured on the runner's own call: a step that is where
        // it was taught costs 664 placements with the prior and 12,632 without, and a frame where the
        // step is absent costs the same full walk it always did plus those 664.
        val priorOn = step.matchX > 0f && step.matchY > 0f
        // The same shape for the size guesses: the first look of a step, every fourth after it, and
        // every look once half the step's time is gone. The count is the step's own and it resets
        // when the step changes or a press is made, so a cheap frame never outlives the step it was
        // decided on.
        // A step whose recorded size has found it in this process is not guessed at again; every
        // other step keeps the ordinary budget, so a wrong recorded size still gets the guesses and
        // still does not pay for seven sizes on every frame while it waits.
        fullSearchForLook = SizeChoice.fullSearch(
            step.id in sizeFound, stepFrames, StepClock.elapsed(nowMs, stepStartedAt), step.timeoutMs
        )
        priorFx = if (priorOn) step.matchX else 0f
        priorFy = if (priorOn) step.matchY else 0f
        anchorFx = step.matchX
        anchorFy = step.matchY
        // The size the picture really is, when the step knows the frame it was cut from. Guessing it
        // from the matcher's list of six is how a phone change broke a step that was taught on
        // another resolution and got the event blamed for it.
        expectedScaleForLook =
            if (step.frameWidth > 0) screen.width.toFloat() / step.frameWidth else 0f
        // What this step is judged at: its own configured threshold, or the one its history supports
        // when that is lower. The entry step is never lowered - the entry picture is how the whole row
        // is recognised, and a weaker match there queues the wrong event.
        val threshold =
            if (stepIndex == 0) step.threshold
            else AdaptiveThreshold.effective(step.threshold, recordFor(event, step))
        val recordedScale = expectedScaleForLook
        val match = look(TemplateMatcher.Screen(screen), reference, mask, threshold)
        // A frame with the step on it ends the wait; a frame without it starts one, and a wait that
        // is already running keeps its first timestamp so the length means something.
        if (match == null) stepWait.begin(nowMs) else stepWait.end()
        // Whether the recorded size itself found it, or something else did. A hit from a guess is
        // not evidence that the recorded size works - it is evidence that it does not.
        if (match != null && SizeChoice.foundAtRecorded(recordedScale, match.templateScale)) {
            sizeFound.add(step.id)
            sizeMisses.remove(step.id)
        } else if (match == null && recordedScale > 0f) {
            val misses = (sizeMisses[step.id] ?: 0) + 1
            sizeMisses[step.id] = misses
            // Said once, at the point where it stops looking like a slow frame and starts looking
            // like a picture that is not there any more.
            if (misses == SIZE_MISSES_BEFORE_SAID) {
                log("${step.id}: المقاس المسجّل مش لاقيها ($misses مرات) — بجرّب المقاسات التانية")
            }
        }
        // Cleared straight away: the timeout probe below asks what the best placement on the whole
        // screen scored, and a prior or a size left set would answer about one look.
        priorFx = 0f
        priorFy = 0f
        anchorFx = 0f
        anchorFy = 0f
        expectedScaleForLook = 0f
        if (match != null) {
            // Watched before anything acts on it: the hit is the evidence the step's own threshold is
            // argued from, and the first look of a step is the one that says how reliable it is.
            stepRecords[step.id] = AdaptiveThreshold.fold(
                recordFor(event, step), match.score, firstTry = stepFrames <= 1
            )
            if (match.score > visitBest) visitBest = match.score
            visitHit = true
            if (stepFrames <= 1) visitFirstTry = true
            onStepScore?.invoke(event.id, step.id, match.score)
            onAttempt?.invoke(
                event.id, step.id, stepRetries + 1, match, step.threshold, StepClock.elapsed(nowMs, stepStartedAt),
                // Which route found it: "exact" and "scaled" say the picture worked, "text" says the
                // tree did. A flow that only ever reads "scaled" is one that will miss at another
                // resolution, and now the log says so instead of it being a coin flip.
                if (lastRoute.isEmpty()) {
                    // A winner the gate let through on colour alone carries the separation it was
                    // accepted on. Without it the only trace of a pair let through wrongly is a wrong
                    // press later, with nothing behind it; with it, a pair accepted at 62 that should
                    // have been refused is a number in this line.
                    val separation = TemplateMatcher.lastColourSeparation
                    if (separation >= 0.0) "found:colour${"%.0f".format(separation)}" else "found"
                } else {
                    "found:$lastRoute"
                },
                stepFrames, howOf(step), TemplateMatcher.lastColourSeparation
            )
            // Where the finger goes: his own spot inside the button when the step carries one, and a
            // little noise around it, so a press is not the same pixel to the float on every run.
            val (x, y) = TouchPoint.inside(match, step, screenScale)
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
                            StepClock.elapsed(nowMs, stepStartedAt),
                            when {
                                diff.changed == 0 -> "tap-no-change"
                                atTap -> "tap-changed-where-tapped"
                                else -> "tap-changed-elsewhere"
                            },
                            stepFrames, howOf(step), TemplateMatcher.lastColourSeparation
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

        if (StepClock.expired(nowMs, stepStartedAt, step.timeoutMs)) {
            // A step that never matched is an attempt without a hit: the threshold rule reads attempts
            // as well as hits, and a step that only ever misses must never have its bar lowered.
            stepRecords[step.id] = AdaptiveThreshold.fold(recordFor(event, step), null, firstTry = false)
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
            // The near placement is evidence too, when it is at the taught position: the control is
            // drawn a little differently, not absent. A placement somewhere else is the app looking at
            // something that is not this step, and must move nothing.
            if (near != null && near.score > visitBest) visitBest = near.score
            if (near != null && step.matchX > 0f && step.matchY > 0f && screen.width > 0) {
                val fx = near.centerX / screen.width
                val fy = near.centerY / screen.height
                val atTaught = kotlin.math.abs(fx - step.matchX) <= 0.10f &&
                    kotlin.math.abs(fy - step.matchY) <= 0.10f
                stepRecords[step.id] = AdaptiveThreshold.foldMiss(
                    recordFor(event, step), near.score, atTaught
                )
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
            // The outline found it where the fills could not: that is a reskin, not a broken step,
            // and the run stops with a question instead of a verdict. Nothing is pressed - a shape is
            // shared by more than one control - and nothing is written against the event.
            // Asked once, here, and not on every frame: the shape search is a full walk of the edge
            // image, and a step that is merely slow must not pay for it sixty times.
            val shape = if (reference != null) {
                TemplateMatcher.findEdges(
                    TemplateMatcher.Screen(screen), reference, MatchThreshold.EDGE, expectedScaleForLook
                )
            } else {
                null
            }
            if (shape != null) {
                status = "${event.name} • ${step.id} — الصورة دي شكلها اتغيرت"
                log("${step.id}: المطابقة بالشكل بس (${"%.3f".format(shape.score)}) — مش هدوس، هستأذن")
                onPictureChanged?.invoke(event.id, step.id, screen, shape)
                abort(StopWhy.PICTURE_CHANGED)
                return
            }
            // A step that cannot be matched with confidence ends the run and says which one it was.
            // Skipping or retrying for ever would mean acting on a screen nobody verified.
            when (step.fallback) {
                StepFallback.RETRY -> {
                    onAttempt?.invoke(
                        event.id, step.id, stepRetries + 1, near, step.threshold,
                        StepClock.elapsed(nowMs, stepStartedAt),
                        // A refusal is not a miss: the picture was there and its colour was wrong,
                        // and that is a different line from the game hiding the step.
                        when {
                            probeFailed -> "unmeasured"
                            TemplateMatcher.lastRefusal == TemplateMatcher.COLOUR_REFUSAL -> "rejected:colour"
                            // The picture is on the screen more than once and nothing says which one
                            // is his. A refusal, not a miss: it must never raise a threshold or
                            // bench a row, so the ledger can count it with the unscored.
                            TemplateMatcher.lastRefusal == TemplateMatcher.AMBIGUITY_REFUSAL -> "rejected:ambiguous"
                            else -> "timeout"
                        },
                        stepFrames, howOf(step), TemplateMatcher.lastColourSeparation
                    )
                    // Ten failures on one step of one event is not missing experience: with the record
                    // this step now keeps, a step still failing after ten rounds is a defect in the
                    // learning or the matching, and the row has to say so rather than wait for more data.
                    val fails = (stepFails[step.id] ?: 0) + 1
                    stepFails[step.id] = fails
                    if (fails >= 10) {
                        log("${step.id} فشل 10 مرات — عيب في التعلم أو المطابقة، مش محتاج خبرة أكتر")
                        status = "${event.name} • ${step.id} فشل 10 مرات — عيب"
                    }
                    stepRetries++
                    if (stepRetries > MAX_STEP_RETRIES) {
                        failEvent(StopWhy.STEP_NOT_MATCHED)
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
                    // The gate refused because the screen holds two of this picture, and the probe
                    // above is refused for the same reason - so "no score" here means "two of them",
                    // not "nothing". Said in the same sentence he already reads, not left for the
                    // ledger: a refusal that only exists in a field is a refusal he cannot act on.
                    if (TemplateMatcher.lastRefusal == TemplateMatcher.AMBIGUITY_REFUSAL) {
                        log("${step.id}: فيه نسختين من الصورة على الشاشة — مش عارف أنهي واحدة هي — مش هدوس")
                        status = "${event.name} • ${step.id} (الصورة مكررة · مش عارف أنهي واحدة)"
                        stepRetries++
                        if (stepRetries > MAX_STEP_RETRIES) {
                            // Its own verdict, because it is its own fault: the picture is there twice
                            // and the app cannot tell which one is his. The line above says it too.
                            failEvent(StopWhy.AMBIGUOUS)
                            return
                        }
                        stepStartedAt = nowMs
                        stepFrames = 0
                        return
                    }
                    log("مش لاقي ${step.id} (أحسن $best) — محاولة ${stepRetries + 1}")
                    // And on the page, not only in the file. A stop that is only in log.txt is the
                    // defect that was fixed on the page hours ago; this is the same door, and the
                    // number is what tells him whether the art moved a little or the screen is
                    // somewhere else entirely.
                    status = "${event.name} • ${step.id} (مش لاقي · أحسن $best)"
                }
                StepFallback.SKIP -> {
                    // A step that is allowed to be missing - a chore already done today - is passed
                    // over instead of stopping the run. Two steps never skip whatever the row says:
                    // the first, because the entry picture is how the row is recognised at all, and
                    // the last, because it is the press that ends the stage. Both stop instead, so a
                    // skip can never walk the bot into a press nobody verified.
                    if (stepIndex == 0 || stepIndex >= event.steps.lastIndex) {
                        failEvent(StopWhy.STEP_TIMEOUT)
                        return
                    }
                    skippedSteps++
                    // Written down as its own outcome: a step that was walked past is neither a hit
                    // nor a miss, and the ledger has to be able to say which steps a run skipped.
                    onAttempt?.invoke(
                        event.id, step.id, stepRetries + 1, null, step.threshold,
                        StepClock.elapsed(nowMs, stepStartedAt), "skipped", stepFrames, howOf(step), TemplateMatcher.lastColourSeparation
                    )
                    log("عدّيت ${step.id} — مش موجودة")
                    status = "${event.name} • عدّيت الخطوة ${StopWhy.stepNumber(stepIndex)}"
                    stepRetries = 0
                    stepStartedAt = 0L
                    stepFrames = 0
                    advanceStep()
                    return
                }
                StepFallback.STOP -> {
                    failEvent(StopWhy.STEP_TIMEOUT)
                    return
                }
            }
        }
        status = "${event.name} • ${step.id}"
    }
}
