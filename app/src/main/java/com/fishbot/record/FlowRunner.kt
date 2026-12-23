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
    /** Told the score of every match, so a step that weakens can be marked fragile. */
    private val onStepScore: ((eventId: String, stepId: String, score: Double) -> Unit)? = null,
    private val loadTemplate: (String) -> Bitmap?,
    private val log: (String) -> Unit,
    /** Where a template was found; injectable so tests can drive the tap branch for certain. */
    private val find: (Bitmap, Bitmap, Double) -> Match? = { screen, template, threshold ->
        // The tolerant match tries the anchor and then its centre, so a badge that changed on a
        // corner of what he pressed cannot lose the step.
        TemplateMatcher.findTolerant(screen, template, threshold)
    }
) {
    private enum class Phase { DISCOVER, PLAY, RESCAN }

    private val templates = HashMap<String, Bitmap?>()
    private var directStarted = false
    private var finished = false
    private var stepRetries = 0
    private var awaitingSelection = false
    private val queue = ArrayDeque<FlowEvent>()
    private var phase = Phase.DISCOVER
    private var current: FlowEvent? = null
    private var stepIndex = 0
    private var stepStartedAt = 0L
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
    private var lastSignature = 0L
    private var unchangedTaps = 0
    private val actionTimes = ArrayDeque<Long>()
    private var aborted = false

    private val maxRunMs = 10 * 60_000L
    private val maxActionsPerMinute = 30
    private val repeatGapMs = 250L
    private val maxRepeatsPerStep = 12
    private val unchangedTapsToAbort = 3
    private val MAX_STEP_RETRIES = 3

    private fun template(path: String): Bitmap? = templates.getOrPut(path) { loadTemplate(path) }

    private fun step(): FlowStep? = current?.steps?.getOrNull(stepIndex)

    private fun knownEvents(): List<FlowEvent> = flow.events.filter { event ->
        (onlyEventId == null || event.id == onlyEventId) && event.entry != null
    }

    /** Coarse fingerprint of the screen: cheap, and enough to tell "nothing happened" apart. */
    private fun signature(screen: Bitmap): Long {
        var hash = 17L
        val stepX = (screen.width / 8).coerceAtLeast(1)
        val stepY = (screen.height / 8).coerceAtLeast(1)
        var x = stepX / 2
        while (x < screen.width) {
            var y = stepY / 2
            while (y < screen.height) {
                hash = hash * 31 + screen.getPixel(x, y)
                y += stepY
            }
            x += stepX
        }
        return hash
    }

    /**
     * Ends the run and leaves the screen to him. The event is marked محل نظر with the reason, and
     * nothing resumes on its own: a new run has to be started by hand.
     */
    private fun abort(reason: String) {
        if (aborted) return
        aborted = true
        isAborted = true
        TapGate.close(reason)
        current?.let { event ->
            EventStore.noteFailure(context, event.id, reason, stepIndex + 1, event.steps.size)
            log("وقف آمن: $reason — ${event.name} اتحول لـ«محل نظر»")
        } ?: log("وقف آمن: $reason")
        status = "وقفت: $reason"
        stopFn?.invoke()
    }

    /** Matches the known event images against the screen and queues whatever is really there. */
    private fun discover(screen: Bitmap, now: Long) {
        lastScanAt = now
        scanRound++
        queue.clear()
        val missing = ArrayList<String>()
        val benched = ArrayList<String>()
        for (event in knownEvents()) {
            val entry = event.entry ?: continue
            // Circuit breaker: an event that failed three runs in a row is not offered again on its
            // own. It needs a new teach, and saying so is better than failing quietly every night.
            if (EventStore.isBenched(context, event.id)) {
                benched.add(event.name)
                continue
            }
            if (state.isDoneToday(event.id) && scanRound == 1) continue
            val reference = template(entry)
            if (reference == null) {
                log("صورة الحدث مش موجودة: $entry")
                continue
            }
            val match = find(screen, reference, 0.86)
            if (match != null) {
                queue.add(event)
            } else {
                missing.add(event.name)
            }
        }
        if (benched.isNotEmpty()) {
            log("موقوف لحد ما تعلّمه من جديد: ${benched.joinToString(", ")} — فشل ${EventStore.FAILS_TO_BENCH} مرات ورا بعض")
        }
        if (missing.isNotEmpty()) log("مش موجود النهارده: ${missing.joinToString(", ")}")
        if (queue.isEmpty()) {
            phase = Phase.RESCAN
            status = "مفيش أحداث ظاهرة — بستنى"
            log("مفيش أحداث مطابقة على الشاشة — هعمل سكان تاني بعد ${idleRescanMs / 1000} ثانية")
            return
        }
        log("لاقيت ${queue.size} حدث: ${queue.joinToString(", ") { it.name }}")
        nextEvent()
    }

    private fun nextEvent() {
        current = queue.poll()
        stepIndex = 0
        stepStartedAt = 0L
        repeatsThisStep = 0
        // The watchdogs are per event, not per run: carried over, the second event inherited the
        // first one's last screen signature and its tap count, so it could abort on its first tap
        // for "the screen has not changed" when the screen had changed all along.
        unchangedTaps = 0
        lastSignature = 0L
        lastTapAt = 0L
        actionTimes.clear()
        // Bound once: the event is read three times below, and the !! pair used to re-read a field
        // another thread can clear between the null check and the read.
        val ev = current ?: run {
            phase = Phase.RESCAN
            lastScanAt = System.currentTimeMillis()
            status = "خلصت اللي موجود — بعمل سكان"
            log("خلصت الأحداث الموجودة — بستنى سكان جديد")
            return
        }
        phase = Phase.PLAY
        status = "${ev.name} • بداية"
        log("ببدأ ${ev.name}")
    }

    private fun finishEvent(event: FlowEvent) {
        state.mark(event.id, FlowState.DONE)
        EventStore.noteSuccess(context, event.id)
        log("خلص ${event.name} ✅")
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
        } else {
            finishEvent(event)
        }
    }

    /** Called with each processed frame. */
    fun onFrame(screen: Bitmap, nowMs: Long, tap: (Float, Float) -> Boolean, stop: () -> Unit) {
        if (flow.isEmpty && directEvent == null) return
        if (aborted || finished) return
        stopFn = stop
        if (runStartedAt == 0L) runStartedAt = nowMs
        // Watchdog: a run has a ceiling, so a stuck screen can never become an all-night session.
        if (nowMs - runStartedAt > maxRunMs) {
            abort("التشغيل قعد أطول من ${maxRunMs / 60000} دقيقة")
            return
        }
        // Fail safe: an unconfirmed account is never acted on. Stopping costs a run; acting on the
        // wrong account costs him real progress on five of them.
        if (!accountConfirmed) {
            status = "الحساب مش متأكد — واقف"
            log("الحساب مش متأكد — مش هعمل أي حاجة. أكّد الحساب من الصفحة الأول.")
            TapGate.close("الحساب مش متأكد")
            stop()
            return
        }
        // A direct run is one sequence, played as it was taught: no scanning, no other event.
        if (directEvent != null && !directStarted) {
            directStarted = true
            current = directEvent
            phase = Phase.PLAY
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
                    template(path)?.let { reference -> find(screen, reference, 0.86) != null }
                }
            }
            if (stillThere == true) {
                abort("الحدث مش متحدد — مش هدوس متابعة على حدث غلط")
                return
            }
            awaitingSelection = false
        }
        val step = step() ?: run { finishEvent(event); return }
        if (stepStartedAt == 0L) stepStartedAt = nowMs

        val image = step.image
        if (image == null) {
            if (nowMs - stepStartedAt >= step.timeoutMs) advanceStep()
            status = "${event.name} • ${step.id}"
            return
        }

        val reference = template(image)
        if (reference == null) {
            log("صورة الخطوة مش موجودة: $image")
            abort("صورة الخطوة مش موجودة: $image")
            return
        }
        val match = find(screen, reference, step.threshold)
        if (match != null) {
            onStepScore?.invoke(event.id, step.id, match.score)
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
                            abort("الخطوة ${step.id} اتكررت $repeatsThisStep مرة")
                            return
                        }
                    }
                    // Rate limit: touches per minute, counted only when one actually leaves.
                    while (actionTimes.isNotEmpty() && nowMs - actionTimes.first() > 60_000L) {
                        actionTimes.removeFirst()
                    }
                    if (actionTimes.size >= maxActionsPerMinute) {
                        abort("عدد الدوسات في الدقيقة عدّى $maxActionsPerMinute")
                        return
                    }
                    // Nothing changed after the last touches: stop instead of repeating.
                    val sig = signature(screen)
                    if (lastTapAt != 0L) {
                        if (sig == lastSignature) {
                            unchangedTaps++
                            if (unchangedTaps >= unchangedTapsToAbort) {
                                abort("الشاشة مش بتتغير بعد الدوس — وقفت بدل ما أعيد")
                                return
                            }
                        } else {
                            unchangedTaps = 0
                        }
                    }
                    lastSignature = sig
                    if (!TapGate.allow(nowMs, repeatStep = step.repeat)) {
                        status = "${event.name} • ${step.id} (مستني)"
                        return
                    }
                    if (tap(x, y)) {
                        lastTapAt = nowMs
                        actionTimes.addLast(nowMs)
                        log("دوس ${step.id} (${match.score.toString().take(4)})")
                        if (!step.repeat) advanceStep()
                    } else {
                        abort("الدوسة اترفضت — الصلاحية أو بوابة اللمس")
                    }
                }
            }
            return
        }

        if (nowMs - stepStartedAt >= step.timeoutMs) {
            // A step that cannot be matched with confidence ends the run and says which one it was.
            // Skipping or retrying for ever would mean acting on a screen nobody verified.
            when (step.fallback) {
                StepFallback.RETRY -> {
                    stepRetries++
                    if (stepRetries > MAX_STEP_RETRIES) {
                        abort("الخطوة ${step.id} مش اتطابقت — وقفت بدل ما أخمّن")
                        return
                    }
                    stepStartedAt = nowMs
                    log("مش لاقي ${step.id} — محاولة ${stepRetries + 1}")
                }
                StepFallback.SKIP, StepFallback.STOP -> {
                    abort("الخطوة ${step.id} مش ظهرت — وقفت")
                    return
                }
            }
        }
        status = "${event.name} • ${step.id}"
    }
}
