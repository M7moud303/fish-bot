package com.fishbot

import com.fishbot.record.EffectWatch
import com.fishbot.record.StepEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Three watched presses that changed nothing is a flag on the row - and only a flag.
 *
 * Nothing here may bench a row, count a failure or stop a run: the reading exists so he can look, and these
 * tests pin that it says nothing at all until there are three watched presses in a row.
 */
class EffectWatchTest {

    private fun line(at: Long, event: String, effect: String) =
        "t=$at effect=$effect event=$event step=s1 delta=- waited=0"

    @Test
    fun threeWatchedPressesThatChangedNothingRaiseTheSentence() {
        val lines = listOf(
            line(1, "rowpath:row-1", "unchanged"),
            line(2, "rowpath:row-1", "unchanged"),
            line(3, "rowplay:row-1", "unchanged")
        )
        assertEquals(
            EffectWatch.SENTENCE,
            EffectWatch.flagFor(listOf("rowpath:row-1", "rowplay:row-1"), lines)
        )
    }

    @Test
    fun twoIsNotEnoughAndOneChangeClearsIt() {
        assertNull(
            EffectWatch.flagFor(
                listOf("rowpath:row-1"),
                listOf(line(1, "rowpath:row-1", "unchanged"), line(2, "rowpath:row-1", "unchanged"))
            )
        )
        assertNull(
            EffectWatch.flagFor(
                listOf("rowpath:row-1"),
                listOf(
                    line(1, "rowpath:row-1", "unchanged"),
                    line(2, "rowpath:row-1", "unchanged"),
                    line(3, "rowpath:row-1", "changed")
                )
            )
        )
    }

    @Test
    fun anUncheckedPressIsNotEvidenceEitherWay() {
        // A step that declared no effect has not been watched. Three of them say nothing about the row, and
        // neither does one sitting between unchanged presses.
        assertNull(
            EffectWatch.flagFor(
                listOf("rowpath:row-1"),
                listOf(
                    line(1, "rowpath:row-1", "unchecked"),
                    line(2, "rowpath:row-1", "unchecked"),
                    line(3, "rowpath:row-1", "unchecked")
                )
            )
        )
        assertEquals(
            EffectWatch.SENTENCE,
            EffectWatch.flagFor(
                listOf("rowpath:row-1"),
                listOf(
                    line(1, "rowpath:row-1", "unchanged"),
                    line(2, "rowpath:row-1", "unchecked"),
                    line(3, "rowpath:row-1", "unchanged"),
                    line(4, "rowpath:row-1", "unchanged")
                )
            )
        )
    }

    @Test
    fun threeWatchedTaughtPressesGetTheObservationAndNotTheAccusation() {
        // A taught row declares nothing, so three presses that changed nothing are an observation. The
        // sentence must not read as a promise broken - there was no promise.
        val lines = listOf(
            line(1, "rowpath:row-1", StepEffect.SAW_SAME_WORD),
            line(2, "rowpath:row-1", StepEffect.SAW_SAME_WORD),
            line(3, "rowpath:row-1", StepEffect.SAW_SAME_WORD)
        )
        assertEquals(
            EffectWatch.SENTENCE_SAW,
            EffectWatch.flagFor(listOf("rowpath:row-1"), lines)
        )
        assertEquals(listOf("rowpath:row-1"), EffectWatch.flagged(lines))
    }

    @Test
    fun aTaughtPressThatWasSeenToLandClearsTheObservation() {
        assertNull(
            EffectWatch.flagFor(
                listOf("rowpath:row-1"),
                listOf(
                    line(1, "rowpath:row-1", StepEffect.SAW_SAME_WORD),
                    line(2, "rowpath:row-1", StepEffect.SAW_SAME_WORD),
                    line(3, "rowpath:row-1", StepEffect.SAW_CHANGE_WORD)
                )
            )
        )
    }

    @Test
    fun anotherEventsPressesAreNotThisEvents() {
        assertNull(
            EffectWatch.flagFor(
                listOf("rowpath:row-1"),
                listOf(
                    line(1, "rowpath:row-1", "unchanged"),
                    line(2, "rowpath:row-2", "unchanged"),
                    line(3, "rowpath:row-2", "unchanged")
                )
            )
        )
    }

    @Test
    fun theReportGetsOneEntryPerFlaggedEventAndNothingWhenThereAreNone() {
        assertTrue(EffectWatch.flagged(listOf(line(1, "rowpath:row-1", "changed"))).isEmpty())
        assertEquals(
            listOf("rowpath:row-2"),
            EffectWatch.flagged(
                listOf(
                    line(1, "rowpath:row-1", "changed"),
                    line(2, "rowpath:row-2", "unchanged"),
                    line(3, "rowpath:row-2", "unchanged"),
                    line(4, "rowpath:row-2", "unchanged")
                )
            )
        )
    }
}
