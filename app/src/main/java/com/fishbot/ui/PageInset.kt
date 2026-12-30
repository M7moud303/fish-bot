package com.fishbot.ui

/**
 * The one side inset a page and every bar standing on it share, in dp.
 *
 * His rule: «خلي قد حجم الصفحه مش اعرض منها» - the width of the page, not wider. It was not one number
 * before this: the cards sat 18dp from the edge on home, the events list and the event page and 16dp on
 * the tree and the gallery, while the bar that stands on every one of those pages was 10dp from the edge
 * and the events list's own bottom control had no side margin at all. On his 528dp screen the page bar was
 * 512dp wide over cards that were 492dp, so a bar could be wider than the page under it and nothing in the
 * layout said so.
 *
 * One number, used as column padding on a page and as the side margin on the layer a bar lives on, so the
 * two cannot drift apart again.
 */
object PageInset {

    /** The side inset for a page's content column and for every bar on it. */
    const val DP = 16

    /**
     * The width a page's cards and its bar both come out at, in the same unit the caller asked in.
     *
     * Pure, so the claim "they differ by 0" can be asserted without a phone: both sides of it are this
     * function, which is the point - one arithmetic for the two.
     */
    fun width(window: Int): Int = window - 2 * DP
}
