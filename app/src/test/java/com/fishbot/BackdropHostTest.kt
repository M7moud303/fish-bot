package com.fishbot

import android.graphics.Canvas
import android.graphics.Path
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.fishbot.ui.BackdropHost

/**
 * The two paths of the page backdrop, asserted rather than assumed.
 *
 * The live blur cannot be photographed by this harness - it draws through a software canvas, which
 * never executes a RenderNode effect - so the proof has to be the branch itself:
 *
 *  - on API 31 and up the host builds a real node, and it still draws its children on a software
 *    canvas, so a page can never come out blank;
 *  - below 31 there is no node at all, drawBlurred answers false, and every surface takes the
 *    software capture instead.
 *
 * Both are run here, on the two configurations, in the same class: a branch nobody exercises is a
 * branch nobody can trust.
 */
@RunWith(RobolectricTestRunner::class)
class BackdropHostTest {

    private fun host(): BackdropHost {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        return BackdropHost(app).apply {
            addView(TextView(app).apply { text = "حدث كامل" }, 100, 100)
        }
    }

    private fun lay(h: BackdropHost) {
        h.measure(
            View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
        )
        h.layout(0, 0, 600, 400)
    }

    @Test
    @Config(sdk = [31])
    fun onThirtyOneTheNodeExistsAndThePageStillDraws() {
        val h = host()
        lay(h)
        assertTrue("API 31 must build a real backdrop node", h.real)
        // A software canvas cannot execute the node, so the host must fall back to drawing its
        // children directly. That is the guard that keeps a page from rendering as an empty field.
        val canvas = Canvas(android.graphics.Bitmap.createBitmap(600, 400, android.graphics.Bitmap.Config.ARGB_8888))
        h.draw(canvas)
        assertFalse("a software canvas must not claim a live blur", h.blurredLastFrame)
        val path = Path().apply { addRect(0f, 0f, 100f, 100f, Path.Direction.CW) }
        assertFalse("with no recorded node, drawBlurred must answer false", h.drawBlurred(canvas, path))
    }

    @Test
    @Config(sdk = [30])
    fun onThirtyThereIsNoNodeAndTheCaptureIsThePath() {
        val h = host()
        lay(h)
        assertFalse("API 30 has no system blur, so there must be no node", h.real)
        val canvas = Canvas(android.graphics.Bitmap.createBitmap(600, 400, android.graphics.Bitmap.Config.ARGB_8888))
        h.draw(canvas)
        assertFalse(h.blurredLastFrame)
        val path = Path().apply { addRect(0f, 0f, 100f, 100f, Path.Direction.CW) }
        assertFalse("below 31 every surface must take the capture", h.drawBlurred(canvas, path))
    }
}
