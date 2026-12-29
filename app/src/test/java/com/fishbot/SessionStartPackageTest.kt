package com.fishbot

import com.fishbot.record.AutoRecord
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The comparison the automatic session makes when the foreground app changes.
 *
 * AutoRecord.onForegroundPackage starts a session when the app in front is the game. It compared one
 * id, so on a phone carrying a second store listing of the same game the session the app is meant to
 * start by itself never started - and that also removed the only automatic way the package was ever
 * learned. The press gate learned to accept a family; these five tests call the predicate, so none of
 * them covered the callers. This one drives the caller's own decision.
 */
class SessionStartPackageTest {

    private val family = listOf("com.igg.castleclash", "com.igg.android.castleclasharb")

    @Test
    fun `a session starts for either listing`() {
        assertTrue(AutoRecord.startsSessionFor("com.igg.castleclash", family))
        assertTrue(AutoRecord.startsSessionFor("com.igg.android.castleclasharb", family))
    }

    @Test
    fun `a session does not start for another app`() {
        assertFalse(AutoRecord.startsSessionFor("com.whatsapp", family))
        assertFalse(AutoRecord.startsSessionFor("com.igg.castleclash2", family))
    }

    @Test
    fun `nothing in front starts nothing`() {
        assertFalse(AutoRecord.startsSessionFor(null, family))
        assertFalse(AutoRecord.startsSessionFor("", family))
    }

    @Test
    fun `an unknown family never blocks the session`() {
        // The old behaviour, kept: with no family the app cannot tell, and refusing would leave a phone
        // whose package cannot be read with no session at all.
        assertTrue(AutoRecord.startsSessionFor("com.anything", emptyList()))
    }
}
