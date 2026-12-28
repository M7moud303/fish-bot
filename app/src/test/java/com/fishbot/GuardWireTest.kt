package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.FishAccessibilityService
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
 * The whole guard wire, from the picture to the finger.
 *
 * Three tests each proved one joint and none of them proved the chain: TicketRuleTest decides, GuardClearanceTest
 * says how long and how far a clearance is good for, and TapWiringTest calls the real tap with a clearance the
 * test wrote itself. The joint between them was unproven - that TicketGuard.check, given a real frame and a marked
 * picture, is what writes the clearance the tap then demands. If that one line stopped calling guardCleared, every
 * one of those tests would still pass and the app would refuse every press on his phone.
 *
 * So this test never writes a clearance by hand: the clearance comes from the guard, and the tap is the real
 * service tap. Nothing here is a mock and nothing here asserts that something was called - it asserts what the
 * production predicate answers and what the real tap does with it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class GuardWireTest {

    private lateinit var context: Context
    private lateinit var service: FishAccessibilityService
    private lateinit var marked: Bitmap

    /** The dispatch counter is process-wide: every assertion below is a delta from here. */
    private var dispatchedBefore = 0

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        service = Robolectric.buildService(FishAccessibilityService::class.java).create().get()
        TapGate.monitorOnly = false
        TapGate.runActive = true
        TapGate.clearGuardForTest()
        TapGate.lastDispatchAt = 0L
        TapGate.lastTapRefusal = ""
        dispatchedBefore = TapGate.dispatched
        marked = markedPicture()
        val file = File(context.cacheDir, "guard-wire.png")
        FileOutputStream(file).use { marked.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("the guard refused to take the picture this test is about", TicketGuard.add(context, "wire", file))
    }

    @After
    fun tearDown() {
        TapGate.clearGuardForTest()
        TapGate.close("test done")
    }

    /**
     * A picture with structure at every scale: the guard compares 32x32 grey copies, and a flat block downscales
     * to something a comparison cannot tell from anything else.
     */
    private fun markedPicture(): Bitmap {
        val crop = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        val random = java.util.Random(11L)
        for (y in 0 until crop.height) {
            for (x in 0 until crop.width) {
                val v = 0xFF000000.toInt() or (random.nextInt(256) shl 16) or
                    (random.nextInt(256) shl 8) or random.nextInt(256)
                crop.setPixel(x, y, v)
            }
        }
        return crop
    }

    /**
     * A screen with the marked picture pasted at [atX], [atY], or nowhere when either is negative.
     *
     * The background is textured rather than one flat colour: the guard reads the frame it is handed, and a flat
     * frame is a screen it cannot read - which is a refusal of its own and would make the allowed case prove
     * nothing.
     */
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
    fun aPressTheGuardAllowsIsAPressTheTapAccepts() {
        // The picture is not under this press, so the guard allows it - and the clearance the tap demands has to be
        // the one the guard itself wrote. This is the joint that had no test.
        val frame = screen()
        val verdict = TicketGuard.check(context, frame, 400f, 900f, 1f)
        assertFalse("the guard refused a press that is not on the marked picture: ${verdict.reason}", verdict.refused)

        assertTrue(
            "the guard allowed the press but the tap still has no clearance - the wire is broken between them",
            TapGate.guardCovers(400f, 900f)
        )
        service.tap(400f, 900f)
        assertFalse(
            "a press the guard allowed was refused as a ticket press at the tap",
            TapGate.refusedForTicket()
        )
        assertEquals("and with the autopilot off nothing may be dispatched", dispatchedBefore, TapGate.dispatched)
    }

    @Test
    fun aPressOnTheMarkedPictureNeverReachesTheTap() {
        // The marked picture is under the press, so the guard refuses and writes no clearance.
        val frame = screen(atX = 340, atY = 870)
        val verdict = TicketGuard.check(context, frame, 400f, 900f, 1f)
        assertTrue("the guard did not see its own picture under the press", verdict.refused)

        assertFalse("a refused press left a clearance behind it", TapGate.guardCovers(400f, 900f))
        assertFalse("the tap left anyway", service.tap(400f, 900f))
        assertEquals("a refused press dispatched a gesture", dispatchedBefore, TapGate.dispatched)
        assertEquals("and it must be recorded as the guard's refusal", "ticket", TapGate.lastTapRefusal)
    }
}
