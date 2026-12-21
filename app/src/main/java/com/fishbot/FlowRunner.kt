package com.fishbot

import android.graphics.Bitmap

/**
 * Walks a profile's event flow: look for the current step's image, act when it appears, advance.
 * It never taps blind: if a step does not show up within its timeout it follows the step's own
 * fallback, and if that fallback is STOP it ends the run instead of guessing.
 *
 * Monitor mode is the safety net: every action is logged and nothing is tapped, so the flow can be
 * checked against a real screen first.
 */
class FlowRunner(
    private val flow: Flow,
    private val monitorOnly: Boolean,
    private val loadTemplate: (String) -> Bitmap?,
    private val log: (String) -> Unit
) {
    private val templates = HashMap<String, Bitmap?>()
    private var eventIndex = 0
    private var stepIndex = 0
    private var stepStartedAt = 0L
    private var finished = false

    /** The capture bitmap is smaller than the screen, so taps are scaled back to real pixels. */
    var screenScale: Float = 1f

    /** Short line for the status area: which event and step is being worked on. */
    @Volatile
    var status: String = ""
        private set

    val active: Boolean get() = !flow.isEmpty && !finished

    private fun event(): FlowEvent? = flow.events.getOrNull(eventIndex)

    private fun step(): FlowStep? = event()?.steps?.getOrNull(stepIndex)

    private fun template(path: String): Bitmap? = templates.getOrPut(path) { loadTemplate(path) }

    private fun advance() {
        val current = event() ?: return
        if (stepIndex + 1 < current.steps.size) {
            stepIndex++
        } else {
            // The event is over: hand over to the next one in the queue.
            eventIndex++
            stepIndex = 0
            if (eventIndex >= flow.events.size) {
                finished = true
                log("خلصت كل الأحداث ✅")
            } else {
                log("خلص ${current.name} — ببدأ ${flow.events[eventIndex].name}")
            }
        }
        stepStartedAt = 0L
    }

    /**
     * Called with each processed frame. [tap] takes screen pixels and returns whether the gesture
     * was dispatched; [stop] ends the session when a step says so.
     */
    fun onFrame(
        screen: Bitmap,
        nowMs: Long,
        tap: (Float, Float) -> Boolean,
        stop: () -> Unit
    ) {
        if (!active) return
        val current = event() ?: return
        val step = step() ?: return
        if (stepStartedAt == 0L) stepStartedAt = nowMs

        val image = step.image
        if (image == null) {
            // A pure wait step: nothing to find, just let the timeout pass.
            if (nowMs - stepStartedAt >= step.timeoutMs) advance()
            status = "${current.name} • ${step.id}"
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
            val scale = screenScale
            val x = match.centerX * scale
            val y = match.centerY * scale
            status = "${current.name} • ${step.id}"
            when (step.action) {
                StepAction.WAIT -> {
                    log("شفت ${step.id} — بستنى")
                    advance()
                }
                StepAction.FINISHED -> {
                    log("الحدث خلص (${step.id})")
                    advance()
                }
                StepAction.TAP -> {
                    if (monitorOnly) {
                        log("مراقبة: كان هيدوس ${step.id} عند (${x.toInt()}, ${y.toInt()})")
                        if (!step.repeat) advance()
                    } else if (tap(x, y)) {
                        log("دوس ${step.id} (${match.score.toString().take(4)})")
                        if (!step.repeat) advance()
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
                    advance()
                }
                StepFallback.STOP -> {
                    log("مش لاقي ${step.id} — بوقف بأمان")
                    stop()
                }
            }
        }
        status = "${current.name} • ${step.id}"
    }
}
