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
     * Ledger: G2 (evidence: GestureEngine is never constructed, and Safety.kt:10 states the
     * invariant as fact). Expected today: RED. com/iosfeel/IosFullSystemComplete.kt carries its own
     * gesture engine that dispatches straight to the accessibility service. It is not wired into a
     * screen yet, which is exactly why someone will wire it in without having read Safety.kt.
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

    // ---- 2. the catch limit he set ------------------------------------------------------------

    /**
     * The gate's arithmetic: given a count, at the limit it closes (capture/CaptureService.kt:225).
     *
     * Ledger: S14, arithmetic half only. Expected today: GREEN. This is not the promise and does
     * not pretend to be: it manufactures the count by calling recordCatch itself, which nothing in
     * the app does. What it protects is the meaning of "at the limit", so a fix for the real row
     * cannot move it. The test below is the one that speaks for the promise.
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
     * Promise: the limit he set is on the path that taps, and something counts what is caught.
     *
     * Ledger: S14, the whole row. Expected today: RED, on two independent counts.
     *
     * Both halves are needed or the feature is dead either way. `recordCatch` has no caller in
     * app/src/main, so the count never moves and the gate can never close. And both tap call sites
     * pass `respectCatchLimit = false`, so a count would not be consulted even if it moved. A test
     * that only read the call sites would go green the moment someone flipped that flag, with the
     * limit still decorative, which is the trap this test exists to avoid.
     *
     * A wiring test, and it says so. The end-to-end version needs a seam that does not exist yet:
     * one function on the frame path that takes what the screen says a catch was and updates
     * SessionStats, so a test can feed two frames and watch the gate close. That seam belongs to the
     * bot track, in its file. When it lands, this test is replaced by that one, not deleted.
     */
    @Test
    fun theCatchLimitIsOnThePathAndSomethingCounts() {
        val sources = sourceFiles()
        val counters = sources
            .filter { it.name != "SessionStats.kt" }
            .filter { f ->
                f.readLines().any { l ->
                    val t = l.trimStart()
                    l.contains("recordCatch(") && !t.startsWith("*") && !t.startsWith("//")
                }
            }.map { it.name }
        val optOuts = sources.flatMap { f ->
            f.readLines().withIndex()
                .filter { (_, l) -> l.contains(".tap(") && l.contains("respectCatchLimit = false") }
                .map { (i, l) -> "${f.name}:${i + 1} ${l.trim()}" }
        }
        assertTrue(
            "The limit cannot close if nothing counts, and it cannot bite if the taps opt out. " +
                "Files in app/src/main that call recordCatch: $counters. " +
                "Taps that pass respectCatchLimit = false: $optOuts",
            counters.isNotEmpty() && optOuts.isEmpty()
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
     * Ledger: S1. Expected today: RED, and for the right reason: on main there is no guard, so the
     * second start goes on to build a second projection and the refusal line never appears.
     *
     * The seam is one the code already has: the refused path writes "start: already capturing" to
     * filesDir/log.txt. No production edit is needed for this test, and none is made. If that
     * sentence is ever reworded, this test is the single place that changes with it.
     *
     * For whoever writes the guard: the refused path still has to satisfy Android's foreground
     * contract, and `stopSelf()` is the wrong way here, because it would stop the capture that is
     * already running. Call `startForeground` again on the refused path and return.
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
