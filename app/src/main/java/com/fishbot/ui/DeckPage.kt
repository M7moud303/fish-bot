package com.fishbot.ui

/**
 * A page that lives in the deck and can claim a horizontal drag for itself.
 *
 * The deck owns the horizontal gesture for the whole window: one finger, one move. A page with a
 * sideways scroller of its own - a carousel, a pager, a horizontal strip - is the one case where
 * that is wrong, because the drag belongs to whatever is under the thumb. Such a page says so here
 * and the deck stands down.
 *
 * This is about ownership, not about scroll position. A page whose list is scrolled down does not
 * keep the swipe: claimsTheFinger already refuses a drag that is more vertical than horizontal, so
 * scrolling never turns the page, and a sideways drag is still the deck's - which is what the swipe
 * back from a window depends on, at any point in the list.
 */
interface DeckPage {

    /** True when this page handles horizontal drags itself and the deck must leave them alone. */
    fun ownsHorizontalGesture(): Boolean
}
