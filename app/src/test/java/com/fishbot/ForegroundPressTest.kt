package com.fishbot

import com.fishbot.capture.isTheGame
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A press only leaves when the game is the app in front.
 *
 * The tap gate and the ticket guard both refuse a bad press, and neither of them knows which app the
 * screen belongs to: a step's picture can match something on another app's screen by accident, and a press
 * that leaves there is the bot touching something it was never asked to touch.
 *
 * The rule allows when it cannot tell, on purpose. Refusing on a blank reading would stop every press on a
 * phone that cannot report the front app.
 */
class ForegroundPressTest {

    private companion object {
        const val GAME = "com.igg.android.castleclasharb"
    }

    @Test
    fun theGameInFrontAllowsThePress() {
        assertTrue(isTheGame(GAME, GAME))
    }

    @Test
    fun anotherAppInFrontRefusesIt() {
        assertFalse(isTheGame("com.android.dialer", GAME))
        assertFalse("and our own app is not the game either", isTheGame("com.fishbot", GAME))
    }

    @Test
    fun aSubProcessOfTheGameIsTheGame() {
        assertTrue(isTheGame("$GAME:remote", GAME))
        assertTrue(isTheGame("$GAME:push", GAME))
    }

    @Test
    fun aBlankReadingIsNotEvidenceEitherWay() {
        assertTrue("the app cannot tell, so it does not refuse", isTheGame("", GAME))
        assertTrue("and with no game known there is nothing to compare", isTheGame("com.android.dialer", ""))
    }

    @Test
    fun aPrefixIsNotTheSameApp() {
        // A package that merely starts with the game's name is a different app, and a press there is
        // still a press in the wrong place.
        assertFalse(isTheGame("${GAME}x", GAME))
        assertFalse(isTheGame("com.igg.android.castle", GAME))
    }
}
