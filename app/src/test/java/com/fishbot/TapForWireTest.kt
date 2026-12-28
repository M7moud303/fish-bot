package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.CaptureService
import com.fishbot.record.Flow
import com.fishbot.record.FlowRunner
import com.fishbot.record.FlowState
import com.fishbot.safety.TapGate
import com.fishbot.safety.TicketGuard
import org.junit.After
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
import java.io.FileOutputStream

/**
 * The tap a run actually makes, through the lambda the capture service builds.
 *
 * GuardWireTest proves the guard's verdict is what the tap requires. This proves the last joint above it: that
 * CaptureService.tapFor asks the guard at all, with the press the runner aimed, and that the guard's verdict is
 * what decides. A run's presses all go through this one lambda, so a line missing here would leave every press
 * unguarded while every other test stayed green.
 *
 * What this deliberately does not claim: that a press leaves the app. `FishAccessibilityService.tap` refuses
 * every press while the autopilot is off, and its instance is only set in onServiceConnected, which Robolectric
 * does not run - so in a test the lambda's true is unreachable for two reasons that are not this wire. The
 * assertions here are about the guard's half, which is the half that can be wrong without anything noticing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TapForWireTest {

    private lateinit var context: Context
    private lateinit var capture: CaptureService
    private lateinit var runner: FlowRunner
    private lateinit var marked: Bitmap

    private var dispatchedBefore = 0

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        capture = Robolectric.buildService(CaptureService::class.java).create().get()
        runner = FlowRunner(
            context = context,
            flow = Flow(emptyList()),
            state = FlowState(context),
            monitorOnly = false,
            accountConfirmed = true,
            onlyEventId = null,
            directEvent = null,
            onDirectFinished = {},
            loadTemplate = { null },
            log = {},
            find = { _, _, _, _ -> null }
        )
        runner.screenScale = 1f
        TapGate.monitorOnly = false
        TapGate.runActive = true
        TapGate.clearGuardForTest()
        TapGate.lastTapRefusal = ""
        dispatchedBefore = TapGate.dispatched
        marked = markedPicture()
        val file = File(context.cacheDir, "tapfor-wire.png")
        FileOutputStream(file).use { marked.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("the guard refused to take the picture this test is about", TicketGuard.add(context, "wire", file))
    }

    @After
    fun tearDown() {
        TapGate.clearGuardForTest()
        TapGate.close("test done")
    }

    private fun markedPicture(): Bitmap {
        val crop = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        val random = java.util.Random(13L)
        for (y in 0 until crop.height) {
            for (x in 0 until crop.width) {
                val v = 0xFF000000.toInt() or (random.nextInt(256) shl 16) or
                    (random.nextInt(256) shl 8) or random.nextInt(256)
                crop.setPixel(x, y, v)
            }
        }
        return crop
    }

    /** A textured frame, with the marked picture pasted under the press when [atX] and [atY] are given. */
    private fun screen(atX: Int = -1, atY: Int = -1): Bitmap {
        val bmp = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888)
        val row = IntArray(540)
        for (y in 0 until 1200) {
            java.util.Arrays.fill(row, if ((y / 7) % 2 == 0) 0xFF22303C.toInt() else 0xFF6E7C88.toInt())
            bmp.setPixels(row, 0, 540, 0, y, 540, 1)
        }
        if (atX >= 0 && atY >= 0) {
            for (y in 0 until marked.height) {
                for (x in 0 until marked.width) {
                    val px = atX + x
                    val py = atY + y
                    if (px < bmp.width && py < bmp.height) bmp.setPixel(px, py, marked.getPixel(x, y))
                }
            }
        }
        return bmp
    }

    @Test
    fun theRunTapAsksTheGuardAndAPressOnTheMarkedPictureIsRefused() {
        val frame = screen(atX = 340, atY = 870)
        val tap = capture.tapFor(runner, frame)

        assertFalse("a press on the marked picture left the app", tap(400f, 900f))
        assertTrue("the press was not refused as the guard's", TapGate.refusedForTicket())
        assertEquals("the guard's refusal must be the one recorded", "ticket", TapGate.lastTapRefusal)
        assertEquals("a refused press dispatched a gesture", dispatchedBefore, TapGate.dispatched)
        assertFalse("a refused press left a clearance behind it", TapGate.guardCovers(400f, 900f))
    }

    @Test
    fun theRunTapClearsAPressTheGuardAllows() {
        val frame = screen()
        val tap = capture.tapFor(runner, frame)

        tap(400f, 900f)

        assertTrue(
            "the guard allowed the press and the tap has no clearance - tapFor is not asking the guard",
            TapGate.guardCovers(400f, 900f)
        )
        assertFalse(
            "a press the guard allowed was blamed on the guard",
            TapGate.refusedForTicket()
        )
        assertEquals("nothing may be dispatched while the autopilot is off", dispatchedBefore, TapGate.dispatched)
    }
}
