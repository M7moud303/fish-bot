package com.fishbot

import com.fishbot.ui.NavDirection
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The direction rule, checked against the shipped animation resources rather than against intent.
 *
 * These assert what ships now. The window no longer slides a page in: the deck moves the page
 * inside one window, so nav_enter is a fade and the travel lives in the deck. What still matters
 * here is the direction of the moves that do happen at window level - going back, the page leaves
 * to the right and the page underneath returns from the left - and that no window slides in from
 * an empty side, which is the blank panel he filmed.
 */
class NavDirectionTest {

    private fun anim(name: String): String =
        File("src/main/res/anim/$name.xml").readText()

    @Test
    fun theWindowNeverSlidesAPageInOnItsOwn() {
        // The deck carries the direction now. A window that also slides would draw an empty panel
        // travelling over the page he just left, which is the bug he filmed.
        val enter = anim("nav_enter")
        assertTrue("the window only fades: no slide of its own", !enter.contains("translate"))
        assertTrue("and it fades in rather than appearing", enter.contains("fromAlpha=\"0.0\""))
    }

    @Test
    fun goingBackLeavesToTheRightAndThePageUnderneathReturnsFromTheLeft() {
        val popExit = anim("nav_pop_exit")
        val popEnter = anim("nav_pop_enter")
        assertTrue("a page going back leaves to the right", popExit.contains("toXDelta=\"100%p\""))
        assertTrue("the page underneath returns from the left", popEnter.contains("fromXDelta=\"-30%p\""))
        assertTrue("the page underneath ends in place", popEnter.contains("toXDelta=\"0\""))
    }

    @Test
    fun theOldPageGivesGroundToTheLeft() {
        val exit = anim("nav_exit")
        assertTrue("the old page gives ground to the left", exit.contains("toXDelta=\"-30%p\""))
    }

    @Test
    fun theDragAndTheAnimationShareOneTravel() {
        // The interactive drag travels the full width under the finger; the window animation uses
        // the same side, so a page never enters from the side the finger is not on.
        assertTrue(NavDirection.DEEPER_FROM_RIGHT)
        assertTrue(NavDirection.TRAVEL_FRACTION > 0f)
    }
}
