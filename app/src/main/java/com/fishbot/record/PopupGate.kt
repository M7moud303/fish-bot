package com.fishbot.record

import com.fishbot.capture.TreeSnapshot

/**
 * A popup is not a step.
 *
 * A run used to die on the first "are you sure", "rate us", "no thanks" or skip button the game put
 * on top of the screen: the matcher looked for the taught step, did not find it, and the step clock
 * ran out. Nothing was wrong with the run - there was one small clickable button in the way.
 *
 * This is deliberately narrow, because a wrong tap here is worse than a stopped run:
 *
 *  - the node must be clickable, and its words must be one of the dismiss words below;
 *  - it must be exactly one such node. Two candidates is an ambiguous screen, and an ambiguous
 *    screen is not dismissed by guessing - the run waits, which is what it did before;
 *  - it must be small: a quarter of the screen at most in either direction. A big "close" is a
 *    button that means something else.
 *
 * The caller does the tapping and the counting; this only answers "is there exactly one thing to
 * close, and where is it".
 */
object PopupGate {

    /** The most dismissals one run will do. Past this, the screen is the popup, not a step. */
    const val MAX_DISMISSALS = 20

    /** Words that mean "go away", in the two languages the app speaks. */
    private val WORDS = listOf(
        "x", "×", "✕", "✖",
        "close", "skip", "dismiss", "no thanks", "not now", "later", "cancel",
        "إغلاق", "اغلاق", "غلق", "تخطي", "تخطى", "تخطّي", "تخط", "ليس الآن", "لاحقا",
        "لاحقاً", "لا شكرا", "لا، شكرا", "رجوع", "تم"
    )

    /** How big a dismiss button may be, as a fraction of the screen. */
    private const val MAX_FRACTION = 0.25f

    /**
     * Words that mean the screen is asking for money.
     *
     * This list exists because of one word in the list above: «تم» is the confirm on a purchase
     * sheet («شراء 5 دخولات بـ100 جوهرة؟ تم / إلغاء»), so a run that met that sheet and treated «تم»
     * as a dismiss word bought the entries with his gems. A dismissal is only worth anything when
     * what is being dismissed is not a purchase.
     *
     * Arabic is matched inside the word, because the same word arrives with the article and with
     * suffixes attached («الشراء», «شرائك»). Latin is matched as a whole word, so «buy» does not fire
     * on «buyback».
     */
    private val PURCHASE_ARABIC = listOf("شراء", "شرائ", "اشتري", "احصل على", "شحن")

    /** The Latin half of the same list, matched on word boundaries. */
    private val PURCHASE_LATIN = Regex("(?<![a-z])(buy|purchase|recharge|get more|top up)(?![a-z])")

    /** How many dismissals this run has done, and when the last one landed. */
    @Volatile
    var dismissals: Int = 0
        private set
    @Volatile
    var lastDismissAt: Long = 0L
        private set

    fun reset() {
        dismissals = 0
        lastDismissAt = 0L
    }

    /** True when this run may still dismiss something. */
    fun canDismiss(): Boolean = dismissals < MAX_DISMISSALS

    /**
     * The one small clickable close-or-skip node on this screen, or null when there is none or more
     * than one. [screenWidth] and [screenHeight] are in the same pixels as the node's bounds.
     *
     * A screen that is asking for money has no dismissable node at all, however many close words it
     * carries: the refusal is here rather than only at the caller, so a second call site cannot skip
     * it the way the tap gate's clearance cannot be skipped.
     */
    fun find(nodes: List<TreeSnapshot.Node>, screenWidth: Int, screenHeight: Int): TreeSnapshot.Node? {
        if (screenWidth <= 0 || screenHeight <= 0) return null
        if (purchaseOffered(nodes)) return null
        val candidates = nodes.filter { n ->
            n.clickable &&
                n.width in 1..(screenWidth * MAX_FRACTION).toInt() &&
                n.height in 1..(screenHeight * MAX_FRACTION).toInt() &&
                isDismissWord(n.text)
        }
        return candidates.singleOrNull()
    }

    /** True when the node's words mean "close" and nothing else. */
    fun isDismissWord(text: String): Boolean {
        val t = text.trim().lowercase()
        if (t.isEmpty()) return false
        return WORDS.any { w -> t == w }
    }

    /**
     * True when anything on this screen is asking him to pay.
     *
     * Any node, not only the one that would be pressed: the price and the question sit on their own
     * label above the two buttons, so the button alone never says what it is agreeing to.
     */
    fun purchaseOffered(nodes: List<TreeSnapshot.Node>): Boolean =
        nodes.any { isPurchaseWord(it.text) }

    /** True when these words are a request for money, in either language the app speaks. */
    fun isPurchaseWord(text: String): Boolean {
        val t = text.trim().lowercase().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return false
        if (PURCHASE_ARABIC.any { t.contains(it) }) return true
        return PURCHASE_LATIN.containsMatchIn(t)
    }

    /** The point to tap: the middle of the node. */
    fun centreOf(node: TreeSnapshot.Node): Pair<Float, Float> =
        (node.left + node.width / 2f) to (node.top + node.height / 2f)

    /** Records a dismissal that has actually been tapped. */
    fun landed(atMs: Long) {
        dismissals++
        lastDismissAt = atMs
    }
}
