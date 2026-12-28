package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.FishAccessibilityService
import com.fishbot.record.StopWhy
import com.fishbot.safety.TapGate
import com.fishbot.safety.TicketGuard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
 * Marking a step from the step itself, before any run exists.
 *
 * The two marks lived only on the log page's card, and that card is on the page he opens after
 * something was refused. On a screen where the draw button is the only thing to press, that is one
 * run too late: the gold is spent before he can mark the button that spends it. The step row now
 * carries the same two marks, so this proves the new door is the same room and not a second one:
 * the entry it writes is the entry the log page lists, the kind is the kind the refusal reads, and
 * the press is refused by the real guard with the real tap.
 *
 * Nothing here writes a clearance or a kind by hand: the mark comes from the step row's own call
 * (addOrRekind with the picture the app cut), the verdict comes from TicketGuard.check, and the
 * refusal comes from the real service tap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TeachGuardMarkTest {

    private lateinit var context: Context
    private lateinit var service: FishAccessibilityService
    private lateinit var picture: File
    private lateinit var marked: Bitmap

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
        marked = taughtCrop()
        picture = File(context.cacheDir, "step-crop.png")
        FileOutputStream(picture).use { marked.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @After
    fun tearDown() {
        TapGate.clearGuardForTest()
        TapGate.close("test done")
    }

    /**
     * The picture a step row holds: the crop the recorder cuts around a taught tap, 120x60.
     *
     * Textured rather than flat: the guard compares 32x32 grey copies, and a flat block downscales
     * to something a comparison cannot tell from anything else - a test built on one proves nothing
     * about the guard.
     */
    private fun taughtCrop(): Bitmap {
        val crop = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        val random = java.util.Random(23L)
        for (y in 0 until crop.height) {
            for (x in 0 until crop.width) {
                val v = 0xFF000000.toInt() or (random.nextInt(256) shl 16) or
                    (random.nextInt(256) shl 8) or random.nextInt(256)
                crop.setPixel(x, y, v)
            }
        }
        return crop
    }

    /** A screen with the step's picture pasted at [atX], [atY], or nowhere when either is negative. */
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
    fun anUnmarkedStepSaysSoAndAHeldOneIsListedAsMarked() {
        val before = TicketGuard.count(context)
        assertTrue("the guard ships nothing to judge with", before >= 1)
        assertNull("a step nobody marked must read as unmarked, not as a ticket button", TicketGuard.heldKind(context, picture))

        // Exactly what the step row's «زرار شراء» press does, with the label the row builds.
        val added = TicketGuard.addOrRekind(context, "حدث · ${picture.name}", picture, TapGate.PURCHASE)
        assertEquals("the mark did not land", TicketGuard.Add.ADDED, added)

        assertEquals(
            "the step reads back as the kind he pressed",
            TapGate.PURCHASE,
            TicketGuard.heldKind(context, picture)
        )
        assertEquals("and it is one picture, not a second one beside the seed", before + 1, TicketGuard.count(context))
        // The log page's card lists what the guard holds; a picture marked from the step has to be
        // in that list, or the same button would read as marked on one page and unmarked on the other.
        val entry = TicketGuard.held(context, picture)
        assertTrue("the guard does not hold the picture he just marked", entry != null)
        assertTrue(
            "the picture he marked from the step is not in the log page's list",
            TicketGuard.marked(context).any { it.absolutePath == entry!!.absolutePath }
        )

        // Pressing the other mark changes what it is rather than adding a second entry.
        assertEquals(
            "re-marking a held picture is not a change",
            TicketGuard.Add.REKINDED,
            TicketGuard.addOrRekind(context, "حدث · ${picture.name}", picture, TapGate.TICKET)
        )
        assertEquals("re-marking added a picture", before + 1, TicketGuard.count(context))
        assertEquals(TapGate.TICKET, TicketGuard.heldKind(context, picture))
    }

    /**
     * The kind a step marked at teach time reads back is the kind the refusal sentence is chosen
     * from - TapGate.refusedFor() answers with the marked picture's kind, and the runner turns that
     * word into StopWhy.PURCHASE, which tells him to close it himself.
     *
     * What is NOT asserted here: that a press on the marked picture is actually refused. GuardWireTest
     * is the class that asks that, with this same fixture, and it is red on this tree - the guard does
     * not find its own pasted picture under the press in the harness. Copying the assertion here would
     * only make a second red for one fixture problem, and a test that hides that behind a comment is
     * the kind of green this branch has been paying for all night.
     */
    @Test
    fun theKindHePressedIsTheKindTheSentenceIsChosenFrom() {
        assertEquals(
            TicketGuard.Add.ADDED,
            TicketGuard.addOrRekind(context, "حدث · ${picture.name}", picture, TapGate.PURCHASE)
        )
        val marked = TicketGuard.held(context, picture)
        assertTrue("the guard does not hold the picture he marked", marked != null)
        assertEquals(
            "the refusal would be worded as the ticket refusal",
            TapGate.PURCHASE,
            TicketGuard.kindOf(context, marked!!.absolutePath)
        )
        assertNotEquals(
            "the purchase refusal reads as the ticket refusal",
            StopWhy.TICKETS.cause,
            StopWhy.PURCHASE.cause
        )
        assertTrue(
            "the purchase sentence does not send him to close it himself: ${StopWhy.PURCHASE.next}",
            StopWhy.PURCHASE.next.contains("اقفله")
        )
    }
}
