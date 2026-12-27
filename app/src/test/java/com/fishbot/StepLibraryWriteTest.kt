package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.store.StepLibrary
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch

/**
 * The shared library is one document that three things write: a teach, the score a run got on a
 * shared step, and the startup pass that counts how many rows use one.
 *
 * Each of them used to read the list, change its own entry and write the whole thing back, so the
 * second write put back the list it had read a moment earlier and the other change was gone. These
 * steps are what he taught; losing one silently is the one failure this store must not have.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StepLibraryWriteTest {

    private lateinit var context: Context

    private val library: File get() = StepLibrary.file(context)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        library.delete()
        StepLibrary.invalidate(context)
    }

    /** A library of [n] entries, none of them seen on a real screen yet. */
    private fun seed(n: Int) {
        val array = JSONArray()
        for (i in 0 until n) {
            array.put(
                JSONObject()
                    .put("id", "id-$i")
                    .put("name", "step $i")
                    .put("image", File(context.filesDir, "steps/id-$i.png").absolutePath)
                    .put("seen", -1.0)
                    .put("uses", 0)
            )
        }
        library.writeText(JSONObject().put("version", 1).put("steps", array).toString(2))
        StepLibrary.invalidate(context)
    }

    private fun seen(): Map<String, Double> {
        val array = JSONObject(library.readText()).optJSONArray("steps") ?: return emptyMap()
        val out = HashMap<String, Double>()
        for (i in 0 until array.length()) {
            val entry = array.optJSONObject(i) ?: continue
            out[entry.optString("id")] = entry.optDouble("seen", -1.0)
        }
        return out
    }

    @Test
    fun scoresWrittenAtTheSameMomentAllSurvive() {
        val n = 8
        seed(n)
        val go = CountDownLatch(1)
        val done = CountDownLatch(n)
        val threads = (0 until n).map { i ->
            Thread {
                go.await()
                try {
                    StepLibrary.noteScore(context, "id-$i", 0.91)
                } finally {
                    done.countDown()
                }
            }.apply { isDaemon = true; start() }
        }
        go.countDown()
        done.await()
        threads.forEach { it.join(2000) }

        val written = seen()
        assertEquals(n, (0 until n).count { written["id-$it"] == 0.91 })
    }

    @Test
    fun anUnreadableLibraryIsNeverReplacedByOneEntry() {
        // What a bad character, or a file cut short by something outside this app, leaves behind.
        val wreck = "{\"version\":1,\"steps\":[{\"id\":\"id-0\",\"ima"
        library.writeText(wreck)
        StepLibrary.invalidate(context)

        val turned = StepLibrary.noteScore(context, "id-1", 0.5)

        assertFalse(turned)
        assertEquals(wreck, library.readText())
    }

    @Test
    fun aSecondScoreOnTheSameStepIsWrittenBesideTheFirst() {
        seed(2)
        StepLibrary.noteScore(context, "id-0", 0.88)
        StepLibrary.noteScore(context, "id-1", 0.77)

        val written = seen()
        assertEquals(0.88, written["id-0"] ?: -1.0, 0.0001)
        assertEquals(0.77, written["id-1"] ?: -1.0, 0.0001)
    }

    @Test
    fun theScoreThatTurnsAStepFragileIsWrittenOnce() {
        seed(1)
        StepLibrary.noteScore(context, "id-0", 0.95)          // first sighting
        assertTrue(StepLibrary.noteScore(context, "id-0", 0.40))  // well under, turns fragile

        val entry = JSONObject(library.readText()).optJSONArray("steps")!!.optJSONObject(0)!!
        assertTrue(entry.optBoolean("fragile"))
        assertFalse(StepLibrary.noteScore(context, "id-0", 0.30)) // already fragile: said once
    }

    /**
     * The rhythm he taught a step with is part of the step.
     *
     * A shared entry that dropped it would give every row that borrows the step the wrong one: the
     * same button pressed after a countdown and pressed immediately are two different steps to play.
     * It is stored in the library now, and a rewrite of the whole file must not lose it.
     */
    @Test
    fun theWaitHeTaughtSurvivesARewriteOfTheLibrary() {
        val array = JSONArray().put(
            JSONObject()
                .put("id", "id-w")
                .put("name", "step w")
                .put("image", File(context.filesDir, "steps/id-w.png").absolutePath)
                .put("seen", -1.0)
                .put("waitedMs", 400)
        )
        library.writeText(JSONObject().put("version", 1).put("steps", array).toString(2))
        StepLibrary.invalidate(context)

        assertEquals(400, StepLibrary.all(context).first().waitedMs)

        StepLibrary.noteScore(context, "id-w", 0.9)
        StepLibrary.invalidate(context)

        assertEquals("a rewrite of the library dropped the wait", 400, StepLibrary.all(context).first().waitedMs)
    }

    /** The rhythm the library keeps has to reach a run, not stop at the file. */
    @Test
    fun aRunGetsTheWaitTheLibraryKeeps() {
        val array = JSONArray().put(
            JSONObject()
                .put("id", "id-w")
                .put("name", "step w")
                .put("image", File(context.filesDir, "steps/id-w.png").absolutePath)
                .put("waitedMs", 400)
        )
        library.writeText(JSONObject().put("version", 1).put("steps", array).toString(2))
        StepLibrary.invalidate(context)

        assertEquals(400, StepLibrary.resolve(context, "id-w")?.waitedMs)
    }
}
