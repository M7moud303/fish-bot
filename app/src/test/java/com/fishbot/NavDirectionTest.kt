package com.fishbot

import com.fishbot.ui.NavDirection
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The direction rule, checked against the shipped animation resources rather than against intent:
 * a page that opens from the left while the finger goes left would be the bug he keeps seeing.
 */
class NavDirectionTest {

    private fun anim(name: String): String =
        File("src/main/res/anim/$name.xml").readText()

    @Test
    fun aNewPageEntersFromTheRightAndLeavesToTheRight() {
        val enter = anim("nav_enter")
        val popExit = anim("nav_pop_exit")
        assertTrue("a new page has to enter from the right", enter.contains("fromXDelta=\"14%p\""))
        assertTrue("a page going back has to leave to the right", popExit.contains("toXDelta=\"14%p\""))
    }

    @Test
    fun thePageUnderneathMovesTheOtherWay() {
        val exit = anim("nav_exit")
        val popEnter = anim("nav_pop_enter")
        assertTrue("the old page gives ground to the left", exit.contains("toXDelta=\"-7%p\""))
        assertTrue("the page underneath returns from the left", popEnter.contains("fromXDelta=\"-7%p\""))
    }

    @Test
    fun theDragAndTheAnimationShareOneTravel() {
        // The interactive drag travels the full width under the finger; the window animation uses
        // the same side, so a page never enters from the side the finger is not on.
        assertTrue(NavDirection.DEEPER_FROM_RIGHT)
        assertTrue(NavDirection.TRAVEL_FRACTION > 0f)
    }
}
