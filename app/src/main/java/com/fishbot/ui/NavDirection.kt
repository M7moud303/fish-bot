package com.fishbot.ui

/**
 * One direction for the whole app, in one place.
 *
 * Going deeper: the finger moves left, and the new page enters from the right. Coming back: the
 * finger moves right, the page leaves to the right, and the page underneath returns from the left.
 * The drag and the window animation both read this, so they cannot disagree - and a page that opens
 * from the other side is the page that is wrong, not the rule.
 */
object NavDirection {

    /** +1 means the new page sits to the right of the old one: it enters from the right. */
    const val DEEPER_FROM_RIGHT = true

    /** The fraction of the width a page travels. One number for the drag and for the animation. */
    const val TRAVEL_FRACTION = 0.14f
}
