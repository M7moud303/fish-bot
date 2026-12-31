package com.fishbot

import com.fishbot.ui.PageTrace
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The page's build time is that page's number, and nothing is said before there is one.
 *
 * One field held it for every page, written around home's build as well as the tree's, so the line on
 * «ما يراه البوت» could print home's number - which is why the line was taken off that page. Keyed by
 * the page, it cannot, and a page that has never been timed has nothing to say rather than a zero.
 */
class PageTraceBuildTest {

    @Test
    fun aPageThatWasNeverTimedSaysNothing() {
        assertEquals("", PageTrace.buildLine("never-timed"))
    }

    @Test
    fun theNumberIsThePagesOwnAndNotAnothers() {
        PageTrace.built("tree-a", 42L)
        assertEquals("آخر بناء: 42 مللي ثانية", PageTrace.buildLine("tree-a"))
        assertEquals("home's build is not the tree's", "", PageTrace.buildLine("tree-b"))
    }
}
