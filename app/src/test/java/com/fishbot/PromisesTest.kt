package com.fishbot

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.CaptureService
import com.fishbot.record.EventRecorder
import com.fishbot.record.SessionStats
import com.fishbot.store.AccountStore
import com.fishbot.store.BotConfig
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The promises the app already makes in its own words, as assertions.
 *
 * Each test names the ledger row it closes and the state it is expected to be in on the tree this
 * was written against (main at 1b13c76). A red test here is not a broken suite: it is a promise the
 * shipped build does not keep. Fix the promise, not the test. If a promise turns out to be the
 * wrong promise, change the sentence in the source and this test in the same commit, so the two can
 * never disagree again.
 *
 * Two of these are wiring tests, and they say so: they read the source instead of running it,
 * because what is broken is which argument a call site passes, and no unit test can see a call site
 * it never makes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PromisesTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(ctx)
        AccountStore.dir(ctx).deleteRecursively()
        SharedStore.windowDir(ctx).deleteRecursively()
        SharedStore.imagesDir(ctx).deleteRecursively()
        CaptureService.running = false
    }

    // ---- helpers ------------------------------------------------------------------------------

    /** The app's own sources, from the module directory Gradle runs tests in. */
    private fun sourceFiles(): List<File> =
        File("src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun steps(n: Int): List<EventRecorder.Step> = (0 until n).map { i ->
        EventRecorder.Step("step-$i", Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888), 1)
    }

    private fun sharedRow(id: String): JSONObject? = runCatching {
        JSONObject(File(SharedStore.windowDir(ctx), "$id.json").readText())
    }.getOrNull()

    // ---- 1. one gesture path ------------------------------------------------------------------

    /**
     * Promise: "Nothing in the app calls dispatchGesture without passing here first, so a mistake
     * upstream cannot turn into a finger on his screen" (safety/Safety.kt:10).
     *
     * Ledger: G2 - closed. com/iosfeel/IosFullSystemComplete.kt used to carry its own gesture
     * engine, dispatching straight to the accessibility service with its own gate and its own
     * result handling. Nothing in the app ever constructed it, so it was never a way to touch his
     * screen - but it was a way the next change could have taken without reading Safety.kt, which
     * is the whole reason this test exists. The engine, its command types and its recorder view
     * live in app/src/test now, and the only file in app/src/main that dispatches a gesture is
     * FishAccessibilityService. This test is green, and a second dispatcher in main fails it again.
     *
     * The quality track's GestureGateTest asserts the same rule from the other side: it checks that
     * the one remaining path goes through the gate, this one fails when a new call site appears.
     * Two directions, one rule; they will collide in name only.
     */
    @Test
    fun thereIsOneGesturePath() {
        val files = sourceFiles().filter { f ->
            f.readLines().any { line ->
                val t = line.trimStart()
                line.contains("dispatchGesture(") &&
                    !t.startsWith("*") && !t.startsWith("//") && !t.startsWith("/*")
            }
        }.map { it.name }.toSet()
        assertEquals(
            "One file may dispatch a gesture. A second one is a second way to touch his screen " +
                "that TapGate does not know about.",
            setOf("FishAccessibilityService.kt"),
            files
        )
    }

    // ---- 2. the catch limit he set: withdrawn -------------------------------------------------

    /**
     * Ledger: S14. The row is gone from the app, not fixed.
     *
     * Two tests stood here. `theCatchLimitGateClosesAtTheLimit` manufactured a count by calling
     * recordCatch itself, which nothing in the app did, and asserted that the gate closed at the
     * limit. `theCatchLimitIsOnThePathAndSomethingCounts` scanned the sources to assert that
     * something called recordCatch and that no tap opted out of the gate.
     *
     * Both described a promise the app could not keep: the reader that would have counted a catch
     * had no callers, so the count was always zero and the gate was always open. The limit row, the
     * gate on the tap path and the dead counter have been removed tonight, so there is no promise
     * left to assert. The tests go with it, and they should come back with the reader - the reader
     * that publishes the game's own catch count is what makes a limit mean anything.
     */

    // ---- 3. the delete button ------------------------------------------------------------------

    /**
     * Promise: the row's امسح removes the row (store/EventRows.kt:375).
     *
     * Ledger: S4 - closed, and the defect was real when it was written: `remove` deleted only the
     * account copy while `write` also left one in the shared folder, and `list` reads that folder
     * first, so the row he deleted came straight back. `remove` now deletes the account copy, the
     * shared copy and the catalogue entry that names the event.
     *
     * This test is what keeps it doing all three, and it is worth knowing how: teaching writes both
     * copies, so the row it removes exists twice and once in the catalogue. It asserts the row is
     * in the list, removes it, and asserts it is not there on the next open.
     */
    @Test
    fun deleteDeletesTheRow() {
        EventRows.saveSteps(ctx, "row-1", "الصيد بالرمح", EventRows.KIND_PATH, steps(3))
        assertTrue("precondition: the row is in the list", EventRows.list(ctx).any { it.id == "row-1" })
        assertTrue(EventRows.remove(ctx, "row-1"))
        assertTrue(
            "the row he deleted must not come back on the next open",
            EventRows.list(ctx).none { it.id == "row-1" }
        )
    }

    // ---- 4. rename -----------------------------------------------------------------------------

    /**
     * Promise: renaming a row is a rename (store/EventRows.kt:256).
     *
     * Ledger: S5 - closed, and the defect was real when it was written: a row that is only in the
     * shared folder (where every row lands after the migration, and where a row taught on another
     * account lives) was not found by `get`, so `rename` wrote a fresh stub with an empty path over
     * it and the taught steps were gone. `rowFile` resolves the shared copy first now, and `change`
     * edits the files that exist - shared first - so a rename is an edit and not a rewrite.
     *
     * This test is what keeps it: it teaches a row, deletes the account copy so only the shared one
     * is left, asserts three steps are in that copy, renames, and asserts three steps are still
     * there afterwards. Delete the account copy is the whole point - with both copies present the
     * test would pass without ever reaching the path it names.
     */
    @Test
    fun renameKeepsTheSteps() {
        EventRows.saveSteps(ctx, "row-2", "قديم", EventRows.KIND_PATH, steps(3))
        File(AccountStore.dir(ctx), "window/row-2.json").delete()
        val before = sharedRow("row-2")?.optJSONArray("path")?.length() ?: -1
        assertEquals("precondition: three steps in the shared copy", 3, before)
        EventRows.rename(ctx, "row-2", "جديد")
        assertEquals(
            "a rename must not cost the steps he taught",
            before,
            sharedRow("row-2")?.optJSONArray("path")?.length() ?: -1
        )
    }

    // ---- 5. one start, one capture -------------------------------------------------------------

    /**
     * Promise: "A start that arrives while this service is already capturing is not a second
     * capture" (the sentence the teach branch added together with its guard).
     *
     * Ledger: S1 - closed, and the defect was real when it was written: there was no guard, so a
     * second start went on to build a second projection and the refusal line never appeared.
     * CaptureService.onStartCommand refuses now when a run is live or a projection is held, writes
     * "start: already capturing" to files/log.txt, and returns without touching the running capture.
     *
     * The seam is one the code already has, and it is the one this test uses: the refused path
     * writes that sentence to filesDir/log.txt, so the test reads the sentence rather than the
     * service's internals. If it is ever reworded, this test is the single place that changes.
     *
     * What this test does not prove: it sets CaptureService.running itself instead of driving a real
     * first start to completion, so it asserts that the guard reads that flag - not that a second
     * tap during a live session is refused end to end. That is deliberate: the alternative is a
     * MediaProjection in a unit test, which is the thing the guard exists to avoid twice.
     *
     * Why the guard sits below startForeground: a start that arrives through startForegroundService
     * owes the system a startForeground within five seconds, so a refusal that returned before it
     * would trade a second capture for a "did not then call Service.startForeground" crash.
     */
    @Test
    fun aSecondStartCannotStartASecondCapture() {
        val svc = Robolectric.buildService(CaptureService::class.java).create().get()
        val start = Intent(ctx, CaptureService::class.java).putExtra("data", Intent())
        runCatching { svc.onStartCommand(start, 0, 1) }
        CaptureService.running = true                     // the run the first start is now in
        runCatching { svc.onStartCommand(start, 0, 2) }    // his second tap on the same button
        val log = File(ctx.filesDir, "log.txt").let { if (it.isFile) it.readText() else "" }
        assertTrue(
            "a start that arrives while a run is live must be refused and say so in log.txt. " +
                "Log so far: " + log.takeLast(400),
            log.contains("already capturing")
        )
    }
}
