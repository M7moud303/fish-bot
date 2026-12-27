package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Who sees a mode happen, and what that changes about its switch.
 *
 * The app does not refuse him a mode: his account is his call. What it does is know which modes
 * another human can watch, start those switches off, say why in one sentence, and remember his
 * answer once he gives it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ModeVisibilityTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun steps(n: Int): List<EventRecorder.Step> = (0 until n).map { i ->
        EventRecorder.Step("step-$i", Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888), 1)
    }

    private fun mode(id: String) = ModeCatalogue.modes(context).first { it.id == id }

    @Test
    fun aModeTheListDoesNotNameIsPublic() {
        // The two directions are not the same size: public costs him one switch, private costs him
        // the account.
        assertEquals(VISIBILITY_PUBLIC, ModeCatalogue.visibilityOf(""))
        assertEquals(VISIBILITY_PUBLIC, ModeCatalogue.visibilityOf("whatever"))
        assertEquals(VISIBILITY_PUBLIC, ModeCatalogue.visibilityOf(" PUBLIC "))
        assertEquals(VISIBILITY_COOP, ModeCatalogue.visibilityOf("Coop"))
        assertEquals(VISIBILITY_PRIVATE, ModeCatalogue.visibilityOf("private"))
    }

    @Test
    fun everyModeInTheListCarriesOneOfTheThreeWords() {
        val modes = ModeCatalogue.modes(context)
        assertEquals(21, modes.size)
        for (m in modes) {
            assertTrue(
                m.id,
                m.visibility == VISIBILITY_PRIVATE ||
                    m.visibility == VISIBILITY_COOP ||
                    m.visibility == VISIBILITY_PUBLIC
            )
        }
    }

    @Test
    fun aModeThatNeedsCompanyIsNeverPrivate() {
        // A matchmade team or a guild boss is other people by definition, so it cannot be a mode
        // nobody sees.
        for (m in ModeCatalogue.modes(context)) {
            if (m.needsCompany) assertTrue(m.id, m.seenByOthers)
        }
        for (id in listOf("raid", "arena", "lost_battlefield", "blitz_gauntlet")) {
            assertEquals(id, VISIBILITY_PUBLIC, mode(id).visibility)
        }
        assertEquals(VISIBILITY_PRIVATE, mode("dungeons").visibility)
    }

    @Test
    fun aVisibleModesSwitchStartsOffAndStaysOnWhenHeTurnsItOn() {
        assertFalse(ModeCatalogue.entry(context, "raid")!!.autoPlay)
        assertFalse(ModeCatalogue.entry(context, "raid")!!.autoPlayChosen)
        ModeCatalogue.saveSteps(context, "raid", ModeCatalogue.KIND_PATH, steps(2))
        ModeCatalogue.saveSteps(context, "raid", ModeCatalogue.KIND_PLAY, steps(3))
        assertTrue(ModeCatalogue.setAutoPlay(context, "raid", true))
        val on = ModeCatalogue.entry(context, "raid")!!
        assertTrue(on.autoPlay)
        assertTrue(on.autoPlayChosen)
        // Another teach of the path does not put the switch back to its default.
        ModeCatalogue.saveSteps(context, "raid", ModeCatalogue.KIND_PATH, steps(2))
        val after = ModeCatalogue.entry(context, "raid")!!
        assertTrue(after.autoPlay)
        assertTrue(after.autoPlayChosen)
        // Turning it off is his decision too, and is recorded as one.
        assertTrue(ModeCatalogue.setAutoPlay(context, "raid", false))
        val off = ModeCatalogue.entry(context, "raid")!!
        assertFalse(off.autoPlay)
        assertTrue(off.autoPlayChosen)
    }

    @Test
    fun aPrivateModesSwitchBehavesAsItAlwaysDid() {
        val before = ModeCatalogue.entry(context, "dungeons")!!
        assertFalse(before.autoPlay)
        assertFalse(before.seenByOthers)
        assertEquals("", before.visibilityNote)
        ModeCatalogue.saveSteps(context, "dungeons", ModeCatalogue.KIND_PATH, steps(2))
        ModeCatalogue.saveSteps(context, "dungeons", ModeCatalogue.KIND_PLAY, steps(2))
        assertTrue(ModeCatalogue.setAutoPlay(context, "dungeons", true))
        assertTrue(ModeCatalogue.entry(context, "dungeons")!!.autoPlay)
    }

    @Test
    fun theCaptionExistsOnlyForAModeSomebodySees() {
        assertEquals("الناس بتشوفك هنا", ModeCatalogue.entry(context, "raid")!!.visibilityNote)
        assertEquals("الناس بتشوفك هنا", ModeCatalogue.entry(context, "team_dungeons")!!.visibilityNote)
        assertEquals("", ModeCatalogue.entry(context, "dungeons")!!.visibilityNote)
    }
}
