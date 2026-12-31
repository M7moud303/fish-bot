package com.fishbot.record

import com.fishbot.safety.TapGate
import com.fishbot.safety.TapRule

/**
 * Which sentence a refused press stops the run with, from the words the gates left behind.
 *
 * This was a nine-branch if/else inside the runner, and it decides every refusal sentence in the
 * app - the ticket button, the purchase confirm, the autopilot switch, the bubble, the panel, the
 * gesture Android would not take, the game not in front, and the generic refusal for everything
 * else. Nothing tested it, because nothing could: the chain lived in a private branch of a method
 * that needs a Context, a Flow and a frame. Moving the decision out, unchanged, is what makes the
 * table testable; the order of the branches is part of the behaviour, not an accident of style.
 *
 * [refusedFor] is what the runner reads from the gate, which is empty for the one refusal that is
 * about the app in front - that word is in [lastTapRefusal], and is the last thing asked.
 */
internal fun stopForRefusal(refusedFor: String, lastTapRefusal: String): StopWhy = when {
    // A purchase confirm, not the ticket button. Refusing is the same act; the sentence is not -
    // telling him to wait for tickets to run out sends him to wait for something that never happens.
    refusedFor == TapGate.PURCHASE -> StopWhy.PURCHASE
    // The ticket button. The runner adds the guard's own count beside this sentence.
    refusedFor == TapGate.TICKET -> StopWhy.TICKETS
    // The switch is off, not the button. This used to fall into the ticket sentence: the run ended
    // saying «زرار ممنوع» while the log beside it said "gesture refused: autopilot is off".
    refusedFor == TapGate.AUTOPILOT -> StopWhy.AUTOPILOT_OFF
    // The bubble was over the press, and that is his own control: the line names it and says to move
    // it. This used to fall into the generic refusal, which sent him to the accessibility settings
    // for a bubble sitting on a button.
    refusedFor == TapRule.Verdict.BUBBLE.refusal -> StopWhy.BUBBLE_OVER
    refusedFor == TapRule.Verdict.PANEL.refusal -> StopWhy.PANEL_OVER
    // The press left the app and Android would not take it. Its own sentence: the generic one blames
    // the app for what the phone did.
    refusedFor == TapGate.NOT_TAKEN -> StopWhy.DISPATCH_REFUSED
    // Every other word - monitor, no run - is not the ticket button either. The generic refusal tells
    // the truth without naming a cause the app cannot see.
    refusedFor.isNotBlank() -> StopWhy.TAP_REFUSED
    // The press was refused because the game was not the app in front. That is the world, not a
    // broken tap: the reason says so, and the event is not blamed for it.
    lastTapRefusal == TapGate.FOREGROUND -> StopWhy.WORLD_GONE
    else -> StopWhy.TAP_REFUSED
}
