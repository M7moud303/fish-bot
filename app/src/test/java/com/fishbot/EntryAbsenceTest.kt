package com.fishbot

import com.fishbot.record.EntryAbsence
import com.fishbot.record.FlowStep
import com.fishbot.record.StopWhy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An event the game has rotated out is not a row that failed.
 *
 * The queue already leaves an absent event alone: it is reported as `missing` and never handed to a run. The
 * hole was the run that starts anyway - a mode run, or a queued event that rotated out between the sweep and
 * its turn - which waits for step 0, times out, and stops. That stop blamed the row at two of its three
 * branches, so the first one marked a good row under review and the sixth benched it, and a benched row cannot
 * earn the success that clears the streak.
 *
 * The rule is four terms and both halves of it have to agree, so each one is asserted alone here: this is the
 * difference between "not on the screen today" and "the picture moved", and getting it wrong in the other
 * direction would hide a real break.
 */
class EntryAbsenceTest {

    /** A step whose picture is [image], which is all the entry rule reads. */
    private fun step(image: String) = FlowStep(
        id = "s$image",
        image = image,
        action = com.fishbot.record.StepAction.TAP,
        timeoutMs = 1_000L,
        fallback = com.fishbot.record.StepFallback.RETRY
    )

    @Test
    fun theEntryPictureNowhereOnHisOwnScreenIsAbsence() {
        assertTrue(
            "his other events on the screen, this one's picture nowhere: that is out of season",
            EntryAbsence.outOfSeason(isEntry = true, censusHits = 3, probeFound = false, probeRan = true)
        )
    }

    @Test
    fun anyStepButTheEntryIsStillItsOwnStep() {
        assertFalse(
            "a step in the path is not the event's own recognition",
            EntryAbsence.outOfSeason(isEntry = false, censusHits = 3, probeFound = false, probeRan = true)
        )
    }

    @Test
    fun theEntryIsTheStepWhosePictureTheRowCarries() {
        // A press before the first frame is kept with no picture, so the entry sits at index 1 - and the
        // guard, the stop reason, isEntryStep and this probe all have to ask about that picture, not
        // about step 0.
        val steps = listOf(step(""), step("p1"), step("p2"))
        assertEquals(1, EntryAbsence.entryIndex("p1", steps))
        assertEquals(0, EntryAbsence.entryIndex("p1", listOf(step("p1"), step("p2"))))
        // A row with no draft at all keeps the old answer.
        assertEquals(0, EntryAbsence.entryIndex("p1", listOf(step("other"), step("p2"))))
        assertEquals(0, EntryAbsence.entryIndex("", steps))
    }

    @Test
    fun theSameRuleFromAPathsPicturesAlone() {
        // ScoreNotes holds a row's JSON, not a built event, so it asks the rule in this shape: the note
        // that judges a step's bar and the runner that judges the step have to name the same entry.
        //
        // The rule is a name AND a file behind it, so these are real files: a name with nothing behind it is
        // not an entry, which is the whole point of the change that made this and the row's own entry agree.
        val p1 = picture("p1")
        val p2 = picture("p2")
        assertEquals(1, EntryAbsence.entryIndexOfImages(listOf("", p1, p2)))
        assertEquals(0, EntryAbsence.entryIndexOfImages(listOf(p1, p2)))
        assertEquals(0, EntryAbsence.entryIndexOfImages(listOf("", "")))
        assertEquals(0, EntryAbsence.entryIndexOfImages(emptyList()))
        // A name whose file is gone is not an entry: the second step is.
        assertEquals(1, EntryAbsence.entryIndexOfImages(listOf("/nowhere/gone.png", p1)))
    }

    private fun picture(name: String): String =
        java.io.File.createTempFile("step-" + name, ".png").apply { deleteOnExit(); writeBytes(byteArrayOf(1)) }.absolutePath

    @Test
    fun aScreenWithNoneOfHisPicturesIsNotAbsence() {
        // Zero hits is a screen the app does not know, and that already has its own stop before this is
        // asked. Reading it as absence would call a wrong screen an event that is out of season.
        assertFalse(EntryAbsence.outOfSeason(isEntry = true, censusHits = 0, probeFound = false, probeRan = true))
    }

    @Test
    fun aPictureFoundBelowTheBarIsTheArtMoving() {
        // The probe searched at the floor of zero and found it: the picture is there and no longer matches,
        // which is a repair he has to make and stays blamed.
        assertFalse(EntryAbsence.outOfSeason(isEntry = true, censusHits = 3, probeFound = true, probeRan = true))
    }

    @Test
    fun aProbeThatNeverRanCannotSayThePictureIsAbsent() {
        assertFalse(
            "a measurement that was never taken must not answer absence",
            EntryAbsence.outOfSeason(isEntry = true, censusHits = 3, probeFound = false, probeRan = false)
        )
    }

    @Test
    fun absenceStopsWithAReasonThatKeepsTheRow() {
        assertEquals(StopWhy.OUT_OF_SEASON, EntryAbsence.stopFor(true, StopWhy.STEP_TIMEOUT))
        assertEquals(StopWhy.OUT_OF_SEASON, EntryAbsence.stopFor(true, StopWhy.ENTRY_PICTURE))
        assertEquals(StopWhy.OUT_OF_SEASON, EntryAbsence.stopFor(true, StopWhy.STEP_NOT_MATCHED))
        assertFalse(
            "an event that is out of season must not count against the row",
            StopWhy.OUT_OF_SEASON.blamesTheEvent
        )
    }

    @Test
    fun everythingElseKeepsTheStopItHad() {
        assertEquals(StopWhy.STEP_TIMEOUT, EntryAbsence.stopFor(false, StopWhy.STEP_TIMEOUT))
        assertEquals(StopWhy.ENTRY_PICTURE, EntryAbsence.stopFor(false, StopWhy.ENTRY_PICTURE))
        assertEquals(StopWhy.STEP_NOT_MATCHED, EntryAbsence.stopFor(false, StopWhy.STEP_NOT_MATCHED))
        assertTrue("a picture that moved is still the row's to repair", StopWhy.ENTRY_PICTURE.blamesTheEvent)
    }
}
