package com.fishbot

import com.fishbot.record.AccessReads
import com.fishbot.record.AccessReads.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two readings the accessibility service makes, and when each is allowed.
 *
 * Every case here is one of the counts in AccessReads' own comment: a walk of the tree on a screen
 * where nothing is running is 300 nodes nobody asked for, and the game animates, so it is not rare.
 */
class AccessReadsTest {

    @Test
    fun aTreeIsNotWalkedWhenNothingIsHappening() {
        // The whole point of the guard: the game in front, no run, no teach, no page. This is the
        // state the phone is in most of the day, and it was walking the tree up to 40 times a minute.
        assertFalse(AccessReads.mayWalkTree(runActive = false, teachActive = false, Page.GAME))
        assertFalse(AccessReads.mayWalkTree(runActive = false, teachActive = false, Page.OURS_OTHER))
    }

    @Test
    fun aTreeIsWalkedDuringARunOrATeach() {
        assertTrue(AccessReads.mayWalkTree(runActive = true, teachActive = false, Page.GAME))
        assertTrue(AccessReads.mayWalkTree(runActive = false, teachActive = true, Page.GAME))
    }

    @Test
    fun aTreeIsWalkedOnTheDiagnosticPageWithNothingRunning() {
        // The snapshot exists for that page. Refusing it there would leave the page empty and the
        // guard would look like a bug.
        assertTrue(AccessReads.mayWalkTree(runActive = false, teachActive = false, Page.OURS_DIAGNOSTIC))
    }

    @Test
    fun theAccountIsNotReadWhenNothingIsHappening() {
        // This is the 150-a-minute path: it was reading the account on every content change while
        // the phone sat on the game's menu.
        assertFalse(AccessReads.mayReadAccount(runActive = false, teachActive = false, Page.GAME))
    }

    @Test
    fun theAccountIsReadDuringARunOrATeachOnTheGamesPage() {
        assertTrue(AccessReads.mayReadAccount(runActive = true, teachActive = false, Page.GAME))
        assertTrue(AccessReads.mayReadAccount(runActive = false, teachActive = true, Page.GAME))
    }

    @Test
    fun theAccountIsNeverReadFromOneOfOurOwnPages() {
        // Our settings page lists account names as ordinary text. Reading it as the game's screen is
        // how a teach landed in the wrong account's folder, and a run does not make that safe.
        assertFalse(AccessReads.mayReadAccount(runActive = true, teachActive = true, Page.OURS_OTHER))
        assertFalse(AccessReads.mayReadAccount(runActive = true, teachActive = true, Page.OURS_DIAGNOSTIC))
    }

    @Test
    fun theAccountIsNeverReadFromAnotherApp() {
        // A run or a teach does not make the phone's dialogs the game's screen: the account is read to
        // file a teach in the right folder, and another app's text is not that folder.
        assertFalse(AccessReads.mayReadAccount(runActive = true, teachActive = true, Page.OTHER_APP))
    }

    @Test
    fun aPackageIsPlacedOnThePageItIs() {
        val own = "com.fishbot"
        val game = "com.example.fishing"
        assertEquals(Page.GAME, AccessReads.pageOf(game, own, game))
        assertEquals(Page.OURS_OTHER, AccessReads.pageOf(own, own, game))
        assertEquals(Page.OTHER_APP, AccessReads.pageOf("com.whatsapp", own, game))
        // A phone with no game package yet: the first account is taught in an app nobody has named,
        // and calling it another app's page would stop it ever being learned.
        assertEquals(Page.GAME, AccessReads.pageOf(game, own, ""))
    }

    @Test
    fun theTwoAnswersAreNotTheSameQuestion() {
        // The diagnostic page may be walked and must not be read for an account, in the same state.
        // If these two ever become one function, this is the case that catches it.
        assertTrue(AccessReads.mayWalkTree(runActive = false, teachActive = false, Page.OURS_DIAGNOSTIC))
        assertFalse(AccessReads.mayReadAccount(runActive = false, teachActive = false, Page.OURS_DIAGNOSTIC))
    }
}
