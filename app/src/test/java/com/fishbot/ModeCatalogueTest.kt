package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import java.io.File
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
        val entries = ModeCatalogue.load(context)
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
        // The last step is a press like every other one. This assertion used to demand "finished",
        // which the reader turns into "end the event with no tap": the last thing he pressed in a mode
        // was never pressed by the bot. The test was asserting the defect, not the intent.
        assertEquals("tap", after.path.last().action.name.lowercase())
        assertNotNull(after.pathEvent)
        // A path is not a licence to play: with nothing taught inside, there is nothing to run.
        assertFalse(after.autoPlay)
        assertNull(after.playEvent)
    }

    @Test
    fun aModeWhoseFirstPressHadNoFrameIsEnteredByTheFirstPictureItHas() {
        // The recorder keeps a press that came before the first frame as a step with no picture, and
        // pathEvent took index 0 whatever it held: the mode's entry was "", so the event was built
        // around a picture nothing can find and the mode could never be walked into.
        val draft = EventRecorder.Step("step-0", null, 1)
        val picture = EventRecorder.Step("step-1", Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888), 1)
        assertTrue(
            ModeCatalogue.saveSteps(context, "arena", ModeCatalogue.KIND_PATH, listOf(draft, picture))
        )
        val taught = ModeCatalogue.entry(context, "arena")!!
        assertEquals(2, taught.path.size)
        assertTrue("the first step is the one with no picture", taught.path[0].image.isNullOrBlank())
        assertEquals(taught.path[1].image, taught.pathEvent?.entry)
    }

    @Test
    fun aModeReteachKeepsWhatHeSetOnTheSameControl() {
        // A re-teach replaces the whole array, so before this a mode he configured forgot the bar, his
        // repeat confirmation, the wait it earned, the timeout he set and its declared effect the
        // moment he recorded it again. What travels is keyed by the control, as in a row: the same
        // picture keeps its learning, a different one starts clean.
        val first = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        val second = Bitmap.createBitmap(41, 41, Bitmap.Config.ARGB_8888)
        assertTrue(
            ModeCatalogue.saveSteps(
                context, "arena", ModeCatalogue.KIND_PATH,
                listOf(EventRecorder.Step("step-0", first, 1), EventRecorder.Step("step-1", second, 1))
            )
        )
        val file = File(AccountStore.dir(context), "modes/arena.json")
        val json = JSONObject(file.readText())
        val taught = json.getJSONArray("path").getJSONObject(0)
        assertTrue("the teach writes the control it presses", taught.optString("control").isNotBlank())
        taught.put("repeatChosen", true).put("threshold", 0.9).put("effect", "changed")
        file.writeText(json.toString())

        assertTrue(
            ModeCatalogue.saveSteps(
                context, "arena", ModeCatalogue.KIND_PATH,
                listOf(EventRecorder.Step("step-0", first, 1), EventRecorder.Step("step-1", second, 1))
            )
        )
        val again = ModeCatalogue.entry(context, "arena")!!
        assertTrue("the repeat he confirmed survives a re-teach", again.path[0].repeatChosen)
        assertEquals(0.9, again.path[0].threshold, 1e-9)
        assertEquals(StepEffect.CHANGED, again.path[0].effect)
    }

    @Test
    fun aModeTaughtBeforeTheFixReadsItsLastStepAsThePressItWas() {
        // Every mode on his phone was written with "finished" on its last step, and the reader turned
        // that into "seen it, end the event" with no tap. The old value is read as the press it was on
        // the last step, so those modes behave like a newly taught one without any file being rewritten.
        assertTrue(ModeCatalogue.saveSteps(context, "arena", ModeCatalogue.KIND_PATH, steps(3)))
        val file = File(AccountStore.dir(context), "modes/arena.json")
        val json = JSONObject(file.readText())
        val path = json.getJSONArray("path")
        path.getJSONObject(path.length() - 1).put("action", "finished")
        path.getJSONObject(0).put("action", "finished")
        file.writeText(json.toString())

        val taught = ModeCatalogue.entry(context, "arena")!!
        assertEquals("tap", taught.path.last().action.name.lowercase())
        // The same word on a step that is not the last still means the end marker it always meant.
        assertEquals("finished", taught.path[0].action.name.lowercase())
    }

    @Test
    fun aModeTeachKeepsWhereHePressedAndTheWordsOnTheControl() {
        // The teach writer named fourteen keys while the reader asks for twenty-eight: x, y, matchX,
        // matchY, label and mask were not among them, so a mode's press went to the centre of the
        // match instead of where he pressed, the search started from no prior, and the mask that keeps
        // a counter out of the picture was never even saved.
        val step = EventRecorder.Step(
            "step-0",
            Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888),
            1,
            pressX = 11f,
            pressY = 12f,
            matchFx = 0.25f,
            matchFy = 0.5f,
            label = "دوس"
        )
        assertTrue(ModeCatalogue.saveSteps(context, "arena", ModeCatalogue.KIND_PATH, listOf(step)))
        val taught = ModeCatalogue.entry(context, "arena")!!
        assertEquals(11f, taught.path[0].pressX, 1e-6f)
        assertEquals(12f, taught.path[0].pressY, 1e-6f)
        assertEquals(0.25f, taught.path[0].matchX, 1e-6f)
        assertEquals(0.5f, taught.path[0].matchY, 1e-6f)
        assertEquals("دوس", taught.path[0].label)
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
    fun aModeHasOnePathOfItsOwnAndNothingInherited() {
        // No base, no inheritance: a mode has its own path or it has none.
        assertFalse(ModeCatalogue.entry(context, "arena")!!.pathTaught)
        assertTrue(ModeCatalogue.saveSteps(context, "arena", ModeCatalogue.KIND_PATH, steps(2)))
        val arena = ModeCatalogue.entry(context, "arena")!!
        assertTrue(arena.pathTaught)
        assertEquals(2, arena.path.size)
        assertEquals("مسار متعلم", arena.pathSource)
        // Another mode is untouched by it.
        assertFalse(ModeCatalogue.entry(context, "raid")!!.pathTaught)
    }

    @Test
    fun clearingAPathLeavesTheModeUnreachableAgain() {
        ModeCatalogue.saveSteps(context, "expedition", ModeCatalogue.KIND_PATH, steps(2))
        assertTrue(ModeCatalogue.entry(context, "expedition")!!.pathTaught)
        assertTrue(ModeCatalogue.clear(context, "expedition", ModeCatalogue.KIND_PATH))
        assertFalse(ModeCatalogue.entry(context, "expedition")!!.pathTaught)
    }

    @Test
    fun aModeRepeatsOnlyWhenTheGamesOwnListSaysSo() {
        // Dungeons is the one mode he repeats, and the rule is the game's own (modes.json), not
        // something a teach invents. Every other mode carries none, which is one pass as today.
        assertEquals(RunsRule(20, 2_400_000L, 8_000L), ModeCatalogue.entry(context, "dungeons")!!.runs)
        assertNull(ModeCatalogue.entry(context, "raid")!!.runs)
        // And a teach does not take it away: the mode's own file only ever adds to what shipped.
        ModeCatalogue.saveSteps(context, "dungeons", ModeCatalogue.KIND_PATH, steps(2))
        assertEquals(RunsRule(20, 2_400_000L, 8_000L), ModeCatalogue.entry(context, "dungeons")!!.runs)
    }
}
