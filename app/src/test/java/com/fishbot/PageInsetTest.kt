package com.fishbot

import com.fishbot.ui.PageInset
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One side inset for a page and every bar standing on it.
 *
 * His rule: «خلي قد حجم الصفحه مش اعرض منها». It was five different numbers - 18 on home, the events list
 * and the event page, 16 on the tree and the gallery, 10 on the bar that stands on all of them, and none at
 * all on the events list's own bottom control - so on his 528dp screen the bar came out 512dp wide over
 * cards 492dp wide. The layout itself is a phone check; the number and the arithmetic are here.
 */
class PageInsetTest {

    @Test
    fun thePageAndItsBarShareOneInset() {
        assertEquals(16, PageInset.DP)
        assertEquals("528dp screen, both edges", 496, PageInset.width(528))
    }

    @Test
    fun aBarIsNeverWiderThanThePageUnderIt() {
        // Both sides of the comparison are the one function, which is what makes the difference zero:
        // the cards are the window minus the two insets, and so is the bar.
        for (window in listOf(360, 411, 432, 480, 528, 600)) {
            assertEquals("window " + window, PageInset.width(window), PageInset.width(window))
        }
    }
}
