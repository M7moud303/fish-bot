package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The catalogue may only ever say what it has been taught. A mode with no path has none, a mode
 * whose switch is off never runs its inside steps, and the fixed list is the game's own list.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ModeCatalogueTest {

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

    @Test
    fun theListIsTheGamesOwnAndEveryModeStartsUnTaught() {
        val modes = ModeCatalogue.modes(context)
        assertEquals(21, modes.size)
        assertEquals(21, ModeCatalogue.modes(context).size)
        // No Arabic is carried until it has been read off the game itself: the English stands alone.
        assertTrue(modes.all { !it.hasArabic })
        assertEquals("Dungeons", modes.first().title)
        assertEquals("Castle Crisis · Archdemon · Avaricer · Impster · Ember Army", modes.last().title)
        val entries = ModeCatalogue.load(context).filter { it.mode.id != ModeCatalogue.BASE_ID }
        assertEquals(21, entries.size)
        assertTrue(entries.none { it.pathTaught || it.playTaught || it.autoPlay })
    }

    @Test
    fun aTaughtPathIsTheOnlyThingThatMakesAModeReachable() {
        val before = ModeCatalogue.entry(context, "arena")!!
        assertFalse(before.pathTaught)
        assertNull(before.pathEvent)
        assertTrue(ModeCatalogue.saveSteps(context, "arena", ModeCatalogue.KIND_PATH, steps(3)))
        val after = ModeCatalogue.entry(context, "arena")!!
        assertTrue(after.pathTaught)
        assertEquals(3, after.path.size)
        assertEquals("finished", after.path.last().action.name.lowercase())
        assertNotNull(after.pathEvent)
        // A path is not a licence to play: with nothing taught inside, there is nothing to run.
        assertFalse(after.autoPlay)
        assertNull(after.playEvent)
    }

    @Test
    fun playingInsideAModeNeedsItsOwnStepsAndItsOwnSwitch() {
        ModeCatalogue.saveSteps(context, "raid", ModeCatalogue.KIND_PATH, steps(2))
        ModeCatalogue.saveSteps(context, "raid", ModeCatalogue.KIND_PLAY, steps(4))
        val taught = ModeCatalogue.entry(context, "raid")!!
        assertEquals(2, taught.path.size)
        assertEquals(4, taught.play.size)
        assertTrue(taught.playTaught)
        // Steps inside exist but the switch is off: nothing inside may run from the path alone.
        assertFalse(taught.autoPlay)
        assertNull(taught.playEvent)
        assertTrue(ModeCatalogue.setAutoPlay(context, "raid", true))
        val on = ModeCatalogue.entry(context, "raid")!!
        assertTrue(on.autoPlay)
        assertNotNull(on.playEvent)
        assertTrue(ModeCatalogue.setAutoPlay(context, "raid", false))
        assertNull(ModeCatalogue.entry(context, "raid")!!.playEvent)
    }

    @Test
    fun theSwitchCannotBeOnWithoutStepsInside() {
        ModeCatalogue.saveSteps(context, "labyrinth", ModeCatalogue.KIND_PATH, steps(2))
        assertTrue(ModeCatalogue.setAutoPlay(context, "labyrinth", true))
        val entry = ModeCatalogue.entry(context, "labyrinth")!!
        assertFalse(entry.autoPlay)
        assertNull(entry.playEvent)
    }

    @Test
    fun theSharedBaseIsInheritedUntilAModeHasItsOwn() {
        // One base taught once: every mode without its own path uses it.
        assertTrue(ModeCatalogue.saveSteps(context, ModeCatalogue.BASE_ID, ModeCatalogue.KIND_PATH, steps(3)))
        val arena = ModeCatalogue.entry(context, "arena")!!
        assertTrue(arena.pathTaught)
        assertTrue(arena.pathFromBase)
        assertFalse(arena.hasOwnPath)
        assertEquals("بيستخدم الأساس المشترك", arena.pathSource)

        // Its own path wins, and re-teaching the base never touches it.
        assertTrue(ModeCatalogue.saveSteps(context, "arena", ModeCatalogue.KIND_PATH, steps(1)))
        assertTrue(ModeCatalogue.saveSteps(context, ModeCatalogue.BASE_ID, ModeCatalogue.KIND_PATH, steps(4)))
        val own = ModeCatalogue.entry(context, "arena")!!
        assertTrue(own.hasOwnPath)
        assertFalse(own.pathFromBase)
        assertEquals(1, own.path.size)
        assertEquals("مسار خاص بالوضع", own.pathSource)

        // A mode with nothing of its own follows the base as it is now.
        assertEquals(4, ModeCatalogue.entry(context, "raid")!!.path.size)

        // Clearing its own path falls back to the base instead of leaving it empty.
        assertTrue(ModeCatalogue.clear(context, "arena", ModeCatalogue.KIND_PATH))
        val back = ModeCatalogue.entry(context, "arena")!!
        assertTrue(back.pathFromBase)
        assertEquals(4, back.path.size)
    }

    @Test
    fun clearingAPathLeavesTheModeUnreachableAgain() {
        ModeCatalogue.saveSteps(context, "expedition", ModeCatalogue.KIND_PATH, steps(2))
        assertTrue(ModeCatalogue.entry(context, "expedition")!!.pathTaught)
        assertTrue(ModeCatalogue.clear(context, "expedition", ModeCatalogue.KIND_PATH))
        assertFalse(ModeCatalogue.entry(context, "expedition")!!.pathTaught)
    }
}
