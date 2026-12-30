package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.TreeSnapshot
import com.fishbot.record.AutoRecord
import com.fishbot.record.FlowEvent
import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowState
import com.fishbot.record.FlowStep
import com.fishbot.record.Match
import com.fishbot.record.PopupGate
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.safety.TapGate
import com.fishbot.record.Flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The accessibility tree is only used when it is fresh and it is the game's.
 *
 * Two routes read it: a step's label, and the popup gate. It is captured for whatever app is in
 * front, throttled to a second and a half, and nothing clears it when an app leaves - so another
 * app's words could aim a press at his account, and a chat notification's «إغلاق» could be tapped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TreeTrustTest {

    private companion object {
        const val GAME = "com.game.underwater"
    }

    private lateinit var context: Context
    private lateinit var screen: Bitmap

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        screen = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888)
        TapGate.runActive = true
        TapGate.monitorOnly = false
        PopupGate.reset()
        TreeSnapshot.clear()
        // A known game package: with none learned, every tree is "the game's" by definition.
        AutoRecord.setGamePackage(context, GAME)
    }

    private fun closeNode(width: Int = 200, left: Int = 700, top: Int = 300) = TreeSnapshot.Node(
        text = "لاحقا",
        bounds = "[$left,$top][${left + width},${top + 80}]",
        clickable = true,
        kind = "android.widget.TextView",
        left = left, top = top, width = width, height = 80
    )

    private fun runner(taps: MutableList<Pair<Float, Float>>) = FlowRunner(
        context = context,
        flow = Flow(emptyList()),
        state = FlowState(context),
        monitorOnly = false,
        accountConfirmed = true,
        onlyEventId = null,
        directEvent = FlowEvent(
            id = "row-x", name = "مسار", entry = "/tmp/t.png",
            steps = listOf(
                FlowStep(
                    id = "step-0", image = "/tmp/t.png", action = StepAction.TAP,
                    timeoutMs = 1000L, fallback = StepFallback.RETRY
                )
            )
        ),
        onDirectFinished = {},
        loadTemplate = { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888) },
        log = {},
        find = { _, _, _, _ -> null }
    )

    @Test
    fun aWidePopupIsMeasuredAgainstTheScreenNotTheHalfSizeFrame() {
        // 200px wide on a 1080px screen is under a quarter of the screen; against the 540px frame it
        // looked like 37% and the gate refused it, so a wide «لاحقا» was never dismissed.
        // The package the runner will accept: a loaded profile may name the game, so it is asked
        // for rather than assumed.
        val game = AutoRecord.gamePackage(context)
        TreeSnapshot.seedForTest(if (game.isEmpty()) GAME else game, listOf(closeNode()))
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(taps)
        // The capture is half the screen: the frame is 540 wide, the screen 1080.
        run.screenScale = 2f
        // Ahead of any press a previous test left in the gate: the gate refuses anything inside its
        // minimum gap, and the gap is measured on the same clock it is given.
        val now = android.os.SystemClock.elapsedRealtime() + 60_000L
        run.onFrame(screen, now, { x, y -> taps.add(x to y); true }, {})

        assertEquals("the popup was dismissed", 1, PopupGate.dismissals)
        assertTrue("and it was tapped", taps.isNotEmpty())
    }

    @Test
    fun aTreeFromAnotherAppIsNotUsed() {
        val game = AutoRecord.gamePackage(context)
        org.junit.Assume.assumeTrue("needs a known game package", game.isNotEmpty())
        TreeSnapshot.seedForTest("com.some.chat.app", listOf(closeNode()))
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(taps)
        run.onFrame(screen, android.os.SystemClock.elapsedRealtime() + 60_000L, { x, y -> taps.add(x to y); true }, {})

        assertEquals("nothing is pressed from another app's tree", 0, PopupGate.dismissals)
        assertTrue(taps.isEmpty())
    }

    @Test
    fun aStaleTreeIsNotUsed() {
        val game = AutoRecord.gamePackage(context)
        // Both clocks: the age is read off the monotonic one, so a seed that set only the wall clock
        // was a tree that never aged and this test could not fail.
        TreeSnapshot.seedForTest(
            if (game.isEmpty()) GAME else game,
            listOf(closeNode()),
            at = System.currentTimeMillis() - 5_000,
            atUp = android.os.SystemClock.elapsedRealtime() - 5_000
        )
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(taps)
        run.onFrame(screen, android.os.SystemClock.elapsedRealtime() + 60_000L, { x, y -> taps.add(x to y); true }, {})

        assertEquals("a five second old tree is not a picture of now", 0, PopupGate.dismissals)
        assertTrue(taps.isEmpty())
    }
}
