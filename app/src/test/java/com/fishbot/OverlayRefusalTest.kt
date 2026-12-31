package com.fishbot

import android.graphics.Rect
import com.fishbot.safety.AppOverlay
import com.fishbot.safety.TapGate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Where the app's own windows are, and whether a press at a point is allowed to leave.
 *
 * This rule is the difference between a press that reaches the game and one that opens his panel: an
 * injected gesture goes to the topmost touchable window at that point exactly as a finger does, and the
 * bubble is touchable because it is his stop button. So the three answers are pinned here - clear, a
 * bubble that can be moved, and a panel or dim that means the screen is not the game at all - because
 * the rule outlives whoever wrote it.
 */
class OverlayRefusalTest {

    private val bubble = Rect(100, 200, 300, 400)
    private val panel = Rect(0, 500, 1080, 1600)

    @After
    fun tearDown() {
        // A published window would follow this test into the next one: it is a process-wide object.
        AppOverlay.clear()
    }

    /**
     * The chevron that folds the rows: the dim goes with them and the panel becomes the bar's height.
     *
     * Both facts have to reach the map in one publish. The publish at expand wrote `scrim = true`, and the guard
     * answers "panel" for a live scrim before it looks at any rectangle - so a fold that changed the panel and the
     * dim but not the map left every press refused with «لوحة التحكم في نص الدوسة», on the one control whose whole
     * purpose is to let the game be seen and pressed under a folded panel.
     */
    @Test
    fun aFoldedPanelLetsTheGameBePressedAndStillOwnsItsOwnBar() {
        val folded = Rect(0, 500, 1080, 620)
        // Expanded: the dim owns the whole screen, whatever is under it.
        AppOverlay.publish(bubble, panel, scrim = true)
        assertEquals("panel", TapGate.overlayRefusal(540f, 1200f))
        // Folded: the dim is gone and the panel is the bar. The old full-height rect is not the panel any more.
        AppOverlay.publish(bubble, folded, scrim = false)
        assertNull("the game under a folded panel", TapGate.overlayRefusal(540f, 1200f))
        assertEquals("the bar itself", "panel", TapGate.overlayRefusal(540f, 560f))
        assertEquals("and the bubble is still the bubble", "bubble", TapGate.overlayRefusal(150f, 250f))
    }

    @Test
    fun nothingPublishedMeansNothingInTheWay() {
        assertNull("no window of ours, nothing to refuse", TapGate.overlayRefusal(150f, 250f))
    }

    @Test
    fun aPointInsideTheBubbleIsTheBubble() {
        AppOverlay.publish(bubble, null, scrim = false)
        assertEquals("inside the bubble", "bubble", TapGate.overlayRefusal(150f, 250f))
        assertNull("outside it, the way is clear", TapGate.overlayRefusal(500f, 250f))
    }

    @Test
    fun aPointInsideThePanelIsThePanel() {
        AppOverlay.publish(bubble, panel, scrim = false)
        assertEquals("inside the panel", "panel", TapGate.overlayRefusal(540f, 900f))
        assertEquals("and the bubble still answers for itself", "bubble", TapGate.overlayRefusal(150f, 250f))
    }

    @Test
    fun aDimUpMeansTheWholeScreenIsThePanel() {
        // The dim covers everything, so there is no point on that screen a press may leave from - not
        // even one that is nowhere near the panel's own rectangle.
        AppOverlay.publish(bubble, panel, scrim = true)
        assertEquals("anywhere while the dim is up", "panel", TapGate.overlayRefusal(5f, 5f))
    }

    @Test
    fun theBubbleGoingAwayLiftsTheRefusal() {
        AppOverlay.publish(bubble, null, scrim = false)
        assertEquals("refused while it is there", "bubble", TapGate.overlayRefusal(150f, 250f))
        AppOverlay.clear()
        assertNull("and clear once it is gone", TapGate.overlayRefusal(150f, 250f))
    }

    @Test
    fun theEdgesCount() {
        // A press exactly on the bubble's edge is still the bubble's: the window is under the point, and
        // a pixel of it is enough to swallow the touch.
        AppOverlay.publish(bubble, null, scrim = false)
        assertEquals("top-left corner", "bubble", TapGate.overlayRefusal(100f, 200f))
        assertEquals("bottom-right corner", "bubble", TapGate.overlayRefusal(300f, 400f))
    }
}
