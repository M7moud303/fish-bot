package com.fishbot.record

/**
 * The words a page and a report use for the same state, in one place.
 *
 * The app said the same thing two ways on three surfaces - «النهاية مش متأكدة» on the row, the home line and the
 * ledger, and «مش واضح» on the tree's hub card and the events list - so a state he was learning to recognise read
 * as two states depending on which page he was on. One word, named once, and a surface that needs the fuller
 * sentence builds it from this one rather than writing a second.
 *
 * The rule for a failure, written here because it decides what every page does with one: a failure that leaves the
 * page usable is a line on the page; a failure of a press is a toast. A page that answers a press with a line, or a
 * failure with a toast over a page that is now empty and says nothing, is a page telling him the wrong thing about
 * where to look.
 */
object Marks {

    /** A run that played and could not be confirmed: neither a finish nor a failure. */
    const val UNCONFIRMED = "النهاية مش متأكدة"
}
