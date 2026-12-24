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
        CaptureService.projectionRequests = 0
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
     * Ledger: no row yet. The audit found the second call site at 15:40 and it was not numbered.
     * Expected today: RED. com/iosfeel/IosFullSystemComplete.kt carries its own gesture engine that
     * dispatches straight to the accessibility service. It is not wired into a screen yet, which is
     * exactly why someone will wire it in without having read Safety.kt.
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

    // ---- 2. the catch limit he set ------------------------------------------------------------

    /**
     * Promise: "Every fishing tap asks this first, so the bot stops by itself at the limit"
     * (capture/CaptureService.kt:225).
     *
     * Ledger: S14, the arithmetic half. Expected today: GREEN. This half was never broken; it is
     * here so that the fix for the wiring half cannot quietly change what "at the limit" means.
     */
    @Test
    fun theCatchLimitGateClosesAtTheLimit() {
        assertTrue(CaptureService.setCatchLimit(ctx, BotConfig.MIN_CATCH_LIMIT))
        SessionStats.beginSession(ctx)
        repeat(BotConfig.MIN_CATCH_LIMIT - 1) { SessionStats.recordCatch(0, 0) }
        assertTrue("below the limit the bot may fish", CaptureService.fishingAllowed())
        SessionStats.recordCatch(0, 0)
        assertFalse("at the limit the gate must close", CaptureService.fishingAllowed())
        SessionStats.endSession(ctx)
    }

    /**
     * Promise: the same sentence, the wiring half.
     *
     * Ledger: S14. Expected today: RED. Both tap call sites pass `respectCatchLimit = false`, and
     * `recordCatch` has no caller at all, so the limit cannot be reached either.
     *
     * The fix is one argument at two call sites, or deleting the catch-limit setting so the app
     * stops showing a limit it does not keep. Both close this test honestly; leaving it does not.
     */
    @Test
    fun everyTapAsksTheCatchGate() {
        val offenders = sourceFiles().flatMap { f ->
            f.readLines().withIndex()
                .filter { (_, l) -> l.contains(".tap(") && l.contains("respectCatchLimit = false") }
                .map { (i, l) -> "${f.name}:${i + 1} ${l.trim()}" }
        }
        assertTrue(
            "A tap that opts out of the catch limit makes the limit decorative. Found: $offenders",
            offenders.isEmpty()
        )
    }

    // ---- 3. the delete button ------------------------------------------------------------------

    /**
     * Promise: the row's امسح removes the row (store/EventRows.kt:195).
     *
     * Ledger: S4. Expected today: RED. `remove` deletes the account copy; `write` also put a copy
     * in the shared folder and `list` reads that folder first, so the row he deleted is still there
     * on the next open.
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
     * Promise: renaming a row is a rename (store/EventRows.kt:160).
     *
     * Ledger: S5. Expected today: RED. A row that is only in the shared folder (which is where
     * every row lands after the migration, and where a row taught on another account lives) is not
     * found by `get`, so `rename` writes a fresh stub with an empty path and play over both copies
     * and the taught steps are gone.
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
     * Ledger: S1. Expected today: RED. main has no guard, so a second start builds a second
     * MediaProjection and a second capture thread, and both write the one scratch bitmap. His
     * double tap on the button is enough.
     *
     * `projectionRequests` is a counter added to the companion for this test: it moves where the
     * service is about to ask the system for a projection, which is the thing that must not happen
     * twice. It sits before the system call, so this test does not depend on Robolectric having a
     * MediaProjectionManager shadow.
     *
     * For whoever writes the guard: the refused path still has to satisfy Android's foreground
     * contract, and `stopSelf()` is the wrong way here, because it would stop the capture that is
     * already running. Call `startForeground` again on the refused path and return. That is the one
     * line I could not write a test for that fails for the right reason before the guard exists, so
     * it is written down here instead of pretended at in an assertion.
     */
    @Test
    fun aSecondStartCannotStartASecondCapture() {
        val svc = Robolectric.buildService(CaptureService::class.java).create().get()
        val start = Intent(ctx, CaptureService::class.java).putExtra("data", Intent())
        runCatching { svc.onStartCommand(start, 0, 1) }
        assertEquals(
            "precondition: the first start gets as far as asking for a projection. Zero means the " +
                "safety check or the foreground call refused it in this environment, which is a " +
                "fact about the harness, not a pass for the guard.",
            1, CaptureService.projectionRequests
        )
        CaptureService.running = true          // the run the first start is now in
        runCatching { svc.onStartCommand(start, 0, 2) }   // his second tap on the same button
        assertEquals(
            "a start that arrives while a run is live is not a second capture",
            1, CaptureService.projectionRequests
        )
    }
}
