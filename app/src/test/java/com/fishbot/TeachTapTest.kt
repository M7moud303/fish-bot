package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.fishbot.record.EventRecorder
import org.junit.Assert.assertFalse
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

    @Test
    fun aTapInScreenPixelsOnAScaledFrameGivesARealAnchor() {
        val recorder = EventRecorder
        recorder.start()
        val t0 = System.currentTimeMillis()
        for (i in 1..5) {
            recorder.onFrame(frame(i), t0 + i * 40L, 3f)
        }
        // Screen pixels, as the accessibility service reports them: 3x the frame.
        recorder.onTap(900f, 600f)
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
}
