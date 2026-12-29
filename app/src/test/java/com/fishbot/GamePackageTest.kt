package com.fishbot

import com.fishbot.capture.isTheGame
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether the app in front is the game.
 *
 * This one comparison decides whether any press leaves at all, and it was exact against a single id.
 * A game can be published under more than one package - IGG ships this one as com.igg.castleclash and,
 * for the Arabic listing, as com.igg.android.castleclasharb - so on a phone that installed the other
 * listing every press was refused and the run stopped with a reason that blames the phone while the
 * game sat in front of him.
 *
 * Unknown must never block a run: an empty front or an empty family answers true, which is the rule
 * that keeps a phone whose package cannot be read from refusing everything.
 */
class GamePackageTest {

    private val family = listOf("com.igg.castleclash", "com.igg.android.castleclasharb")

    @Test
    fun `both listings are the game`() {
        assertTrue(isTheGame("com.igg.castleclash", family))
        assertTrue(isTheGame("com.igg.android.castleclasharb", family))
    }

    @Test
    fun `a secondary user of either listing is still the game`() {
        assertTrue(isTheGame("com.igg.castleclash:12", family))
        assertTrue(isTheGame("com.igg.android.castleclasharb:12", family))
    }

    @Test
    fun `another app is not the game`() {
        assertFalse(isTheGame("com.whatsapp", family))
        assertFalse(isTheGame("com.igg.castleclash2", family))
    }

    @Test
    fun `unknown never blocks a run`() {
        assertTrue("no family known", isTheGame("com.anything", emptyList()))
        assertTrue("nothing in front", isTheGame("", family))
    }

    @Test
    fun `one id still works through the single form`() {
        // The call sites that pass one string keep working: the family form is what changed.
        assertTrue(isTheGame("com.igg.castleclash", "com.igg.castleclash"))
        assertFalse(isTheGame("com.igg.android.castleclasharb", "com.igg.castleclash"))
    }
}
