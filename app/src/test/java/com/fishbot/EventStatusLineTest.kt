package com.fishbot

import com.fishbot.ui.eventStatusLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The event page's status line, on its four combinations.
 *
 * The defect this pins: the page read only the review flag, so a benched row - the state that keeps
 * the row out of every automatic run - said «متعلّم وجاهز». These are the real strings, so a change
 * to any of them has to be deliberate.
 */
class EventStatusLineTest {

    @Test
    fun aBenchedRowSaysItIsBenched() {
        assertEquals("موقوف — اعتمده تحت عشان يرجع يشتغل", eventStatusLine(benched = true, review = false))
    }

    @Test
    fun aBenchedRowUnderReviewSaysBoth() {
        assertEquals(
            "موقوف ومحل نظر — اعتمده تحت عشان يرجع يشتغل",
            eventStatusLine(benched = true, review = true)
        )
    }

    @Test
    fun aReviewedRowSaysReview() {
        assertEquals("محل نظر — راجعه قبل ما تعتمد عليه", eventStatusLine(benched = false, review = true))
    }

    @Test
    fun aCleanRowSaysReady() {
        assertEquals("متعلّم وجاهز", eventStatusLine(benched = false, review = false))
    }

    @Test
    fun onlyTheCleanRowCallsItselfReady() {
        for (benched in listOf(false, true)) {
            for (review in listOf(false, true)) {
                val ready = eventStatusLine(benched, review) == "متعلّم وجاهز"
                assertEquals("benched=$benched review=$review", !benched && !review, ready)
            }
        }
    }
}
