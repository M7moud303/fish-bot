package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.fishbot.record.EventRecorder
import com.fishbot.record.TapSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * One step taught the way the phone teaches it: frames arrive at the capture scale and the tap
 * arrives in screen pixels.
 *
 * This is the path that was broken. cropBox takes frame pixels, and the picture and the mask used to
 * be asked for with the raw screen coordinate, so on a 3x screen a tap at x=900 landed past the end
 * of a 360-wide frame, clamped to a one-pixel crop and came back null - zero anchor, no mask, every
 * taught step fragile. The test asserts on what stop() actually returns: a stable anchor, a mask that
 * is there, and a step that is not marked fragile.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TeachTapTest {

    /** A frame the size the recorder keeps: the screen divided by the capture scale. */
    private fun frame(step: Int): Bitmap {
        val bmp = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(24, 26, 31))
        // A fixed button where the finger lands, and a counter beside it that moves every frame -
        // so there is a still part to find and a moving part to leave out of the mask.
        val paint = Paint().apply { color = Color.rgb(230, 197, 107) }
        canvas.drawRect(280f, 170f, 330f, 220f, paint)
        paint.color = Color.rgb(200, 60, 60)
        canvas.drawRect(240f, 170f, 260f, 200f, paint)
        paint.color = Color.rgb(255, 255, 255)
        canvas.drawRect(240f, 170f, 240f + (step * 3), 200f, paint)
        return bmp
    }

    /** One colour per frame, far enough apart to survive the ring's RGB_565 copy. */
    private val COLORS = listOf(
        Color.rgb(0, 0, 0),
        Color.rgb(220, 40, 40),
        Color.rgb(40, 200, 90),
        Color.rgb(60, 90, 230),
        Color.rgb(230, 200, 60)
    )

    /** A frame that says which frame it is: a square of its own colour where he presses. */
    private fun markedFrame(index: Int, points: List<Pair<Float, Float>>): Bitmap {
        val bmp = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(24, 26, 31))
        val paint = Paint().apply { color = COLORS[index] }
        for ((x, y) in points) canvas.drawRect(x - 12f, y - 12f, x + 12f, y + 12f, paint)
        return bmp
    }

    private fun looksLike(pixel: Int, want: Int): Boolean =
        Math.abs(Color.red(pixel) - Color.red(want)) <= 10 &&
            Math.abs(Color.green(pixel) - Color.green(want)) <= 10 &&
            Math.abs(Color.blue(pixel) - Color.blue(want)) <= 10

    @Test
    fun everyStepCarriesTheScreenHePressedOnNotTheLastOne() {
        // Three presses seconds apart, each on a screen of its own. Every frame is stamped with the
        // same clock the press uses and pushed just before its press, so the frame a step must
        // carry is the last one AT OR BEFORE the press - never the one pushed after it.
        val recorder = EventRecorder
        recorder.start()
        val screenPoints = listOf(450f to 600f, 750f to 600f, 900f to 600f)
        val framePoints = screenPoints.map { (x, y) -> (x / 3f) to (y / 3f) }
        for (i in 1..3) {
            recorder.onFrame(markedFrame(i, framePoints), System.currentTimeMillis(), 3f)
            Thread.sleep(4)
            recorder.onTap(screenPoints[i - 1].first, screenPoints[i - 1].second, TapSource.CLICK)
            Thread.sleep(4)
        }
        // A frame from after the last press: no step may take its picture from this one.
        recorder.onFrame(markedFrame(4, framePoints), System.currentTimeMillis(), 3f)
        val steps = recorder.stop()

        assertTrue("three presses, three steps (got ${steps.size})", steps.size >= 3)
        val centres = ArrayList<Int>()
        for (i in 0 until 3) {
            val crop = steps[i].crop
            assertNotNull("step ${i + 1} has no picture", crop)
            val centre = crop!!.getPixel(crop.width / 2, crop.height / 2)
            centres.add(centre)
            assertTrue(
                "step ${i + 1} carries the screen it was pressed on, not another one " +
                    "(got ${Integer.toHexString(centre)}, wanted ${Integer.toHexString(COLORS[i + 1])})",
                looksLike(centre, COLORS[i + 1])
            )
        }
        assertEquals("the three pictures are three different screens", 3, centres.toSet().size)
    }

    @Test
    fun aTeachThatRanPastTheLimitIsStillSavedWhenHeStops() {
        // The session stopped taking frames and presses at the limit, and it also cleared `active`,
        // so his stop was a no-op: stopAndSaveChecked returns when nothing is active, so the teach
        // was thrown away - no steps, no draft, and the markers left on screen.
        val recorder = EventRecorder
        recorder.start()
        val points = listOf(450f to 600f)
        val framePoints = points.map { (x, y) -> (x / 3f) to (y / 3f) }
        recorder.onFrame(markedFrame(1, framePoints), System.currentTimeMillis(), 3f)
        Thread.sleep(4)
        recorder.onTap(points[0].first, points[0].second, TapSource.CLICK)

        val startedAt = EventRecorder::class.java.getDeclaredField("startedAt").apply { isAccessible = true }
        // The same clock the recorder stamps and compares on: a duration, not a date.
        startedAt.setLong(recorder, android.os.SystemClock.elapsedRealtime() - EventRecorder.MAX_MS - 1_000)

        recorder.onFrame(markedFrame(2, framePoints), System.currentTimeMillis(), 3f)
        assertTrue("the session is still stoppable", recorder.active)
        val steps = recorder.stop()

        assertTrue("his stop still saves the teach", steps.isNotEmpty())
        assertTrue("and it says why it ended", recorder.autoStopped)
        assertFalse("stopped now", recorder.active)
    }

    @Test
    fun aPressWithNoNewFrameSinceTheLastOneHasNoPicture() {
        // Frames arrive when the screen changes. Two presses with nothing in between share one
        // frame, and that frame may already carry the first press's effect: the second step keeps
        // the press and no picture, which is honest, instead of borrowing the previous screen.
        val recorder = EventRecorder
        recorder.start()
        val points = listOf(450f to 600f, 750f to 600f)
        val framePoints = points.map { (x, y) -> (x / 3f) to (y / 3f) }
        recorder.onFrame(markedFrame(1, framePoints), System.currentTimeMillis(), 3f)
        Thread.sleep(4)
        recorder.onTap(points[0].first, points[0].second, TapSource.CLICK)
        Thread.sleep(4)
        recorder.onTap(points[1].first, points[1].second, TapSource.CLICK)
        val steps = recorder.stop()

        assertTrue("two presses, two steps", steps.size >= 2)
        assertNotNull("the first press has the screen it was made on", steps[0].crop)
        assertNull("the second borrows no picture", steps[1].crop)
    }

    @Test
    fun aTapInScreenPixelsOnAScaledFrameGivesARealAnchor() {
        val recorder = EventRecorder
        recorder.start()
        // Stamped with the same clock the press uses, and pushed before it: a frame stamped into
        // the future is not a frame he has seen, and the picture is cut from what he is looking at.
        for (i in 1..5) {
            recorder.onFrame(frame(i), System.currentTimeMillis(), 3f)
            Thread.sleep(4)
        }
        // Screen pixels, as the accessibility service reports them: 3x the frame.
        recorder.onTap(900f, 600f, TapSource.CLICK)
        val steps = recorder.stop()

        assertTrue("no step came back", steps.isNotEmpty())
        val step = steps.first()
        println(
            "TEACH steps=${steps.size} stable=${step.stable} fragile=${step.fragile} " +
                "mask=${step.mask != null} crop=${step.crop?.width}x${step.crop?.height} " +
                "proof=${step.proofScore} note=${step.anchorNote}"
        )
        assertNotNull("the step has no picture at all", step.crop)
        assertNotNull("the step has no mask: the picture and the mask disagree", step.mask)
        assertTrue("the anchor is empty (stable=${step.stable})", step.stable > 0f)
        assertFalse("the step is marked fragile: ${step.anchorNote}", step.fragile)
        step.crop?.recycle()
        step.mask?.recycle()
    }

    @Test
    fun aDoublePressOnOneButtonIsTwoSteps() {
        // Two real presses of the same button, 200ms apart, both seen by the same signal. Merged, this taught one step
        // with presses=2, and the run then pressed once where the game needs two: it did not advance, the next step
        // failed, and the row was benched with the fault in the teaching.
        val recorder = EventRecorder
        recorder.start()
        val x = 450f
        val y = 600f
        recorder.onFrame(markedFrame(1, listOf((x / 3f) to (y / 3f))), System.currentTimeMillis(), 3f)
        Thread.sleep(4)
        recorder.onTap(x, y, TapSource.DIFF)
        Thread.sleep(200)
        recorder.onTap(x, y, TapSource.DIFF)
        val steps = recorder.stop()

        assertEquals("two presses on one button are two steps", 2, steps.size)
    }

    @Test
    fun onePressSeenByBothSignalsIsOneStep() {
        // The case the merge exists for: the clicked node and the screen diff, 200ms apart, on the same button.
        val recorder = EventRecorder
        recorder.start()
        val x = 450f
        val y = 600f
        recorder.onFrame(markedFrame(1, listOf((x / 3f) to (y / 3f))), System.currentTimeMillis(), 3f)
        Thread.sleep(4)
        recorder.onTap(x, y, TapSource.CLICK)
        Thread.sleep(200)
        recorder.onTap(x, y, TapSource.DIFF)
        val steps = recorder.stop()

        assertEquals("one press reported by two signals is one step", 1, steps.size)
    }

    @Test
    fun aFastDoubleTapIsTwoSteps() {
        // 150ms apart, the reports arrive CLICK, DIFF, CLICK, DIFF inside one window: each press absorbs exactly one
        // report from the other signal, and the second press is a step of its own however close it comes.
        val recorder = EventRecorder
        recorder.start()
        val x = 450f
        val y = 600f
        recorder.onFrame(markedFrame(1, listOf((x / 3f) to (y / 3f))), System.currentTimeMillis(), 3f)
        Thread.sleep(4)
        recorder.onTap(x, y, TapSource.CLICK)
        Thread.sleep(150)
        recorder.onTap(x, y, TapSource.DIFF)
        Thread.sleep(150)
        recorder.onTap(x, y, TapSource.CLICK)
        Thread.sleep(150)
        recorder.onTap(x, y, TapSource.DIFF)
        val steps = recorder.stop()
        val taps = EventRecorder.tapsSnapshot()

        assertEquals("a fast double tap is two steps", 2, steps.size)
        assertEquals("two presses were recorded", 2, taps.size)
        assertEquals("each absorbed exactly one report", listOf(2, 2), taps.map { it.presses })
    }

    @Test
    fun anIdentityTeachAfterALongTeachStillRecordsThePress() {
        // The ordinary case: a teach that ran past the six-minute ceiling, then the account taught from the screen.
        // startIdentity cleared the taps and the ring and left autoStopped set, and onTap answers that flag on its
        // first line - so the press on the account name was never recorded, finishIdentity found nothing, and the
        // page went on asking for the identity.
        val recorder = EventRecorder
        recorder.start()
        recorder.onTap(450f, 600f, TapSource.CLICK)
        val startedAt = EventRecorder::class.java.getDeclaredField("startedAt").apply { isAccessible = true }
        startedAt.setLong(recorder, android.os.SystemClock.elapsedRealtime() - EventRecorder.MAX_MS - 1_000)
        recorder.onFrame(markedFrame(1, listOf(150f to 200f)), System.currentTimeMillis(), 3f)
        recorder.stop()
        assertTrue("the ceiling did not fire", recorder.autoStopped)

        recorder.startIdentity("acc1")
        recorder.onTap(450f, 600f, TapSource.CLICK)

        // The press is in the list the identity session reads. With the ceiling's flag inherited it was not there at
        // all, and finishIdentity found nothing and answered false.
        assertEquals("the press on the account name was not recorded", 1, EventRecorder.tapsSnapshot().size)
        assertFalse("the identity session inherited the ceiling", recorder.autoStopped)
        // Drain what this test put in the recorder, so the next one starts from nothing.
        EventRecorder.finishIdentity(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }
}
