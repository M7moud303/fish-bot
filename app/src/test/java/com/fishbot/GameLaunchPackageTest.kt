package com.fishbot

import com.fishbot.record.AutoRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Which package the teach opens.
 *
 * The profile names one build of the game; his phone has another, and the family is what the session gate
 * already accepts. Launching used to ask for the single id the profile names, so every teach began with «no
 * launch intent for the game package 'com.igg.castleclash'» while the same session named both ids as one
 * family.
 */
class GameLaunchPackageTest {

    private val family = listOf("com.igg.castleclash", "com.igg.android.castleclasharb")

    @Test
    fun theInstalledMemberOfTheFamilyIsTheOneOpened() {
        // Only the Arabic build is installed on his phone.
        val chosen = AutoRecord.launchablePackage(family) { it == "com.igg.android.castleclasharb" }
        assertEquals("com.igg.android.castleclasharb", chosen)
    }

    @Test
    fun theFirstLaunchableMemberWinsInFamilyOrder() {
        assertEquals("com.igg.castleclash", AutoRecord.launchablePackage(family) { true })
    }

    @Test
    fun nothingInstalledIsNoPackageRatherThanTheFirstName() {
        assertNull(AutoRecord.launchablePackage(family) { false })
        assertNull(AutoRecord.launchablePackage(emptyList()) { true })
    }
}
