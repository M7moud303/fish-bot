package com.fishbot.record

/**
 * A session is one event, on one account, for one entry into it.
 *
 * NOT WIRED: nothing in the app constructs or calls this. It is a model for the event plan and the
 * shared library, kept for the open work on the event catalogue - and the doc below describes what it
 * is meant to do, not what happens today. Read it as a design note, never as a description of a run.
 *
 * Nothing about playing is stored per account: the event carries its own way of playing, the
 * account only says where it happened, and the plan is computed when the session starts from what
 * the screen shows at that moment - the collection, first of all. When the bot leaves the event the
 * session ends and its state goes with it, so a second entry starts by looking again rather than
 * resuming something that may no longer be true.
 *
 * What the missing items get is priority: a plan puts the missing ones first, because those are what
 * the entry was for.
 */
data class Session(val eventKey: String, val accountKey: String, val startedAt: Long)

data class SessionPlan(
    /** The steps for this entry, in the order they will run. */
    val steps: List<ResolvedStep>,
    /** What the collection said was missing, in the order it was found. Empty for a fixed event. */
    val missing: List<String>
)

data class SessionResult(
    val eventKey: String,
    val accountKey: String,
    val startedAt: Long,
    val endedAt: Long,
    val ok: Boolean,
    val reason: String,
    /** How many missing items the session went after. Zero when it did not look. */
    val missingCount: Int
)

object Sessions {

    /**
     * The plan for one entry. The collection is read at the start and decides the order: whatever is
     * missing is taken first, then the event's own steps. A fixed event - one that does not look at
     * the collection - gets its steps unchanged.
     */
    fun plan(
        steps: List<ResolvedStep>,
        collection: CollectionCheck? = null
    ): SessionPlan {
        if (collection == null) return SessionPlan(steps, emptyList())
        val missing = collection.missing
        if (missing.isEmpty()) return SessionPlan(steps, emptyList())
        val take = steps.filter { it.step.kind == StepKind.TAKE_MISSING }
        val rest = steps.filter { it.step.kind != StepKind.TAKE_MISSING }
        // Missing first: the take step leads, then the event's own playing.
        return SessionPlan(take + rest, missing)
    }

    /** What an ended session leaves behind. Deliberately small: a result, not a state to resume. */
    fun result(session: Session, endedAt: Long, ok: Boolean, reason: String, plan: SessionPlan) =
        SessionResult(
            eventKey = session.eventKey,
            accountKey = session.accountKey,
            startedAt = session.startedAt,
            endedAt = endedAt,
            ok = ok,
            reason = reason,
            missingCount = plan.missing.size
        )
}

/** What a collection read says: what is missing, in the order the screen listed it. */
data class CollectionCheck(val missing: List<String>)
