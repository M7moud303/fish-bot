package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.TreeSnapshot
import com.fishbot.record.AutoRecord
import com.fishbot.record.Flow
import com.fishbot.record.FlowEvent
import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowState
import com.fishbot.record.FlowStep
import com.fishbot.record.PopupGate
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.StopWhy
import com.fishbot.safety.TapGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A purchase sheet stops the run instead of being dismissed.
 *
 * The popup gate dismisses small close-and-skip buttons so a run is not killed by a «لاحقا». The one
 * sheet it must never touch is the one asking for money: its confirm is «تم», which the gate reads
 * as a dismiss word, so the tap that "closed" the popup would have bought the next entry with his
 * gems. What is pinned here is that such a screen presses nothing and stops with a reason he can act
 * on, rather than a run that waits for a step that will never come.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PurchaseSheetTest {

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
        TapGate.stopReason = ""
        PopupGate.reset()
        TreeSnapshot.clear()
        AutoRecord.setGamePackage(context, GAME)
    }

    private fun node(
        text: String,
        left: Int = 400,
        top: Int = 900,
        w: Int = 200,
        h: Int = 80
    ) = TreeSnapshot.Node(
        text = text,
        bounds = "[$left,$top][${left + w},${top + h}]",
        clickable = true,
        kind = "android.widget.TextView",
        left = left, top = top, width = w, height = h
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

    private fun seed(nodes: List<TreeSnapshot.Node>) {
        val game = AutoRecord.gamePackage(context)
        TreeSnapshot.seedForTest(if (game.isEmpty()) GAME else game, nodes)
    }

    @Test
    fun aPurchaseSheetStopsTheRunAndPressesNothing() {
        seed(listOf(node("شراء 5 دخولات بـ100 جوهرة", top = 700), node("تم", top = 1000)))
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(taps)
        run.screenScale = 2f
        run.onFrame(screen, android.os.SystemClock.elapsedRealtime() + 60_000L, { x, y ->
            taps.add(x to y); true
        }, {})

        assertTrue("nothing is pressed on a sheet that asks for money", taps.isEmpty())
        assertEquals("no dismissal was counted", 0, PopupGate.dismissals)
        assertEquals(
            "the run stops and says the bot will not pay",
            StopWhy.PURCHASE_OFFER.line(),
            TapGate.stopReason
        )
    }

    @Test
    fun anOrdinaryPopupIsStillDismissed() {
        // The guard has to leave the case it was built for alone: a plain «لاحقا» is still dismissed.
        seed(listOf(node("لاحقا", top = 1000)))
        val taps = ArrayList<Pair<Float, Float>>()
        val run = runner(taps)
        run.screenScale = 2f
        run.onFrame(screen, android.os.SystemClock.elapsedRealtime() + 60_000L, { x, y ->
            taps.add(x to y); true
        }, {})

        assertEquals("the popup was dismissed", 1, PopupGate.dismissals)
        assertTrue("and it was tapped", taps.isNotEmpty())
        assertTrue("the run did not stop for a purchase", TapGate.stopReason != StopWhy.PURCHASE_OFFER.line())
    }
}
