package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.ForegroundApp
import com.fishbot.capture.TreeSnapshot
import com.fishbot.record.AutoRecord
import com.fishbot.record.Flow
import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowState
import com.fishbot.record.PopupGate
import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A popup on the screen while the run is discovering is closed, not waited out.
 *
 * The dismissal used to run after the phase dispatch, so DISCOVER returned before it: a daily-reward or
 * welcome-back popup - which arrives exactly when the game opens - meant no entry matched and the run
 * re-scanned every fifteen seconds until its ceiling while the status said nothing was on screen. The
 * first test is the one that would have caught that; the second pins the safety property that must never
 * quietly break, which is that a tree belonging to another app is never touched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiscoverPopupTest {

    private companion object {
        const val GAME = "com.game.underwater"
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap
    private var taps = 0

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        TapGate.stopReason = ""
        TapGate.lastTapRefusal = ""
        AutoRecord.setGamePackage(context, GAME)
        ForegroundApp.set(AutoRecord.gamePackage(context).ifEmpty { GAME })
        PopupGate.reset()
        TreeSnapshot.clear()
        taps = 0
    }

    private fun node(text: String) = TreeSnapshot.Node(
        text = text,
        bounds = "[900,120][960,180]",
        clickable = true,
        kind = "android.widget.ImageButton",
        left = 900, top = 120, width = 60, height = 60
    )

    /** A run with nothing to play: it discovers, finds no event, and would rescan for ever. */
    private fun runner() = FlowRunner(
        context = context,
        flow = Flow(emptyList()),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        find = { _, _, _, _ -> null }
    )

    private fun tapCounter(): (Float, Float) -> Boolean = { _, _ ->
        taps++
        true
    }

    @Test
    fun aPopupDuringDiscoveryIsClosed() {
        // The tree is the game's own, with one small close button on it, and the run has nothing to
        // play - which is exactly the state a launch popup puts it in.
        TreeSnapshot.seedForTest(GAME, listOf(node("إغلاق")))
        val run = runner()
        run.onFrame(screen, 1_000L, tapCounter(), {}, frameAtMs = 1_000L)

        assertEquals("the close button was pressed", 1, taps)
        assertTrue(
            "and the run said what it closed",
            run.status.contains("قفلت نافذة")
        )
    }

    @Test
    fun aTreeFromAnotherAppIsNeverTouched() {
        // The same close button, on a tree that belongs to something else: treeUsable refuses it, and a
        // press must not leave. This is the safety property, not a convenience.
        TreeSnapshot.seedForTest("com.other.app", listOf(node("إغلاق")))
        val run = runner()
        run.onFrame(screen, 1_000L, tapCounter(), {}, frameAtMs = 1_000L)

        assertEquals("nothing was pressed on another app's screen", 0, taps)
    }
}
