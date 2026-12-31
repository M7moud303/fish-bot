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

    /**
     * The sweep could not tell which of his rows this is: nothing was played, so there is no ending to confirm.
     *
     * A different state from [UNCONFIRMED], and it was wrong to give it that word: the sweep's count answers
     * whether this row is one of his - two taught pictures answered to it, or one answered weakly - and a page that
     * said «النهاية مش متأكدة» about it asserted a run and an ending the pass never established, sending him to look
     * for an unconfirmed run that does not exist. The repair here is to separate the two rows that look alike.
     */
    const val UNSURE = "مش واضح"
}
