package com.fishbot

import com.fishbot.ui.RunRefusal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A row that cannot run says why; a row that can run says nothing.
 */
class RunRefusalTest {

    @Test
    fun aTaughtRowIsNotRefused() {
        assertNull(RunRefusal.of(pathSteps = 6, pathTaught = true, playSteps = 3, playTaught = true))
        // A path-only event has no play side to teach, and it runs.
        assertNull(RunRefusal.of(pathSteps = 6, pathTaught = true, playSteps = 0, playTaught = false))
    }

    @Test
    fun aRowWhosePlayStepsHaveNoPictureIsRefusedBeforeItStarts() {
        // The runner stops on a missing picture rather than skipping the step, so this run would die
        // in the middle. The pill refuses it at the start instead.
        assertEquals(
            "خطوات اللعب من غير صور — البوت هيوصل ومش هيشوف حاجة. علّمها تاني والشاشة قدامه",
            RunRefusal.of(pathSteps = 6, pathTaught = true, playSteps = 3, playTaught = false)
        )
    }

    @Test
    fun aRowWithNoStepsIsToldToTeachItFirst() {
        assertEquals(
            "الحدث ده لسه من غير خطوات — علّمه الأول",
            RunRefusal.of(pathSteps = 0, pathTaught = false, playSteps = 0, playTaught = false)
        )
    }

    @Test
    fun aRowWithPlayStepsAndNoPathIsToldThePathIsMissing() {
        // The path is how the bot finds the event on screen; without it the play steps never run.
        assertEquals(
            "مفيش خطوات مسار — البوت مش هيعرف يدخل الحدث. علّمه من الأول",
            RunRefusal.of(pathSteps = 0, pathTaught = false, playSteps = 4, playTaught = true)
        )
    }

    @Test
    fun aBenchedRowIsRefusedEvenWhenItHoldsEveryPicture() {
        // The bench is the queue's own decision about the row, and the runner refuses it whatever the
        // row holds - so the pill has to say so instead of being the brightest thing on the page.
        assertEquals(
            "الحدث موقوف — اعتمده قبل ما تشغّله",
            RunRefusal.of(
                pathSteps = 6, pathTaught = true, playSteps = 3, playTaught = true, benched = true
            )
        )
    }

    @Test
    fun aBenchedRowThatAlsoLostItsPicturesIsToldAboutThePicturesFirst() {
        // Clearing the bench on a row with no pictures would put it back in the queue to fail again.
        assertEquals(
            "خطوات المسار من غير صور — البوت مش هيشوف حاجة. علّمها تاني والشاشة قدامه",
            RunRefusal.of(
                pathSteps = 5, pathTaught = false, playSteps = 0, playTaught = false, benched = true
            )
        )
    }

    @Test
    fun aRowTaughtWithoutPicturesIsToldTheBotCannotSeeIt() {
        // Steps without frames are a session that saved its taps and no pictures: the row is not
        // empty, so "teach it first" would be wrong.
        assertEquals(
            "خطوات المسار من غير صور — البوت مش هيشوف حاجة. علّمها تاني والشاشة قدامه",
            RunRefusal.of(pathSteps = 5, pathTaught = false, playSteps = 0, playTaught = false)
        )
    }
}
