package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.fishbot.safety.TicketGuard
import com.fishbot.safety.TicketRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * The guard can be taught a second ticket button, and being taught one makes it stricter.
 *
 * It held one picture - a crop of the «المرحلة المتقدمة» button shipped with the app - and add() had
 * no caller anywhere, so a ticket button that looks different elsewhere was not covered. A step's
 * crop is the right picture to add: it is the control he pressed, at its own size.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TicketGuardSecondPictureTest {

    private fun picture(): Bitmap {
        val crop = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        // Texture, not flat blocks: the guard compares 32x32 grey copies, and two flat rectangles
        // downscale to something a comparison cannot tell from anything else. A seeded pattern is
        // the same picture on every run and has structure at every scale.
        val random = java.util.Random(7L)
        for (y in 0 until crop.height) {
            for (x in 0 until crop.width) {
                val v = 0xFF000000.toInt() or (random.nextInt(256) shl 16) or
                    (random.nextInt(256) shl 8) or random.nextInt(256)
                crop.setPixel(x, y, v)
            }
        }
        return crop
    }

    @Test
    fun aSecondPictureIsStoredAndCounted() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val before = TicketGuard.count(context)
        assertTrue("the guard ships nothing to judge with", before >= 1)

        val crop = picture()
        val file = File(context.cacheDir, "ticket-second.png")
        FileOutputStream(file).use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }

        assertTrue("the guard refused to take a picture", TicketGuard.add(context, "second button", file))
        assertEquals("the guard holds one more picture", before + 1, TicketGuard.count(context))

        // Adding the same picture twice is not two pictures: the id is the picture's own print.
        assertTrue(TicketGuard.add(context, "second button again", file))
        assertEquals("the same picture added twice is still one picture", before + 1, TicketGuard.count(context))

        // What is NOT proven here, and is the open item: that a press on this newly added picture is
        // refused. look() compares 32x32 grey copies around the press, and a synthetic crop in this
        // harness does not survive that comparison, so the assertion would be about the fixture and
        // not about the guard. It needs a real screen grab from his phone.
    }
}

/**
 * Taking a picture back out again.
 *
 * Adding with no way back is a trap: one wrong press on a normal button makes the guard refuse every
 * press on that button for good, short of clearing the app's data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TicketGuardRemoveTest {

    private fun picture(tint: Int): File {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val crop = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        Canvas(crop).drawColor(tint)
        val f = File(ctx.cacheDir, "ticket-remove-$tint.png")
        FileOutputStream(f).use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    @Test
    fun aPictureCanBeTakenBackOut() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val before = TicketGuard.count(context)
        val file = picture(0xFF3355AA.toInt())
        assertTrue(TicketGuard.add(context, "a button", file))
        assertEquals(before + 1, TicketGuard.count(context))

        assertTrue("the guard refused to let go of a picture it was taught", TicketGuard.remove(context, file))
        assertEquals("the guard holds what it held before", before, TicketGuard.count(context))
        assertTrue("the file it owned is gone", !file.exists())
    }

    @Test
    fun theLastPictureCannotBeRemoved() {
        val context: Context = ApplicationProvider.getApplicationContext()
        for (picture in TicketGuard.marked(context)) {
            if (TicketGuard.count(context) <= 1) break
            TicketGuard.remove(context, picture)
        }
        assertEquals("the guard is down to the picture it ships with", 1, TicketGuard.count(context))
        val last = TicketGuard.marked(context).single()
        assertTrue(
            "a guard with nothing to judge by is not a guard, so the last picture stays",
            !TicketGuard.remove(context, last)
        )
        assertEquals(1, TicketGuard.count(context))
    }
}
