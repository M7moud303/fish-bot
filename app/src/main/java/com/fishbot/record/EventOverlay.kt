package com.fishbot.record

/**
 * The shared step library, with each event's own touches on top of it.
 *
 * NOT WIRED: nothing in the app constructs or calls this. It is a model for the event plan and the
 * shared library, kept for the open work on the event catalogue - and the doc below describes what it
 * is meant to do, not what happens today. Read it as a design note, never as a description of a run.
 *
 * The library is referenced, never copied: editing a shared step reaches every event that uses it.
 * An event can add its own touches and can override one shared step, and the result is computed
 * when the event runs rather than stored as a merged list.
 *
 * An override is expressed when he teaches it: he performs the touch during that event's teaching,
 * and the recorder matches it to the shared step it replaces by that step's id. It is kept as an
 * override, not as a new step, so the page can show "this one is different here" instead of quietly
 * looking like the shared one.
 *
 * His taught touch always wins a conflict. What must not happen is that it wins silently: every
 * resolved step carries [ResolvedStep.overridden], so the run and the log can say it.
 */
data class ResolvedStep(
    val step: Step,
    /** True when this came from the event's own touches rather than from the library. */
    val overridden: Boolean
)

object EventOverlay {

    /**
     * The shared steps with this event's own touches applied: an override replaces the shared step
     * in place, and the event's additional touches run after it, in the order he taught them.
     */
    fun resolve(
        shared: List<Step>,
        own: List<Step> = emptyList(),
        overrides: Map<String, Step> = emptyMap()
    ): List<ResolvedStep> {
        val base = shared.map { step ->
            val replacement = overrides[step.id]
            if (replacement != null) ResolvedStep(replacement, overridden = true)
            else ResolvedStep(step, overridden = false)
        }
        return base + own.map { ResolvedStep(it, overridden = true) }
    }

    /** Which shared steps this event changes, by id. What the page shows as "different here". */
    fun overriddenIds(shared: List<Step>, overrides: Map<String, Step>): List<String> =
        shared.map { it.id }.filter { overrides.containsKey(it) }
}
