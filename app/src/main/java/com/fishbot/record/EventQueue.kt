package com.fishbot.record

/**
 * The one queue of events a run works through.
 *
 * A run used to be about one event: something started it, it played, it stopped. Here the queue owns
 * the set instead. It holds every event the profile knows, asks the screen which of them are
 * actually there, hands out whichever one is, and remembers what it has already handed out so a
 * later look at the same screen does not play it again.
 *
 * What it does not own is how an event is played or whether it is allowed to touch the screen. The
 * watchdogs, the tap gate and the account check all stay where they were, in the runner, in front of
 * every touch. This class decides order and presence, and nothing else - which is why it can be read
 * and tested on its own.
 */
data class QueueMember(
    val id: String,
    val name: String,
    /** The picture that identifies this event on the events screen. No picture, never on screen. */
    val entry: String?,
    /**
     * Set when the event cannot be played as it stands - a shared step it references is missing, so
     * its path is incomplete. It is reported by name and never guessed at.
     */
    val broken: String? = null,
    /** Failed its last runs in a row: it needs a fresh teach before it is offered again. */
    val benched: Boolean = false
)

/** One look at the screen: what can be played now, and what was asked for but is not there. */
data class QueueScan(
    /** The events that are on screen right now, in his order, ready to be played one after another. */
    val queue: List<QueueMember>,
    /** Events that are known and fine but were not on the screen this time. */
    val missing: List<String>,
    /** Events held back because they failed too often. */
    val benched: List<String>,
    /** Events that cannot play as they stand, each with the reason. */
    val broken: List<QueueMember>
) {
    val nothingToTake: Boolean get() = queue.isEmpty()
}

class EventQueue(
    members: List<QueueMember>,
    /** A single event asked for by name: the queue is the same queue, narrowed to one member. */
    private val onlyId: String? = null
) {

    private val live: List<QueueMember> =
        members.filter { onlyId == null || it.id == onlyId }

    /** Handed out in this run. A second look at the same screen does not offer them again. */
    private val played = LinkedHashSet<String>()

    /** How many events this queue could ever play, before looking at the screen. */
    val size: Int get() = live.size

    /**
     * Looks at the screen once and returns what can be played.
     *
     * [skipDoneToday] is true for the first look of a run only: a run that starts after the events
     * were already done that day has nothing to do, while a later look in the same run still offers
     * whatever appeared in the meantime.
     */
    fun scan(
        present: (QueueMember) -> Boolean,
        skipDoneToday: Boolean = false,
        isDoneToday: (QueueMember) -> Boolean = { false }
    ): QueueScan {
        val queue = ArrayList<QueueMember>()
        val missing = ArrayList<String>()
        val benched = ArrayList<String>()
        val broken = ArrayList<QueueMember>()
        for (member in live) {
            if (member.id in played) continue
            if (member.broken != null) {
                broken.add(member)
                continue
            }
            if (member.benched) {
                benched.add(member.name)
                continue
            }
            val entry = member.entry
            if (entry == null) {
                // An event with no identifying picture can never be recognised, so it is never
                // offered - said out loud, not silently skipped.
                missing.add(member.name)
                continue
            }
            if (skipDoneToday && isDoneToday(member)) continue
            if (present(member)) queue.add(member) else missing.add(member.name)
        }
        return QueueScan(queue, missing, benched, broken)
    }

    /** Records that this member was handed to the runner, so no later scan offers it again. */
    fun played(member: QueueMember) {
        played.add(member.id)
    }

    fun playedCount(): Int = played.size
}
