package com.fishbot

import com.fishbot.record.NotificationLine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which of the three lines the run's notification says.
 *
 * Every rung is a valid sentence, so a wrong one reads as a run doing something it is not: the autopilot path
 * writes only the live line, and a stale stop line from an earlier run in the same service must not sit in the
 * shade over a run that is pressing.
 */
class NotificationLineTest {

    @Test
    fun theRunsOwnSentenceWins() {
        assertEquals("وقفت: خلص", NotificationLine.of("وقفت: خلص", "الحدث • خطوة 2 من 4", "وقف من قبله"))
    }

    @Test
    fun theLiveLineCarriesAnAutopilotRun() {
        // The mode path writes nothing during an autopilot run, and that is the case this rung exists for.
        assertEquals("الحدث • خطوة 2 من 4", NotificationLine.of("", "الحدث • خطوة 2 من 4", "وقف من قبله"))
    }

    @Test
    fun aPausedCaptureSaysSoAndNothingElse() {
        // He pressed pause. No frame is processed until he resumes, so none of the three lines is true -
        // and the shade is the only surface he has while the game is in front with the bubble off.
        assertEquals(NotificationLine.PAUSED, NotificationLine.of("وقفت: خلص", "الحدث • خطوة 2 من 4", "", paused = true))
        assertEquals(NotificationLine.PAUSED, NotificationLine.of("", "", "", paused = true))
        // And the state outranks the run's own sentence, because a pause cannot be live during a run:
        // pause() refuses that, so a run's line in the shade beside a paused capture is a leftover.
        assertEquals(NotificationLine.PAUSED, NotificationLine.of("رايح تربل", "", "", paused = true))
    }

    @Test
    fun aTeachInProgressSaysWhatItIsRecording() {
        // Nothing posted on the teach path, so through a whole teach the shade carried the last run's sentence while
        // the page held the true line - and the shade is the only surface he has with the game in front.
        val teach = "● بسجّل الحدث · آخر لمسة: مش بتوصل"
        assertEquals(teach, NotificationLine.of("خلص …", "الحدث • خطوة 2 من 4", "وقفت: خلص", recording = teach))
        // A paused teach is not recording, so the pause is the answer.
        assertEquals(NotificationLine.PAUSED, NotificationLine.of("", "", "", paused = true, recording = teach))
        // And with nothing recording the three lines answer as they did.
        assertEquals("الحدث • خطوة 2 من 4", NotificationLine.of("", "الحدث • خطوة 2 من 4", "", recording = ""))
    }

    @Test
    fun theStopLineIsLastBeforeTheGenericWords() {
        assertEquals("وقف من قبله", NotificationLine.of("", "", "وقف من قبله"))
        assertEquals(NotificationLine.GENERIC, NotificationLine.of("", "", ""))
        // Whitespace is not a sentence.
        assertEquals(NotificationLine.GENERIC, NotificationLine.of(" ", "\n", "  "))
    }
}
