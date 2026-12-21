package com.fishbot

import android.graphics.Bitmap
import java.util.ArrayDeque

/**
 * Works the profile's known events the way a person would: look at the events screen, pick out the
 * events that are actually there today, play each one through its short step flow, then look again.
 *
 * It never taps blind. A step that does not appear within its timeout follows its own fallback
 * (retry, skip or stop), an event that is not on screen is simply not queued, and an unknown event
 * is left alone. Monitor mode logs every action without tapping.
 */
class FlowRunner(
    private val context: android.content.Context,
    private val flow: Flow,
    private val state: FlowState,
    private val monitorOnly: Boolean,
    private val accountConfirmed: Boolean,
    private val onlyEventId: String?,
    private val loadTemplate: (String) -> Bitmap?,
    private val log: (String) -> Unit
) {
    private enum class Phase { DISCOVER, PLAY, RESCAN }

    private val templates = HashMap<String, Bitmap?>()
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

    private val idleRescanMs = 15000L

    private fun template(path: String): Bitmap? = templates.getOrPut(path) { loadTemplate(path) }

    private fun step(): FlowStep? = current?.steps?.getOrNull(stepIndex)

    private fun knownEvents(): List<FlowEvent> = flow.events.filter { event ->
        (onlyEventId == null || event.id == onlyEventId) && event.entry != null
    }

    /** Matches the known event images against the screen and queues whatever is really there. */
    private fun discover(screen: Bitmap, now: Long) {
        lastScanAt = now
        scanRound++
        queue.clear()
        val missing = ArrayList<String>()
        for (event in knownEvents()) {
            val entry = event.entry ?: continue
            if (state.isDoneToday(event.id) && scanRound == 1) continue
            val reference = template(entry)
            if (reference == null) {
                log("صورة الحدث مش موجودة: $entry")
                continue
            }
            val match = TemplateMatcher.find(screen, reference, 0.86)
            if (match != null) {
                queue.add(event)
            } else {
                missing.add(event.name)
            }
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
        if (current == null) {
            phase = Phase.RESCAN
            lastScanAt = System.currentTimeMillis()
            status = "خلصت اللي موجود — بعمل سكان"
            log("خلصت الأحداث الموجودة — بستنى سكان جديد")
            return
        }
        phase = Phase.PLAY
        status = "${current!!.name} • بداية"
        log("ببدأ ${current!!.name}")
    }

    private fun finishEvent(event: FlowEvent) {
        state.mark(event.id, FlowState.DONE)
        EventStore.noteSuccess(context, event.id)
        log("خلص ${event.name} ✅")
        nextEvent()
    }

    private fun advanceStep() {
        val event = current ?: return
        if (stepIndex + 1 < event.steps.size) {
            stepIndex++
            stepStartedAt = 0L
        } else {
            finishEvent(event)
        }
    }

    /** Called with each processed frame. */
    fun onFrame(screen: Bitmap, nowMs: Long, tap: (Float, Float) -> Boolean, stop: () -> Unit) {
        if (flow.isEmpty) return
        // Fail safe: an unconfirmed account is never acted on. Stopping costs a run; acting on the
        // wrong account costs him real progress on five of them.
        if (!accountConfirmed) {
            status = "الحساب مش متأكد — واقف"
            log("الحساب مش متأكد — مش هعمل أي حاجة. أكّد الحساب من الصفحة الأول.")
            stop()
            return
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
            stop()
            return
        }
        val match = TemplateMatcher.find(screen, reference, step.threshold)
        if (match != null) {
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
                    if (!monitorOnly) EventStore.noteAnchor(context, event.id, step.id, x, y)
                    if (monitorOnly) {
                        log("مراقبة: كان هيدوس ${step.id} عند (${x.toInt()}, ${y.toInt()})")
                        if (!step.repeat) advanceStep()
                    } else if (tap(x, y)) {
                        log("دوس ${step.id} (${match.score.toString().take(4)})")
                        if (!step.repeat) advanceStep()
                    } else {
                        log("الدوسة اترفضت — راجع صلاحية Accessibility")
                        stop()
                    }
                }
            }
            return
        }

        if (nowMs - stepStartedAt >= step.timeoutMs) {
            when (step.fallback) {
                StepFallback.RETRY -> {
                    stepStartedAt = nowMs
                    log("مش لاقي ${step.id} — بحاول تاني")
                }
                StepFallback.SKIP -> {
                    log("مش لاقي ${step.id} — بعديه")
                    state.mark(event.id, FlowState.SKIPPED)
                    advanceStep()
                }
                StepFallback.STOP -> {
                    log("مش لاقي ${step.id} — الحدث اتحول لـ«محل نظر» وبوقف بأمان")
                    EventStore.noteFailure(context, event.id, "الخطوة ${step.id} مش ظهرت")
                    stop()
                }
            }
        }
        status = "${event.name} • ${step.id}"
    }
}
