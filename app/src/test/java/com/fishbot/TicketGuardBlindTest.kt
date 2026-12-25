package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.fishbot.safety.TicketGuard
import com.fishbot.safety.TicketRule
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The gold guard fails closed, and these are the places it did not.
 *
 * A throw from the matcher was caught and read as "no match", and a picture that failed to decode
 * was skipped while the short list stayed cached - so a fault in the guard's own eyes became a press
 * on the ticket button being allowed, with nothing written down. The class doc says the guard fails
 * closed; the code did not.
 *
 * Two of these tests are red before the fix, because they press through `check` the way a tap does:
 * a screen that cannot be read, and a picture that cannot be decoded. The third makes the matcher
 * itself fault, and it needs the matcher parameter the fix adds - so it is the test for the second
 * half of the fix rather than a red-before test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TicketGuardBlindTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // Seeding copies assets/ticketguard into the app's own folder, so the guard holds a picture.
        assertTrue("the guard ships no picture to judge with", TicketGuard.count(context) >= 1)
    }

    private fun screen(): Bitmap = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)

    /**
     * The matcher faults: the picture under the press could not be judged, so the press is refused
     * rather than allowed. Before the fix this returned NOT_BUTTON, which decide() turns into ALLOW.
     */
    @Test
    fun aMatcherThatFaultsRefusesThePress() {
        val look = TicketGuard.look(context, screen(), 100f, 200f, 1f) { _, _, _ ->
            throw IllegalStateException("the matcher faulted")
        }
        assertEquals(
            "a picture the guard could not judge must refuse the press, not allow it",
            TicketRule.Look.NOT_SEEN,
            look
        )
    }

    /**
     * The screen cannot be read at all. A recycled capture still reports its size, so before the fix
     * this walked into the matcher, got a throw or a null, and allowed the press.
     */
    @Test
    fun aScreenThatCannotBeReadRefusesThePress() {
        val dead = screen()
        dead.recycle()
        val verdict = TicketGuard.check(context, dead, 100f, 200f, 1f)
        assertTrue("a screen the guard cannot read must refuse the press", verdict.refused)
    }

    /**
     * One of the guard's pictures is on disk and cannot be decoded. Before the fix it was skipped,
     * the short list was cached, and every press the guard could not judge was allowed.
     */
    @Test
    fun aPictureThatCannotBeDecodedRefusesThePress() {
        val broken = File(TicketGuard.imagesDir(context), "cannot-decode.png")
        broken.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0))
        val json = TicketGuard.file(context)
        val o = JSONObject(json.readText())
        o.getJSONArray("pictures").put(broken.absolutePath)
        json.writeText(o.toString())

        val verdict = TicketGuard.check(context, screen(), 100f, 200f, 1f)
        assertTrue(
            "a picture that cannot be decoded must refuse the press, not be skipped",
            verdict.refused
        )
    }
}
