package com.fishbot.record

/**
 * The step types a session is built from, and the plan object that nothing runs.
 *
 * This file is half live and half not, and the difference matters to anyone taking inventory:
 *
 *  - [Step] and [StepKind] are LIVE. They are declarations, not wiring: SessionPlan holds
 *    List<ResolvedStep>, ResolvedStep holds a Step, EventOverlay takes Steps, and Session.plan filters
 *    on StepKind.TAKE_MISSING. Deleting this file does not compile - it was tried on 29 December and
 *    the compiler named EventOverlay.kt:23. A declaration home for a type live code uses is live by
 *    definition, whatever the file's own wiring looks like.
 *  - [EventPlan] itself is NOT WIRED: nothing in the app constructs or calls the object, and the doc
 *    below describes what it is meant to do, not what happens today. Read that part as a design note,
 *    never as a description of a run.
 *
 * Most steps are fixed: tap this, wait, swipe. A few depend on what the screen says at that moment -
 * look at the collection and take what is missing, pick a choice that is not always the same, use a
 * count that changes. Those are modelled as one kind of step, [StepKind.RESOLVE], carrying the name
 * of the resolver that settles it. An event is then simply an ordered list of steps that may or may
 * not contain one, so nothing is special-cased by name and fishing is only an example of an event
 * that happens to contain one.
 */
enum class StepKind {
    TAP,
    WAIT,
    SWIPE,

    /** Settled at run time by reading the screen; [Step.resolver] says how. */
    RESOLVE,

    /** Another event that has to be done first; [Step.resolver] holds its normalised key. */
    REQUIRES,

    /** Take what the collection said was missing. Settled by that check, so it names no resolver. */
    TAKE_MISSING
}

data class Step(
    val kind: StepKind,
    /** What the step is called on screen, for the log and for naming a stop. */
    val label: String,
    /** For [StepKind.RESOLVE] only: which resolver settles this step. Null on a fixed step. */
    val resolver: String? = null,
    /** Stable identity in the shared library, so an event can override this step by id. */
    val id: String = label
) {
    init {
        val named = kind == StepKind.RESOLVE || kind == StepKind.REQUIRES
        require(named || resolver == null) {
            "a fixed step cannot carry a resolver"
        }
        require(!named || !resolver.isNullOrBlank()) {
            "a resolved or required step has to name its resolver"
        }
    }
}

/**
 * Reading an event's plan. Nothing here decides which events have resolved steps: that is whatever
 * he taught, and the plan is read from the steps themselves rather than from a list of names.
 */
object EventPlan {

    /** True when this step has to be settled at run time rather than followed. */
    fun isResolved(step: Step): Boolean = step.kind == StepKind.RESOLVE

    /** The resolvers an event's steps will need, in the order they are met. */
    fun resolversIn(steps: List<Step>): List<String> =
        steps.filter { isResolved(it) }.mapNotNull { it.resolver }

    /** How many of the events in a set carry at least one resolved step. */
    fun eventsWithResolvedSteps(plans: Map<String, List<Step>>): List<String> =
        plans.filterValues { steps -> steps.any { isResolved(it) } }.keys.toList()
}
