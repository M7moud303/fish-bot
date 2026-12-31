package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.learn.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.graphics.Bitmap
import android.os.SystemClock
import java.util.ArrayDeque

/**
 * The order the census looks in: the running event's own pictures first, then everything else.
 *
 * The cap is what makes the order matter. Built in flow order, a flow of more than ten rows filled the list with
 * pictures from rows the run had already walked past, and the running event's own were the ones dropped - so a
 * step that timed out on the row he was on read as a screen the app has never seen, and UNKNOWN_SCREEN aborts the
 * run instead of letting the row's fallback answer. The cap may only ever drop pictures that are not this run's.
 *
 * Path to the name he would recognise: an entry picture is the event's own name, a step picture is the event's
 * name and the step's id. First name wins, so an entry that is also a step's picture keeps the event's name.
 */
/**
 * Where a run picks an event up: the step the day says it stopped on, but only when that step is on the screen.
 *
 * A pointer is a memory of an interrupted run, and an interrupted run leaves the game on a stage. Two states
 * look identical in the day's file and are not: the game still on that stage, where resuming is exactly right,
 * and the game back at the hub, where the step is nowhere and resuming spends the budget looking for it and
 * fails a row whose path was fine. The picture is what tells them apart.
 */
/**
 * Which ending a press that changed nothing earns.
 *
 * The same physical fact as a step that timed out - a press, then a screen that did not move - and it gets the
 * same two questions. Frames arriving slower than [slowGapMs] mean the screen had no chance to answer: that is
 * the phone, it blames nobody, and it must not bench a row. Otherwise a repeat step that changes nothing is the
 * sweep running out, and a one-shot step that pressed and waited its whole rung on a screen that never answered
 * is a screen that never answered.
 */
/**
 * How long the row-selection check may wait before it gives up on judging at all.
 *
 * The wait is [TimeoutBlame.MIN_LOOKS] frames, so the ceiling has to allow one more gap than that: arming happens at
 * an arbitrary point in the frame cycle rather than on a frame boundary, so the third frame lands on average half a
 * gap past the arming, and a ceiling equal to the wait fired first most of the time - the check was dropped in
 * silence and «الحدث مش اتحدد» stayed unreachable. A phone that really stopped producing frames misses by seconds,
 * not by one gap, so the extra gap does not hide the honest "cannot tell" case.
 *
 * Twice the settle is the floor, for a phone whose gaps are short enough that three of them are no time at all.
 * Pure, so the arithmetic can be asserted without a run.
 */
/**
 * How long the soonest cooling event still has to wait, on the same basis the queue uses.
 *
 * The queue measures a hold from the finish ([HoldPolicy.held]), and this line used to measure it from the start of
 * the run: a twenty-five minute run that finished a minute ago was held for twenty-nine more minutes while the line
 * he reads said four. One basis, so the sentence and the behaviour cannot disagree. The fallback to [playedAt] is a
 * net, not a case - everything in the cooling list has finished.
 *
 * Pure, so the arithmetic can be asserted without a run.
 */
internal fun holdLeftMs(finishedAt: Long, playedAt: Long, now: Long, cooldownMs: Long): Long {
    // The moment the queue measures from, from the queue's own rule: a finish counts only when it is the last thing
    // that happened. This read `finishedAt > 0` alone, and the note above said the fallback to playedAt was a net
    // because everything in the cooling list has finished - but an event whose run was cut off mid-way is cooling,
    // has started since its last finish, and the two then counted from different moments: the queue from the start
    // of the run that replaced it, this line from the older finish, so the wait it printed was short or, once the
    // hold had run out from the older moment, zero while the queue was still holding the event.
    val from = HoldPolicy.held(finishedAt, playedAt).from
    return (from + cooldownMs - now).coerceAtLeast(0L)
}

/**
 * How long a run with nothing to play may go without progress before it ends.
 *
 * With nothing cooling that is [maxIdleMs]: an empty screen ends while he is still watching it. While an event is
 * cooling it is what is left of the hold plus one rescan, because the queue offers that event again the moment its
 * hold runs out - and a run that gave up before then printed «لسه متلعب من قريب — هستنى» and then performed no such
 * wait, so the event was never replayed unless he pressed start again.
 *
 * Pure, so the arithmetic can be asserted without a screen.
 */
internal fun idleStopMs(holdLeft: Long, idleRescanMs: Long, maxIdleMs: Long): Long =
    if (holdLeft > 0L) holdLeft + idleRescanMs else maxIdleMs

/**
 * How much of a hold the run may still spend: the cap minus what it has already spent holding.
 *
 * The wait is time away, so it spends neither the run's budget nor its ceiling - which is why it needs a cap of its
 * own. Without one, a queue whose events keep cooling holds, plays a few seconds, holds again, and a run can sit on
 * his screen for tens of hours with nothing saying why.
 *
 * Pure, so the cap can be asserted without a screen.
 */
internal fun holdAllowanceMs(spentMs: Long, capMs: Long): Long = (capMs - spentMs).coerceAtLeast(0L)

internal fun selectionCeiling(medianGapMs: Long): Long = maxOf(
    MatchThreshold.EFFECT_SETTLE_MS * 2,
    (TimeoutBlame.MIN_LOOKS + 1).toLong() * medianGapMs.coerceAtLeast(0L)
)

internal fun deadTapStop(repeatStep: Boolean, slowPhone: Boolean): StopWhy = when {
    slowPhone -> StopWhy.SLOW_DEVICE
    repeatStep -> StopWhy.SCREEN_STILL
    else -> StopWhy.SCREEN_NEVER_ANSWERED
}

/**
 * How long a visit waits for one step: the wait the step earned, inside the window the writer obeys.
 *
 * A learned wait used to outrank the timeout he set by hand - the learned number was checked first and
 * never clamped - so a step whose timeout he set to eight seconds still waited the twenty-two the app had
 * learned. WaitBudget learns inside [taught, 1.5 x taught], so the use site holds itself to the same window:
 * a number the app would refuse to write is not a number it may act on.
 *
 * Top-level rather than a member so the clamp can be asserted on its own instead of through a run.
 */
internal fun budgetOf(step: FlowStep): Long = WaitBudget.effective(step)

internal fun resumeIndex(pointer: Int?, pictureHere: Boolean): Int =
    if (pointer != null && pointer > 0 && pictureHere) pointer else 0

internal fun knownLabels(
    events: List<FlowEvent>,
    current: FlowEvent?,
    cap: Int
): List<Pair<String, String>> {
    val labels = LinkedHashMap<String, String>()
    fun add(event: FlowEvent) {
        event.entry?.takeIf { it.isNotBlank() }?.let { labels.putIfAbsent(it, event.name) }
        for (step in event.steps) {
            step.image?.takeIf { it.isNotBlank() }?.let { labels.putIfAbsent(it, "${event.name} / ${step.id}") }
        }
    }
    current?.let { add(it) }
    for (event in events) {
        if (event.id != current?.id) add(event)
    }
    return labels.entries.take(cap).map { it.key to it.value }
}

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
    /**
     * True when the events this run plays were found by the discovery sweep.
     *
     * Set by the caller, not inferred here: it decides whether the path's first step may learn, and a
     * guess from the other flags would be a second rule beside the one the sweep already applies. A
     * swept run's entry picture has already been matched at MatchThreshold.STEP to queue the event, so
     * the play-phase match is a re-check; a run started by name, by a mode, or from a row's own play
     * path has no sweep behind it, and there the entry picture at its bar is the only recogniser.
     */
    private val recognisedBySweep: Boolean = false,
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
    // There was a callback here - onPictureChanged - that every caller left null, so the shape branch
    // below wrote its line, logged it, called nothing and stopped. A shape candidate store was
    // considered and deliberately not built: the runner refuses to press on a shape because a shape may
    // be shared between two controls, so a one-tap accept would teach him to accept a picture the bot
    // then declines to press. The stop sentence tells him to re-teach the step from the screen it is on
    // now, which is the route he already knows. Do not re-propose the store without answering that.
    /**
     * Told the frame an event's run started on, once per event: the picture on its row.
     *
     * The frame the run is about to match against is the one it starts on, so the cover costs no
     * extra capture. Nothing in a run reads it back - it is a picture for him to look at, and a row
     * draws it only when the file is there.
     */
    private val onEventStart: ((eventId: String, screen: Bitmap) -> Unit)? = null,
    /**
     * Told where the run is, every time the step index is committed: the event, its name, the index, how
     * many steps it has, and the step's own id.
     *
     * Not folded into [onAttempt], which is ledger-shaped and carries no index - and the position has to
     * survive a kill, so it is written when it changes rather than when an attempt ends.
     */
    private val onPosition: ((eventId: String, name: String, index: Int, steps: Int, stepId: String) -> Unit)? = null,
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
    /**
     * The placement the colour floor refused, if the last search refused one.
     *
     * A parameter for the same reason [find] is: a test hands the runner its own find, so the matcher's
     * own reading cannot reach it. The default is the matcher's, which is what production uses.
     */
    private val lastRefused: () -> Match? = {
        if (TemplateMatcher.lastRefusal == TemplateMatcher.COLOUR_REFUSAL) TemplateMatcher.lastRefusedMatch else null
    },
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
     *
     * Asked of a tree the caller already holds, and there is no version that takes its own: every caller that had
     * one read the nodes again after it, which is the mismatch this signature exists to make impossible. The last
     * two were the popup gate and the unknown-screen line.
     *
     * The freshness, the package and the nodes are three facts about one screen, and a caller that asks this and
     * then reads the nodes takes them at two moments: a tree published between them handed the popup gate the game's
     * freshness beside another app's nodes - the mismatch the Snap store exists to prevent, and the one its KDoc
     * names. A caller with a tree in hand passes it here and uses that same tree for what it decides.
     */
    private fun treeUsable(tree: com.fishbot.capture.TreeSnapshot.Snap, maxAgeMs: Long = 2_000L): Boolean {
        if (tree.nodes.isEmpty() || tree.atUp <= 0L) return false
        // The monotonic clock: a duration between two reads is not the wall clock, and a correction made
        // the age negative - a tree that never ages, so the press lands on the screen before the change.
        if (android.os.SystemClock.elapsedRealtime() - tree.atUp > maxAgeMs) return false
        // An unknown package is not a refusal: a snapshot taken before the first window-state change
        // carries no package at all, and the rule this line replaced allowed it.
        return tree.pkg.isEmpty() || AutoRecord.isTheGamePackage(context, tree.pkg)
    }

    private fun targetsFor(label: String): List<TemplateMatcher.Target> {
        if (label.isBlank()) return emptyList()
        // One read of the tree for the check and for the words the press is aimed from: two accessors are two
        // moments, and a window-state change between them (a notification, a chat head, a system dialog) aimed the
        // press from another app's words while the freshness check passed on the game's. Inert on his game, whose
        // tree carries no text and whose steps have no label - live on any game whose tree has words.
        val tree = TreeSnapshot.taken()
        if (!treeUsable(tree)) return emptyList()
        val wanted = label.trim().lowercase()
        val nodes = tree.nodes.filter {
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
        val s = scaleX
        val sy = scaleY
        return Match(
            x = (target.left / s).toInt(), y = (target.top / sy).toInt(),
            width = (target.width / s).toInt(), height = (target.height / sy).toInt(),
            score = 1.0, runnerUp = -1.0, templateScale = 1f
        )
    }

    /** What a control may add to a label and still be that label: spacing, punctuation, digits. */
    private val DECORATION = Regex("[\\s\\p{Punct}\\d\u0660-\u0669]+")

    private enum class Phase { DISCOVER, PLAY, RESCAN, SUSPENDED }

    /**
     * The decoded step pictures, by path.
     *
     * [MemoCache] and not a plain map: a picture that cannot be decoded used to be stored as a null and
     * read back as a miss, so every frame of the step reopened and decoded the same broken file on the
     * thread that produces the frames.
     */
    private val templates = MemoCache { path -> loadTemplate(path) }
    private var directStarted = false
    private var finished = false
    private var stepRetries = 0
    /** One sentence per run when monitor mode is why nothing is being pressed. */
    private var monitorSaid = false

    /**
     * This event's run is a rehearsal: a repaired picture is proved before anything is pressed with it.
     *
     * Read from the row's own flag when the run starts. A rehearsal walks the steps exactly as a monitor does - nothing
     * leaves the app - because a re-cut crop can be the control, a highlight, or background that happened to sit at
     * the taught box, and the doctrine here is that no tap lands where a taught picture did not match. Its verdict is
     * written when the event ends: a clean pass confirms the repair, anything else keeps the flag and says what stopped
     * it, with the numbers, so the next reader has something to judge rather than a word.
     */
    private var rehearsal = false

    /**
     * Whether this run is a rehearsal, for the run seam.
     *
     * The service holds the runners and writes the two seams, but the flag is read from the row here, so
     * the seam asks this rather than keeping a second copy of the fact.
     */
    internal val isRehearsal: Boolean get() = rehearsal
    private var awaitingSelection = false

    /**
     * When the selection check was first asked, so it can settle before it judges.
     *
     * The check reads the row's picture one frame after the press, and a phone that needs more than one
     * frame to redraw the list still has the row drawn: the same trap the effect check documents and guards
     * with [MatchThreshold.EFFECT_SETTLE_MS]. Zero means "not armed on a frame yet".
     */
    private var selectionArmedAt = 0L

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

    /**
     * Frames seen since the row-selection check was armed.
     *
     * The same kind of count the timeout branch keeps in [stepFrames]: it is what lets the slow-device line be
     * asked as a question with two answers instead of one. His phone renders about a frame a second, so a rate
     * test on its own blames the phone every time - and WRONG_SELECTION could never be said at all.
     */
    private var selectionFrames = 0

    /**
     * Frames seen since the last press went out.
     *
     * The dead-tap check waits a full rung - four seconds after the first press plus the second press - and then
     * asks whether the screen changed. On his phone that wait is four frames, which is evidence; the rate test on
     * its own was not, and it made SCREEN_STILL and SCREEN_NEVER_ANSWERED unreachable. Counted from the frame the
     * press left on, so the number beside the rate is the frames the screen actually had.
     */
    private var framesSincePress = 0

    /**
     * The look before this one, when it found the step's picture, and how many marginal looks in a
     * row have found it without being pressed on.
     *
     * The evidence the two-frame rule reads: one frame at three to five looks a second is a weak
     * sample, and a single frame above the line is how a passing animation became a tap.
     */
    private var lastSeen: Seen? = null
    private var marginalLooks = 0

    /** True while the game is away and the wait has been written down, so it is written once. */
    private var interruptedLogged = false

    /** Which rung of the press ladder has already been written down, so a hold writes one line. */
    private var deadGapLogged = -1

    /** True once the last press has been judged, so one press is judged once and not every frame. */
    private var pressJudged = false

    /**
     * The 24x48 sample of the frame the last scan ran on, or null when there is nothing to compare with.
     *
     * Cleared whenever the run comes back from a pause: the screen may look exactly like it did before he
     * left, and that scan is the one that has to run - it is how the run finds out what it came back to.
     */
    private var lastScanSample: IntArray? = null

    /**
     * Until when a one-shot step waits for the screen to answer its press, instead of pressing again.
     *
     * 0 means the wait has not started, -1 means it has been used up and the second judgment is due.
     */
    private var extendedUntil = 0L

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
    /** Where each member's entry picture was found in this sweep: the numbers two members are compared on. */
    private val sweepPlaces = HashMap<String, Match>()

    /**
     * The size each event's entry picture was last found at, for as long as the sweep in hand.
     *
     * A look is the picture's own size and then six guessed ones ([TemplateMatcher.TEMPLATE_SCALES]), and
     * the guesses exist for one case: a picture taught on another phone's capture. The sweep paid for all
     * seven on every member of every rescan - two members a frame, so fourteen full walks of the frame a
     * frame - against a case that is not the normal one, on the phone that taught the pictures.
     *
     * An event that has never been found has no entry here, so its first scan is the whole ladder: nothing
     * is skipped before the app knows where the picture sits. Once a look finds it, the size it found at is
     * remembered and the next looks ask at that size alone - one walk instead of seven.
     *
     * A miss drops the entry rather than keeping it: the very next scan of that member runs the ladder
     * again, because a game can change a row's size between screens and a sweep that stayed blind for
     * three rounds would cost him an event he can see.
     */
    private val entryScales = HashMap<String, Float>()

    /**
     * The discovery pass, once per run: what is on the hub that the app has never played.
     *
     * It is not a run and it plays nothing. It starts on the one frame where the queue is empty and the screen is
     * the hub, it presses one thing in its whole life - a hub tab band - and it writes nothing to a taught row.
     * [hubSweepTried] is what keeps it to one per run even when the first pass found nothing.
     */
    private var hubSweep: HubSweep.Pass? = null
    private var hubSweepTried = false
    /** Entry pictures this sweep recognised below the step line: the row is there, its picture is stale. */
    private val sweepNear = HashMap<String, Double>()
    private var sweeping = false

    /** How many events one frame of a sweep may look for, and how long it may spend doing it. */
    private val sweepPerFrame = 2
    private val sweepGuardMs = 60L

    /** The capture bitmap is smaller than the screen, so taps are scaled back to real pixels. */
    var screenScale: Float = 1f

    /**
     * The vertical factor from the frame to the screen, when it is not the same as [screenScale].
     *
     * It usually is not: the capture is half the screen on both axes, but its width is then rounded
     * down to a multiple of 16 and its height is left alone. A 1080x2400 screen gives a 528x1200 frame
     * - 2.0455 across, 2.0 down - and one factor for both put every press further down than it should
     * be, by 2.3% of the frame: 54 pixels at the bottom of that screen, nothing at the top. Zero means
     * "same as the horizontal one", which is what every caller with one factor means.
     */
    var screenScaleY: Float = 0f

    /** The horizontal factor, never zero. */
    private val scaleX: Float get() = if (screenScale > 0f) screenScale else 1f

    /** The vertical factor, never zero: [screenScaleY] when it was set, [scaleX] when it was not. */
    private val scaleY: Float get() = if (screenScaleY > 0f) screenScaleY else scaleX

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

    /** The events the last scan found cooling, so the wait below can ask how long the soonest one has left. */
    private var coolingIds: List<String> = emptyList()

    /** When this run last counted a hold as time away, so the wait is added once and in frame-clock steps. */
    private var holdAccountedAt = 0L

    /** The most a run may spend waiting for cooling events, across the whole run. His number: sixty minutes. */
    private val HOLD_CAP_MS = 60 * 60_000L

    /** What this run has spent holding so far, counted in the same place the wait is added to awayMs. */
    private var holdTotalMs = 0L

    // ---- watchdogs -------------------------------------------------------------------------
    private var stopFn: (() -> Unit)? = null
    private var runStartedAt = 0L

    /** The last time the run made progress: a step was committed, or an event started. */
    private var lastProgressAt = 0L

    /** How many rescans of the same screen have passed with no step matching. Reset by progress. */
    private var idleLooks = 0

    /**
     * How many of the app's own pictures the last census found on the frame.
     *
     * Kept here because the stop that needs it is decided in a nested branch, below the block the census
     * itself runs in: a local there is out of scope, and this is the one number that separates "his screen,
     * this event not on it" from "a screen nobody taught".
     */
    private var lastCensusHits = 0
    private var lastTapAt = 0L

    /**
     * Where the last press moved the run to, so a cancellation that arrives after it can be judged
     * against that press rather than against whatever the run is standing on by then.
     *
     * A press advances a non-repeat step immediately, and the phone's answer about the gesture comes
     * later. When the answer is a cancellation the game never saw the press, but the run has already
     * moved: it waits for the next step's picture, which is not there, and the timeout is charged to a
     * row that did nothing wrong. These fields are the press's own account of where it put the run.
     * -1 means the last press advanced nothing.
     */
    private var advancedFrom = -1
    private var advancedEvent = ""
    private var advancedAt = 0L

    /** True once the step the run is standing on has matched a picture since that press. */
    private var matchedSincePress = false
    private var repeatsThisStep = 0
    /**
     * The screen as it was when the last touch left, small, so the next frame can be asked whether
     * that touch changed anything. It is a scaled copy because the capture bitmap is reused: keeping
     * a reference to it would compare a frame with itself.
     */
    private var beforeTouch: Bitmap? = null

    /**
     * The sampler that reads a press's box before and after, reusing one pixel buffer.
     *
     * One press is read eleven times - the frame that settles the effect and every frame of the window
     * before it - and each read used to allocate the box's whole pixel array. One sampler per runner, and
     * the runner runs on one thread, so the buffer needs no lock.
     */
    private val effectSampler = EffectSampler()

    /** The step whose press armed the stage-end wait, so its picture can be looked for again. */
    private var stageStep: FlowStep? = null

    /** How many frames hinted that something moved while the stage was ending. Written on the line. */
    private var stageHints = 0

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

    /**
     * How far the away time has been credited for this wait, or 0 before anything is credited.
     *
     * A separate point from [suspendStartedAt], and it has to be: the away time is credited on the first
     * frame back, and the suspend limit and the ledger's «رجعت اللعبة بعد N ثانية» both measure from
     * [suspendStartedAt]. Re-stamping that one to credit the pause made every resume record about zero
     * seconds and turned the suspend timeout into a clock any frame could reset - a safety timeout that
     * depends on a caller not handing over a frame while it waits.
     */
    private var suspendCreditedAtMs = 0L

    /**
     * How much of this run the world was away for: calls, other apps, the screen off.
     *
     * The budget is the app's own time for the work in hand, and the time the game was not even on screen is not
     * the app working. Without this a three-minute call spent most of a five-minute budget and the next boundary
     * ended the run with the second event never played - the run was punished for his phone ringing.
     */
    private var awayMs = 0L

    /**
     * How much of this run the world was away for, so far.
     *
     * The card reads it and both budget checks subtract it; the report's minutes did not, so the number
     * he sends was wall time while the number he reads on the card was played time. Read where a run is
     * counted, which happens before the runner is let go at every door.
     */
    fun awaySoFar(): Long = awayMs

    /**
     * How much of this run a teach held the screen for, so far.
     *
     * A second counter, because the teach and the world going away are different facts: a teach has
     * the game in front the whole time. They shared [awayMs], so a teach read on the card as minutes
     * the phone was away and the budget charged him for teaching. Both are subtracted from play, so
     * the play clock is right either way; only the words and the two numbers change.
     */
    private var teachMs = 0L

    /** True while the current wait was entered by [noteTeachAway] rather than by the world going away. */
    private var suspendFromTeach = false

    /** The teach part of the pause so far, for the same readers that take [awaySoFar]. */
    fun teachSoFar(): Long = teachMs

    /** The phase the run was in before it started waiting, so it resumes into the same one. */
    private var phaseBeforeSuspend = Phase.DISCOVER

    /**
     * Until when the frames after a resume are read but not acted on.
     *
     * Pausing is only safe if coming back is safe. The step kept its clock, which is right - but the
     * run does not know what screen the call, the notification or the other app left the game on, and
     * the first frame after a resume is often the screen still drawing itself. So the first looks
     * after a resume only read: nothing is pressed on them, and the step's clock starts again from
     * here. Two frames at this app's rate, which is under a quarter of the shortest step timeout.
     */
    private var resyncUntil = 0L

    /** When the last frame arrived. A long gap is the world being away, not a slow frame. */
    private var lastFrameMs = 0L

    /** Consecutive frames that were one flat colour: one is a hiccup, two is the screen being off. */
    /**
     * When the flat screen started, in elapsed time, or 0 when the last judged frame was not flat.
     *
     * This was a count of two judged frames, which is not the fact the rule is about: a fade, an
     * interruption behind a popup, then one black frame on the way back added up to two, and the run
     * stopped with BLIND_CAPTURE - telling him the capture was broken while it was fine and the game was
     * loading. The rule its own note states is "a flat screen that stays flat", so it is a duration, and a
     * single blank frame still cannot stop anything.
     */
    private var flatSinceAt = 0L

    /** How long a flat screen has to stay flat before it is the capture and not a fade. */
    private val flatLimitMs = 1_500L

    private val maxRunMs = RunClock.RUN_CEILING_MS

    /**
     * How long a run may go without the step index moving before it ends.
     *
     * A run with nothing to play was rescanning every fifteen seconds for ten minutes - five matches a
     * second on an empty screen with the phone awake - and then stopping with the hard-ceiling sentence.
     * Ninety seconds is long enough for a slow screen to answer and short enough that an empty run ends
     * while he is still watching it.
     */
    private val maxIdleMs = 90_000L

    /** Two minutes of overhead, and a minute and a half for each event the run was given. */
    private val BUDGET_BASE_MS = 2 * 60_000L
    private val BUDGET_PER_EVENT_MS = 90_000L

    /**
     * The time the run's own work is given: two minutes, plus a minute and a half for every event it has.
     *
     * A flat ten minutes is a guess about his queue that is wrong in both directions - one event that
     * legitimately takes longer hits the ceiling mid-step, and an empty screen spends the whole ten
     * minutes doing nothing. This scales with what is actually in hand, and the hard ceiling stays for
     * the case where the app has lost the plot entirely.
     */
    private fun runBudgetMs(): Long =
        BUDGET_BASE_MS + BUDGET_PER_EVENT_MS * flow.events.size.coerceAtLeast(1)

    /**
     * The clock everything in this file is measured on: the one the caller passes with each frame.
     *
     * Not a second clock read from the system. The frame time is what every other duration here uses, and
     * a budget measured on a different clock than the frames would be off by however long the run has
     * been going - and unreadable in a test that drives frames with its own numbers.
     */
    private var lastNowMs = 0L

    /**
     * A gap between frames longer than this is the world being away, not a slow frame.
     *
     * The capture runs at a few frames a second, so a second and a half is several missed frames: a
     * call, a pause on the bubble, a rotation. The time it covered is not the step's time.
     */
    private val frameGapMs = 1_500L

    /**
     * The gap between the last two frames the capture saw arrive, in milliseconds, or 0 when the caller did not say.
     *
     * The gap the runner can measure for itself is between the frames it was handed, and that includes everything the
     * service does to a frame before handing it over - the copy, the noise sample, the recorder, a JPEG save, the
     * throttle. On a phone whose cycle is over 1.3s that reads as a world that went away: the run suspends, says
     * «مستني اللعبة ترجع», and ends as WORLD_GONE with the game on the screen the whole time. The capture knows its own
     * arrival times, so it says; when it does not, the frame-to-frame gap is what it always was.
     */
    @Volatile
    var captureGapMs: Long = 0L

    /**
     * The floor under how old a frame may be when a press leaves, in milliseconds.
     *
     * The frame is taken, then searched, then pressed on: on a cool phone that is 30 to 80ms and the press
     * lands where the control is. A fixed number here was a line drawn for a cool phone and applied to every
     * phone: on a hot one the search alone is 200 to 400ms, so every press was skipped as late, the step was
     * never pressed, and the timeout then concluded the phone was slow - correctly, but after the damage. The
     * budget follows the phone's own frame gap now; this is the floor it is held above.
     */
    private val frameBudgetMs = 250L

    /**
     * How old a frame may be when a press leaves, on this phone.
     *
     * One frame gap, held between [frameBudgetMs] and [slowGapMs]: a cool phone behaves exactly as it always
     * did, a hot one presses on the freshest frame it can produce instead of refusing to press at all, and a
     * phone slower than the slow-gap ceiling still refuses - a press aimed where the control used to be is
     * worse than no press.
     */
    private fun pressBudgetMs(): Long {
        val median = medianGapMs()
        if (median <= 0L) return frameBudgetMs
        return median.coerceIn(frameBudgetMs, TimeoutBlame.SLOW_GAP_MS)
    }

    /** The last few frame gaps, for the median the timeout blame is read from. */
    private val gaps = LongArray(8)
    private var gapCount = 0
    private var gapNext = 0

    /** The middle of the recent frame gaps: one slow frame is a hiccup, a slow median is the phone. */
    private fun medianGapMs(): Long {
        if (gapCount == 0) return 0L
        val seen = gaps.copyOf(gapCount)
        seen.sort()
        return seen[seen.size / 2]
    }

    /**
     * The time this step is given to appear: its own measured budget when it has one, its taught
     * timeout when it has not.
     *
     * One function so the two places that read it cannot drift, and so a step with no measured budget -
     * which is every step taught before this existed - behaves exactly as it did.
     */
    /**
     * His own press inside the matched box, in screen pixels, or null when the step cannot say.
     *
     * Clamped to the box that was found rather than trusted: a fraction is only meaningful relative to
     * the picture, and a wrong one must never aim a press outside the control the matcher actually found.
     */
    private fun aimedPoint(match: Match, step: FlowStep): Pair<Float, Float>? {
        if (!canAimAtHisPoint(match, step, lastRoute)) return null
        val cx = (match.x + step.pressFx * match.width).coerceIn(match.x.toFloat(), (match.x + match.width).toFloat())
        val cy = (match.y + step.pressFy * match.height).coerceIn(match.y.toFloat(), (match.y + match.height).toFloat())
        return (cx * scaleX) to (cy * scaleY)
    }

    /**
     * Where he is in the run, by position: «خطوة 7 من 20».
     *
     * The status used to name the step's id, which is a file-shaped string he has never seen and cannot
     * act on - and it told him nothing about how far through a forty-step run he was. The ordinal comes
     * from StopWhy.stepNumber, so it is the same convention the stop lines already use.
     */
    private fun stepLabel(event: FlowEvent, index: Int = stepIndex): String =
        "خطوة ${StopWhy.stepNumber(index)} من ${event.steps.size}"

    /**
     * How long this visit waits: the wait the step earned, inside the window the writer obeys.
     *
     * A learned wait used to outrank the timeout he set by hand - the learned number was checked
     * first and never clamped - so a step whose timeout he set to eight seconds still waited the
     * twenty-two the app had learned, and the row showed him «وقت الخطوة 22.0 ثانية (اتعلم)» beside a
     * number he had just set to 8. WaitBudget learns inside [taught, 1.5 x taught], so the use site
     * holds itself to the same window: a number the app would refuse to write is not a number it may
     * act on.
     */
    /** How long the run waits for the game to come back before it gives up on it. */
    private val suspendLimitMs = 180_000L

    /** How long the frames after a resume are read before any of them is acted on. */
    private val resyncMs = 600L

    /** Below this brightness range across the sample, a frame is one flat colour and nothing else. */
    private val blankRange = 12
    private val maxActionsPerMinute = 30
    private val repeatGapMs = 250L
    private val maxRepeatsPerStep = 12

    /**
     * Whether this step really repeats: he said so, not the recorder.
     *
     * `repeat` is written by the recorder as a merge marker - two presses on the same place within the window are one
     * step with a count - and the runner used to read that count as an instruction, so a finger that bounced once
     * became up to twelve presses at 250ms on a screen nobody chose. Only a step he confirmed repeats; an
     * unconfirmed one plays a single press, exactly as a plain step does.
     */
    /**
     * Whether this placement is where he taught the step, within the same tenth of the screen the
     * timeout probe uses.
     *
     * One predicate for both readers: the press decision and the timeout's evidence asked the same
     * question with the same numbers in two places, and the press decision did not ask at all.
     *
     * What this costs, said here so a future reader knows what they are trading if they widen it: a
     * step taught on a row inside a list that scrolls between runs will now be a permanent miss
     * rather than a press in the wrong place, and the repair offer on the row is the way out. The
     * radius is deliberately the same tenth the probe has always used - one rule, not two - and it is
     * not a setting: the press log records the distance each refusal saw, so whether it should be his
     * to set is a question with a number behind it rather than a guess.
     */
    private fun atTaughtPosition(match: Match, step: FlowStep, screen: Bitmap): Boolean {
        if (screen.width <= 0 || screen.height <= 0) return true
        if (step.matchX <= 0f || step.matchY <= 0f) return true
        val fx = match.centerX / screen.width
        val fy = match.centerY / screen.height
        return kotlin.math.abs(fx - step.matchX) <= 0.10f && kotlin.math.abs(fy - step.matchY) <= 0.10f
    }

    private fun repeats(step: FlowStep): Boolean = step.repeat && step.repeatChosen
    private val unchangedTapsToAbort = PressLadder.DEAD_TAPS_TO_STOP

    /**
     * How long the game is given to leave a stage's last screen after its last button is pressed.
     * A screen transition is not instant, and the frame rate under a capture is not a phone's.
     */
    private val stageEndMs = 15_000L

    /**
     * How often the stage-end question is asked, on the frame clock.
     *
     * It was asked on every frame the run was handed - one check per 200ms, seventy-five of them for one
     * fifteen-second wait - and every check costs a whole-frame downscale to 180px, a 1,152-cell change
     * reading, and up to two whole-screen searches for a picture (the entry, and the pressed control).
     * Half a second is finer than the thing being watched: a screen that closes takes longer than that to
     * finish closing, and the deadline below is what gives the verdict when it never does.
     */
    private val stageWatchMs = 500L
    private var stageWatchedAt = 0L

    /** How far outside the step's own picture a change still counts as that step's change. */
    private val tapRegionPad = 8f
    private val MAX_STEP_RETRIES = 3

    /**
     * How many steps of one event may be passed over as absent before it is read as a row that no longer matches.
     *
     * Three, so a row with a couple of optional screens still plays, and a row whose pictures all vanished stops
     * instead of walking the event on skips. An event that pressed nothing is caught by finishEvent's own rule.
     */
    private val MAX_SKIPS_PER_EVENT = 3

    private fun template(path: String): Bitmap? = templates.get(path)

    /**
     * Lets go of the decoded step pictures, for a phone that is short of memory.
     *
     * Called from the trim callback, which arrives on the main thread while a frame may be being matched
     * on the capture thread - so the references are dropped, never recycled: recycling a bitmap another
     * thread is reading is a native crash, and the collector frees an unreferenced bitmap anyway. The
     * lock is the same one the look takes, so a trim can never empty the map under a match.
     *
     * The cost of letting go is a decode on the next look at each step: one file read on the capture
     * thread, charged to the frame that first looks at it. That is the right trade against a process the
     * system is about to kill, and the stale-frame gate already refuses to press on a frame that took too
     * long to produce.
     */
    fun releaseTemplates() {
        // The failures go with the pictures: a file that could not be decoded before a trim gets one
        // more try after it, which is the same trade the decode itself is.
        templates.clear()
    }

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
        // A visit that was passed over writes nothing at all: the step was not looked for, so the visit
        // is not evidence about its picture. Returning before the guard below keeps the record exactly
        // what the ledger left it as - a fresh row and a long-played one behave the same way.
        if (visitSkipped) {
            visitWritten = true
            return
        }
        if (stepRecords[step.id] == null && !visitHit) return
        val (rowId, kind) = rowAndKind(event.id) ?: return
        // The store wants this visit, not the lifetime: the best score this visit got, whether it hit,
        // and whether it hit on the first look. The lifetime is what comes back out of the file.
        runCatching {
            EventRows.recordStepAttempt(
                context, rowId, kind, step.id,
                // A visit that hit is recorded with its best score; a visit that failed is recorded with the best
                // placement that was still at the taught position, or nothing at all. visitBest stays what the
                // ledger reports - it just stops deciding a bar.
                score = if (visitHit) visitBest else visitNear.takeIf { it >= 0.0 },
                atTaughtPosition = visitHit || visitNear >= 0.0,
                // The twin beside the score: a number that scored well next to another placement that
                // scored nearly as well says nothing about this step's picture, and the store's fold is
                // where the bar is argued from.
                runnerUp = if (visitHit) visitBestUp else visitNearUp,
                hit = visitHit,
                firstTry = visitFirstTry
            )
        }
        visitWritten = true
    }

    /** A new visit to a step starts with nothing scored and nothing found. */
    private fun resetVisit() {
        visitBest = -1.0
        visitBestUp = -1.0
        visitNear = -1.0
        visitNearUp = -1.0
        visitHit = false
        visitSkipped = false
        visitFirstTry = false
        visitWritten = false
        // Per visit, not per run: the step-versus-frame fraction is the number that settles ScreenDiff's 0.25
        // tolerance, and one line per step per visit is the cadence that produces a distribution without flooding
        // the ledger. Per frame would be thousands of lines a run.
        signatureLogged = false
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
    private fun worldReady(screen: Bitmap, gapMs: Long, sample: IntArray?): Boolean {
        if (gapMs > frameGapMs) return false
        val front = com.fishbot.capture.ForegroundApp.current
        // A blank front is a real state - the service records the package on a window-state change, and a
        // session that starts just after the service was re-enabled has none until the game changes
        // screen again. Refusing there suspended a hand-started run on the frame it started, and wrote
        // nothing to the ledger to say why.
        if (front.isNotEmpty() && !AutoRecord.isTheGamePackage(context, front)) return false
        // One flat frame is a capture that came back empty and the next one is usually fine; a flat
        // screen that stays flat is the screen being off. Two in a row is what makes the difference,
        // and one is deliberately not enough: a single blank frame must never stop a run.
        if (front.isNotEmpty() && flat(screen, sample)) {
            val nowElapsed = Clocks.elapsedMs()
            if (flatSinceAt == 0L) flatSinceAt = nowElapsed
            val flatForMs = nowElapsed - flatSinceAt
            if (flatForMs >= flatLimitMs) {
                // Two flat frames with the game in front is not the game having gone: it is a capture
                // that has stopped seeing the screen while he is looking straight at it. Suspending
                // told him «مستني اللعبة ترجع» and, three minutes later, «اللعبة مش قدامي» - the one
                // thing that was certainly not true. If the phone is awake, say what is actually wrong
                // and stop; a screen that is genuinely off keeps the suspend, because that is a real
                // screen-off and it comes back by itself.
                if (AutoRecord.isTheGamePackage(context, front) && screenIsOn()) {
                    log("الشاشة سودا واللعبة قدامي من ${flatForMs} مللي — الالتقاط مش شايف حاجة")
                    abort(StopWhy.BLIND_CAPTURE)
                    return false
                }
                return false
            }
        } else {
            flatSinceAt = 0L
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
    /**
     * Whether the phone's screen is on, read from the power manager.
     *
     * The one fact that separates a screen that is off - which comes back by itself - from a capture
     * that has stopped seeing a screen that is on, which never comes back without him restarting it.
     */
    private fun screenIsOn(): Boolean = runCatching {
        val power = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
        power.isInteractive
    }.getOrDefault(false)

    private fun flat(screen: Bitmap, given: IntArray? = null): Boolean {
        val sample = given ?: try {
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
            // A run that was away has not been watching a flat screen: the stamp belongs to the frames
            // before the interruption, and carrying it over made a fade before the gap and a black frame
            // after it one continuous flat screen.
            flatSinceAt = 0L
            suspendCreditedAtMs = 0L
            status = "مستني اللعبة ترجع"
            log("مستني اللعبة ترجع")
            return
        }
        if (nowMs - suspendStartedAt >= suspendLimitMs) {
            abort(StopWhy.WORLD_GONE)
        }
    }

    /**
     * The capture's own notice that the game is not in front, so no frame was handed over at all.
     *
     * The frame path skips the whole step search on a foreign screen - every search there is a sweep that
     * cannot match, and the app measured what a frame of that costs - but skipping the frame must not
     * leave the step's clock running, or the step times out on a screen the game was never on. So the wait
     * is entered from here instead, with the same one-line record of why.
     */
    /**
     * [nowMs] is the monotonic clock the frames carry - the one [enterSuspend] stores and [resume]
     * subtracts - and the ledger line stamps itself from the wall clock, because a line headed
     * "paused at" is read as a time of day.
     *
     * The caller used to hand it the wall clock, which is a different clock: the pause then ended
     * with `awayMs += (elapsedRealtime - wallClock)`, a negative number the coerce turned into zero.
     * So "away from the game" was always 0, the budget and the ceiling counted a phone call as play,
     * and a run came back from a long call dead with «قعد أطول من اللازم» - while the log said it
     * came back after -1767 seconds.
     */
    fun noteWorldAway(nowMs: Long) {
        if (aborted || finished) return
        val front = com.fishbot.capture.ForegroundApp.current
        val game = runCatching { AutoRecord.gamePackage(context) }.getOrDefault("")
        if (front.isNotEmpty() && !AutoRecord.isTheGamePackage(context, front) && !interruptedLogged) {
            interruptedLogged = true
            // The line is stamped from the wall clock; [nowMs] is the monotonic one and would be
            // written as a time of day from another world.
            RunLedger.paused(context, System.currentTimeMillis(), front, step()?.id.orEmpty())
            log("اللعبة مش في المقدمة ($front) — وقفت مؤقتًا ومش بحسبها على الخطوة")
        }
        // The world going away is not a teach, whichever one ran last: the flag is per wait.
        suspendFromTeach = false
        enterSuspend(nowMs)
    }

    /**
     * The capture's notice that a teach has the screen: the run waits, and this wait has no limit.
     *
     * The pause is entered exactly as [noteWorldAway] enters it - same phase, same stamp, same cleared
     * flat-screen reading - and the one difference is the fact the caller has: a teach is known to be
     * live, so waiting is not evidence that the game is gone. [enterSuspend] stops the run past
     * [suspendLimitMs] with «اللعبة مش قدامي», and a teach runs up to six minutes (EventRecorder.MAX_MS)
     * against that three-minute limit - so the skip that keeps the autopilot off his frames would end the
     * run with a sentence about the game being away while the game was in front and he was teaching it.
     */
    fun noteTeachAway(nowMs: Long) {
        if (aborted || finished) return
        // Entered once, and never asked whether it has gone on too long: the second call is the one that
        // asks, and a teach is minutes by design. The pause is still counted on resume, so the minutes he
        // spent teaching are not charged to the run's play.
        // Flagged before the wait starts, so the length of it is known to be a teach's when it ends.
        suspendFromTeach = true
        if (phase != Phase.SUSPENDED) enterSuspend(nowMs)
        // The status while a teach has the screen. The world-away branch's own line, «مستني اللعبة
        // ترجع», is not what is happening here: the game is in front the whole time, and it is a teach
        // that has the screen.
        status = "التعليم شغال — التشغيل مستني لحد ما يخلص"
    }

    /** The first frame that is the game again: the step starts its clock over, from here. */
    private fun resume(nowMs: Long) {
        phase = phaseBeforeSuspend
        // Counted before the stamp is cleared: this is the only place the length of the wait is still known.
        if (suspendStartedAt > 0L) {
            // From the credit point when part of the wait was already counted on a frame, so the pause
            // is counted once in total and not twice.
            val from = if (suspendCreditedAtMs > 0L) suspendCreditedAtMs else suspendStartedAt
            // To the counter that names it: the minutes he spent teaching are not minutes the world
            // was away, and the card says which is which.
            if (suspendFromTeach) teachMs += (nowMs - from).coerceAtLeast(0L)
            else awayMs += (nowMs - from).coerceAtLeast(0L)
        }
        suspendFromTeach = false
        suspendStartedAt = 0L
        suspendCreditedAtMs = 0L
        stepStartedAt = nowMs
        flatSinceAt = 0L
        stepFrames = 0
        // The screen it came back to is not known yet: the next looks read it before any of them is
        // acted on.
        resyncUntil = nowMs + resyncMs
        // The minutes the world was away are not the phone being slow: the gap that closes here is the
        // pause itself, and letting it into the median would make the first timeout after a resume
        // blame the device for his own time away.
        gapCount = 0
        gapNext = 0
        // And the next scan must run whatever the screen looks like: the sample taken before he left can
        // match a screen the run has not actually seen since, so it is thrown away here rather than
        // trusted. This is the one case where "nothing changed" is not a reason to skip.
        lastScanSample = null
        status = current?.let { "${it.name} • رجعنا" } ?: ""
        log("رجعت اللعبة — الخطوة من أولها، وبقرا الشاشة قبل أي دوسة")
    }

    /** How many presses this run actually made. A run with none never counts as a success. */
    private var presses = 0

    /**
     * How many presses this run asked for, cancelled ones included.
     *
     * [presses] is the count that decides whether the event reads as played, so a cancelled press comes
     * off it - the game never saw the gesture. That made it the wrong number for the run's own press
     * line: the line compares what the run asked for against what Android took, and a gesture Android
     * took and the phone then cancelled is counted on the second side and was taken off the first, so a
     * run with cancellations printed «طلبت 9 دوسة · طلع منهم 10» - a line that contradicts itself on
     * the one question it exists to answer. This one only ever goes up.
     */
    private val pressTally = PressTally()

    /**
     * How many presses the whole run made, across every event.
     *
     * [presses] is the event's own count - it is reset when an event ends, because it decides whether that
     * event reads as played - so subtracting it from a run-level "asked" made the cancelled number the
     * presses of the events before the last one: a mode playing three events printed «طلبت 12 · طلع منهم 12
     * · اتلغت 8» on a run with no cancellation at all. The line is said once per run and both of its sides
     * are run-level now; this one is never reset, for the same reason [askedPresses] is not.
     */
    // Kept as one object: see PressTally for why two ints was the defect.

    /**
     * How many gestures had left the app when this run was built, so the run can say how many of its
     * own did.
     *
     * A runner is built per run, so this is the run's own baseline. The count itself is kept at the one
     * place a gesture is handed to Android, and nothing in the app read it: a run that asked for presses
     * and dispatched none - a gesture the system would not take, a service that went away between the
     * gate and the call - left a log that reads exactly like a run that pressed and changed nothing.
     */
    private var dispatchedAtStart = TapGate.dispatched

    /** True once this run has said what it asked for and what left, so a run cannot say it twice. */
    private var pressLineSaid = false

    /**
     * What this run asked the phone for and how much of it left, said once.
     *
     * [stopNow] writes it on every stop, and CaptureService's done callback writes it for the other
     * ending - the run that walked its queue to the end. Both can fire for one run: the done callback
     * is the runner's own door and a stop does not take it away. So the answer is given once and then
     * empty, and neither door has to know which of them came first.
     */
    /** What this run asked for, and how many of those the phone abandoned, for the seam that closes it. */
    fun askedSoFar(): Int = pressTally.asked
    fun cancelledSoFar(): Int = pressTally.cancelledCount

    fun pressLine(): String {
        if (pressLineSaid) return ""
        // Asked, taken, and the difference between the count that can fall and the one that cannot:
        // a cancelled press is one Android took and the phone then abandoned, so it shows up in both
        // totals and in neither of the two numbers that explain them.
        val line = pressAskedLine(pressTally.asked, TapGate.dispatched - dispatchedAtStart, pressTally.cancelledCount)
        if (line.isNotEmpty()) pressLineSaid = true
        return line
    }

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

    /**
     * The runner-up of the best score this visit got, so the store can tell a clear hit from one with a
     * twin beside it. -1 means it was never measured.
     */
    private var visitBestUp = -1.0

    /**
     * The best score on a failing frame that was still at the taught position, or -1.0 when there was none.
     *
     * Separate from [visitBest] because the two answer different questions. [visitBest] is what the ledger and the log
     * report - the closest anything came on this visit, wherever it was on the screen. This one is the only number a
     * threshold may be raised or lowered from: a whole-screen probe finds a good-looking placement on some other
     * control almost every time, and folding that into the record drove a step that failed half its visits down to the
     * floor the app reads as "the picture is not recognised any more". A placement that is not where he taught it is
     * not evidence about the picture.
     */
    private var visitNear = -1.0

    /** The runner-up of [visitNear], on the same rule. */
    private var visitNearUp = -1.0

    /** Whether this visit found the picture at all, and whether it found it on the first look. */
    private var visitHit = false
    private var visitFirstTry = false

    /** True once this visit has been written, so a step cannot be recorded twice for one round. */
    private var visitWritten = false

    /**
     * True when this visit ends by being passed over: the step's fallback is skip and it was absent.
     *
     * A skip is not a failure to match, and the store could not tell them apart: [saveRecord] wrote the
     * visit with hit = false and no score, the store folded it as attempts+1 and fails+1, and an
     * optional screen the app is designed to walk past was recorded as a picture that keeps failing -
     * «نجحت 0 من 12 · بتفشل كتير» about a picture that was never looked for, and after ten
     * «فشل 10 مرات — عيب في التعلم أو المطابقة» on the one step it was told not to match. The ledger
     * already had the word for it ("absent"); the record did not. Carried here rather than inferred
     * from the absence, because the absence is also what a real miss looks like.
     */
    private var visitSkipped = false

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
    private val COOLDOWN_MS = HoldPolicy.AFTER_DONE_MS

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

    /** Steps whose picture was found on the first look of their visit, for the row's own record of a run. */
    private var firstTrySteps: Int = 0
        private set

    /**
     * Ends a press's effect check where the run stands, and says so.
     *
     * Called when an event ends or fails: the region that press was watching is another event's screen from here
     * on, so the check can never settle honestly. Written as unchecked rather than dropped - a step left without a
     * verdict is the thing the ledger line exists to avoid.
     *
     * [why] is what the report reads, and it is a parameter because one caller is not the run ending: the press
     * before a new press was cut short by that press, not by the screen and not by the event ending. `ended` was the
     * only why-word that is not a capture fault, so a fast row - the common case, where most presses leave no effect
     * line at all - produced the one word that sends him hunting a stopping bug, while the real fact (those presses
     * never got a verdict, so `unchanged` can never accuse a fast row) stayed invisible.
     *
     * `waited = -1` because no window ever opened for these presses: 0 is a measured zero wait, and the line prints
     * `-` for -1 the way it already prints `-` for an unmeasured delta.
     */
    private fun settlePendingEffect(why: String = "ended") {
        val pending = pendingEffect ?: return
        RunLedger.effect(
            context, nowMsForLedger(), pending.eventId, pending.stepId, StepEffect.NONE.word, -1.0, -1L,
            why = why
        )
        pendingEffect = null
    }

    /**
     * When the frame being worked on arrived, on the clock the press exits on.
     *
     * The runner needs it for one number: how old the picture was when a press left. A press on a frame a third of a
     * second old lands where the control used to be, and without this the ledger cannot tell that from a search that
     * took too long.
     */
    private var frameStampMs = 0L

    /**
     * Reports one attempt, stamped with the frame's age and the colour separation the look was accepted on.
     *
     * One helper rather than a tenth argument at nine call sites: the separation was already being passed at some of
     * them and not others, which put two different measurements with two different ranges into one field. The tenth
     * argument of the callback is the colour agreement again, and this is the only place it is written.
     */
    /**
     * How long this step has been waiting, measured from the moment its budget is measured from.
     *
     * The ledger's `waited=` is read by [com.fishbot.learn.AttemptHistory.health], which counts a timeout as late when
     * it reached three fifths of either the wait the step's own hits needed or the budget it ran with. That budget
     * contains the pause the teach recorded, and the step's clock starts *after* the pause - so a wait measured from
     * the clock's start is short by exactly the pause: a step taught with a 6s pause and a 14s budget timed out at its
     * own deadline and was written as `waited=8`, under the 8.4s floor, so a genuine late timeout could never be
     * counted and the review blamed the picture instead of the wait. The deadline and the full-size search already
     * read the budget from [StepClock.budgetStart]; this is the third reader of the same number, on the same clock.
     */
    private fun stepWaited(now: Long, step: FlowStep): Long =
        StepClock.elapsed(
            now,
            StepClock.budgetStart(stepStartedAt, lastTapAt, step.waitedMs, WaitBudget.pauseInsideBudget(step))
        )

    private fun reportAttempt(
        eventId: String,
        stepId: String,
        attempt: Int,
        match: Match?,
        threshold: Double,
        waitedMs: Long,
        outcome: String,
        frames: Int,
        how: String
    ) {
        RunLedger.noteAttemptReadings(
            if (frameStampMs > 0L) SystemClock.elapsedRealtime() - frameStampMs else -1L,
            TemplateMatcher.lastColourSeparation
        )
        onAttempt?.invoke(
            eventId, stepId, attempt, match, threshold, waitedMs, outcome, frames, how,
            match?.chroma ?: -1.0
        )
    }

    /** True once the run has asked whether its mode may be played unattended. */
    private var lossChecked = false

    /** Consecutive frames of another app's screen, and whether the line about it has been said. */
    private var foreignFrames = 0
    private var foreignLogged = false

    /** How many frames of a foreign screen before the run stops. Five is about a second at this app's rate. */
    private val foreignLimit = 5

    /** The game's package, read once: it is a file read and the gate runs on every frame. */
    private var gamePackageCache: String? = null

    private fun gamePackage(): String =
        gamePackageCache ?: runCatching { AutoRecord.gamePackage(context) }.getOrDefault("")
            .also { gamePackageCache = it }

    /**
     * Whether this frame is a picture of the game and not of something else.
     *
     * The matcher never asked whose screen it was looking at. It reads the whole display and the scale chain
     * exists to find a picture at another size, so a thumbnail of a taught step on the app's own gallery page was
     * a match - and a press there edits or deletes that step. When he alt-tabs away the run used to time out
     * fifteen seconds later and blame the event.
     *
     * Fail open, always: an empty report means the service has not said where he is, and an unknown package must
     * never stop a run - the accessibility service reports nothing for some OEM windows, and a wrong stop costs the
     * whole run while a stray frame costs nothing.
     */
    private fun gameInFront(): Boolean {
        val front = com.fishbot.capture.ForegroundApp.current
        if (front.isBlank()) return true
        if (front == context.packageName || front.startsWith(context.packageName + ".")) return false
        val game = gamePackage()
        if (game.isBlank()) return true
        return AutoRecord.isTheGamePackage(context, front)
    }

    /** The app's own pictures for this run, built once and capped: the census's whole input. */
    private var knownCache: List<Pair<String, Bitmap>>? = null

    /** How many known pictures one census may look for. Enough to recognise a screen, cheap enough to run once. */
    private val knownCap = 30

    /**
     * Every picture the app knows on this run: the entries of the flow's events and the current event's steps.
     *
     * Built once, capped at [knownCap]: decoding is the expensive half and the census runs on the capture
     * thread. This is the question the run never asked - «is this screen mine at all» - and it is the one that
     * tells an ad or a level-up from a step that stopped matching.
     */
    private fun knownPictures(): List<Pair<String, Bitmap>> {
        knownCache?.let { return it }
        val out = ArrayList<Pair<String, Bitmap>>()
        for ((path, label) in knownLabels(flow.events, current, knownCap)) {
            template(path)?.let { out.add(label to it) }
        }
        knownCache = out
        return out
    }

    /** What a census found: how many of the app's pictures are on the frame, the best score, and which one. */
    private class Census(val hits: Int, val best: Double, val seen: String)

    /**
     * How many known pictures are on this frame, the best score any of them reached, and the name of the one
     * that did best.
     *
     * The name is the point of the second half: "the step is missing" is one fact and "the step is missing on
     * the screen that belongs to «صيد»" is the one he can act on, because it says where the run actually is.
     */
    private fun census(screen: Bitmap): Census {
        val look = TemplateMatcher.Screen(screen)
        var hits = 0
        var best = -1.0
        var seen = ""
        for ((label, picture) in knownPictures()) {
            val match = try {
                find(look, picture, null, MatchThreshold.CENSUS)
            } catch (e: Throwable) {
                null
            } ?: continue
            if (match.score < MatchThreshold.CENSUS) continue
            hits++
            if (match.score > best) {
                best = match.score
                seen = label
            }
        }
        return Census(hits, best, seen)
    }

    /** A press whose declared effect is still being looked for. */
    private class PendingEffect(
        val eventId: String,
        val stepId: String,
        val before: EffectSample,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val at: Long,
        /** Whether the step promised this press would change anything. It decides the word, not the watching. */
        val declared: Boolean,
        /**
         * True once the phone's callback says this press was cancelled.
         *
         * The effect line is settled at the end of its own window - up to 2.5s after the press - and
         * [GestureOutcome] is a single flag about the last gesture, cleared by the judgment that comes
         * before that. So the fact is carried on the press itself, or it is gone by the time the line is
         * written.
         */
        var cancelled: Boolean = false
    )

    private var pendingEffect: PendingEffect? = null

    /**
     * Starts watching a press, whether or not its step declared anything.
     *
     * Every press is watched. It used to be only a declared step, and no taught row declares anything - a
     * teach records a picture and a tap - so every press he made on a row he taught was written as
     * `unchecked`, [checkEffect] had nothing to settle, and the whole reading existed on the mode and
     * profile paths alone. Watching everything is what makes the reading cover the rows he actually runs.
     *
     * The region is the picture's own box on the frame the press was aimed from, read the same way the next
     * frames will be, so the comparison is between the same patch of screen before and after - not between
     * the picture and the screen, which is what the matcher already did and what a change of art would
     * break. What the declaration still decides is the word the line is written with (see [effectWord]).
     */
    private fun watchEffect(event: FlowEvent, step: FlowStep, match: Match, screen: Bitmap, nowMs: Long) {
        // The press before this one, if it is still being watched, is settled here before the slot is
        // reused. It used to be overwritten in place: on a fast row - the dead-tap gap is 700ms and a
        // repeat step presses again inside the 2500ms window - most presses left no effect line at all,
        // so the reading covered only the last press of a cluster and the three-press sentence was built
        // from whichever presses happened to be last. Unchecked is the honest word for it: the press was
        // cut short by the next one, not by the screen, and nothing was judged.
        settlePendingEffect("overlapped")
        // Our own window moved off the press just now, so the screen this press is read against changed
        // before the finger moved: the comparison would see the bubble and call it the press's effect.
        // Written as unchecked, the one word the reading counts neither way, because nothing about the
        // game was measured. Read and cleared for every press, so it cannot mark the next one.
        if (TapGate.takePressMovedOurWindow()) {
            RunLedger.effect(
                context, nowMsForLedger(), event.id, step.id, StepEffect.NONE_WORD, -1.0, -1L,
                why = "moved"
            )
            return
        }
        // A declaration the app filled in at teach time is not a promise about the game, so it is not
        // read as one: its press is reported as an observation, and a control that legitimately does not
        // repaint never reads as a row that has stopped working.
        val declared = step.effect == StepEffect.CHANGED && !step.effectDefaulted
        val before = effectSampler.of(screen, match.x, match.y, match.width, match.height)
        if (before == null) {
            // The box could not be read on this frame: nothing was measured, and that is written as such -
            // never as a pass and never as a press that did nothing.
            RunLedger.effect(
                context, nowMsForLedger(), event.id, step.id, StepEffect.NONE_WORD, -1.0, -1L,
                why = "blind"
            )
            return
        }
        pendingEffect =
            PendingEffect(event.id, step.id, before, match.x, match.y, match.width, match.height, nowMs, declared)
    }

    /**
     * Writes down a press that will never be judged, as unchecked, and clears the slot.
     *
     * Called when another press lands on top of it. The alternative is what the single slot did before:
     * drop the earlier press without a line, which loses the measurement and lets the three-press
     * sentence read presses that are not the last three.
     */
    /**
     * Looks at the region of a pending press on each frame, until it has changed or its window ran out.
     *
     * Never stops the run: a press that did nothing is worth writing down, and an app that stops on it would
     * stop on every screen where the visible result is somewhere other than under the finger.
     */
    private fun checkEffect(screen: Bitmap, nowMs: Long) {
        val pending = pendingEffect ?: return
        val waited = nowMs - pending.at
        if (waited < MatchThreshold.EFFECT_SETTLE_MS) return
        if (pending.cancelled) {
            // The phone cancelled the gesture, so nothing was pressed and there is nothing to measure.
            // Written as unchecked, which is the one word the reading counts neither way: «unchanged»
            // here would be a press the run never made counted towards the row's «its presses stopped
            // changing anything» flag, and that flag is a sentence about his row.
            val (fromPrint, toPrint) = effectPrints(screen)
            RunLedger.effect(
                context, nowMsForLedger(), pending.eventId, pending.stepId,
                settledEffectWord(pending.declared, changed = false, cancelled = true), -1.0, waited, fromPrint, toPrint,
                why = "cancelled"
            )
            log("الدوسة اتلغت من الموبايل — مفيش أثر يتقاس على ${pending.stepId}")
            pendingEffect = null
            return
        }
        // The two pictures this reading compares have to be close enough together to be about the press.
        // The check only ever asked whether enough time had passed - never how much did - so on a phone
        // at one frame a second the pair spanned a full second of game: a fish swimming or a list
        // scrolling was read as the press's effect, and an effect that came and went inside that second
        // was read as nothing. Three of those accuse the row of a fault it does not have. Past twice the
        // settle, the honest word is unchecked - counted neither way - and `waited=` on the line says why.
        if (waited > MatchThreshold.EFFECT_SETTLE_MS * 2) {
            val (fromPrint, toPrint) = effectPrints(screen)
            RunLedger.effect(
                context, nowMsForLedger(), pending.eventId, pending.stepId,
                StepEffect.NONE_WORD, -1.0, waited, fromPrint, toPrint, why = "spread"
            )
            log("أثر الدوسة ماتقاسش: ${pending.stepId} — الفريمين بينهم ${waited}ms")
            pendingEffect = null
            return
        }
        val now = effectSampler.of(screen, pending.x, pending.y, pending.width, pending.height)
        if (now == null) {
            // Blind here too, and this is the common half: the box leaves its place after a press, so the
            // frame being judged is the one that cannot be read. Written without the word, the reasons did
            // not sum to `unchecked N` and `· blind` printed 0 on the day the camera was blind - the exact
            // sentence this section exists to prevent.
            val (fromPrint, toPrint) = effectPrints(screen)
            RunLedger.effect(context, nowMsForLedger(), pending.eventId, pending.stepId, StepEffect.NONE_WORD, -1.0, waited, fromPrint, toPrint, why = "blind")
            pendingEffect = null
            return
        }
        val delta = pending.before.difference(now)
        if (!delta.isNaN() && delta >= MatchThreshold.EFFECT) {
            val (fromPrint, toPrint) = effectPrints(screen)
            RunLedger.effect(
                context, nowMsForLedger(), pending.eventId, pending.stepId,
                effectWord(pending.declared, changed = true), delta, waited, fromPrint, toPrint
            )
            log("أثر الدوسة اتشاف: ${pending.stepId} (${String.format(java.util.Locale.US, "%.2f", delta)})")
            pendingEffect = null
        } else if (waited >= MatchThreshold.EFFECT_WINDOW_MS) {
            val (fromPrint, toPrint) = effectPrints(screen)
            RunLedger.effect(
                context, nowMsForLedger(), pending.eventId, pending.stepId,
                effectWord(pending.declared, changed = false), delta, waited, fromPrint, toPrint
            )
            log(
                "أثر الدوسة مش اتشاف: ${pending.stepId} " +
                    "(${String.format(java.util.Locale.US, "%.2f", delta)}) — كمّلت عادي"
            )
            pendingEffect = null
        }
    }

    /**
     * The two fingerprints an effect line carries, built where the line is written and nowhere else.
     *
     * They used to be built at the top of [checkEffect], before the decision. From EFFECT_SETTLE_MS to
     * EFFECT_WINDOW_MS - 300ms to 2500ms after every press - that ran on every frame the run was handed:
     * two full-frame reductions of the screen, each a createScaledBitmap down to 9x8 with bilinear
     * sampling, so the whole 1080x2400 frame read twice per frame, on the thread that feeds the bot its
     * pictures. Eleven frames inside one window, twenty-two reductions, for two numbers no decision
     * reads and one ledger line needs once. The first of the two is the touch frame's, which does not
     * change inside the window: it was the same number, recomputed every frame.
     *
     * Same values, same line: the print of the frame the line is written on, and the print of the frame
     * the touch landed on when there is one.
     */
    private fun effectPrints(screen: Bitmap): Pair<Long, Long> {
        // Zero when there is no touch frame, never the current screen standing in for one. beforeTouch is
        // null on the first press of every event after the first (nextEvent clears it) and whenever its
        // copy threw - and `beforeTouch ?: screen` made from= and to= the same bitmap, a Hamming distance
        // of 0, which is the strongest possible claim that two frames were identical about a frame the app
        // never kept. Those pairs are what calibrates the effect tolerance, and they biased it toward
        // "identical" on exactly the presses where nothing was captured - the direction that loosens the line.
        val fromPrint = beforeTouch?.let { runCatching { com.fishbot.capture.FramePrint.of(it) }.getOrDefault(0L) } ?: 0L
        val toPrint = runCatching { com.fishbot.capture.FramePrint.of(screen) }.getOrDefault(0L)
        return fromPrint to toPrint
    }

    /**
     * The stop for a run whose mode is loss-bearing, or null when it may run.
     *
     * A mode run's event ids are `path-<mode>` and `play-<mode>`; a taught row's are `rowpath:`/`rowplay:`
     * and carry no mode, so a row is never refused by a mode's word. The word itself comes from the
     * profile and nowhere else: this asks the catalogue and does not decide anything about his game.
     */
    private fun lossRefusal(): StopWhy? {
        val ids = flow.events.map { it.id } + listOfNotNull(directEvent?.id)
        val modeId = ids.firstNotNullOfOrNull { id ->
            when {
                id.startsWith("path-") -> id.removePrefix("path-")
                id.startsWith("play-") -> id.removePrefix("play-")
                else -> null
            }
        } ?: return null
        val mode = ModeCatalogue.modes(context).firstOrNull { it.id == modeId } ?: return null
        if (!mode.lossBearing) return null
        // The word itself when it is one this build does not know: a typo in the profile and a deliberate
        // stop must never read the same, or he reads both as the app refusing for no reason.
        val why = if (mode.riskUnknown) {
            "وضع عليه كلمة مش فاهمها «${mode.risk.take(RISK_WORD_MAX)}»"
        } else {
            "وضع متسجل إنه بيخسّر: ${mode.title}"
        }
        log("$why — مش هبدأ من غير إيده")
        return StopWhy.LOSS_RISK
    }

    /**
     * How long a hold has left, in the words the log line uses.
     *
     * Rounded up and never to zero: a hold with half a minute left is still a wait, and a number that
     * rounded to nothing on a line that also says «لسه متلعب من قريب» would contradict itself.
     */
    private fun waitWords(ms: Long): String {
        val minutes = (ms.coerceAtLeast(0L) + 59_999L) / 60_000L
        // The app's one rule for a count, not a copy of it. This said «2 دقايق» and «11 دقايق» - the
        // line is read on the log page and in the file he sends, and it was the last place in the app
        // counting minutes by hand. Counts.minutes answers «دقيقتين» and «11 دقيقة», and every other
        // count in the app already goes through it. The floor of one is the promise above: a hold with
        // half a minute left is still a wait, and «0 دقيقة» on a line that also says «لسه متلعب من
        // قريب» would contradict itself.
        return Counts.minutes(minutes.coerceAtLeast(1L).toInt())
    }

    private fun step(): FlowStep? = current?.steps?.getOrNull(stepIndex)

    /**
     * The queue's members: what the run may consider at all. Whether an event is on the screen, and
     * whether the app played it minutes ago, are questions the queue asks as it looks, not here.
     */
    /** Set once, so the sentence about a selection that shrank to nothing is said once. */
    private var pickCleared = false

    /**
     * Members whose entry picture is on disk and cannot be read, by member id, with the path that failed.
     *
     * A null from [template] means the file is missing or will not decode, and the sweep's `present` lambda
     * reads it as "not on this screen": the member goes into `scan.missing`, the report says «مش موجود
     * النهارده», and the page says there is nothing on the screen. The row is on the list; the file is what
     * is wrong. Kept here so the sentence he reads names the row's picture instead of the game.
     */
    private val unreadableEntry = HashMap<String, String>()

    /** Pictures whose failure has been said. One line per file, not one per sweep. */
    private val unreadableLogged = HashSet<String>()

    /** Rows whose unreadable picture has been named in the report. Said once, like the line above. */
    private val unreadableSaid = HashSet<String>()

    /**
     * What this run did with each event it touched, in the order it touched them.
     *
     * A run over a selection plays several events and each can end differently, and the only thing he
     * was told at the end was the last one's sentence - so two of three events could fail and the page
     * would read like a clean finish. Written where each event's outcome is decided, read once when
     * the run ends.
     */
    private val played = LinkedHashMap<String, String>()

    /**
     * The names, kept beside the ids.
     *
     * Keyed by id, not by name: nothing upstream keeps names unique - a row can be renamed onto another
     * row's name, and an unnamed row keys as "" - so two rows sharing a name collapsed into one entry
     * and a run of two read «خلص حدث واحد». The name is only what the sentence shows.
     */
    private val playedNames = HashMap<String, String>()

    /**
     * The events this run was asked to play, by id, in the order it was given them.
     *
     * The summary could only name what the run touched, so a selection run that stopped after two of
     * five said nothing about the three that never ran - and the button had just promised five. The
     * queue is built with the ids in hand, so they are kept here once.
     */
    private val asked = LinkedHashMap<String, String>()

    private fun noteEventPlayed(word: String) {
        current?.let {
            played[it.id] = word
            playedNames[it.id] = it.name
        }
    }

    /**
     * One line naming what played and what did not, or empty when the run touched one event.
     *
     * Empty for one event on purpose: its own sentence is already on the page, and a summary that
     * repeats it is noise. The reasons stay where they are - the stop's own sentence carries the why,
     * and this line names which events it was about.
     */
    fun sessionSummary(short: Boolean = false): String {
        // What the run was asked to play and never reached is part of the answer: a selection run that
        // stopped after two of five used to say nothing about the three, and the button had promised
        // five a minute earlier.
        val untouched = asked.filterKeys { it !in played }
        if (played.size + untouched.size <= 1) return ""
        val groups = linkedMapOf<String, MutableList<String>>()
        for ((id, word) in played) groups.getOrPut(word) { ArrayList() }.add(playedNames[id] ?: id)
        if (untouched.isNotEmpty()) groups.getOrPut("ملحقش") { ArrayList() }.addAll(untouched.values)
        // The endings that are neither a clean finish nor a failure, before the ones it never
        // reached: a run that walked an event and pressed nothing, could not confirm the stage, or was
        // a monitor pass got to it, and saying «ملحقش» about those was the summary contradicting the
        // row's own card.
        val order = listOf("تمام", "فشل", "وقف", "مش متأكد", "من غير دوسة", "مراقبة", "مراجعة", "ملحقش")
        // The names are what the card shows; the toast gets the counts, because Android trims a text
        // toast to two lines and a long selection would arrive cut in the middle of a name.
        val parts = order.mapNotNull { word ->
            groups[word]?.takeIf { it.isNotEmpty() }?.let {
                word + ": " + (if (short) it.size.toString() else it.joinToString("، "))
            }
        } + groups.filterKeys { it !in order }.map { (word, names) ->
            word + ": " + (if (short) names.size.toString() else names.joinToString("، "))
        }
        return "خلص " + com.fishbot.ui.Counts.events(played.size) + " — " + parts.joinToString(" · ")
    }

    /**
     * The ticked events this run can play, or null for "everything".
     *
     * The ids are matched against the events this run holds, because the stored set outlives the rows
     * it names: a row he deleted leaves its id behind, and a filter built from dead ids alone would
     * match nothing and play nothing.
     */
    private fun livePick(): Set<String>? {
        val ticked = com.fishbot.store.RunPick.ids(context)
        // A row still on disk but not in this run is a row that is benched: the flow carries only the
        // rows that may play. Clearing his ticks for one would wipe a choice he made for a temporary
        // state, and the sentence would call them gone while they sit on his list, one press from
        // coming back.
        val anyOnDisk = ticked.any { com.fishbot.store.EventRows.get(context, it) != null }
        return when (val pick = pickFor(
            ticked = ticked,
            here = flow.events.map { it.id }.toSet(),
            // Both shapes of a hand-picked row: the direct one, and the one the config carries
            // (`onlyEventId`). Either way he picked that row, and a filter from the boxes would take it
            // out of its own run.
            singleRow = stopWhenQueueEmpty || onlyEventId != null,
            anyOnDisk = anyOnDisk
        )) {
            is Pick.Only -> pick.ids
            Pick.Dead -> {
                if (!pickCleared) {
                    pickCleared = true
                    com.fishbot.store.RunPick.clear(context)
                    ModeRun.report("اللي علّمت عليهم مش موجودين — هيلعب كل الأحداث")
                }
                null
            }
            Pick.All -> null
        }
    }

    /**
     * The events this run may play, decided once.
     *
     * `livePick` clears the selection when nothing he ticked is left, so it must not run twice for one
     * run - and both the queue and the scan read the same answer from here.
     */
    private val allowThisRun: Set<String>? by lazy { livePick() }

    private fun buildQueue(): EventQueue {
        val allow = allowThisRun
        // Filtered here, which is what makes the boxes mean something: the queue is the list the scan
        // walks, so an event outside the selection is not looked for, not counted in «بدور على الأحداث
        // (n/N)» and never played.
        val members = flow.events
            .filter { allow == null || it.id in allow }
            .map { event ->
                QueueMember(
                    id = event.id,
                    name = event.name,
                    entry = event.entry,
                    broken = event.broken,
                    benched = EventStore.isBenched(context, event.id),
                    playedAt = state.playedAt(event.id)
                )
            }
        return EventQueue(members, onlyId = onlyEventId)
    }

    /**
     * Ends the run and leaves the screen to him. The event is marked محل نظر with the reason, and
     * nothing resumes on its own: a new run has to be started by hand.
     */
    /**
     * Stops the run for a reason he can act on: [why] carries both the cause and the next action, so
     * no call site can hand him a step id or a file name, and whether the event is blamed is a
     * property of the reason rather than something each caller has to remember.
     */
    /**
     * Ends the run cleanly: the same stop, with no failure written and nothing benched.
     *
     * The distinction is the whole reason this exists. abort() is for a run that went wrong - it notes the
     * failure against the event, and enough of those bench a row that worked. An empty screen, or a budget
     * spent between events, is not the event failing: it is the app finishing what it was asked to do, and
     * the row must be left alone.
     */
    private fun endRun(why: StopWhy) {
        log("خلص التشغيل: ${why.line()}")
        stopNow(why.line())
    }

    /**
     * What this run did, in the shape the row's file keeps.
     *
     * [EventStore.LastRun] has been written and read by everything except the one thing that knows the
     * answers: the store keeps it, the catalogue reads it, a test covers the round trip, and the runner
     * never passed it - so every stopped row could say why it stopped and not how far it got, and the
     * card's bar had no numbers to draw. The duration comes from the frame clock, like every other
     * deadline in this file, so a clock correction mid-run cannot turn into a negative or an invented
     * number.
     */
    private fun lastRun(
        event: FlowEvent,
        why: String,
        unconfirmed: Boolean = false,
        /**
         * Whether the run reached the end of the path.
         *
         * The step index never moves past the last step, so a finished three-step path was stored as
         * 2/3 and every clean run read as one that stopped short - the report's row line said «2/3»
         * and its header counted no run as finished at all. A stop is still the index it stopped at.
         */
        finished: Boolean = false
    ): EventStore.LastRun = EventStore.LastRun(
        at = System.currentTimeMillis(),
        // Played time, not wall time: the card is what he judges a run by, and the pause a call put
        // in the middle of it is not time the bot played.
        ms = RunClock.playedMs(lastNowMs, runStartedAt, awayMs + teachMs),
        // The total above includes the pause; this is the part of it the world was away for. It is
        // already subtracted from both budget checks and was never written anywhere, so a run stopped
        // by time after a three-minute call read exactly like one that spent ten minutes pressing.
        away = awayMs,
        // Beside the away time, never inside it: the game was in front for every one of these minutes.
        teach = teachMs,
        done = if (finished) event.steps.size else stepIndex.coerceAtMost(event.steps.size),
        of = event.steps.size,
        tries = presses,
        first = firstTrySteps,
        why = why,
        skipped = skippedSteps,
        unconfirmed = unconfirmed
    )

    /**
     * The app itself threw on the frame path, more times in a row than a frame is allowed to.
     *
     * Said once and it blames nothing: the row did nothing wrong, and a streak from a crash in the app is
     * a row benched for the app's own mistake.
     */
    fun appBroke(reason: String) {
        if (aborted || finished) return
        abort(reason, blamesTheEvent = false)
    }

    private fun abort(why: StopWhy) {
        abort(why.line(), why.blamesTheEvent)
    }

    private fun abort(reason: String, blamesTheEvent: Boolean = true) {
        if (aborted) return
        stepWait.end()
        // The note is written here, once, and the stop is a separate call: an event that fails and a
        // run that stops must never both count the same failure.
        //
        // The pointer is written on every stop, blamed or not: which step the run stopped at is what he needs to
        // repair it, and that is true whether the step broke or the phone lost the file. The flag decides only
        // whether the stop counts against the event - it used to decide both, so an app-caused stop lost the one
        // thing that would have told him where to look.
        current?.let { event ->
            // The failing step's visit is written here, before the note. failEvent does this and abort
            // did not, and abort is the path every single-event run takes - the events list's run
            // button, a run started by name, the last event of a queue. So the failure he watched on a
            // row he was testing by hand left no record at all: the card read as never tried, and the
            // adaptive bar got no evidence from the failures he actually saw. saveRecord's own
            // visitWritten guard makes this a no-op where the visit was already written.
            step()?.let { failing -> saveRecord(event, failing) }
            resetVisit()
            EventStore.noteFailure(
                context, event.id, reason, stepIndex + 1, event.steps.size,
                lastRun = lastRun(event, reason),
                counts = blamesTheEvent
            )
            // Same line as failEvent writes, on the path every single-event run takes. Written here
            // rather than in both places at once: failEvent reaches abort for those runs, so this is
            // the one write for them and there is no line written twice for one failure.
            RunLedger.eventFailed(
                context, nowMsForLedger(), event.id, presses, stepIndex + 1, event.steps.size, reason,
                pass = if (monitorOnly) "monitor" else if (rehearsal) "rehearsal" else "",
                // The same verdict the note above carries: a stop the phone caused is not a row that
                // broke, and the day's line must not charge it to one.
                blamed = blamesTheEvent
            )
            // A rehearsal that stops is information, not silence. The flag stays set - a verdict that was never
            // reached is not a verdict - but the row now says which of the two it is: waiting to be rehearsed, or
            // rehearsed and stopped at a step. Without this line he cannot tell "the repair was never watched" from
            // "it was watched and it failed at step 3", and those call for different work.
            if (rehearsal) {
                val total = event.steps.size
                val reached = (stepIndex + 1).coerceAtMost(total)
                runCatching {
                    EventStore.markReview(context, event.id, "rehearsal stopped at $reached/$total: $reason")
                }
                log("المراجعة: ${event.name} وقفت عند خطوة $reached من $total — $reason")
            }
        }
        stopNow(reason)
    }

    /** The stop itself: the gate closes, the status says why, and the caller's stop runs. */
    private fun stopNow(reason: String) {
        if (aborted) return
        // The press the run was still watching is settled here too, beside the three other doors that
        // end a run: a dead tap stops with SCREEN_STILL, and without this the very press that caused
        // the stop left no effect line - so the ledger held one fewer watched press than the run made
        // and the three-press sentence counted the wrong three.
        settlePendingEffect()
        // What the run asked the phone to do, and what actually left it, said at the one funnel every
        // stop goes through - which is where the log is read from. Two numbers that were already in
        // memory and nowhere else: the presses the run counted, and the dispatches the gate counted.
        val asked = pressLine()
        if (asked.isNotEmpty()) log(asked)
        // Nothing is being waited for once the run is over.
        stepWait.end()
        aborted = true
        isAborted = true
        TapGate.close(reason)
        noteEventPlayed("وقف")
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
        // The verdict decides whether this counts against the row. It used to default to true here, so
        // every stop declared blamesTheEvent = false - the slow phone, the unknown screen, the notice,
        // the ambiguous picture - still moved the streak and benched the row after three. abort() has
        // always passed it; this path never did.
        EventStore.noteFailure(
            context, event.id, why.line(), stepIndex + 1, event.steps.size,
            lastRun = lastRun(event, why.line()),
            counts = why.blamesTheEvent
        )
        // The ledger's own count of the failure, beside the note that keeps it on the row. Until this
        // line existed a failed event was invisible to the day's event count: it writes no event=done,
        // so a day of twelve events where eight failed read as a day of four.
        RunLedger.eventFailed(
            context, nowMsForLedger(), event.id, presses, stepIndex + 1, event.steps.size, why.line(),
            pass = if (monitorOnly) "monitor" else if (rehearsal) "rehearsal" else "",
            blamed = why.blamesTheEvent
        )
        noteEventPlayed("فشل")
        log("فشل ${event.name}: ${why.line()} — بكمل على غيره")
        if (eventFailures >= MAX_EVENT_FAILURES) {
            stopNow(why.line())
            return
        }
        current = null
        // Reset with the event: finishEvent credits a run as a success on presses > 0, so a carried
        // count would credit the next event for presses the failed one made.
        presses = 0
        // And the retry ladder and any press still being watched belong to the event that just failed.
        stepRetries = 0
        settlePendingEffect()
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
    /**
     * Closes one popup if the screen has one, and says whether it did.
     *
     * The same body that used to sit after the phase dispatch, with one difference that matters: it now
     * runs in DISCOVER too, where the run presses nothing else at all. A game's daily-reward, welcome-back
     * or ad popup arrives exactly when the game opens, which is when a run is discovering - and without
     * this the run waited out its budget on a screen it could have cleared in one tap.
     *
     * Nothing here is attributed to an event or a step when there is none: the line names the popup, not
     * a step the run was never on.
     */
    private fun dismissPopupIfAny(
        nowMs: Long,
        screen: Bitmap,
        /** The frame's own tap: the gate and the dispatch both live in onFrame, so it is handed in. */
        tap: (Float, Float) -> Boolean
    ): Boolean {
        // One read of the tree, taken before the freshness and the package are judged: they are facts about the
        // same screen as the nodes and the clickable count below, and reading them from separate accessors let a
        // tree published between the two hand this gate the game's freshness beside another app's nodes - the one
        // state in which it can press «تم» on a screen that is not the game.
        val tree = com.fishbot.capture.TreeSnapshot.taken()
        if (!treeUsable(tree)) return false
        val nodes = tree.nodes
        // The gate presses things he never taught, and it cannot tell a reward from a challenge: both
        // are a small «تم» in the same corner. So the dialog's own words are read before anything is
        // pressed. A screen that asks him to prove himself is neither dismissed nor acknowledged - the
        // run stops and says what it saw, because a bot that taps through an account challenge and
        // carries on farming is the one behaviour that reads as contempt. Deliberately outside the
        // dismissal budget below: a challenge that arrives as the twenty-first dialog is the one that
        // matters most, and this check presses nothing, so there is nothing to ration.
        val notice = PopupGate.notice(nodes)
        if (notice != null) {
            log("اللعبة طلبت حاجة: $notice")
            abort(StopWhy.NOTICE)
            return true
        }
        // A sheet that asks for money is not a popup to dismiss. «تم» on it is the confirm, and a run
        // that pressed it bought the next entry with his gems. The gate refuses such a screen too; this
        // is where the refusal becomes a stop with a reason he can act on, instead of a run that waits
        // for a step that will never come.
        if (PopupGate.purchaseOffered(nodes)) {
            // Kept as a picture as well, because the words that proved it are the one thing this game does not
            // give Android: the next time this sheet appears the tree may be empty and a guard that reads words
            // will be blind. The card shows him this frame and the button he marks from it goes into the same
            // guard the ticket button uses - his hand, because which control confirms the purchase is not
            // something the app can know without the text it just lost.
            runCatching {
                UnknownScreen.note(
                    context,
                    current?.id.orEmpty(),
                    step()?.id.orEmpty(),
                    screen,
                    nodes.mapNotNull { it.text?.trim() }.filter { it.isNotEmpty() }.distinct().take(8),
                    nowMs,
                    current?.name.orEmpty()
                )
            }
            abort(StopWhy.PURCHASE_OFFER)
            return true
        }
        // A dialog asking to spend something is not a popup to dismiss either, and «تم» on it is the spend.
        // Its own reason rather than the purchase one: he is not being asked to buy, he is being asked to pay
        // with what he already has.
        if (PopupGate.spendOffered(nodes)) {
            abort(StopWhy.SPEND_ASKED)
            return true
        }
        // Node bounds are screen pixels and the frame is the screen divided by screenScale, so the gate
        // is given the screen: with the frame's own size the "quarter of the screen" cap came out at an
        // eighth, and a wide «لاحقا» was never dismissed.
        val popup = PopupGate.find(
            nodes,
            (lastScreenWidth * scaleX).toInt(),
            (lastScreenHeight * scaleY).toInt(),
            // The tree's own count of clickable nodes, not the count of the ones that carry words: a
            // button drawn as an image is clickable and stored nowhere, and counting the stored list made
            // a two-button dialog read as a screen with one button - the confirm rule's whole condition.
            tree.clickable
        )
        // The cap's own words are that past this the screen is the popup, not a step - and until now
        // nothing said so: the check sat above this line and returned false, so the run went on looking
        // for a step under a dialog it had already decided not to dismiss, the step timed out, and the
        // row took the blame for a screen it never reached. Checked here, where it is known that a popup
        // is actually there, and said in his own sentence: close it by hand and run again.
        if (popup != null && !PopupGate.canDismiss()) {
            abort(StopWhy.POPUP_ABOVE)
            return true
        }
        // A confirm word that was on screen beside other clickables: the gate refused it on purpose,
        // and the log says so rather than letting a stopped run look like a mystery.
        if (popup == null) {
            if (PopupGate.blockedConfirm.isNotEmpty() && PopupGate.blockedConfirmAlone) {
                // A tree holding nothing but a confirm: the screen's question is pixels, and the app cannot
                // read it. Carrying on to look for a step behind this dialog is what made the step time out
                // and the row take the blame for a screen nothing had read. The frame is kept, so the card
                // that asks him to mark the button has the picture it needs.
                runCatching {
                    UnknownScreen.note(
                        context,
                        current?.id.orEmpty(),
                        step()?.id.orEmpty(),
                        screen,
                        emptyList(),
                        nowMs,
                        current?.name.orEmpty()
                    )
                }
                log("فيه دايلوج بزرار واحد «${PopupGate.blockedConfirm}» ومفيش كلام يتقري — مش هدوس")
                abort(StopWhy.UNREAD_DIALOG)
                return true
            }
            if (PopupGate.blockedConfirm.isNotEmpty()) {
                // And it is a stop, not a note in the log. The gate refused a confirm on a screen that
                // holds other buttons, which is a dialog asking him to choose; carrying on left the run
                // looking for a step under that dialog, the step timed out, and the row took the blame
                // for a screen it never reached. POPUP_ABOVE is the reason for exactly this: something
                // is over the game, the app will not press it, and one press of his closes it.
                log("شفت «${PopupGate.blockedConfirm}» ومعاها زراير تانية — مش هدوس عليها")
                abort(StopWhy.POPUP_ABOVE)
                return true
            }
            return false
        }
        val (px, py) = PopupGate.centreOf(popup)
        // The same gate a step's tap goes through: the minimum gap, the per-minute budget and the
        // dispatch stamp. Twenty dismissals back to back at a 200ms frame gap were invisible to the
        // dead-tap watchdog and to the budget, and the frame the next step was read against still had
        // the popup in it.
        // The same gate a step's tap goes through, and for the same reason it is asked *why*: a
        // dismissal inside the 700ms window of the step that opened the popup is ordinary - that is
        // when popups appear - and reading the refusal as "did not dismiss" made the runner fall
        // through to look for a step on a screen that still had a popup over it. Too soon and
        // monitor-only are waits; only a gate closed under a live run stops the run.
        val popupRefusal = TapGate.allowWhy(nowMs, repeatStep = true)
        if (popupRefusal != TapGate.Refusal.NONE) {
            if (popupRefusal == TapGate.Refusal.NOT_ARMED) {
                log("قفل النافذة مش مسموح (NOT_ARMED) — بوقف")
                abort(StopWhy.TAP_REFUSED)
            }
            return false
        }
        if (tap(px, py)) {
            // The popup dismissal is a gesture the app made, so it belongs on both run-level counts - and
            // on neither of the step's: `presses` is the step press and it is what decides whether the
            // event played. It goes through the same exit gate as every other gesture, so leaving it off
            // the asked side made the press line read «طلبت 3 · طلع منهم 4» with no third number, and the
            // end seam (which writes TapGate.dispatched) agreed with the taken side: the only side out of
            // step was «طلبت».
            pressTally.press()
        } else return false
        rememberTouch(screen)
        PopupGate.landed(nowMs)
        // The step's clock restarts, so the dismissal cannot be read as a step that timed out. With no
        // step in front there is nothing to restart and nothing to blame.
        stepStartedAt = nowMs
        status = "قفلت نافذة (${PopupGate.dismissals})"
        // The clickable count goes into the line: a dismissal on a screen with one clickable thing
        // is a different event from one on a screen with nine, and the log is the only place that
        // difference is ever recorded.
        log("قفلت نافذة: ${popup.text.trim()} (${PopupGate.lastClickables} زرار)")
        return true
    }

    private fun discover(screen: Bitmap, frameScreen: TemplateMatcher.Screen, now: Long) {
        if (!sweeping) {
            // The scan's answer is a pure function of the frame and the taught pictures, so an unchanged
            // screen does not need to be searched again: the frames are compared on the same 24x48 sample the
            // dead-tap check uses, and a screen whose worst cell has not moved beyond the noise floor is
            // skipped. This is the one periodic cost he pays for every fifteen seconds of doing nothing, and
            // it is between one and four seconds of work on a weak phone when it does run.
            val sample = try {
                ScreenDiff.sampleFrame(screen)
            } catch (e: Throwable) {
                null
            }
            if (sample != null) {
                val floor = com.fishbot.capture.NoiseFloor.threshold()
                val needed = ScreenDiff.scanNeeded(lastScanSample, sample, floor)
                lastScanSample = sample
                if (!needed) {
                    phase = Phase.RESCAN
                    log("الشاشة زي ما هي — مش بعمل سكان تاني")
                    return
                }
            }
            // A sweep can span frames. Looking for one event's picture is a full walk of the frame, so
            // sweeping every event on one frame was a stall that grew with every event he taught - on the
            // thread that feeds frames, which is why the reader drops looks and the fps counter collapses
            // exactly while the bot is looking for work. A frame looks at a few events and answers the rest
            // from what the sweep already learned; only the frame that finishes the sweep decides.
            sweepSeen.clear()
            sweepPlaces.clear()
            sweepNear.clear()
            sweeping = true
        }
        // This frame's own Screen, not a new one. A sweep spans frames by design - up to two looks a
        // frame - and it used to build a Screen per frame: the frame's brightness array plus the grid
        // built from it, 2.5MB and two passes over the capture's 633,600 pixels, on every frame of the
        // one phase that runs for fifteen seconds at a time. The frame is already read through one
        // Screen by the runner (heldLook, rebound at the top of onFrame), and every event's entry
        // picture is still looked for on the same frame it was read from.
        val look = frameScreen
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
                        when {
                            // Found: kept with its placement, because two members recognised on one
                            // frame are compared with each other before either is played.
                            there != null && there.score >= MatchThreshold.STEP -> {
                                sweepSeen[member.id] = true
                                sweepPlaces[member.id] = there
                                true
                            }
                            // A refusal for two twins is not an answer: the member stays unanswered so
                            // the sweep asks again next frame instead of caching a "no" it cannot know.
                            RunnerSearch.refusedAsAmbiguous() -> null
                            else -> {
                                // Entry pictures that did not clear the step line but were still
                                // recognised: the list was redrawn, the event is there, and nothing
                                // will ever offer it again until he re-teaches a picture nothing told
                                // him about.
                                if (there != null && there.score >= MatchThreshold.CENSUS) {
                                    sweepNear[member.id] = there.score
                                }
                                sweepSeen[member.id] = false
                                false
                            }
                        }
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
            //
            // Asked of the day's status, not of the failure streak. The streak only moves when a stop counts,
            // and the runner passes counts = why.blamesTheEvent - so every blameless stop (a lost picture, a
            // screen that stayed put, a stage that never closed, the phone dropping a file) left the streak at
            // zero and got the full half hour. That is backwards: a blameless stop is the one the app most
            // wants retried at once. HoldPolicy was written for exactly this question and had no caller; this
            // is its one-line wire.
            // The row's own finish, not the day's word: the word rolls at midnight and the hold was
            // read off it, so a run that crossed midnight walked back into what it had just finished.
            holdOf = { member -> HoldPolicy.held(state.finishedAt(member.id), member.playedAt) },
            // The events he ticked in the list, counted against the events this run actually has. Null
            // when he ticked none, which is every event - and also when the rows he ticked are gone, so
            // a selection that shrank to nothing plays everything instead of playing nothing. A run
            // that quietly does nothing looks exactly like the app being broken, and that is said once
            // rather than every sweep.
            allow = allowThisRun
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
        // What he was asked to play, taken from the queue's own answer to that question - the ordered
        // members, not every member the queue holds. A benched row, or one resting inside its cooldown,
        // is a report the queue makes and not a run order, and counting it here put it under «ملحقش» at
        // the end: he read that as the run stopping short and went looking at the run instead of the row.
        if (asked.isEmpty()) for (member in scan.queue) asked[member.id] = member.name
        // The rescan timer is anchored to the frame the sweep finished on, not the one it started on:
        // a sweep that took four frames would otherwise have its next one due one frame earlier.
        lastScanAt = now
        // Two recognitions the matcher could not tell apart are neither of them played. Choosing the first in
        // list order is the coin flip this refuses, and the guard that would catch the wrong choice fires
        // after the tap, inside the wrong event.
        tieOf(scan.queue, sweepPlaces)?.let { (a, b) ->
            if (a == b) {
                log("«$a» بيتعرف من حاجتين على نفس الشاشة — مش هختار")
            } else {
                log("«$a» و«$b» بيتعرفوا من نفس الشاشة — مش هختار")
            }
            status = "حدثين شبه بعض — هستنى شاشة أوضح"
            phase = Phase.RESCAN
            return
        }
        if (scan.benched.isNotEmpty()) {
            log(
                "موقوف لحد ما تعتمده: ${scan.benched.joinToString(", ")} — فشل " +
                    "${EventStore.FAILS_TO_BENCH} مرات ورا بعض"
            )
        }
        if (scan.broken.isNotEmpty()) {
            // A shared step the path needs is gone: the event is named, never played around.
            log("وقفان لحد ما خطوة ترجع: ${scan.broken.joinToString(", ") { "${it.name} (${it.broken})" }}")
        }
        if (scan.cooling.isNotEmpty()) {
            // The hold is counted from the finish, which is the basis the queue uses ([HoldPolicy.held]), so the
            // rule is 30 minutes but the wait rarely is: a scan that came 28 minutes into a hold used to say
            // «هستنى 30 دقيقة» and leave him expecting half an hour for two minutes of waiting. The line now says
            // when the soonest of them frees up, which is the moment this run will offer it again - and it says it
            // from the same moment the queue does, or a long run would be held for twenty-nine more minutes while
            // the line said four.
            val left = flow.events
                .filter { it.id in scan.coolingIds }
                .map { event ->
                    holdLeftMs(
                        finishedAt = state.finishedAt(event.id),
                        playedAt = state.playedAt(event.id),
                        now = now,
                        cooldownMs = COOLDOWN_MS
                    )
                }
                .minOrNull()
            val rest = left?.let { " — أرجع لهم بعد ${waitWords(it)}" } ?: ""
            log("لسه متلعب من قريب: ${scan.cooling.joinToString(", ")}$rest")
        }
        // An event the day says is unfinished is not "missing today": it is cut off in the middle, and the
        // reason its entry picture is not on the screen is that the game is still sitting on its stage. Saying
        // «مش موجود النهارده» there leaves him with silence about a row that is fine.
        val cutOff = flow.events.filter { ev ->
            // By id, like the line below it. Two rows can share a name, so a name selected both: a row on
            // the screen whose step was left unfinished by an earlier run entered cutOff while it was fine,
            // and he was told «مقطوع في نصه — افتح اللعبة وكمّل» about a row that needed nothing, while the
            // row that really was missing got no line at all.
            ev.id in scan.missingIds && state.inProgressStep(ev.id) != null
        }
        // A picture that cannot be read is not an event that is not on the screen. It gets its own words,
        // its own line and its own sentence on the page, and it is kept out of «مش موجود النهارده» so one
        // row is not described twice - the same rule [cutOff] already follows.
        val unreadable = flow.events.filter { ev -> unreadableEntry.containsKey(ev.id) && ev.id in scan.missingIds }
        // Excluded by the ROW, not by its name. Two rows can share a name - the name dialog lets him type
        // one that exists and the rename path does not refuse it - so excluding by name took out every row
        // called «صيد» because one of them was cut off: the other never appeared in «مش موجود النهارده»
        // and he learned about a picture to replace instead of a row that was not on the screen. Same root
        // cause as the session summary's, fixed there by keying on the id; this site did not get it.
        // The list stays names, so the log and the status lines read as they did - but the SELECTION is by id.
        // b8f3205e made the exclusion by id and left this side on names, so two rows called «صيد» with one of
        // them off screen still matched both: the name was said twice and the row that was on the screen was
        // reported missing. Both sides of the condition use the same key now.
        val plainMissing = flow.events.filter { ev ->
            ev.id in scan.missingIds &&
                cutOff.none { it.id == ev.id } && unreadable.none { it.id == ev.id }
        }.map { it.name }
        if (cutOff.isNotEmpty()) {
            log("مقطوع في نصه: ${cutOff.joinToString(", ") { it.name }} — افتح اللعبة وكمّل الخطوة")
        }
        if (plainMissing.isNotEmpty()) log("مش موجود النهارده: ${plainMissing.joinToString(", ")}")
        // The other fact, in its own words: a row with no entry picture is not off screen, it can never be
        // recognised, and the fix is his to make.
        if (scan.blind.isNotEmpty()) {
            log("مفيش صورة بتعرّفه: ${scan.blind.joinToString(", ")} — علّم صورة البداية للصف ده")
        }
        // Said once, with the names: the one fault whose whole fix is his, and the one that otherwise reads
        // as a game that does not have his event.
        if (unreadable.isNotEmpty()) {
            val fresh = unreadable.filter { unreadableSaid.add(it.id) }
            if (fresh.isNotEmpty()) {
                log("صور الأحداث مش بتتقرا: ${fresh.joinToString(", ") { it.name }} — بدّلها")
            }
        }
        // Said once, with the number: a picture that is recognised but under the line is stale art, and that is a
        // different fact from an event that is not on this screen today. Below the census floor there is nothing to
        // say and nothing is said.
        if (sweepNear.isNotEmpty()) {
            val named = flow.events.filter { sweepNear.containsKey(it.id) }.map { it.name to sweepNear[it.id]!! }
            if (named.isNotEmpty()) {
                log(
                    "صور الدخول بقت قديمة: " + named.joinToString(" · ") { (name, score) ->
                        "«$name» جابت ${String.format(java.util.Locale.US, "%.2f", score)}"
                    }
                )
            }
        }
        if (scan.nothingToTake) {
            phase = Phase.RESCAN
            // What is left cooling, for the wait in RESCAN: this is the one state where waiting is the right answer,
            // because the queue will offer that event again the moment its hold runs out.
            coolingIds = scan.coolingIds
            // Said as what it is. The screen can hold nothing of his, or the only thing on it can be
            // an event this bot played minutes ago: the old line called both an empty screen.
            status = when {
                cutOff.isNotEmpty() -> "مقطوع في نصه — افتح اللعبة وكمّل"
                unreadable.isNotEmpty() -> "صور الأحداث مش بتتقرا — بدّلها"
                sweepNear.isNotEmpty() -> "صور الدخول بقت قديمة — بدّلها"
                scan.missing.isEmpty() && scan.cooling.isNotEmpty() -> "لسه متلعب من قريب — هستنى"
                // Before the last branch: a row that can never be recognised is the reason nothing is playable, and
                // «مفيش أحداث ظاهرة» sends him to look at a screen that is fine.
                scan.blind.isNotEmpty() -> "حدث من غير صورة بداية — علّمه تاني"
                else -> "مفيش أحداث ظاهرة — بستنى"
            }
            log("مفيش حاجة ألعبها دلوقتي — هعمل سكان تاني بعد ${idleRescanMs / 1000} ثانية")
            // The one moment the hub can be looked at: the queue is empty, so nothing is being pressed, and the
            // screen is the list. One pass per run, and only on a frame that is demonstrably the hub.
            if (hubSweep == null && !hubSweepTried && HubSweep.hubSeen(screen)) {
                hubSweepTried = true
                hubSweep = HubSweep.Pass(sweepEntries())
                status = "بشوف اللي على الشاشة"
                log("مسح الهب: بقرا الصفوف اللي على الشاشة")
            }
            return
        }
        // The size goes on the line: «×2.00» is a picture found on a guess for another phone's capture, and
        // no marker is a picture found at its own size. Without it a log from his phone cannot answer whether
        // the sweep found the row or the ladder did.
        log(
            "لاقيت ${scan.queue.size} حدث: " + ScanLine.of(
                scan.queue.map { member -> member.name to (sweepPlaces[member.id]?.templateScale ?: 1f) }
            )
        )
        // The queue only offers events whose entry picture is on this frame, which means the game is at the
        // hub and none of them has started. A pointer left over from an interrupted run names a step of a
        // stage that is not on this screen: resuming there looks for that step on the hub, spends the whole
        // budget, and writes a failure on a row whose path was fine - and two of those stop the run.
        //
        // Cleared back to pending rather than to «in-progress:0»: zero is the day's word for a run that
        // started and is on its first step, and the cut-off line reads any pointer as «mid-stage, open the
        // game and continue». Written as zero, a row that never began would be described to him as one
        // that stopped half way.
        for (member in scan.queue) {
            state.clearInProgress(member.id)
        }
        pending.clear()
        pending.addAll(scan.queue)
        nextEvent()
    }

    /**
     * The phone's own answer about the last gesture it dispatched.
     *
     * Set from the accessibility service's callback, which is the only place that knows whether a gesture completed
     * or was cancelled. The press branch reads it when a settled press changed nothing: a cancelled gesture is
     * neither a press that landed nor a dead tap, so it is counted as neither and does not bench the row.
     * Kept volatile because it is written from the service's callback thread and read on the frame thread.
     */
    /** The signature line is written once per visit: the first failure of a visit answers what it exists for. */
    private var signatureLogged = false

    /** The phone's answer about the last gesture. Its own holder so it can be tested without a runner. */
    private val gesture = GestureOutcome()

    /** Called by the tap's own callback. */
    fun onGestureOutcome(ok: Boolean) = gesture.onOutcome(ok, android.os.SystemClock.elapsedRealtime())

    /**
     * The accessibility service went away mid-run, so nothing this run presses can leave.
     *
     * The tap lambdas answered false for a missing service, and the runner read that as a press that
     * did not find its step: it kept matching, every press died without a line, the step ran out its
     * wait and the stop said STEP_TIMEOUT - which blames the step and sends him to re-teach a picture
     * that was fine. No run can continue without the service, so it ends with the sentence that says
     * what is actually wrong. Answers false so a tap lambda can return it unchanged.
     */
    fun serviceGone(): Boolean {
        abort(StopWhy.SERVICE_OFF)
        return false
    }

    /**
     * The entry pictures the discovery pass looks with: his own, one per event that has one and can play.
     *
     * Decoded per pass rather than taken from the run's own template cache: that cache holds the pictures the run
     * is matching this frame, and a pass that recycled one of them would break the run it was started by.
     */
    private fun sweepEntries(): List<Pair<String, Bitmap>> {
        val out = ArrayList<Pair<String, Bitmap>>()
        for (event in flow.events) {
            val path = event.entry ?: continue
            if (event.steps.isEmpty()) continue
            val picture = FlowLoader.openImage(context, path) ?: continue
            out.add(event.id to picture)
        }
        return out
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
     * Where this member's entry picture is on the frame, or null when it is not there.
     *
     * The placement rather than a boolean: two members recognised on one frame have to be compared with each
     * other before either is played, and a yes/no answer throws away the only numbers that can say whether
     * the matcher was telling them apart at all.
     *
     * Null also covers the engine's refusal: a picture found twice with nothing to choose between the two
     * placements is not "not here". A caller that has to tell the two apart asks RunnerSearch
     * .refusedAsAmbiguous() straight after a null - the sweep leaves that member unanswered and asks again
     * on the next frame rather than caching a "no" it cannot know.
     */
    private fun onScreen(screen: TemplateMatcher.Screen, member: QueueMember): Match? {
        val entry = member.entry ?: return null
        val reference = template(entry)
        if (reference == null) {
            // Remembered, not just said: the sweep will read this as "not on the screen", and the report
            // needs to tell the two apart. Said once per file - a sweep runs every few seconds.
            unreadableEntry[member.id] = entry
            if (unreadableLogged.add(entry)) log("صورة الحدث مش موجودة: $entry")
            return null
        }
        // Asked at the census floor, not at the step line: a picture that scores between the two is a control
        // drawn differently, and that is the difference between "the list changed" and "the event is not here".
        // The caller decides presence by the score, so the answer to "is it there" is the same as before.
        //
        // At the size this picture was last found at, when there is one, and at that size only. No entry
        // means it has never been found here, and then the whole ladder runs - the first scan pays for it,
        // and every scan after it that keeps finding the picture does not.
        val savedScale = entryScales[member.id] ?: 0f
        expectedScaleForLook = savedScale
        fullSearchForLook = savedScale <= 0f
        val found = try {
            find(screen, reference, null, MatchThreshold.CENSUS)
        } finally {
            // Both go back before the answer is read, and they go back even when the look throws: these two
            // fields are read by every look that follows, including the step path, so an event's size left
            // here would be the size the next step is searched at.
            expectedScaleForLook = 0f
            fullSearchForLook = true
        }
        if (found != null) {
            entryScales[member.id] = found.templateScale
        } else if (savedScale > 0f && !RunnerSearch.refusedAsAmbiguous()) {
            // A miss at the remembered size is not evidence that the picture is gone - it is evidence that
            // the size is wrong. Dropped here, so the next scan of this member runs the ladder again.
            entryScales.remove(member.id)
        }
        return found
    }

    /**
     * The pair the scan could not tell apart, or null when every queued member is its own.
     *
     * Two rules, both the same idea: if the numbers do not separate two things, the app does not choose
     * between them. One member whose own runner-up is level with its score has the same control twice on that
     * screen; two members whose entries score within [MatchThreshold.TIE] of each other are two rows the
     * matcher cannot tell apart on this frame.
     */
    private fun tieOf(queue: List<QueueMember>, seen: Map<String, Match>): Pair<String, String>? {
        for ((i, a) in queue.withIndex()) {
            val ma = seen[a.id] ?: continue
            if (ma.runnerUp >= 0.0 && ma.score - ma.runnerUp <= MatchThreshold.TIE) return a.name to a.name
            for (b in queue.drop(i + 1)) {
                val mb = seen[b.id] ?: continue
                if (kotlin.math.abs(ma.score - mb.score) <= MatchThreshold.TIE) return a.name to b.name
            }
        }
        return null
    }

    private fun nextEvent() {
        // A different event is a different wait: carrying the old one over would say the next event's
        // first step had already been missing for however long the last one took.
        stepWait.end()
        // The budget is checked here, between two events, and never inside one: a run that stopped in the
        // middle of a step leaves a stage half-played, and the game holds that stage and refuses the next
        // entry. This is the checkpoint the whole rule is about.
        if (RunClock.playedMs(lastNowMs, runStartedAt, awayMs + teachMs) > runBudgetMs()) {
            endRun(StopWhy.RUN_BUDGET_DONE)
            return
        }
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
        framesSincePress = 0
        // And the press count, for the same reason and with a worse consequence: finishEvent reads it as
        // an event-level fact, so a second event that pressed nothing inherited the first one's count and
        // was written as a success. That marked it done for the rest of the day, cleared its review state
        // so the bench that says «علّمه تاني» could never fire, and told the day report it was done.
        presses = 0
        awaitingStageEnd = false
        beforeTouch?.recycle()
        beforeTouch = null
        lastTapAt = 0L
        actionTimes.clear()
        // Per event, like the other watchdogs: a step skipped in one event must not make the next
        // event's run read as a run that walked past something.
        skippedSteps = 0
        firstTrySteps = 0
        // The retry ladder is per event. Written in advanceStep and read against MAX_STEP_RETRIES, it was never
        // reset here and nextEvent does not go through advanceStep - so an event that failed on a timed-out step
        // left it at the ceiling, and the next event's first timeout pushed it over: one timeout ended the whole
        // run, and with eventFailures at two it stopped the run outright.
        stepRetries = 0
        // A press the last event was still watching belongs to that event: judged on this event's frames it would
        // be a verdict about the wrong screen. Written as unchecked, so the step is not left without one.
        settlePendingEffect()
        // The two-frame rule is per step, like every other per-step watchdog: a look that belonged to
        // the last event's step must never agree with the first look of this one's.
        lastSeen = null
        // And the census list, for the same reason: built once per run it froze on whichever event was current
        // when the first timeout asked, so a later row's pictures were the ones missing from it. Per event it
        // follows the run, and the order above keeps this event's own pictures inside the cap.
        knownCache = null
        marginalLooks = 0
        deadGapLogged = -1
        pressJudged = false
        extendedUntil = 0L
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
        beginRehearsal(ev)
        // An event the day says is unfinished resumes where it stopped; anything else starts at zero. The
        // picture is still the arbiter - if that step is not on the screen, nothing is pressed - so a resume is
        // exactly as safe as a play.
        val resumeAt = state.inProgressStep(ev.id) ?: 0
        stepIndex = resumeAt.coerceIn(0, ev.steps.lastIndex.coerceAtLeast(0))
        state.markInProgress(ev.id, stepIndex)
        if (resumeAt > 0) log("بكمل ${ev.name} من الخطوة ${stepIndex + 1}")
        log("ببدأ ${ev.name}")
        notePosition()
    }

    private fun finishEvent(event: FlowEvent, credit: Boolean = true) {
        stepWait.end()
        // The last press's own answer, taken before anything below reads the count. The settle used to
        // run only on the direct path, after the branch that credited the row - so a single-step row
        // whose only press the phone cancelled was counted as played, credited, and reported, while the
        // game saw nothing. Every line under this one reads a count that already carries the answer.
        settlePendingEffect()
        // The event got through: whatever failed before it, the run is not on a failing screen.
        eventFailures = 0
        // Written before the success branch decides anything: a line that ended with no press is the one
        // case a later reader has to be able to count, and the count is only in this run's memory.
        // The press line is NOT written here: pressLine() answers once per runner and the done callback
        // writes it for the run that finishes, so a write here would put it on the log twice for the
        // ending it is most wanted on - and a farm round would say it once per round.
        RunLedger.eventDone(
            context, System.currentTimeMillis(), event.id, presses,
            done = !monitorOnly && !rehearsal && presses > 0,
            // The two dry passes say which they were: both press nothing by construction, and a line
            // that cannot be told from a real run with no press blames the bot for a dry run.
            pass = if (monitorOnly) "monitor" else if (rehearsal) "rehearsal" else ""
        )
        // The step that ended the event is the one path that never passes through advanceStep - the
        // FINISHED action, and the last step of a direct run - so without this the final step of every
        // good run is the one step that learns nothing. The guard inside saveRecord makes it a no-op
        // when advanceStep already wrote this visit.
        step()?.let { ending -> saveRecord(event, ending) }
        resetVisit()
        // The verdict on a rehearsal, written before the branches below decide what the run counted for: a rehearsal
        // never counts as a success, because nothing was pressed, but it is the only thing that can confirm a repair.
        // A rehearsal is clean when it reaches the end, whatever it walked past. In a rehearsal nothing
        // is pressed, so an optional step - the SKIP fallback that exists for exactly that - is always
        // skipped, because its control is not on the screen yet. Counting that as unclean kept the flag
        // with "rehearsal stopped at 5/5" on a row that reached its last step, and the row went back
        // into rehearsal for ever. A skip says nothing about whether a repaired picture matches, which
        // is the only question a rehearsal asks; its count still goes to the ledger and the row line.
        val walkedPastIsFine = rehearsal || skippedSteps == 0
        settleVerify(event, clean = credit && walkedPastIsFine && (rehearsal || presses > 0))
        if (monitorOnly || rehearsal) {
            // A monitor run touches nothing, so it records nothing: no done-today, no success and
            // no failure streak change. It used to do all three, so a dry run left the bot
            // believing the day was finished and every event healthy, having pressed nothing.
            // Reached, though, and said so: the summary answers "what did this run get to", and an
            // event it walked from its first step to its last is not one it never reached.
            noteEventPlayed(if (rehearsal) "مراجعة" else "مراقبة")
            log(
                if (rehearsal) "مراجعة: خلص ${event.name} — ولا حاجة اتسجلت"
                else "مراقبة: خلص ${event.name} — ولا حاجة اتسجلت"
            )
        } else if (presses == 0) {
            // A run that pressed nothing is not a success, whatever the reason. A recovered teach
            // whose steps have no pictures reaches here having tapped nothing, and calling that a
            // working event is the worst thing this log can say.
            // Reached, with its own word: it walked the event and pressed nothing, which is not the
            // same fact as never getting to it.
            noteEventPlayed("من غير دوسة")
            // The row is written, and only the run. Without it this ending left no row-level trace at
            // all: the card kept the previous run's date and result and the day's count said the row
            // never ran, while the summary beside it had a word for exactly this. counts = false keeps
            // the failure streak and the review state out of it - nothing was wrong with the row, the
            // bot simply pressed nothing - and tries stays 0, which is what tells the ledger this run
            // played nothing rather than calling it a clean finish.
            EventStore.noteFailure(
                context, event.id, "",
                stepIndex, event.steps.size,
                lastRun = lastRun(event, "", finished = true), counts = false
            )
            log("خلص ${event.name} من غير أي دوسة — مش هتحسب نجاح")
            status = "خلص من غير أي دوسة"
        } else if (!credit) {
            // The stage never closed, or the app could not tell whether it did: nothing is credited, the day is
            // not marked done and the bench streak is left alone. Crediting here was worse than the old stop - it
            // said "finished" about the one verdict that means "I do not know".
            state.mark(event.id, FlowState.UNCONFIRMED)
            // The run is written, and marked: the card decides a clean finish from the reason being
            // empty, and this run has no stop to report - it reached the end. Without the record the
            // card printed the previous run's line and the day counted nothing at all. Nothing is
            // credited: no ok, no failed, no streak, and the row is not put under review.
            // Reached, and its own word: nothing is credited, and the row's card says the ending is
            // not confirmed - so a summary that listed it under «ملحقش» contradicted the card beside it.
            noteEventPlayed("مش متأكد")
            EventStore.noteFailure(
                context, event.id, "المرحلة مش متأكدة إنها قفلت",
                stepIndex, event.steps.size,
                lastRun = lastRun(event, "", unconfirmed = true), counts = false
            )
            log("خلص ${event.name} — المرحلة مش متأكدة إنها قفلت، مش هتحسب نجاح")
            status = "خلص — المرحلة مش متأكدة إنها قفلت"
        } else if (skippedSteps > 0) {
            // A run that walked past steps did not play everything he taught, so it is not called
            // clean. It is not a failure either - nothing was wrong with the row - so no streak is
            // touched and no review reason is written.
            state.mark(event.id, FlowState.DONE)
            state.markFinished(event.id)
            noteEventPlayed("تمام")
            // Played, and counted as one: the event got through the run, which is the only thing this
            // number claims. It is the app's own record of what it did - not the game's counter, which
            // renews and gives more than one - and the day it lands in is the day it finished.
            //
            // Not `state.today()`: that one is pinned to the day the run began, so a run that crossed
            // midnight kept its events on the old day while its minutes were cut across both days by
            // PlayBudget.splitPlayed - and the page, which reads both for today, said «N دقيقة · 0 حدث»
            // about a run that had plainly played two. An event counts on the day it finished, because
            // an event is only a success when it finishes and the number on the page is finished events.
            // Under the account this run is playing for, not the active one: the resolver can switch
            // the active account mid-run, and the count landed on the account that did not play while
            // the ledger lines and the day's marks named the one that did.
            PlayBudget.addFinishedEvent(context, state.accountId)
            // The run is written to the row, and only the run: counts = false leaves every stat, the
            // streak and the review state alone, because a run that walked past steps is neither a
            // success nor a failure. Without it the card printed the run before this one, so a run that
            // skipped a step read as the clean run that came before it - DONE_SKIPPED exists with its
            // own sentence and could never be produced.
            EventStore.noteFailure(
                context, event.id, "",
                stepIndex, event.steps.size,
                lastRun = lastRun(event, "", finished = true), counts = false
            )
            log("خلص ${event.name} — بس عدّى $skippedSteps خطوة")
            // Through the counting rule, not by hand: this line is not a log. It goes to the live
            // card through LiveStatus, so two skipped steps read «عدّى 2 خطوة» - and skippedSteps is
            // bounded by MAX_SKIPS_PER_EVENT, which puts it in the range the rule changes.
            status = "خلص — عدّى " + com.fishbot.ui.Steps.of(skippedSteps)
        } else {
            state.mark(event.id, FlowState.DONE)
            state.markFinished(event.id)
            noteEventPlayed("تمام")
            // A run that worked is a run too: without this the row keeps the numbers of the last bad
            // evening under a green card, and "how long does this take now" has no answer.
            EventStore.noteSuccess(context, event.id, lastRun(event, "", finished = true))
            // One more event played today, for the account that is active now. Counted here, where
            // the event actually got through, and not on the frames that keep a run going: a farm
            // that repeats the same event five times played five, and a monitor run that touched
            // nothing played none.
            // Under the account this run is playing for, not the active one: the resolver can switch
            // the active account mid-run, and the count landed on the account that did not play while
            // the ledger lines and the day's marks named the one that did.
            PlayBudget.addFinishedEvent(context, state.accountId)
            log("خلص ${event.name} ✅")
        }
        // The rehearsal was this event's alone: the next event decides for itself.
        rehearsal = false
        if (directEvent != null) {
            // A direct run ends here, cleanly: nothing else is queued and nothing else may run.
            //
            // The press still being watched is settled first, exactly as the queued end does: a run that
            // finishes inside the 2500ms window left its last press without any effect line at all, so
            // the verification ended one press short precisely when the run succeeded.
            settlePendingEffect()
            finished = true
            status = "خلص ${event.name}"
            onDirectFinished?.invoke()
            return
        }
        nextEvent()
    }

    /** Tells the caller where the run is, once, whenever the step index is committed. */
    private fun notePosition() {
        val ev = current ?: return
        // Progress, for the idle exit: a step that was committed is the only thing that says the run is
        // getting anywhere. A frame that keeps arriving is not progress - the empty screen sends frames.
        lastProgressAt = lastNowMs
        val index = stepIndex
        onPosition?.invoke(ev.id, ev.name, index, ev.steps.size, ev.steps.getOrNull(index)?.id.orEmpty())
    }

    /**
     * Reads the row's rehearsal flag for the event about to start, whichever path starts it.
     *
     * There are two ways an event begins - the queued one in nextEvent and the single direct one the caller hands
     * over - and the first version of this read only the first, so a direct run of a repaired row pressed as usual
     * and no verdict was ever written. One reader, called from both.
     */
    private fun beginRehearsal(ev: FlowEvent) {
        rehearsal = runCatching { EventStore.verifyNext(context, ev.id) }.getOrDefault(false)
        if (rehearsal) log("مراجعة: ${ev.name} هيمشي من غير دوس لحد ما التصليح يتأكد")
    }

    /**
     * The one verdict a rehearsal produces.
     *
     * A clean pass - every step matched, nothing skipped, nothing left the app - confirms the repair and clears the
     * row's flag. Anything else keeps it: a pass that stopped proved nothing about the steps it never reached, and the
     * row goes back to him with the numbers that justify the ask instead of the word "drift". Both outcomes are logged
     * on the row's own name, so the next report can say which repairs were confirmed and which were not.
     */
    private fun settleVerify(event: FlowEvent, clean: Boolean) {
        if (!rehearsal) return
        if (clean) {
            runCatching { EventStore.clearVerify(context, event.id) }
            log("المراجعة خلصت: ${event.name} — كل الخطوات اتطابقت، التصليح اتأكد")
            return
        }
        val total = event.steps.size
        val reached = (stepIndex + 1).coerceAtMost(total)
        val reason = "rehearsal stopped at $reached/$total, skipped=$skippedSteps"
        // Bounded: two stopped rehearsals and the row plays with the picture he accepted. Without this
        // a row whose path cannot pass a rehearsal - a step that only appears after the previous press
        // - was the one row that could never run again, and the line named a step he had repaired.
        val tries = runCatching { EventStore.bumpVerifyTries(context, event.id) }.getOrDefault(0)
        if (tries >= EventStore.VERIFY_TRIES) {
            runCatching { EventStore.clearVerify(context, event.id) }
            runCatching {
                EventStore.markReview(
                    context, event.id,
                    "التصليح ما اتأكدش بعد $tries محاولات — بيلعب بالصورة اللي قبلتها"
                )
            }
            log("المراجعة: ${event.name} ما اتأكدش بعد $tries محاولات — هيلعب بالصورة اللي اتقبلت")
            return
        }
        runCatching { EventStore.markReview(context, event.id, reason) }
        log("المراجعة: ${event.name} ما اتأكدش — $reason")
    }

    private fun advanceStep() {
        stepWait.end()
        val event = current ?: return
        // The step is being left, so this is where its visit is written: one call, not one per frame.
        step()?.let { leaving -> saveRecord(event, leaving) }
        resetVisit()
        repeatsThisStep = 0
        // A new step is looked at from nothing: the previous step's look says nothing about this one.
        lastSeen = null
        marginalLooks = 0
        // The ladder is per step: a dead tap on one control says nothing about the next one. So is the count of
        // taps that changed nothing - a step left by the skip route never cleared it, so dead presses on two
        // different controls added up and the abort named the second step for the first one's taps.
        unchangedTaps = 0
        deadGapLogged = -1
        pressJudged = false
        extendedUntil = 0L
        stepRetries = 0
        awaitingSelection = event.confirmGoneAfter == stepIndex
        selectionArmedAt = 0L
        selectionFrames = 0
        if (stepIndex + 1 < event.steps.size) {
            stepIndex++
            stepStartedAt = 0L
            // The look count belongs to the step being left. The picture-less branch advances the index
            // without ever looking at a frame, so without this the attempt line it writes carries the
            // previous step's count and every consecutive picture-less step repeats the same number -
            // in the ledger, which is where the tuning numbers are argued from.
            stepFrames = 0
            // Written the moment the index moves: this is the only place a run knows where it is, and an
            // interruption after this line is exactly the case the next run has to pick up from.
            state.markInProgress(event.id, stepIndex)
            notePosition()
        } else if (event.mustFinish && event.steps.lastOrNull()?.action == StepAction.TAP && !monitorOnly && !rehearsal) {
            // A stage is not over because its last button was pressed: it is over when the game
            // leaves that screen. Ending the event on the press marked a stage finished while the
            // game still held it, and the game refuses the next entry until it is let go.
            awaitingStageEnd = true
            stageStep = event.steps.lastOrNull()
            stageHints = 0
            // A new wait asks its first question on the first frame it is handed, not half a second later.
            stageWatchedAt = 0L
            // The frame clock, not the wall clock: every other deadline in this file is measured from the frame
            // time the caller passes, and this one was the exception. A clock correction ended the wait instantly
            // or never, and a phone asleep did not pause it - on the one branch that decides a stage's fate.
            stageEndAt = lastNowMs + stageEndMs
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
    /**
     * Ends the stage wait and says on one line which verdict ended it.
     *
     * `stage=closed by=list` is the events list really being back; `by=moved` is a stage that advanced
     * without going back to the list, and it is the one that replaces the old "something changed"
     * verdict; `by=timeout` is the existing not-sure exit, which says so and never counts as a failure.
     * `hints=N` is how many frames hinted at a change before the verdict, so the old behaviour is
     * countable rather than gone without trace.
     */
    private fun closeStage(event: FlowEvent, by: String, credit: Boolean) {
        awaitingStageEnd = false
        stageStep = null
        RunLedger.stageClosed(context, nowMsForLedger(), event.id, by, stageHints)
        log(
            when (by) {
                "list" -> "المرحلة قفلت — قايمة الأحداث رجعت"
                "moved" -> "المرحلة قفلت — الشاشة اتغيّرت والزرار مش مكانه"
                // A stage that did not close and a screen that simply did not move look the same from
                // one pair of frames, and a false failure streak benches a row that worked. So this is
                // said and the event ends; it is not counted as a failure.
                else -> "المرحلة مش متأكدة إنها قفلت — مش هحسبها فشل"
            }
        )
        // The verdict is passed, not implied: "the stage closed" credits the event and clears its bench streak,
        // and a stage the app could not see close is the one case where it has no idea whether it did.
        finishEvent(event, credit = credit)
    }

    /**
     * The clock the ledger lines use, kept in one place so the line and the attempt lines agree.
     *
     * It is [Clocks.wallMs]: a ledger line is a timestamp, and the frame clock it sits beside is a duration
     * base. The two were both called "now", and the effect lines were written from one of them on one path
     * and the other on the next - see [Clocks].
     */
    private fun nowMsForLedger(): Long = Clocks.wallMs()

    /**
     * Whether the events list is back: this event's own entry picture, found on this frame.
     *
     * One search, not a scan. The list that comes back holds the event that was just played whenever it
     * still has attempts, and a scan of every event here would cost more per frame than the whole step
     * search - the run is trying to decide whether it may stop, not to find its next job.
     */
    private fun entryPictureOn(frameScreen: TemplateMatcher.Screen, event: FlowEvent): Boolean {
        val entry = event.entry ?: return false
        val reference = template(entry) ?: return false
        return try {
            look(frameScreen, reference, null, MatchThreshold.STEP) != null
        } catch (e: Throwable) {
            false
        }
    }

    /**
     * Whether the control the last press was aimed at is no longer where it was pressed.
     *
     * The second half of the auto-advance verdict: a picture that has gone entirely, or one that is now
     * somewhere else on the screen, is a control that is no longer under the finger. A picture still
     * sitting where it was is a stage that has not moved on, whatever else on the screen is animating.
     */
    private fun pressedControlGone(screen: Bitmap, frameScreen: TemplateMatcher.Screen): Boolean {
        val step = stageStep ?: return false
        val image = step.image ?: return false
        val reference = template(image) ?: return false
        val mask = step.mask?.let { template(it) }
        val found = try {
            look(frameScreen, reference, mask, MatchThreshold.STEP)
        } catch (e: Throwable) {
            return false
        } ?: return true
        val dx = (found.x + found.width / 2) - step.pressX
        val dy = (found.y + found.height / 2) - step.pressY
        return kotlin.math.hypot(dx.toDouble(), dy.toDouble()) > MatchThreshold.settlePx(screen.width)
    }

    private fun watchStageEnd(
        screen: Bitmap,
        /** This frame, read once and shared with the two looks below: see [heldLook]. */
        frameScreen: TemplateMatcher.Screen,
        nowMs: Long,
        sample: IntArray? = null
    ) {
        val event = current ?: run { awaitingStageEnd = false; return }
        // The cadence, before anything is read: see stageWatchMs. A frame that arrives inside the window
        // is not looked at, and the deadline check it would have made is made on the next one.
        if (nowMs - stageWatchedAt < stageWatchMs) return
        stageWatchedAt = nowMs
        val before = beforeTouch
        if (before == null) {
            awaitingStageEnd = false
            // Nothing to compare against, so nothing is known about the stage: no credit.
            finishEvent(event, credit = false)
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
            finishEvent(event, credit = false)
            return
        }
        val changed = ScreenDiff.anyChange(before, after)
        if (after !== screen) after.recycle()
        // A blank frame is not progress in any state, and it is the one frame that answers "everything changed"
        // to every question: a screen that went off differs from the stage everywhere at once, so the change test
        // says yes and the control it pressed is of course gone. Lock the phone or take a call in the seconds after
        // a stage's last button and the stage would close with the game still holding it, the row marked done, and
        // the next scan skipping it - with nothing later to catch it. The world gate lets one flat frame through
        // on purpose, so this belt is what makes the order of the guards stop mattering here: the wait keeps
        // waiting, and the deadline gives the verdict that credits nothing.
        if (flat(screen, sample)) {
            status = "${event.name} • بستنى المرحلة تقفل"
            return
        }
        // A change is a hint, never the verdict. A fish stage does not hold still after the last press:
        // the catch animation plays, coins fly, a counter rolls, a banner slides - and every one of those
        // cleared the old floor, so the run declared the stage closed while the game still held it. The
        // game then refused the NEXT entry, and the event that worked was not the one benched.
        if (changed) stageHints++
        when {
            // Positive recognition: the events list is back, because this event's own entry picture is
            // on screen again. That is the look DISCOVER already makes, not a second invention.
            entryPictureOn(frameScreen, event) -> closeStage(event, "list", credit = true)
            // A stage that auto-advances never returns to the list, so it needs its own two positives:
            // the screen changed AND the control it pressed is no longer where it pressed it.
            changed && pressedControlGone(screen, frameScreen) -> closeStage(event, "moved", credit = true)
            nowMs >= stageEndAt -> closeStage(event, "timeout", credit = false)
            else -> status = "${event.name} • بستنى المرحلة تقفل"
        }
    }

    /** Called with each processed frame. */
    /** The size of the last frame, for the popup gate's idea of a small button. */
    private var lastScreenWidth: Int = 0
    private var lastScreenHeight: Int = 0

    /**
     * The one Screen this frame is read through, rebound rather than rebuilt.
     *
     * Every site in [onFrame] that needed the frame as a Screen built its own, and a Screen allocates
     * the frame's brightness array, its working grid, its edge image and its lattice - megabytes each,
     * on a frame that arrives five times a second. The step's own look and the effect window's look
     * land in the same frame, so a press's settle window paid for two whole reads of the same picture.
     *
     * [TemplateMatcher.Screen.rebind] is what the arrays were kept for: it replaces the pixels, clears
     * the read flag, the lattice and the edges, and keeps every array. Nothing may hold this past the
     * frame it was bound to - the capture reuses one scratch bitmap, so the pixels underneath change
     * without the object changing.
     */
    private var heldLook: TemplateMatcher.Screen? = null

    init {
        // The day is the run's, not the clock's. The stage pointer is dayless, so it already survived
        // midnight; the marks did not - an event finished at 23:59 was written on the day the run began,
        // and one minute later that key belonged to another day, so the event was pending again and the
        // next scan inside this same run offered it a second time. Replaying an entry the game has
        // already used is a failure on a row that was fine.
        state.pinDay(TodaySource.dayKey(context))
        // The dismissal budget is this run's, not the process's. PopupGate.dismissals is an object
        // field and nothing ever reset it, so after twenty dismissals in the life of the app every
        // later run met a popup it was no longer allowed to close, matched no step, timed out, and
        // stopped with a line that blames the event - three of those bench a healthy row.
        PopupGate.reset()
    }

    fun onFrame(
        screen: Bitmap,
        nowMs: Long,
        tap: (Float, Float) -> Boolean,
        stop: () -> Unit,
        frameAtMs: Long = 0L,
        /**
         * This frame, sampled once by the caller: the same 180-pixel reading the flat-screen check needs.
         *
         * The service builds it anyway - the noise floor is learned from it - and this used to be a second
         * array of ten thousand ints for the same picture, on every frame of a run. Null means the caller
         * has none and it is built here.
         */
        frameSample: IntArray? = null
    ) {
        if (flow.isEmpty && directEvent == null) return
        if (aborted || finished) return
        // This frame is read through one Screen, rebound once and shared by every look below.
        val frameScreen = heldLook?.also { it.rebind(screen) }
            ?: TemplateMatcher.Screen(screen).also { heldLook = it }
        // The frame's own arrival time, on the clock the press exits on. Read once per frame, so every attempt reported
        // from this frame can say how old the picture was when it was acted on.
        frameStampMs = if (frameAtMs > 0L) frameAtMs else SystemClock.elapsedRealtime()
        // Every frame after a press is one the screen had to answer on, counted before any branch returns.
        if (lastTapAt > 0L) framesSincePress++
        // The time the world was away is credited here, on the first frame back, and before any clock
        // is asked a question about the run. It used to be credited in resume(), which runs after the
        // ceiling check below - so the first frame back from a long absence was measured as if the app
        // had been sitting there the whole time: a run interrupted for longer than ten minutes minus
        // what it had already spent came back dead with «التشغيل قعد أطول من اللازم», advice about a
        // problem he did not have. Stamping to now is what makes this safe to run twice: resume()'s own
        // awayMs += then adds zero, so the pause counts exactly once whether the run resumes or stops.
        if (phase == Phase.SUSPENDED && suspendStartedAt > 0L) {
            val from = if (suspendCreditedAtMs > 0L) suspendCreditedAtMs else suspendStartedAt
            if (suspendFromTeach) teachMs += (frameStampMs - from).coerceAtLeast(0L)
            else awayMs += (frameStampMs - from).coerceAtLeast(0L)
            // The credit point moves, not the wait's own clock: [suspendStartedAt] still measures the
            // absence for the suspend limit and for the ledger line.
            suspendCreditedAtMs = frameStampMs
        }
        // Before anything else in the run, and before the first press: a mode whose bad run costs him
        // something the game does not give back is not played by the app at all. Once per run, and it is
        // a stop with a sentence - not a row that quietly never appears.
        if (!lossChecked) {
            lossChecked = true
            lossRefusal()?.let { why ->
                abort(why)
                return
            }
        }
        // Whose screen is this? Before anything looks at the frame: matching, tapping and judging a press's region
        // all assume the picture belongs to the game.
        if (!gameInFront()) {
            foreignFrames++
            if (!foreignLogged) {
                foreignLogged = true
                status = "اللعبة مش قدام"
                log("اللعبة مش قدام (${com.fishbot.capture.ForegroundApp.current}) — مش بدوس ولا بطابق")
            }
            if (foreignFrames >= foreignLimit) {
                // The stop line is the one he reads on the row, so it says what happened and what to do -
                // not the package name of whatever was in front. The package stays in the log line above,
                // which is where it answers its question: which window the service saw.
                abort(StopWhy.NOT_THE_GAME.line(), blamesTheEvent = false)
            }
            return
        }
        if (foreignFrames > 0) {
            // Nothing was pressed on the foreign screen, so there is nothing to undo: the run continues where it
            // was, and says it is back.
            foreignFrames = 0
            foreignLogged = false
            log("اللعبة رجعت قدام — بكمل من مكاني")
        }
        // A press's declared effect is judged on every frame until it is settled, whichever step the run has
        // moved on to: the region is the previous press's own box, and the answer arrives after the press.
        checkEffect(screen, nowMs)
        lastNowMs = nowMs
        stopFn = stop
        // How long the world was away between the last frame and this one. Measured at arrival, before
        // any decision, so a wait inside one phase is not read as a late frame later.
        // The capture's own arrival gap when it said, and the gap between the frames this loop was handed when it did
        // not. The second includes the service's work on each frame, which is not the world going away.
        val gapMs = if (captureGapMs > 0L) {
            captureGapMs
        } else if (lastFrameMs == 0L) {
            0L
        } else {
            nowMs - lastFrameMs
        }
        lastFrameMs = nowMs
        if (gapMs > 0L) {
            gaps[gapNext] = gapMs
            gapNext = (gapNext + 1) % gaps.size
            if (gapCount < gaps.size) gapCount++
        }
        // Kept for the popup gate, which needs the screen's own size to know what "small" means.
        lastScreenWidth = screen.width
        lastScreenHeight = screen.height
        if (runStartedAt == 0L) {
            runStartedAt = nowMs
            // The run starts as progress: a run that never advances a step - the empty screen - must still
            // be able to reach the idle exit, and it would never do that if "no progress yet" read as zero.
            lastProgressAt = nowMs
        }
        // Watchdog: a run has a ceiling, so a stuck screen can never become an all-night session.
        // Two clocks, and they answer different questions. The ceiling is the pathological case and it
        // says so; the budget is the app's own time for the work in hand and it stops at a boundary, not
        // in the middle of a step. Both are checked here, between frames, never inside one.
        // The same subtraction the budget makes at :1797. Without it the ceiling counted the minutes
        // the world was away as the app being slow, which is the one thing resume()'s own comment says
        // they are not.
        if (RunClock.playedMs(nowMs, runStartedAt, awayMs + teachMs) > maxRunMs) {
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
        if (!worldReady(screen, gapMs, frameSample)) {
            // Which of the three reasons it was decides what is written. A late frame and a flat
            // screen are the capture, not him leaving; another app in front is an interruption, and
            // it is written down once so a run that took longer than its steps should have can be
            // read afterwards as the call it was. A blank reading is not evidence of anything and
            // writes nothing at all.
            val front = com.fishbot.capture.ForegroundApp.current
            val game = runCatching { AutoRecord.gamePackage(context) }.getOrDefault("")
            if (front.isNotEmpty() && !AutoRecord.isTheGamePackage(context, front) && !interruptedLogged) {
                interruptedLogged = true
                // The line is stamped from the wall clock; [nowMs] is the monotonic one and would be
            // written as a time of day from another world.
            RunLedger.paused(context, System.currentTimeMillis(), front, step()?.id.orEmpty())
                log("اللعبة مش في المقدمة ($front) — وقفت مؤقتًا ومش بحسبها على الخطوة")
            }
            enterSuspend(nowMs)
            return
        }
        if (interruptedLogged) {
            interruptedLogged = false
            val away = if (suspendStartedAt > 0L) nowMs - suspendStartedAt else 0L
            // Stamped with the wall clock, the duration with the frame clock: a ledger line is a timestamp a
            // person reads, and these three were dated 1970 - which put every resume, press-age and census line
            // into "earlier" for the day he shares, and made a killed run's last activity read fifty years old.
            RunLedger.resumed(context, nowMsForLedger(), away, step()?.id.orEmpty())
            log("رجعت اللعبة بعد ${away / 1000} ثانية — الخطوة بدأت من أولها")
        }
        if (phase == Phase.SUSPENDED) resume(nowMs)
        // The discovery pass owns the frame while it runs. It ends itself - one tab band per frame after a settle -
        // and its one output is a count and the pictures of the rows it could not name. Nothing here is a press
        // inside an event: the queue was empty when it started and it stays empty while it looks.
        val pass = hubSweep
        if (pass != null) {
            if (!pass.done) pass.onFrame(screen, tap)
            if (pass.done) {
                hubSweep = null
                val found = pass.result
                if (found != null && found.stopped == null) {
                    // The store encodes the row crops on its own worker, so it owns them: the pass gives back only
                    // its entry pictures here.
                    pass.release(keepCrops = true)
                    log("مسح الهب: ${found.line}")
                    HubSweepStore.write(context, found)
                } else {
                    pass.release()
                    if (found != null) log("مسح الهب وقف: ${found.stopped}")
                }
            }
            return
        }
        // The stage wait is not a hole in the run's own safety. It used to return before the ceiling, the account
        // fail-safe and the world check, so while the run was waiting for a stage to close a phone call went
        // unnoticed and the only exit was a timeout. All three have run above by the time this line is reached.
        if (awaitingStageEnd) {
            // Nothing else may look at this frame: the step is done, and the only question left is whether the
            // game left the stage.
            watchStageEnd(screen, frameScreen, nowMs, frameSample)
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
            // The one case where the game can really be sitting on the stage: he opened it himself, so the
            // pointer is worth keeping - but it is earned on this frame, not read blind. Read blind, a pointer
            // left over after he went back to the hub made the run look for a step of a screen that is not
            // there, spend its budget, and fail a row that was fine.
            val pointer = state.inProgressStep(directEvent.id)
            val stepPictureHere = pointer?.let { at ->
                directEvent.steps.getOrNull(at)?.image?.takeIf { it.isNotBlank() }?.let { path ->
                    runCatching {
                        val reference = template(path) ?: return@runCatching false
                        find(frameScreen, reference, null, MatchThreshold.CENSUS) != null
                    }.getOrDefault(false)
                }
            } ?: false
            val resumeAt = resumeIndex(pointer, stepPictureHere)
            stepIndex = resumeAt.coerceIn(0, directEvent.steps.lastIndex.coerceAtLeast(0))
            state.markInProgress(directEvent.id, stepIndex)
            stepStartedAt = 0L
            status = "${directEvent.name} • بداية"
            beginRehearsal(directEvent)
            if (resumeAt > 0) log("بكمل ${directEvent.name} من الخطوة ${stepIndex + 1}")
            log("ببدأ ${directEvent.name}")
        }
        // A popup is not a step, and a run that scans under one never sees what is behind it. This used
        // to run after the phase dispatch, so DISCOVER and RESCAN returned before it: a daily-reward or
        // welcome-back popup - which appears exactly when the game opens - meant no entry matched, the
        // scan was retried every fifteen seconds, and the run spent its budget saying «مفيش أحداث ظاهرة».
        //
        // It runs here, before the dispatch, for every phase that presses: DISCOVER only scans, so a
        // dismissal there cannot be mistaken for a step. awaitingSelection and awaitingStageEnd keep
        // their exclusion - in those a tap means something else.
        if (!awaitingSelection && !awaitingStageEnd && dismissPopupIfAny(nowMs, screen, tap)) {
            // The scan that found nothing was taken while the popup covered the screen, so the next
            // frame scans again instead of waiting out the idle interval.
            if (phase == Phase.DISCOVER) lastScanAt = 0L
            return
        }
        when (phase) {
            Phase.DISCOVER -> {
                discover(screen, frameScreen, nowMs)
                return
            }
            Phase.RESCAN -> {
                // Nothing to play, and nothing has progressed: end the run instead of rescanning an empty
                // screen until the hard ceiling. This is a clean finish - endRun writes no failure and
                // benches nothing - because an empty screen is not a broken event.
                // A cooling event is the one thing worth waiting for. The queue holds it for up to COOLDOWN_MS, and
                // this run used to end after maxIdleMs saying «لسه متلعب من قريب — هستنى»: a line promising a wait it
                // never performed, so a renewed event was never replayed unless he pressed start again.
                val holdLeft = if (coolingIds.isEmpty()) 0L else coolingIds
                    .map { id -> holdLeftMs(state.finishedAt(id), state.playedAt(id), nowMs, COOLDOWN_MS) }
                    .minOrNull() ?: 0L
                // The wait is time away, counted the way a phone call is: it spends neither the run's budget nor its
                // ceiling, and it is added in frame-clock steps so nothing is counted twice.
                val allowance = holdAllowanceMs(holdTotalMs, HOLD_CAP_MS)
                if (holdLeft > 0L && allowance <= 0L) {
                    // It has held as long as it is allowed to. Said as its own reason, because "nothing on screen" is
                    // not what happened: the screen holds an event it is not allowed to wait for any longer.
                    log("waits: held ${holdTotalMs / 60_000} min of ${HOLD_CAP_MS / 60_000} min — هوقف")
                    endRun(StopWhy.HELD_TOO_LONG)
                    return
                }
                if (holdLeft > 0L) {
                    if (holdAccountedAt > 0L && nowMs > holdAccountedAt) {
                        // Clamped to what is left of the cap, so the run closes at the cap rather than after it.
                        val delta = (nowMs - holdAccountedAt).coerceAtMost(allowance)
                        if (delta > 0L) {
                            awayMs += delta
                            holdTotalMs += delta
                        }
                    }
                    holdAccountedAt = nowMs
                } else {
                    holdAccountedAt = 0L
                }
                if (lastProgressAt > 0L && nowMs - lastProgressAt >= idleStopMs(holdLeft, idleRescanMs, maxIdleMs)) {
                    // The count is what makes the sentence checkable: it says how many times the screen
                    // was looked at without a step, and the sentence says it never left that screen.
                    log("idle: $idleLooks نظرة على نفس الشاشة من غير أي خطوة — هوقف")
                    endRun(StopWhy.NOTHING_ON_SCREEN)
                    return
                }
                if (nowMs - lastScanAt >= idleRescanMs) {
                    idleLooks++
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
            if (selectionArmedAt == 0L) selectionArmedAt = nowMs
            // Counted from the frame that armed it, before the settle returns: a frame that arrives too early to
            // judge is still a frame the screen had a chance to redraw on.
            selectionFrames++
            // The row cannot be judged before the screen has had time to answer the press. Asked on the
            // very first frame after the tap, a list that takes longer than one frame to redraw still shows
            // the row and the run stops with WRONG_SELECTION. Same settle, same stamp, as the effect check.
            //
            // What survives here is the wait, not the blame: WRONG_SELECTION no longer charges the row
            // (StopWhy), because in this case the row was found, its picture matched and the press went
            // out - what failed was the screen's redraw or the phone's speed, and three of those used to
            // bench a row that was never at fault.
            if (nowMs - selectionArmedAt < MatchThreshold.EFFECT_SETTLE_MS) return
            // And only a frame close enough to the press to be its answer. The settle asked whether
            // enough time had passed and never how much: on a phone at one frame a second the first
            // frame after the settle is a second away, and a list redrawn for anything at all in that
            // second reads as the row still being there - a stop that blames the event. Past the ceiling the
            // honest reading is "cannot tell", so the check is dropped and the run goes on.
            //
            // The ceiling is in time and the phone's answer is in frames, so it cannot be a fixed number: 600ms
            // fired before his phone's first frame arrived at all - a second after the press - and the check was
            // dropped in silence every time, so the run walked on to the next step's picture on a screen that never
            // changed and charged that step for what happened before it. [selectionCeiling] holds the arithmetic:
            // the wait below asks for MIN_LOOKS looks, and the ceiling allows one more gap than that, because
            // arming is not on a frame boundary.
            val judgeCeiling = selectionCeiling(medianGapMs())
            if (nowMs - selectionArmedAt > judgeCeiling) {
                log("مش هحكم على اختيار الصف — الفريم بعد ${nowMs - selectionArmedAt}ms (السقف $judgeCeiling)")
                // The ceiling fires when the frames came slower than the median believed, so walking on to the
                // next step's picture on a screen that never redrew is the harm the two fixes above removed from
                // the other branch: the next step then fails after its own fifteen seconds, under its own name, and
                // the line he reads charges a step that was never the one that failed. When the phone really gave no
                // frames, the honest stop is the one that says so.
                val stalled = TimeoutBlame.phoneAtFault(selectionFrames, medianGapMs())
                awaitingSelection = false
                selectionArmedAt = 0L
                selectionFrames = 0
                if (stalled) abort(StopWhy.SLOW_DEVICE)
                return
            }
            // Fewer looks than a decision needs is a wait, not a verdict. One frame is always fewer than
            // TimeoutBlame.MIN_LOOKS, so judging on the first one made SLOW_DEVICE the permanent answer here and
            // WRONG_SELECTION - the sentence that names the row and tells him to pick it himself - unreachable. On
            // his phone the three looks are about three seconds, and the ceiling above is three of his frames, so
            // the wait and the guard agree instead of the guard cutting the check short.
            if (selectionFrames < TimeoutBlame.MIN_LOOKS) return
            // Read straight after the look that produced it: the matcher's refusal is one fact about
            // the last search, so asking it later would answer about some other look on this frame.
            var refusedToTell = false
            val stillThere = event.confirmGoneAfter?.let { index ->
                event.steps.getOrNull(index)?.image?.let { path ->
                    template(path)?.let { reference ->
                        val look = find(frameScreen, reference, null, MatchThreshold.STEP)
                        refusedToTell = look == null && RunnerSearch.refusedAsAmbiguous()
                        look != null
                    }
                }
            }
            if (stillThere == true) {
                // Unless the phone is the suspect: frames slower than the slow-device line mean the list had
                // no chance to redraw, and that reading blames nobody - the same guard the timeout path makes.
                // Both measurements, the same AND the timeout branch makes: the phone is at fault only when the
                // check got fewer looks than a decision needs AND the median says the app is not keeping up. On his
                // phone the rate test alone was true on every look, so WRONG_SELECTION - the sentence that names the
                // row and tells him to pick it himself - could not be said at all.
                abort(
                    if (TimeoutBlame.phoneAtFault(selectionFrames, medianGapMs())) StopWhy.SLOW_DEVICE
                    else StopWhy.WRONG_SELECTION
                )
                return
            }
            // Two twins and the gate refused to say which is his: "cannot tell" is not "gone". The
            // check stays armed and is asked again next frame, until the step's own clock runs out -
            // a run that stops here would be the app blaming a selection it never saw.
            if (refusedToTell) return
            awaitingSelection = false
            selectionArmedAt = 0L
            selectionFrames = 0
        }
        // The dismissal itself runs before the phase dispatch now: see above, where a popup on the
        // screen during DISCOVER is the difference between closing it and waiting ten minutes. The
        // engine's notice check - a dialog asking him to prove himself - lives there too, outside the
        // dismissal budget, so it is asked even when the budget is spent.
        var step = step() ?: run { finishEvent(event); return }
        // A step recovered from a cut-off teach has no picture: it cannot be matched, so the run
        // passes over it rather than counting it as a failure and benching the row.
        // The whole path, not the first 64 steps: a long recovered teach must not hand a
        // picture-less step to the matcher as if it were real.
        while (step.image.isNullOrBlank()) {
            // A picture-less step is the ladder's skip, and it used to have a door of its own: walked
            // past here, before any look, before the timeout, before the fallback was consulted, and
            // so past every guard the skip branch carries. The skip was not counted, nothing was
            // written, the entry and last-step guards did not apply and the skip ceiling did not
            // either - so a row recovered without pictures finished as a clean run with steps nobody
            // ever looked at, and a picture-less first step let the run press inside a screen nothing
            // had recognised. Same guards, same word, same count as the ladder.
            // A leading picture-less step is not a skip: the recorder keeps a press that came before
            // the first frame with no picture on purpose, forcedPathEvent takes the entry as the step
            // that carries the picture, and that press was never matchable and never pressed - the
            // event is already recognised by the entry picture before it runs. Walking past it skips
            // nothing. Everywhere else it is a skip the run did not make: in the middle the run would
            // claim progress it did not get, and at the end completion it never verified.
            val leading = event.steps.take(stepIndex).all { it.image.isNullOrBlank() }
            if (!leading || stepIndex + 1 >= event.steps.size) {
                log(
                    "${step.id}: مش بعديها — " + if (leading) {
                        "دي آخر خطوة، وبيها بيعرف إن المرحلة خلصت، وملهاش صورة"
                    } else {
                        "فيه خطوة قبلها ليها صورة، ودي ملهاش — يبقى دي مش خطوة قبل الصور"
                    }
                )
                failEvent(StopWhy.STEP_NO_PICTURE)
                return
            }
            if (skippedSteps >= MAX_SKIPS_PER_EVENT) {
                log("عدّيت ${MAX_SKIPS_PER_EVENT} خطوات في ${event.name} — ده مش خطوة اختيارية")
                failEvent(StopWhy.STEP_NO_PICTURE)
                return
            }
            skippedSteps++
            // The same flag the ladder's skip sets: a step with no picture was not looked for either,
            // and writing it as a failed visit is the same lie in a different branch.
            visitSkipped = true
            // "absent", the ladder's own word: a word AttemptHistory does not know, so a step with no
            // picture stays unscored and can never raise a threshold.
            reportAttempt(
                event.id, step.id, stepRetries + 1, null,
                // The bar this step plays at, from the same expression the look uses: this branch sits
                // above that local, and a report naming another number would be a line about a
                // different run.
                AdaptiveThreshold.barFor(
                    step.threshold,
                    recordFor(event, step),
                    isPathEntry = stepIndex == EntryAbsence.entryIndex(event.entry, event.steps) &&
                        rowAndKind(event.id)?.second == ModeCatalogue.KIND_PATH,
                    recognisedBySweep = recognisedBySweep
                ),
                stepWaited(nowMs, step), "absent", stepFrames, howOf(step))
            log("خطوة من غير صورة: ${step.id} — بعديها")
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

        // The loop above consumes every picture-less step, so this is never blank in practice; orEmpty keeps the
        // type non-null for the two places that use it, and a blank path lands on the missing-picture stop that
        // already exists rather than on a guard that cannot be false.
        val image = step.image.orEmpty()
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
        // The budget the step actually dies at, not the taught number: budgetOf is the override or the learned wait
        // clipped into the store's window, and the deadline at the expiry check is built from it. Read as
        // step.timeoutMs this was wrong both ways - an override shorter than the taught number kept the full search
        // shut until after the step was dead, and a learned wait that grew opened it at a third of the deadline
        // instead of a half, spending the rest across seven sizes on a phone already on the edge.
        // From the moment the budget is measured from, the same one the deadline uses: the elapsed from the clock's
        // start is short by the pause, so the half-time opened the full search a second before the step died, or never.
        // Whether the pause is inside the budget at all, from the rule that owns it: only the number in force counts,
        // and an override the store refuses is not in force.
        val pauseInside = WaitBudget.pauseInsideBudget(step)
        val budgetFrom = StepClock.budgetStart(stepStartedAt, lastTapAt, step.waitedMs, pauseInside)
        fullSearchForLook = SizeChoice.fullSearch(
            step.id in sizeFound, stepFrames, StepClock.elapsed(nowMs, budgetFrom), budgetOf(step)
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
        // when that is lower. The path's entry step is never lowered on a run with no sweep behind it -
        // there the entry picture is how the whole row is recognised, and a weaker match there queues
        // the wrong event. On a swept run that sentence does not hold: the sweep has already matched
        // every entry at MatchThreshold.STEP to queue the event, so the play-phase match is a re-check
        // of a picture just found, and holding the first step at its taught number only stops it
        // learning. The entry step is the first step of the PATH, not of any event: exempting every
        // event's first step judged the first step of a play sequence by two different rules, because
        // the score notes exempt the path's only.
        val threshold = AdaptiveThreshold.barFor(
            step.threshold,
            recordFor(event, step),
            isPathEntry = stepIndex == EntryAbsence.entryIndex(event.entry, event.steps) &&
                rowAndKind(event.id)?.second == ModeCatalogue.KIND_PATH,
            recognisedBySweep = recognisedBySweep
        )
        val recordedScale = expectedScaleForLook
        val rawMatch = look(frameScreen, reference, mask, threshold)
        // The same test the timeout already makes, made here - where the press is decided.
        //
        // A placement somewhere else on the frame is the app looking at something that is not this
        // step, and the score cannot tell them apart: on his own frames a wrong placement measured
        // 0.8918 against 0.9348 for the control, both over STEP. Position is the only separator the
        // app has, it was already written, and it ran only after the step had failed - so a press on
        // the wrong control reported a clean hit and nothing downstream ever saw it.
        //
        // A step with no recorded position keeps today's behaviour, as the timeout probe does.
        val match = if (
            rawMatch != null && priorOn && screen.width > 0 && screen.height > 0 &&
            !atTaughtPosition(rawMatch, step, screen)
        ) {
            // Not a press, and not a second miss to count: the frame simply does not hold this step
            // where he taught it, so the look is a miss and the step goes down the road it already
            // has - the wait, the timeout, the near-placement evidence, the repair offer.
            // The distance in each axis, as a fraction of the screen, beside both positions: this is
            // the number that says whether real steps are being refused for position and by how much -
            // the difference between "his rows stopped matching" and "they stopped matching because the
            // list moved 0.14".
            val fx = rawMatch.centerX / screen.width
            val fy = rawMatch.centerY / screen.height
            log(
                "الخطوة ${step.id}: المطابقة بعيدة عن اللي اتعلم — " +
                    "لقيته (${"%.2f".format(fx)}, ${"%.2f".format(fy)}) " +
                    "واتعلم (${"%.2f".format(step.matchX)}, ${"%.2f".format(step.matchY)}) · " +
                    "الفرق (${"%.2f".format(kotlin.math.abs(fx - step.matchX))}, " +
                    "${"%.2f".format(kotlin.math.abs(fy - step.matchY))}) — مش هدوس"
            )
            null
        } else {
            rawMatch
        }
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
                recordFor(event, step), match.score, firstTry = stepFrames <= 1,
                runnerUp = match.runnerUp
            )
            if (match.score > visitBest) {
                visitBest = match.score
                visitBestUp = match.runnerUp
            }
            // Whether this is the first frame of this visit that found the step. The attempt line below
            // is written only then: the TAP branch has two exits that return before tap() - the repeat
            // gap and the gate's refusal - and on the next frame the same step matches again and used to
            // write a second found line with a larger waited. That mixed first-match times with
            // gate-delayed repeats in the same set, and the p90 the budget is argued from was worse for it.
            val firstHit = !visitHit
            visitHit = true
            // The step the run was advanced to has appeared, which is the proof the press that advanced
            // it landed. From here a cancellation answer for that press is not this run's to undo.
            matchedSincePress = true
            if (stepFrames <= 1) visitFirstTry = true
            // Once per step, on the frame the visit first found it: this is the "found on the first
            // try" number the row's own record carries, and the reason it is counted here rather than
            // derived later is that only this line knows how many looks the step took to appear.
            if (firstHit && stepFrames <= 1) firstTrySteps++
            onStepScore?.invoke(event.id, step.id, match.score)
            // One frame is a weak sample at this app's frame rate: a coin animation crossing the
            // control, a fish in front of it, a popup fading in on the same spot, or a screen still
            // settling after a transition can each put a single frame over the line - and the touch
            // used to leave on that frame. The app could tell him afterwards that the tap was wrong;
            // this is the part that stops it. A wait is written down as its own reason, never as a
            // miss, and a picture that was not found at all is still never pressed.
            // The screen a run comes back to is not known until it has been read. The step kept its
            // clock across the pause, so nothing is lost by not pressing on the first frames - and a
            // press on the frame the game is still drawing is exactly how a call turned into a wrong
            // tap. Read, recorded, not pressed.
            // A frame that is already old is a press aimed where the control used to be. On a hot phone the
            // search alone is 200 to 400ms, so the frame in hand can be a third of a second stale - and a
            // press on a moving target or a timed screen then lands wrong, times out, and blames the event
            // for the phone being busy. The frame is skipped instead, and the next one gets the press.
            if (step.action == StepAction.TAP && !monitorOnly && frameAtMs > 0L) {
                val age = nowMs - frameAtMs
                if (age > pressBudgetMs()) {
                    lastSeen = null
                    marginalLooks = 0
                    reportAttempt(
                        event.id, step.id, stepRetries + 1, match, threshold,
                        stepWaited(nowMs, step), "skipped-late",
                        stepFrames, howOf(step))
                    status = "${event.name} • ${stepLabel(event)} (الفريم قديم — بستنى واحد جديد)"
                    return
                }
            }
            if (nowMs < resyncUntil && step.action == StepAction.TAP && !monitorOnly) {
                reportAttempt(
                    event.id, step.id, stepRetries + 1, match, threshold,
                    stepWaited(nowMs, step), RunLedger.HELD_RESYNC,
                    stepFrames, howOf(step))
                status = "${event.name} • ${stepLabel(event)} (بستنى الشاشة تستقر)"
                return
            }
            if (step.action == StepAction.TAP && !monitorOnly) {
                val seen = Seen(
                    score = match.score,
                    centreX = match.x + match.width / 2,
                    centreY = match.y + match.height / 2,
                    // Thousandths of the template's scale: two looks that found the same control at
                    // the same size agree exactly, and 0.75 against 0.8 are different placements rather
                    // than the same one twice.
                    scale = (match.templateScale * 1000f).toInt(),
                    atMs = nowMs
                )
                val settle = MatchThreshold.settlePx(screen.width)
                // A step he taught while its control was moving never takes the one-frame path, however
                // clearly it scores: a fling moves a row of the events list several hundred pixels
                // between two frames, and a confident match on a control that has already slid away is
                // confidently wrong. The teach measured this and every writer stored it; only this
                // runner never read it.
                val verdict = pressVerdict(
                    seen, lastSeen, threshold, settle, marginalLooks,
                    // The near pair: this decides whether the press waits for an agreeing look, and that
                    // rule was tuned on a pair one frame apart. The wide share is the page's sentence.
                    // The share, plus the recorder's own flag for the one case the share cannot state: a measured
                    // zero, which the number reads as "not measured" and the recorder wrote as fragile. A step with
                    // no measurement at all stays on today's behaviour rather than taking a slow path it cannot need.
                    // "Measured" is the writer's sentinel, not a comparison against zero: -1 is "no anchor" and 0
                    // is a measured zero, so a picture with no still cell on either number is the fragile one, not
                    // the unmeasured one.
                    taughtFragile = MatchThreshold.storedFragile(step.stable, step.stableNear, step.fragile),
                    // The phone's own rate, the number the press budget and the resume settle already
                    // read: a window written for two frame gaps is false on a phone at one frame a second.
                    frameGapMs = medianGapMs()
                )
                if (verdict != PressVerdict.PRESS) {
                    lastSeen = seen
                    marginalLooks++
                    val moving = verdict == PressVerdict.HOLD_MOVING
                    reportAttempt(
                        event.id, step.id, stepRetries + 1, match, threshold,
                        stepWaited(nowMs, step),
                        if (moving) RunLedger.HELD_MOVING else RunLedger.HELD_UNSETTLED,
                        stepFrames, howOf(step))
                    status = if (moving) {
                        "${event.name} • ${stepLabel(event)} (بستنى الحتة تثبت)"
                    } else {
                        "${event.name} • ${stepLabel(event)} (بستنى يتثبت)"
                    }
                    log(
                        (if (moving) "شفت ${step.id} والنتيجة عالية بس الحتة بتتحرك" else
                            "شفت ${step.id} بس بستنى لقطة تانية") +
                            " (" + String.format(java.util.Locale.US, "%.2f", match.score) + ")"
                    )
                    return
                }
                lastSeen = seen
                marginalLooks = 0
            }
            // Written once per visit, on the first frame that found it: a second found line from a
            // later frame of the same visit carries a larger waited and turns the set the budget is
            // argued from into a mix of first-match times and gate-delayed repeats.
            if (firstHit) {
                reportAttempt(
                    event.id, step.id, stepRetries + 1, match, threshold,
                    stepWaited(nowMs, step),
                    // Which route found it: "exact" and "scaled" say the picture worked, "text" says the
                    // tree did. A flow that only ever reads "scaled" is one that will miss at another
                    // resolution, and now the log says so instead of it being a coin flip.
                    // A winner the gate let through on colour alone carries the separation it was
                    // accepted on: without it the only trace of a pair let through wrongly is a wrong
                    // press later, with nothing behind it.
                    if (lastRoute.isEmpty()) {
                        val separation = TemplateMatcher.lastColourSeparation
                        if (separation >= 0.0) "found:colour${"%.0f".format(separation)}" else "found"
                    } else {
                        "found:$lastRoute"
                    },
                    stepFrames, howOf(step)
                )
            }
            // The score this step is really matching at, taken on the first frame that found it this
            // visit: the first sighting only stores it, and a later drop marks the step fragile and
            // says so once. It is the only way he hears about a weakening step before it benches the
            // row, and it writes nothing when the score has not moved.
            // Guarded like a press, because it changes what he taught: a monitor run and a rehearsal
            // record nothing.
            if (firstHit && !monitorOnly && !rehearsal) {
                if (ScoreNotes.note(context, event.id, step.id, match.score, swept = recognisedBySweep)) {
                    log("${step.id}: الدرجة نزلت عن أول مرة — خطوة هشة")
                }
            }
            // Where the finger goes: his own spot inside the button when the step carries one, and a
            // little noise around it, so a press is not the same pixel to the float on every run.
            // Where the finger goes. A step taught with the press recorded as a fraction of its picture
            // uses that, clamped inside the box that was actually found, because the picture is not
            // centred on the point he pressed - the centre can be a hundred pixels of water away from
            // the fish. The text route and the centre-crop fallback keep the centre: the stored fraction
            // describes the whole picture and does not transfer to a box that came from somewhere else.
            val aimed = aimedPoint(match, step)
            val (x, y) = aimed ?: TouchPoint.inside(
                match, step, scaleX, scaleY,
                // The frame the box was found on, in its own pixels: the offset is built there.
                frameWidth = screen.width.toFloat(), frameHeight = screen.height.toFloat()
            )
            status = "${event.name} • ${stepLabel(event)}"
            when (step.action) {
                StepAction.WAIT -> {
                    log("شفت ${step.id} — بستنى")
                    advanceStep()
                }
                StepAction.FINISHED -> finishEvent(event)
                StepAction.TAP -> {
                    if (monitorOnly || rehearsal) {
                        // Monitor mode: this line is the only thing that happens. No touch leaves.
                        // Said out loud once per run: the silent version is what left him watching
                        // a run that matched, logged and moved nothing, with no sentence anywhere.
                        if (monitorOnly && !monitorSaid) {
                            monitorSaid = true
                            com.fishbot.ui.Say.show(
                                context, "مراقبة فقط شغالة — مش هيدوس"
                            )
                        }
                        log(
                            if (rehearsal) "مراجعة: كان هيدوس ${step.id} عند (${x.toInt()}, ${y.toInt()})"
                            else "مراقبة: كان هيدوس ${step.id} عند (${x.toInt()}, ${y.toInt()})"
                        )
                        if (!repeats(step)) advanceStep()
                        return
                    }
                    if (repeats(step)) {
                        if (nowMs - lastTapAt < repeatGapMs) {
                            status = "${event.name} • ${stepLabel(event)} (مستني)"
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
                        // Pace, do not die. The cap is a rate limit, and a rate limit that kills the work
                        // instead of throttling it is a bug in the limiter: a declared repeat may press
                        // twelve times in about five seconds, so two sweeps left six presses for
                        // everything else and three could not finish at all - the run ended at the 31st
                        // press saying the game needed to calm down when the game had done nothing.
                        //
                        // The number and its teeth stay; the run waits for the oldest press to leave the
                        // window and presses when there is room. Only if that wait would outlast the
                        // step's own deadline does it stop, and then it says pacing was the reason.
                        val freeAt = actionTimes.first() + 60_000L
                        // The step's own budget, not the taught number: the real timeout is judged
                        // through budgetOf, which learns inside [taught, 1.5x taught]. Read from the
                        // taught number, a step taught 15s and learned to 22.5s was told the bot gave
                        // up on itself five seconds before it would have pressed - a run stopped
                        // mid-event, blamed on the bot, for something it had budget for.
                        // From the tap that started the pause, not from the clock's start: the pause is part of the
                        // budget the teach stored, and waiting it and then granting the whole timeout counted it twice.
                        val deadline = StepClock.deadlineOf(
                            stepStartedAt, lastTapAt, step.waitedMs, budgetOf(step),
                            WaitBudget.pauseInsideBudget(step)
                        )
                        if (deadline > 0L && freeAt > deadline) {
                            abort(StopWhy.PACED_OUT)
                            return
                        }
                        status = "${event.name} • بستنى مكان في الحد (${actionTimes.size}/$maxActionsPerMinute)"
                        return
                    }
                    // Did the last touch change anything? Judged on where the screen changed, not
                    // on a hash of sixty-four pixels spread over the whole screen: a game that
                    // redraws its background moved the hash with nothing happening, and a small
                    // button changing under a busy screen left the hash alone. Both readings were
                    // wrong in opposite directions, and neither said where.
                    // The wait climbs with each press that changed nothing, and the press before this
                    // one is judged once, when its rung has passed. Not on every frame in between:
                    // before the rung the screen may simply not have redrawn yet, and a judgment taken
                    // early is how a press that had worked got counted as dead.
                    // A one-shot step that pressed and changed nothing does not press again. The second
                    // press is the one that lands wherever the button was, and on a purchase sheet the
                    // game drew itself - which he never marks and the app cannot see - that press is the
                    // confirm. So the wait the second press was buying is given to the screen instead:
                    // the deadline is extended once by the rung, the frames are still read, and if
                    // nothing ever comes the run stops without blaming the step or the event.
                    val rung = if (repeats(step)) 0L else PressLadder.gapMs(unchangedTaps)
                    val rungPassed = repeats(step) || unchangedTaps == 0 || nowMs - lastTapAt >= rung
                    if (!repeats(step) && unchangedTaps > 0) {
                        if (extendedUntil == 0L) extendedUntil = nowMs + rung
                        if (nowMs < extendedUntil) {
                            if (deadGapLogged != unchangedTaps) {
                                deadGapLogged = unchangedTaps
                                reportAttempt(
                                    event.id, step.id, stepRetries + 1, match, threshold,
                                    stepWaited(nowMs, step),
                                    RunLedger.heldDeadGap(rung), stepFrames, howOf(step))
                                log(
                                    "الشاشة مردّتش على الدوسة — هستنى ${rung / 1000} ثانية " +
                                        "وبعدها أقف من غير دوسة تانية"
                                )
                            }
                            status = "${event.name} • ${step.id} (مستني الشاشة ترد)"
                            return
                        }
                        // The wait is used up. One more judgment, and it decides: still nothing changed
                        // means the screen never answered, and the run stops saying exactly that.
                        pressJudged = false
                        extendedUntil = -1L
                    }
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
                    if (rungPassed && !pressJudged && lastTapAt != 0L && before != null && after != null) {
                        val diff = ScreenDiff.changedCentre(before, after)
                        // Where the change was, as well as whether there was one. A change that
                        // happened somewhere other than the thing this step tapped is not proof the
                        // tap landed, and it is not proof it did not either: a page that opens
                        // changes everywhere. It is acted on below, and only after one more question:
                        // whether the step's own picture is still on the screen.
                        // The region is the step's own picture, as it was found on this frame:
                        // the box the matcher reported, which is in the capture's own pixels and
                        // needs nothing new stored with the step. A step taught before any of this
                        // existed has a picture, so it has a region too - which is why there is no
                        // exemption path and no step that silently skips the reading.
                        // The box the matcher reports is in the capture's own pixels; the copy the
                        // comparison runs on is smaller by a known factor.
                        val k = after.width.toFloat() / screen.width
                        // Counted, not just asked: how much of the tapped control's own box changed decides whether
                        // the press landed, and one differing cell inside an animating rectangle is not a landing.
                        val atBox = ScreenDiff.changedCells(
                            before, after,
                            ((match.x - tapRegionPad) * k).toInt(), ((match.y - tapRegionPad) * k).toInt(),
                            ((match.x + match.width + tapRegionPad) * k).toInt(),
                            ((match.y + match.height + tapRegionPad) * k).toInt()
                        )
                        reportAttempt(
                            event.id, step.id, stepRetries + 1, null, threshold,
                            stepWaited(nowMs, step),
                            when {
                                diff.changed == 0 -> "tap-no-change"
                                atBox.changed > 0 -> "tap-changed-where-tapped"
                                else -> "tap-changed-elsewhere"
                            },
                            stepFrames, howOf(step))
                        if (!repeats(step)) pressJudged = true
                        val outcome = pressOutcome(diff, atBox)
                        // Read once, and cleared whatever the outcome. The flag was read and cleared
                        // only inside the NOTHING branch, so a press the phone cancelled on a screen
                        // that changed anyway left it standing - and the next press that changed
                        // nothing was logged as cancelled and did not raise unchangedTaps. That
                        // counter is the watchdog that stops a path whose presses have stopped
                        // landing, so one stale cancellation swallowed one of its counts and a run
                        // whose taps had all stopped kept walking.
                        val wasCancelled = gesture.cancelledSince(lastTapAt)
                        gesture.clear()
                        // Carried onto the press it belongs to, while it is still that press's own fact:
                        // the effect line settles later, and by then this flag has been cleared. Matched
                        // by the press's own stamp, so a cancellation cannot be charged to another press.
                        if (wasCancelled) {
                            // A press the phone cancelled is not a press this run made. `presses` decides
                            // two things when the event ends - `done` on its ledger line, and whether the
                            // event counted as a success at all - so a run whose every press was cancelled
                            // reported the stage as played, and credited the row, while the game saw
                            // nothing. The ladder already refuses to count a cancelled press as a dead
                            // one; this is the same fact on the count that says whether anything played.
                            presses = pressesAfter(true, presses)
                            // The run-level count takes the same cancellation: without this the third
                            // number on the press line was always zero, because only one side moved.
                            pressTally.cancelled()
                            val pending = pendingEffect
                            if (pending != null && pending.at == lastTapAt) pending.cancelled = true
                        }
                        // And the run's place: a cancelled press the game never saw leaves the run
                        // standing on a step whose picture is not there, and that step's timeout is
                        // charged to a row that did nothing wrong. The decision is the pure table in
                        // PressWalk - back only when the cancel is this press's, this press advanced
                        // the run, the step it advanced to has not appeared, and no press has happened
                        // since. Anything else leaves the advance alone.
                        if (pressWalk(
                                answered = true,
                                cancelled = wasCancelled,
                                advancedByThisPress = advancedFrom >= 0 &&
                                    advancedEvent == event.id &&
                                    stepIndex == advancedFrom + 1,
                                nextStepMatched = matchedSincePress,
                                anotherPressSince = advancedAt != lastTapAt
                            ) == PressWalk.STEP_BACK
                        ) {
                            val back = advancedFrom
                            // The step the press was aimed at, with its clock and its ladder starting
                            // again: nothing happened in the game, so the visit is not evidence about
                            // anything and the run is where it was before the press. The visit record
                            // the advance wrote is left where it is - it says what the app saw, and the
                            // effect it carries is already unchecked for this press.
                            stepIndex = back
                            stepStartedAt = 0L
                            stepFrames = 0
                            lastSeen = null
                            marginalLooks = 0
                            unchangedTaps = 0
                            pressJudged = false
                            extendedUntil = 0L
                            repeatsThisStep = 0
                            awaitingSelection = event.confirmGoneAfter == stepIndex
                            selectionArmedAt = 0L
                            selectionFrames = 0
                            advancedFrom = -1
                            advancedAt = 0L
                            matchedSincePress = false
                            state.markInProgress(event.id, stepIndex)
                            notePosition()
                            log(
                                "الدوسة اتلغت والمسار كان عدّى — رجعت لخطوة ${stepIndex + 1}"
                            )
                        }
                        when {
                            outcome == PressOutcome.NOTHING -> {
                                // A gesture the phone cancelled never happened: his finger during it, the
                                // screen locking, another gesture starting. The accessibility callback is
                                // the proof, and it is the one fact that separates "the press did nothing"
                                // from "there was no press". Counted as dead it benched a row for a press
                                // that never left, so it is counted as neither - and the flag is already
                                // cleared above, for this press and for the next one alike.
                                if (wasCancelled) {
                                    log("الدوسة اتلغت من الموبايل — مش هحسبها دوسة ولا دوسة ميتة")
                                } else {
                                    unchangedTaps++
                                    if (unchangedTaps >= unchangedTapsToAbort) {
                                        if (after !== screen) after.recycle()
                                        // A repeat step that changes nothing is the sweep running out: the
                                        // screen is still. A one-shot step that pressed, waited the full
                                        // rung and still changed nothing is a screen that never answered.
                                        // Unless the phone is the suspect: frames arriving slower than the
                                        // slow-device line mean the screen had no chance to answer, and that
                                        // is the same reading the timeout branch already makes. It blames
                                        // nobody, so it does not bench the row.
                                        // Both measurements, the same AND the timeout branch makes: the phone is at
                                        // fault only when the screen got fewer looks than a decision needs AND the
                                        // median agrees. The rate test alone was true on every look on his phone, so
                                        // SCREEN_STILL and SCREEN_NEVER_ANSWERED - the sentences that say what the
                                        // screen did - could never reach him.
                                        abort(
                                            deadTapStop(
                                                repeats(step),
                                                TimeoutBlame.phoneAtFault(framesSincePress, medianGapMs())
                                            )
                                        )
                                        return
                                    }
                                }
                            }
                            // It landed where it was aimed, or the whole screen moved: a page opening
                            // is a change everywhere, and the next step is on the other side of it.
                            else -> unchangedTaps = 0
                        }
                        if (outcome == PressOutcome.ELSEWHERE) {
                            // The press landed on something, and it was not the control the step points
                            // at. Acting again is the gold risk, so the run stops here - and whether the
                            // event is to blame depends on evidence the app may not have: on this game
                            // the tree carries no text, so "no popup" can only be proven when the tree is
                            // usable at all. Unproven goes to the reason that does not blame the event,
                            // because benching a good row is the worse mistake.
                            // The runner reads the tree it already reads for popups, and nothing more:
                            // there is no interface between this and the capture service for "is a
                            // purchase up", and widening a private method to make one would be a
                            // dependency invented for one line. On this game the tree carries no text at
                            // all, so the honest answer is usually "unknown" - and unknown is written as
                            // unknown rather than guessed at.
                            //
                            // But a press that worked looks exactly like this too. When the control he pressed is
                            // gone from the screen afterwards, the press landed, wherever the pixels changed: a
                            // claim button that disappears while a counter in a corner is the only visible
                            // difference, or a control whose highlight is too small to clear the fraction while a
                            // panel elsewhere refreshes. Both are common in this game, and the cost of misreading
                            // them is not the press - it is the run, the streak and the bench.
                            //
                            // Asked on the full frame rather than the 180-wide copy: the answer is binary, and a
                            // wrong scale can only make it say "still there", which keeps today's stop - the safe
                            // direction.
                            val gone = runCatching {
                                val ref = template(image) ?: return@runCatching false
                                find(
                                    frameScreen, ref,
                                    step.mask?.let { template(it) }, step.threshold
                                ) == null
                            }.getOrDefault(false)
                            // Asked whatever the picture says. It used to be skipped when the control
                            // had vanished - the answer was written as "unknown" without looking - so a
                            // press that opened the game's purchase sheet was recorded as landed, logged
                            // as a press that worked, and the run advanced a step it had not finished.
                            // The sheet is the one thing that must never be read as progress.
                            // One read for the freshness check and for the sheet it looks for, like every other
                            // gate since the tree gained a snap: two accessors are two moments, and the state this
                            // answers is exactly the one a window can change between them. The sheet is the one
                            // thing that must never be read as progress, so it must not be read off a tree that
                            // nothing vouched for.
                            val tree = com.fishbot.capture.TreeSnapshot.taken()
                            val popup = when {
                                !treeUsable(tree) -> "unknown"
                                PopupGate.purchaseOffered(tree.nodes) -> "yes"
                                else -> "no"
                            }
                            val share = diff.changed.toFloat() / diff.cells.coerceAtLeast(1).toFloat()
                            if (after !== screen) after.recycle()
                            RunLedger.pressElsewhere(
                                context, nowMs, event.id, step.id,
                                "${match.x},${match.y},${match.width}x${match.height}",
                                share, popup, gone = if (gone) 1 else 0,
                                // The numbers the share cannot carry: how much of the control's own face moved, out
                                // of how much of it, against the floor the judgement used. Two cells of forty and ten
                                // of four hundred are the same share and two different presses.
                                changed = atBox.changed, cells = atBox.cells,
                                // The floor the judgement actually used, not the constant it starts from: on a
                                // one-cell box the two differ, and a line saying cells=1 floor=2 would read as a
                                // press that could not land when it did.
                                floor = com.fishbot.capture.pressFloorFor(atBox.cells)
                            )
                            // The decision is PressElsewhere's, so it can be tested without a frame.
                            when (val verdict = PressElsewhere.of(gone, popup)) {
                                is PressElsewhere.Verdict.Landed -> {
                                    log(
                                        "الدوسة نزلت والتغيير كان برة الخطوة، وصورة الخطوة اختفت — يبقى الدوسة وصلت"
                                    )
                                    advanceStep()
                                }
                                is PressElsewhere.Verdict.Stop -> {
                                    log(
                                        "الدوسة نزلت برة الخطوة — التغيير حصل في حتة تانية " +
                                            "(نسبة ${String.format(java.util.Locale.US, "%.2f", share)}، " +
                                            "نافذة=$popup)"
                                    )
                                    // Three outcomes, not two. "yes" is a window he can close; "no" is the press
                                    // missing with nothing over the game; "unknown" - the usual answer here,
                                    // because the tree carries no words - says the press missed and the app could
                                    // not see, instead of sending him to look for a window that may not exist.
                                    abort(verdict.why)
                                }
                            }
                            return
                        }
                    }
                    // Recycled whether the press was judged or held: a scaled copy made for a
                    // comparison that did not happen is still a bitmap the capture thread cannot spare.
                    if (after != null && after !== screen) after.recycle()
                    val refusal = TapGate.allowWhy(nowMs, repeatStep = repeats(step))
                    if (refusal != TapGate.Refusal.NONE) {
                        status = "${event.name} • ${stepLabel(event)} (مستني)"
                        // The floor between two presses is a wait, not a stop. Ending the run here is
                        // how a run that pressed twice inside 700ms reported itself as a refused tap
                        // and stopped, with nothing on the line to say it was only too soon.
                        // Monitor only is the runner and the gate disagreeing about whether the run
                        // is live, not a broken run: it waits, and the monitor line is what tells him
                        // nothing was pressed. Only a gate that is closed under a live run stops it.
                        if (refusal == TapGate.Refusal.NOT_ARMED) {
                            // The gate was closed under a run that is still live, which is never the service
                            // being off - the frames are arriving through it. Whatever closed the gate is on
                            // the gate's own record, and that is the line the log gets.
                            val closed = TapGate.stopReason
                            log(
                                "الهجمة مش مسموحة (NOT_ARMED) — بوقف" +
                                    if (closed.isBlank()) "" else " · القفل اتقفل بـ: $closed"
                            )
                            abort(StopWhy.GATE_CLOSED)
                        }
                        return
                    }
                    if (frameAtMs > 0L) {
                        RunLedger.pressAge(context, nowMsForLedger(), step.id, nowMs - frameAtMs)
                    }
                    if (tap(x, y)) {
                        presses++
                        pressTally.press()
                        lastTapAt = nowMs
                        // The count starts at the press: what the dead-tap judgement reads is the frames the
                        // screen had between the press and the answer.
                        framesSincePress = 0
                        deadGapLogged = -1
                        pressJudged = false
                        watchEffect(event, step, match, screen, nowMs)
                        rememberTouch(screen)
                        actionTimes.addLast(nowMs)
                        log("دوس ${step.id} (${match.score.toString().take(4)})")
                        if (!repeats(step)) {
                            // What this press is about to do to the run's place, kept before it does it:
                            // the answer about the gesture arrives later, and a cancellation has to be
                            // judged against the step this press left, not against where the run is by
                            // then.
                            advancedFrom = stepIndex
                            advancedEvent = event.id
                            advancedAt = nowMs
                            matchedSincePress = false
                            advanceStep()
                        }
                    } else {
                        // A gold-ticket refusal is not this event failing: it stops the run and
                        // says so, and the row is not counted towards being benched.
                        // The words, and the one decision they lead to: stopForRefusal holds the
                        // whole table, unchanged and in the same order, and is tested on its own. The
                        // ticket sentence is the only one the runner still shapes, because it carries
                        // the guard's count beside it - the number he reads where he reads what it last
                        // said.
                        val why = stopForRefusal(TapGate.refusedFor(), TapGate.lastTapRefusal)
                        if (why == StopWhy.TICKETS) {
                            abort(TapGate.refusalLine(StopWhy.TICKETS.line(), TapGate.ticketRefusals))
                        } else {
                            abort(why)
                        }
                    }
                }
            }
            return
        }

        // A look that found nothing clears the agreement: the escape hatch counts looks that all
        // found the picture, so a step flickering between found and not-found must not reach it
        // without two agreeing looks first.
        lastSeen = null
        marginalLooks = 0
        if (StepClock.expiredAt(nowMs, StepClock.deadlineOf(
                stepStartedAt, lastTapAt, step.waitedMs, budgetOf(step),
                WaitBudget.pauseInsideBudget(step)
            ))) {
            // Before blaming the step: did it even get a fair look? Fewer looks than a step needs, or a
            // median gap between frames that the app cannot work with, means the phone was not keeping up -
            // and STEP_TIMEOUT would bench a row that was working and send him to re-teach a step that is
            // fine.
            // Did this step run out of a budget that its own hits say was too short? Then the app is the
            // one that was wrong, not the event, and STEP_TIMEOUT would bench a row that works.
            // Late is the app's own grown budget running out, not the flat taught number: only a step
            // whose hits have taught the app a wait can be "still on its way". The old test was three
            // fifths of whatever the budget was, and this branch is only reached once the budget is
            // already spent - so it was true of every step that ever timed out, and STEP_TIMEOUT could
            // not be said at all. He was told to wait for a step that was never coming, instead of
            // being sent to open the event and look at it.
            // A learned wait only counts as learned when it is above his own number: a stored wait the clamp
            // pulled all the way down to timeoutMs is his timeout, not a stale learned value, and blaming
            // the learned number for it sends him to re-teach a step that is fine.
            val lateTimeout = step.waitMs > 0L && WaitBudget.effective(step) > step.timeoutMs
            if (TimeoutBlame.phoneAtFault(stepFrames, medianGapMs())) {
                log(
                    "الخطوة ${step.id} أخدت $stepFrames لقطة بس، والفريمات كل " +
                        "${medianGapMs()} ms — ده الموبايل مش الخطوة"
                )
                abort(StopWhy.SLOW_DEVICE)
                return
            }
            // The measurement both tracks asked for, and nothing else: at the first failure of a step,
            // both signatures and what the comparator says about them. The step's screen has been
            // measured, stored and never read since it was added, and the distinction its own doc
            // promises - "has not appeared yet" against "a different screen altogether" - is the one
            // every failure is currently denied. Whether it can carry a decision is a question about
            // his game's signature stability, and this is the line that answers it on his phone.
            if (signatureLogged) {
                // Once per visit. The line answers one question - is this game's signature stable enough for the
                // comparison to mean anything - and the first failure of a visit answers it as well as the fifth.
            } else if (step.screen.isNotBlank()) {
                signatureLogged = true
                runCatching {
                    val frameSig = com.fishbot.capture.ScreenDiff.signature(screen)
                    val same = com.fishbot.capture.ScreenDiff.sameScreen(step.screen, frameSig)
                    // How many of the 24x48 cells moved, as a fraction: sameScreen answers yes or no at
                    // its tolerance, and the fraction is what says whether that tolerance is anywhere
                    // near his game. Empty when the two signatures are not the same shape at all.
                    val moved = runCatching {
                        val cells = step.screen.length
                        if (frameSig.length != cells) -1.0
                        else step.screen.indices.count { step.screen[it] != frameSig[it] }.toDouble() / cells
                    }.getOrDefault(-1.0)
                    log(
                        "signature ${step.id}: taught=${step.screen.take(16)}… " +
                            "frame=${frameSig.take(16)}… same=$same moved=" +
                            String.format(java.util.Locale.US, "%.3f", moved)
                    )
                }.onFailure { log("signature ${step.id}: مش اتقاست (${it.javaClass.simpleName})") }
            } else {
                signatureLogged = true
                log("signature ${step.id}: الخطوة دي ملهاش توقيع محفوظ")
            }
            // A step that never matched is an attempt without a hit: the threshold rule reads attempts
            // as well as hits, and a step that only ever misses must never have its bar lowered.
            stepRecords[step.id] = AdaptiveThreshold.fold(recordFor(event, step), null, firstTry = false)
            // One scan at the timeout, never per frame, and it runs whatever the fallback is: the
            // line written below cannot calibrate the case it exists for - a step that has started
            // failing - without a score. The threshold is zero because the question is what the best
            // placement scored, not whether it was good enough.
            var probeFailed = false
            // Set by the census below, read by the three step-0 stops. False until it is measured: a frame
            // that never reached the census must not be read as "the event is not there".
            var entryNowhere = false
            val near = try {
                find(frameScreen, reference, mask, 0.0)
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
            if (near != null && near.score > visitBest) {
                visitBest = near.score
                visitBestUp = near.runnerUp
            }
            if (near != null && step.matchX > 0f && step.matchY > 0f && screen.width > 0) {
                val fx = near.centerX / screen.width
                val fy = near.centerY / screen.height
                val atTaught = kotlin.math.abs(fx - step.matchX) <= 0.10f &&
                    kotlin.math.abs(fy - step.matchY) <= 0.10f
                stepRecords[step.id] = AdaptiveThreshold.foldNearEvidence(
                    recordFor(event, step), near.score, atTaught, runnerUp = near.runnerUp
                )
                // Kept for the store, not for the ledger: only a placement at the taught position is evidence
                // about this step's picture.
                if (atTaught && near.score > visitNear) {
                    visitNear = near.score
                    visitNearUp = near.runnerUp
                }
            }
            // The frame goes out with the placement that was on it, for whoever keeps failed frames.
            // Handed over, never acted on here: a picture the app cut is a proposal until he taps.
            if (near != null && onFailedStep != null) {
                onFailedStep.invoke(
                    event.id, step.id, screen, near, threshold,
                    step.pressX / scaleX, step.pressY / scaleY
                )
            }
            // The outline found it where the fills could not: that is a reskin, not a broken step,
            // and the run stops with a question instead of a verdict. Nothing is pressed - a shape is
            // shared by more than one control - and nothing is written against the event.
            // Asked once, here, and not on every frame: the shape search is a full walk of the edge
            // image, and a step that is merely slow must not pay for it sixty times.
            val shape = if (reference != null) {
                TemplateMatcher.findEdges(
                    frameScreen, reference, MatchThreshold.EDGE, expectedScaleForLook
                )
            } else {
                null
            }
            if (shape != null) {
                status = "${event.name} • ${step.id} — الصورة دي شكلها اتغيرت"
                // Not «هستأذن» any more: there is nothing to ask with, and a log that promises a
                // question he never gets is the same false sentence as the one on the page.
                log("${step.id}: المطابقة بالشكل بس (${"%.3f".format(shape.score)}) — مش هدوس، بوقف وأقول له يعلّمها تاني")
                // No callback: see the note on the constructor. The frame is not kept, and the stop
                // sentence names the thing he can do - teach the step again from the screen it is on.
                abort(StopWhy.PICTURE_CHANGED)
            }
            // The colour floor refuses a placement instead of returning it, so a step whose picture was on
            // the screen the whole time arrives here as "not found" with nothing to explain it. The refused
            // placement is evidence about the screen, not a thing to press: it goes on the attempt line and
            // nowhere else - never into the threshold record, never into a press.
            val refusedPlacement = if (near == null) lastRefused() else null
            // A refused placement is not an unknown screen: a placement was found, so the app's own picture is on
            // that screen. Ending it as «شاشة مش معروفة» tells him the opposite of what happened, and retrying it
            // changes nothing - the picture is there, the colour is what moved. So it ends here, with its own
            // ending, after the attempt is written with the score and the colour that refused it. It is never
            // pressed, and it does not bench the row: the floor is still a number with no day of evidence behind it.
            if (refusedPlacement != null) {
                reportAttempt(
                    event.id, step.id, stepRetries + 1, refusedPlacement, threshold,
                    stepWaited(nowMs, step), "rejected:colour", stepFrames, howOf(step))
                val nearScore = String.format(java.util.Locale.US, "%.2f", refusedPlacement.score)
                val colourScore = String.format(java.util.Locale.US, "%.2f", refusedPlacement.chroma)
                log("صورة ${step.id} كانت على الشاشة بس اللون مش قريب (أحسن $nearScore · لون $colourScore)")
                failEvent(StopWhy.COLOUR_REFUSED)
                return
            }
            // Only if the shape route did not already stop the run: a reskin is a question about this step,
            // and an unknown screen is a statement about the whole screen - the question has to be asked
            // first, or the census answers it for him with a dead end.
            if (!aborted) {
                // Before anything is blamed: is this screen the app's own at all? One census, one line, and a
                // screen that holds none of the app's pictures is not a step failing - it is a screen nobody
                // taught, and blaming the row for it benches a path that is fine.
                val found = census(screen)
                lastCensusHits = found.hits
                // Measured once, here, so the three step-0 stops cannot drift apart: the census says the
                // screen still holds his other events, the probe says this event's own picture is nowhere.
                entryNowhere = EntryAbsence.outOfSeason(
                    isEntry = stepIndex == EntryAbsence.entryIndex(event.entry, event.steps),
                    censusHits = lastCensusHits,
                    probeFound = near != null,
                    probeRan = !probeFailed
                )
                RunLedger.census(context, nowMsForLedger(), event.id, step.id, found.hits, found.best, found.seen)
                if (found.hits > 0 && found.seen.isNotBlank()) {
                    // The screen is one the app knows: say which, so the log answers "where was the bot" and not only
                    // "what was missing". This is the line a report reader needs to tell a reskin from a wrong screen.
                    log(
                        "الشاشة دي عليها «${found.seen}» " +
                            "(${String.format(java.util.Locale.US, "%.2f", found.best)}) — " +
                            "مش عليها ${step.id}"
                    )
                }
                if (found.hits == 0 && !probeFailed) {
                    // One read, for the same reason: the words this line and the saved note carry are the words
                    // of the screen the check passed on, not of whatever replaced it a moment later.
                    val tree = com.fishbot.capture.TreeSnapshot.taken()
                    val words = if (treeUsable(tree)) {
                        tree.nodes.mapNotNull { it.text?.trim() }
                            .filter { it.isNotEmpty() }.distinct().take(8)
                    } else {
                        emptyList()
                    }
                    log(
                        if (words.isEmpty()) {
                            "شاشة مش معروفة — محفوظة كصورة: ${event.name} / ${step.id}"
                        } else {
                            "شاشة مش معروفة: ${words.joinToString(" · ")}"
                        }
                    )
                    UnknownScreen.note(context, event.id, step.id, screen, words, nowMs, event.name)
                    abort(StopWhy.UNKNOWN_SCREEN)
                }
            }
            // A step that cannot be matched with confidence does not stay unmatched: the row's own fallback picks
            // what happens next, and every branch below either leaves the step or ends the run. This block used to
            // sit behind a bare `return`, which made it unreachable - so a step that timed out on a screen the app
            // knew did nothing at all, frame after frame, and SKIP, RETRY and STOP never ran once.
            when (step.fallback) {
                StepFallback.RETRY -> {
                    reportAttempt(
                        event.id, step.id, stepRetries + 1, near, threshold,
                        stepWaited(nowMs, step),
                        // A refusal is not a miss: the picture was there and its colour was wrong,
                        // and that is a different line from the game hiding the step.
                        when {
                            probeFailed -> "unmeasured"
                            // Late is not the picture being absent: the step is known to take this long,
                            // and its budget ran out while it was still on its way.
                            lateTimeout -> "late"
                            // The picture is on the screen more than once and nothing says which one
                            // is his. A refusal, not a miss: it must never raise a threshold or
                            // bench a row, so the ledger can count it with the unscored.
                            TemplateMatcher.lastRefusal == TemplateMatcher.AMBIGUITY_REFUSAL -> "rejected:ambiguous"
                            TemplateMatcher.lastRefusal == TemplateMatcher.NO_ANCHOR_REFUSAL -> "rejected:no-anchor"
                            else -> "timeout"
                        },
                        stepFrames, howOf(step)
                    )
                    // Ten failures on one step of one event is not missing experience: with the record
                    // this step now keeps, a step still failing after ten rounds is a defect in the
                    // learning or the matching, and the row has to say so rather than wait for more data.
                    // The count is the step's own, kept in its record and carried between runs. A map
                    // here lived for one run, and one run gives a step at most MAX_STEP_RETRIES + 1
                    // attempts, so the line below could never be reached.
                    val fails = stepRecords[step.id]?.fails ?: 0
                    if (fails >= 10) {
                        log("${step.id} فشل 10 مرات — عيب في التعلم أو المطابقة، مش محتاج خبرة أكتر")
                        status = "${event.name} • ${step.id} فشل 10 مرات — عيب"
                    }
                    stepRetries++
                    if (stepRetries > MAX_STEP_RETRIES) {
                        failEvent(EntryAbsence.stopFor(entryNowhere, StopWhy.STEP_NOT_MATCHED))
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
                    val best = (near ?: refusedPlacement)?.score?.toString()?.take(4) ?: "—"
                    // The gate refused because the screen holds two of this picture, and the probe
                    // above is refused for the same reason - so "no score" here means "two of them",
                    // not "nothing". Said in the same sentence he already reads, not left for the
                    // ledger: a refusal that only exists in a field is a refusal he cannot act on.
                    if (TemplateMatcher.lastRefusal == TemplateMatcher.AMBIGUITY_REFUSAL ||
                        TemplateMatcher.lastRefusal == TemplateMatcher.NO_ANCHOR_REFUSAL
                    ) {
                        // Two placements either way, and the sentence differs by why the app could not
                        // choose: a taught point that did not clear the threshold, or no taught point at
                        // all - which is one press away from being fixed and is not a picture problem.
                        val noAnchor = TemplateMatcher.lastRefusal == TemplateMatcher.NO_ANCHOR_REFUSAL
                        log(
                            if (noAnchor) "${step.id}: نسختين من الصورة ومفيش نقطة دُست عليها — مش هدوس"
                            else "${step.id}: فيه نسختين من الصورة على الشاشة — مش عارف أنهي واحدة هي — مش هدوس"
                        )
                        status = if (noAnchor) "${event.name} • ${step.id} (الصورة مكررة · مفيش نقطة دوس)"
                        else "${event.name} • ${step.id} (الصورة مكررة · مش عارف أنهي واحدة)"
                        stepRetries++
                        if (stepRetries > MAX_STEP_RETRIES) {
                            // Its own verdict, because it is its own fault: the picture is there twice
                            // and the app cannot tell which one is his. The line above says it too.
                            failEvent(if (noAnchor) StopWhy.AMBIGUOUS_NO_ANCHOR else StopWhy.AMBIGUOUS)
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
                    // A step in the middle of a path that is allowed to be missing - a chore already done today, a
                    // screen the game only shows sometimes - is passed over instead of stopping the run. A skip
                    // presses nothing, and the next step still has to match on its own before anything is tapped,
                    // so walking past one cannot produce a press nobody verified.
                    //
                    // Neither end of a path may be walked past, and both stop in the same words a row that never
                    // allowed a skip uses. The entry step is how the row is recognised: skipped, the run walks into
                    // an event that is not on screen and starts pressing inside whatever is there, which is the one
                    // place a skip turns "not here" into a wrong action. The last step is the press that ends the
                    // stage: skipped, the run reaches the end of the path and finishEvent's skipped branch marks the
                    // event done and counts it as played, so a stage that never closed is recorded as one that did.
                    //
                    // Bounded per event as well: a path whose pictures all vanished must not slide through the whole
                    // event on skips. Past the bound it is a timeout, which is the honest reading of a row that no
                    // longer matches anywhere.
                    // The entry is the step whose picture the row is recognised by, which is not step 0
                    // when a press came before the first frame: such a step is kept with no picture and
                    // the entry sits at index 1, where a comparison against zero called it skippable.
                    val entryAt = EntryAbsence.entryIndex(event.entry, event.steps)
                    if (stepIndex == entryAt || stepIndex + 1 >= event.steps.size) {
                        log(
                            "${step.id}: مش بعديها — " + if (stepIndex == entryAt) {
                                "منها بيتعرف الحدث، ومش بتتعدى"
                            } else {
                                "دي آخر خطوة، وبيها بيعرف إن المرحلة خلصت"
                            }
                        )
                        // Out of season, not broken. The entry picture is nowhere, the probe found no
                        // placement at all, and the census found other events of his on this screen:
                        // the panel is open and this event is not offered today. Blaming it would
                        // streak and bench a good row that cannot earn the success that clears it.
                        // A near placement below the threshold still blames - that is the art moving.
                        if (entryNowhere) {
                            log("${event.name}: مش على الشاشة النهارده — البوت مش هيعمل حاجة")
                            failEvent(StopWhy.OUT_OF_SEASON)
                            return
                        }
                        // The first step's picture is the one the event is recognised by, and the
                        // one repair the app will never make itself - so it is named.
                        failEvent(if (stepIndex == entryAt) StopWhy.ENTRY_PICTURE else StopWhy.STEP_TIMEOUT)
                        return
                    }
                    if (skippedSteps >= MAX_SKIPS_PER_EVENT) {
                        log("عدّيت ${MAX_SKIPS_PER_EVENT} خطوات في ${event.name} — ده مش خطوة اختيارية")
                        failEvent(StopWhy.STEP_TIMEOUT)
                        return
                    }
                    skippedSteps++
                    // Carried, so the record is not written as a failed visit: a skip is the app doing
                    // what it was told, not a picture that stopped matching.
                    visitSkipped = true
                    // "absent", not "skipped": a word AttemptHistory does not know, so an optional step's normal
                    // absence stays unscored and can never raise a threshold. "skipped" was in MISSES, which made a
                    // step that is supposed to be missing look like drift.
                    reportAttempt(
                        event.id, step.id, stepRetries + 1, null, threshold,
                        stepWaited(nowMs, step), "absent", stepFrames, howOf(step))
                    log("خطوة اختيارية مش موجودة: ${step.id} — بعديها")
                    status = "${event.name} • عدّيت الخطوة ${StopWhy.stepNumber(stepIndex)}"
                    stepRetries = 0
                    stepStartedAt = 0L
                    stepFrames = 0
                    advanceStep()
                    return
                }
                StepFallback.STOP -> {
                    // The same screen under RETRY costs nothing and under STOP benched the row: a picture
                    // that is on the screen twice is not a picture that failed to appear, and «افتح الحدث
                    // وشوف الخطوة دي» cannot help when it is already there twice - the only repair it
                    // offers re-cuts the same duplicate. STOP is what he picks for steps that must not be
                    // walked past, and those are exactly the screens with two identical controls on them.
                    // So the refusal is read first, here, and answered with the verdict that already
                    // exists for it: AMBIGUOUS blames nothing, so three of these no longer bench a row
                    // whose pictures are all correct.
                    if (TemplateMatcher.lastRefusal == TemplateMatcher.AMBIGUITY_REFUSAL ||
                        TemplateMatcher.lastRefusal == TemplateMatcher.NO_ANCHOR_REFUSAL
                    ) {
                        val noAnchor = TemplateMatcher.lastRefusal == TemplateMatcher.NO_ANCHOR_REFUSAL
                        log(
                            if (noAnchor) "${step.id}: نسختين من الصورة ومفيش نقطة دُست عليها — مش هدوس"
                            else "${step.id}: فيه نسختين من الصورة على الشاشة — مش عارف أنهي واحدة هي — مش هدوس"
                        )
                        // And on the row's own page: a stop that lives only in the file is the defect
                        // this page was built to end, and this branch wrote no attempt line at all.
                        reportAttempt(
                            event.id, step.id, stepRetries + 1, near, threshold,
                            stepWaited(nowMs, step),
                            if (noAnchor) "rejected:no-anchor" else "rejected:ambiguous",
                            stepFrames, howOf(step)
                        )
                        failEvent(if (noAnchor) StopWhy.AMBIGUOUS_NO_ANCHOR else StopWhy.AMBIGUOUS)
                        return
                    }
                    // Three faults, three words. A step that never appeared is the picture; a step whose
                    // taught wait was short is the app's flat guess; and a step that ran past a wait the app
                    // itself had grown for it is the learned number going stale. The last one used to read
                    // exactly like the first.
                    val grown = step.waitMs > 0L && lateTimeout
                    if (grown) {
                        log(
                            "الخطوة ${step.id} عدّت وقتها المتعلم (${WaitBudget.effective(step)} ms) — " +
                                "الوقت اللي اتعلمته بقى قصير"
                        )
                    }
                    failEvent(
                        when {
                            grown -> StopWhy.STEP_OUTGREW_WAIT
                            lateTimeout -> StopWhy.STEP_SLOW
                            else -> EntryAbsence.stopFor(entryNowhere, StopWhy.STEP_TIMEOUT)
                        }
                    )
                    return
                }
            }
        }
        status = "${event.name} • ${stepLabel(event)}"
    }
}

/**
 * Whether a step-0 miss means the event is not on the screen today.
 *
 * His game rotates its events out and brings them back, and an event that is simply not offered today looks
 * exactly like an event whose picture aged. StopWhy.OUT_OF_SEASON is that answer, and this is the one place
 * that decides it: the entry step's miss was checked at one of the three step-0 stops and the other two kept
 * blaming the row, so an out-of-season event still streaked a good row - REVIEW on the first run, benched on
 * the sixth, and a benched row cannot earn the success that clears it.
 *
 * Both halves have to agree:
 *
 * - [censusHits] is how many of the app's pictures are on the frame. Zero means the screen is not his at all,
 *   which already has its own stop before this is asked - so this needs at least one hit, or a wrong screen
 *   would read as an event that is out of season.
 * - [probeFound] is the timeout probe: the event's own picture, searched at the floor of zero, found somewhere
 *   on the frame. Found but below the bar is the art having moved, which is a real repair and stays blamed;
 *   found nowhere is absence.
 * - [probeRan] is false when the probe threw. A measurement that was never taken cannot say the picture is
 *   absent, so it answers no and the old stop stands.
 *
 * [stopFor] is the mapping itself, in one place, for the same reason.
 */
internal object EntryAbsence {

    fun outOfSeason(isEntry: Boolean, censusHits: Int, probeFound: Boolean, probeRan: Boolean): Boolean =
        isEntry && censusHits > 0 && !probeFound && probeRan

    /**
     * Which step of a path the row is recognised by.
     *
     * The entry is a picture, and [entry] is the one the row carries - so the answer is the step whose
     * image is that picture, which is not always the first: a press that came before the first frame is
     * kept with no picture at all, and EventRows sets the entry to the first step that has one. Asking
     * "is this step 0" therefore called that picture skippable, and skipping the entry is the one skip
     * that turns "not here" into a press inside whatever else is on the screen.
     *
     * Zero when the entry is blank or no step carries it, which is the old answer for a row with no
     * draft and keeps every such row exactly as it was.
     */
    fun entryIndex(entry: String?, steps: List<FlowStep>): Int {
        if (entry.isNullOrBlank()) return 0
        val at = steps.indexOfFirst { it.image == entry }
        return if (at >= 0) at else 0
    }

    /**
     * The same rule from bare picture paths, for a caller holding a row's own JSON.
     *
     * The entry is the first step with a picture - [entryIndex]'s answer by another door, since the entry
     * a built event carries is exactly that first picture. One implementation for the note that judges a
     * step's bar, so the note and the runner cannot disagree about which step is recognised.
     */
    fun entryIndexOfImages(images: List<String>): Int {
        // A name AND a file behind it, which is the predicate the row's own entry now uses. With the name alone
        // the two disagreed: delete the first step's picture, keep the second, and the runner takes step 2 as the
        // entry while this still answers 0 - so the page offered «امسح» on step 2 and the repair sheet offered to
        // skip it, on the one step whose absence stops the event, and «امسح» went through dropStep and dropped the
        // picture the row is recognised by. Longer term this and EventRow.hasPicture should be one function; the
        // store and this file do not share one yet.
        val at = images.indexOfFirst { path ->
            !path.isNullOrBlank() && runCatching { java.io.File(path).isFile }.getOrDefault(false)
        }
        return if (at >= 0) at else 0
    }

    /** The stop for a step that did not appear: absence keeps the row, a picture that moved does not. */
    fun stopFor(outOfSeason: Boolean, otherwise: StopWhy): StopWhy =
        if (outOfSeason) StopWhy.OUT_OF_SEASON else otherwise
}

/**
 * How long the run waits before pressing again after a press that changed nothing.
 *
 * The gate underneath refuses two touches closer than 700ms, and that is a floor, not a rhythm: two
 * dead judgments at the same interval gave a slow screen no more chance on the second than on the
 * first, and then stopped the run. So the wait climbs - 700ms, then four seconds - and the run stops
 * after the second, which is about four and a half seconds of the game being given a chance to answer.
 *
 * Two, not three, and the second wait is the long one. The second judgment is not a second press: it is
 * the same press, judged again after the wait, which is the time a second press would have bought it.
 * The header used to promise three taps and seven seconds while the code stopped at two and 2.7s, and
 * only one of the two was the code - on his phone, whose capture is slow enough that a control's answer
 * can arrive at three seconds, that short ladder blamed the row for the phone.
 *
 * A repeat step does not climb. A sweep or a tap-again control has a short gap on purpose, and slowing
 * it would turn a sweep into a crawl.
 *
 * The three numbers live here, together, for the same reason MatchThreshold's do: one place to read
 * them, one place to change them, and no literal in the middle of a frame path.
 */
internal object PressLadder {

    /** The wait before the next press, by how many presses have already changed nothing. */
    val gapsMs = longArrayOf(700L, 4_000L)

    /**
     * How many dead judgments of the same press stop the run: two.
     *
     * For a one-shot step the second judgment is not a second press - it is the same press, judged again
     * after the wait - and that is the shape the gold rule wants: the screen gets exactly the time a
     * second press would have bought it, and no second touch ever leaves. A repeat step keeps pressing,
     * because a sweep is a control he expects to keep going, and it stops at the same two.
     */
    const val DEAD_TAPS_TO_STOP = 2

    /** The gap before the next press, given how many presses have already changed nothing. */
    fun gapMs(deadTaps: Int): Long = gapsMs[deadTaps.coerceIn(0, gapsMs.size - 1)]
}

/**
 * Whether this match can be aimed at his own press point, or must be pressed at its centre.
 *
 * Pure, and top level so it can be tested without a screen or a runner: three things can make the
 * fraction meaningless for the box that was found. No fraction was ever measured; the find came from
 * the picture's middle 60% rather than the picture; or the control was found by its words, and a text
 * find describes a text box, not the picture. Each of those aims a press somewhere he did not press.
 */
internal fun canAimAtHisPoint(match: Match, step: FlowStep, route: String): Boolean {
    if (step.pressFx < 0f || step.pressFy < 0f) return false
    if (match.fromCentreCrop) return false
    if (route == "text" || route.isEmpty()) return false
    return match.width > 0 && match.height > 0
}


/** What a run does with the events he ticked. */
internal sealed class Pick {
    /** Everything: he ticked nothing, or this run is not the list's to filter. */
    object All : Pick()

    /** These events, and nothing else. */
    class Only(val ids: Set<String>) : Pick()

    /** Nothing he ticked is in this run and none of it is on disk: play everything, forget the ticks. */
    object Dead : Pick()
}

/**
 * Which events a run may play, from the set he ticked and the events the run holds.
 *
 * Pure, so the rule can be asked without a phone or a flow. The ids are matched against the events
 * this run holds, because the stored set outlives the rows it names: a row he deleted leaves its id
 * behind, and a filter built from dead ids alone would match nothing and play nothing.
 *
 * Three runs are not the list's to filter, and judging them against their own few events called his
 * selection gone when it was not:
 *  - a run that holds no events of its own - a mode round, a farm pass - is driven by its own event
 *    and holds an empty flow, so every ticked id looked dead;
 *  - a run of one row he picked by hand holds that row's events, and his ticks name other rows; a hand
 *    pick is a stronger statement than a box, so it plays that row whatever the boxes say;
 *  - a ticked row that is still on disk but not in this run is benched, which is temporary: the ticks
 *    stay, and the run plays everything because nothing ticked is playable.
 * Both of the first two cleared his ticks and said «اللي علّمت عليهم مش موجودين» about rows that were
 * still on the page.
 */
internal fun pickFor(
    ticked: Set<String>,
    here: Set<String>,
    singleRow: Boolean,
    anyOnDisk: Boolean = true
): Pick = when {
    ticked.isEmpty() -> Pick.All
    here.isEmpty() -> Pick.All
    singleRow -> Pick.All
    else -> {
        val live = ticked.filter { it in here }.toSet()
        when {
            live.isNotEmpty() -> Pick.Only(live)
            anyOnDisk -> Pick.All
            else -> Pick.Dead
        }
    }
}

/**
 * The press count after the phone's own answer about the last gesture.
 *
 * A cancelled gesture never left, so it is not a press this run made: [presses] is written to the event's
 * ledger line as `tries` and decides `done`, and it decides whether the event counted as a success at
 * all. A run whose every press the phone cancelled must not report a stage it never played, and must not
 * credit the row for it. Pure, so the rule can be asserted without a runner or a phone.
 */
internal fun pressesAfter(cancelled: Boolean, presses: Int): Int =
    if (cancelled) (presses - 1).coerceAtLeast(0) else presses
