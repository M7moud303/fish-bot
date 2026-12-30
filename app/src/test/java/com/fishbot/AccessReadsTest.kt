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
    fun anUnknownPackageIsNotTheGamesPage() {
        // Unknown is not evidence. Read as the game's page, a null foreground let the account read and
        // the tree walk through while a run or a teach was live - and our own settings page lists
        // account names as ordinary text, which is how a teach lands in the wrong account's folder.
        assertEquals(
            Page.OTHER_APP,
            AccessReads.pageOf(null, ownPackage = "com.fishbot", gamePackage = "com.game")
        )
        assertFalse(AccessReads.mayReadAccount(runActive = true, teachActive = false, page = Page.OTHER_APP))
        // The fresh-install guess is a different case and stays: with no game package known yet, a
        // package that is not ours is the game's page, or the first account could never be learned.
        assertEquals(
            Page.GAME,
            AccessReads.pageOf("com.game", ownPackage = "com.fishbot", gamePackage = "")
        )
    }

    @Test
    fun aTreeIsWalkedOnTheGamesPageWithNothingRunning() {
        // The teaching page opens before the teach starts, so a gate that asked "is a run or a teach
        // active" refused the walk exactly when he needed the event names - and a name typed by hand
        // is a row that never matches. The page is the question now, and the cadence is what keeps an
        // idle phone cheap.
        assertTrue(AccessReads.mayWalkTree(Page.GAME, gameKnown = true, aimed = false, phoneSaysGame = false))
    }

    @Test
    fun aTreeIsNotWalkedOnAnyOtherPage() {
        // Another app's screen is not the game's, and neither is our own list.
        assertFalse(AccessReads.mayWalkTree(Page.OURS_OTHER, gameKnown = true, aimed = true, phoneSaysGame = true))
        assertFalse(AccessReads.mayWalkTree(Page.OTHER_APP, gameKnown = true, aimed = true, phoneSaysGame = true))
    }

    @Test
    fun anUnknownGamesPageIsNotEveryAppsPage() {
        // With no game package known, pageOf answers GAME for every package that is not ours - the guess
        // that lets the first account be taught - and the walk then read whatever app he opened: his
        // messages, his browser, four hundred nodes every second and a half after a window change. The
        // guess counts only for a session, a known game, or an app the phone itself calls a game.
        assertFalse(
            AccessReads.mayWalkTree(Page.GAME, gameKnown = false, aimed = false, phoneSaysGame = false)
        )
        assertTrue(
            AccessReads.mayWalkTree(Page.GAME, gameKnown = false, aimed = true, phoneSaysGame = false)
        )
        assertTrue(
            AccessReads.mayWalkTree(Page.GAME, gameKnown = false, aimed = false, phoneSaysGame = true)
        )
        assertTrue(
            AccessReads.mayWalkTree(Page.GAME, gameKnown = true, aimed = false, phoneSaysGame = false)
        )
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
    fun theSecondListingIsTheGamesPageToo() {
        // The profile names one id; the phone has the game installed under another from the same family.
        // Compared as one id, this page read as another app's: the tree walk was refused, the names
        // offered while teaching came out empty, and the name he typed by hand is a row that never
        // matches. The family is what decides, exactly as it does in the capture.
        val own = "com.fishbot"
        val named = "com.example.fishing"
        val installed = "com.example.fishing.lite"
        val family = { pkg: String -> pkg == named || pkg == installed }
        assertEquals(Page.GAME, AccessReads.pageOf(installed, own, named, family))
        assertEquals(Page.GAME, AccessReads.pageOf(named, own, named, family))
        assertEquals(Page.OTHER_APP, AccessReads.pageOf("com.whatsapp", own, named, family))
        // Without the family the old answer stands, so a caller that has no family is not silently wrong.
        assertEquals(Page.OTHER_APP, AccessReads.pageOf(installed, own, named))
    }

    @Test
    fun theTwoAnswersAreNotTheSameQuestion() {
        // On the game's page with nothing running the tree may be walked and the account may not be
        // read: the walk is for the names he is about to be offered, the account is only read to file
        // a teach in the right folder. If these ever become one function, this is the case that
        // catches it.
        assertTrue(AccessReads.mayWalkTree(Page.GAME, gameKnown = true, aimed = false, phoneSaysGame = false))
        assertFalse(AccessReads.mayReadAccount(runActive = false, teachActive = false, Page.GAME))
    }

    @Test
    fun anUnknownGameIsNotEveryAppsPageForTheAccountReadEither() {
        // A live run on a phone that has not learned its game: the page is a guess, and the guess alone
        // must not let another app's tree be read for an account name.
        assertFalse(
            AccessReads.mayReadAccount(
                true, false, AccessReads.Page.GAME,
                gameKnown = false, phoneSaysGame = false, pressPackage = "", pagePackage = "com.whatsapp"
            )
        )
        // The phone itself files the app as a game: allowed.
        assertTrue(
            AccessReads.mayReadAccount(
                true, false, AccessReads.Page.GAME,
                gameKnown = false, phoneSaysGame = true, pressPackage = "", pagePackage = "com.game"
            )
        )
        // The first teach on a fresh install: the page in front is the one the session started on.
        assertTrue(
            AccessReads.mayReadAccount(
                true, false, AccessReads.Page.GAME,
                gameKnown = false, phoneSaysGame = false,
                pressPackage = "com.game", pagePackage = "com.game"
            )
        )
        // And a caller that gives none of the facts behaves as it did before this rule.
        assertTrue(AccessReads.mayReadAccount(true, false, AccessReads.Page.GAME))
    }
}
