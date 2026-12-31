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
 *  - the node must be clickable, and its words must be one of the close words below, or a confirm
 *    word on a screen where it is the only clickable thing;
 *  - it must be exactly one such node. Two candidates is an ambiguous screen, and an ambiguous
 *    screen is not dismissed by guessing - the run waits, which is what it did before;
 *  - it must be small: a quarter of the screen at most in either direction. A big "close" is a
 *    button that means something else;
 *  - and nothing on the screen may be asking him something. A challenge or a purchase question is
 *    not a popup: the run stops on it instead of answering it - see [notice].
 *
 * The caller does the tapping and the counting; this only answers "is there exactly one thing to
 * close, and where is it".
 */
object PopupGate {

    /** The most dismissals one run will do. Past this, the screen is the popup, not a step. */
    const val MAX_DISMISSALS = 20

    /**
     * Words that mean "go away", in the two languages the app speaks.
     *
     * «رجوع» is not one of them and will not be again. It is a navigation, not a dismissal: pressing
     * it leaves the screen the run is working on, and on a stage the mustFinish rule says holds the
     * game it can walk out of the stage entirely. A button that leaves is worse than a popup that
     * stays, so it is deleted rather than moved.
     */
    private val CLOSE_WORDS = listOf(
        "x", "×", "✕", "✖",
        "close", "skip", "dismiss", "no thanks", "not now", "later", "cancel",
        "إغلاق", "اغلاق", "غلق", "تخطي", "تخطى", "تخطّي", "تخط", "ليس الآن", "لاحقا",
        "لاحقاً", "لا شكرا", "لا، شكرا"
    )

    /**
     * Words that mean "yes, do it": the standard Arabic confirm, and the handful of equivalents.
     *
     * «تم» is the confirm on a purchase sheet as well as on a reward claim, so it cannot be treated
     * as a dismissal - that is how a run once bought entries with his gems. It is accepted only when
     * it is the only clickable node on the whole screen: a single-button alert ("your reward is
     * ready - تم") is a screen with one way out, and a dialog offering a choice is never touched,
     * because a dialog with a choice is a decision and the decision is his.
     */
    private val CONFIRM_WORDS = listOf(
        "موافق", "حسنا", "حسناً", "ok", "okay", "confirm"
    )

    /**
     * The one word that agrees to something and is also the confirm on a purchase sheet.
     *
     * Named apart from the list above so the rule can say it by name: «تم» is what a reward claim and
     * a purchase sheet both offer, so it is pressable only when it is the only clickable node on the
     * screen - a single-button alert has one way out, and a dialog with a choice is a decision, and
     * the decision is his. The clickable count is a property of the dialog's shape and not of its
     * words, which is what makes it hold when the price is drawn as an icon and no purchase word is
     * on screen at all.
     */
    private val PURCHASE_CONFIRM = listOf("تم")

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
    private val PURCHASE_ARABIC = listOf("شراء", "شرائ", "اشتري", "اشتر", "تشتري", "احصل على", "شحن")

    /** The Latin half of the same list, matched on word boundaries. */
    private val PURCHASE_LATIN = Regex("(?<![a-z])(buy|purchase|recharge|get more|top up)(?![a-z])")

    /**
     * Words that mean the screen is asking him to spend something rather than to agree to something.
     *
     * A confirm is safe to press only when it is the only way out of a screen that is telling him something.
     * A dialog that asks to use five elements is not telling him anything: «تم» on it spends them, and the
     * confirm rule - the only clickable node on the screen - is satisfied whenever the game draws its cancel
     * as an image or as text it never marks clickable. So the question is read before the confirm is.
     *
     * A currency word is deliberately not in this list. This game's reward popup says «+50 جوهرة» and is the
     * most common popup there is, so a list carrying one would refuse every reward he ever claims. A false
     * stop is cheaper than a spend, but an app that stops on every reward is an app he cannot use.
     */
    private val SPEND_ARABIC = listOf("استخدام", "استخدم", "استهلاك", "عنصر", "عناصر", "طعم", "طعوم", "مقابل")

    /** The Latin half of the same list, matched on word boundaries. */
    private val SPEND_LATIN = Regex("(?<![a-z])(use|consume|spend|sacrifice)(?![a-z])")

    /**
     * Words that mean the game is asking him something rather than telling him something.
     *
     * This list exists because the gate presses things he never taught, and until now it never read
     * the dialog's own words. It cannot tell «وصلت 50 جوهرة» from «لاحظنا نشاط غير طبيعي على حسابك»:
     * both are a small «تم» in the same place. A run that acknowledges an account challenge and
     * carries on farming is the one behaviour that reads as contempt, so the words are read before
     * anything is pressed.
     *
     * Money is not in this list. A purchase question is the other half of the same problem, but it
     * has its own answer and its own sentence: [purchaseOffered] stops the run with «اشتري بإيدك لو
     * عايز، البوت مش هيدفع», which is a different thing to be told than "the account is being
     * questioned" - one is his decision, the other is the game asking him to prove himself.
     *
     * Arabic is matched inside the word, because the same word arrives with the article and with
     * suffixes attached («التحقق», «محظور»). «جواهر» is deliberately not here: reward dialogs say it
     * constantly, and a reward he already earned is not a question.
     */
    private val NOTICE_ARABIC = listOf(
        "تحقق", "تأكيد الهوية", "تاكيد الهوية", "مخالفة", "حظر", "موقوف", "اشتباه",
        "نشاط غير طبيعي"
    )

    /**
     * The Latin half of the same list, matched on whole words.
     *
     * «detected» is the loosest word here and the first to drop if a real screen ever trips it on
     * nothing: it is in the list because "cheat detected" and "activity detected" are the two
     * shapes a real challenge arrives in.
     */
    private val NOTICE_LATIN = Regex(
        "(?<![a-z])(verify|suspend(?:ed)?|ban(?:ned)?|unusual activity|detected)(?![a-z])"
    )

    /**
     * The confirm word that was on screen but not alone, or empty.
     *
     * Set by [find] and cleared at the start of every look, so a caller that gets null can say in its
     * log what it refused to press instead of leaving the run to stop with no explanation.
     */
    @Volatile
    var blockedConfirm: String = ""

    /**
     * Whether the refusal was a tree holding nothing but that button.
     *
     * The two refusals look the same to a reader of [blockedConfirm] alone and mean opposite things: one
     * is a dialog with other buttons beside the confirm, the other is a screen whose question the app
     * cannot read at all. The runner stops on the second and only logs the first.
     */
    var blockedConfirmAlone: Boolean = false
        private set

    /**
     * How many clickable nodes the last look found.
     *
     * Set by [find] and read by the caller's log line: a dismissal that happened on a screen with one
     * clickable thing is a different event from one that happened on a screen with nine, and the log
     * is the only place that difference is ever recorded.
     */
    @Volatile
    var lastClickables: Int = 0
        private set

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
    fun find(
        nodes: List<TreeSnapshot.Node>,
        screenWidth: Int,
        screenHeight: Int,
        /**
         * How many clickable nodes the whole tree held, from [TreeSnapshot.clickableCount].
         *
         * Not `nodes.count { it.clickable }`, which is a different number and a smaller one: the walk
         * stores a node only when it carries words, and counts a clickable node with no words in its
         * verdict alone - so a dialog whose second button is drawn (this game draws its screens) read as
         * a screen with exactly one clickable thing, and the confirm rule below pressed «تم» beside a
         * cancel it could not see. The rule is the app's own words: "a confirm beside anything else is a
         * choice, and a choice is his to make". Negative keeps the old count for a caller with no tree
         * verdict in hand.
         */
        clickables: Int = -1
    ): TreeSnapshot.Node? {
        blockedConfirm = ""
        blockedConfirmAlone = false
        val clickableCount = if (clickables >= 0) clickables else nodes.count { it.clickable }
        lastClickables = clickableCount
        if (screenWidth <= 0 || screenHeight <= 0) return null
        if (purchaseOffered(nodes)) return null
        // Asked before any close or confirm word is looked at: a dialog that spends is not a popup, however
        // many close words it happens to carry, and the confirm on it is the spend.
        if (spendOffered(nodes)) return null
        val small = nodes.filter { n ->
            n.clickable &&
                n.width in 1..(screenWidth * MAX_FRACTION).toInt() &&
                n.height in 1..(screenHeight * MAX_FRACTION).toInt()
        }
        // A close word first, and it has to be the only one: two candidates is an ambiguous screen,
        // and an ambiguous screen is not dismissed by guessing.
        val closes = small.filter { isCloseWord(it.text) }
        if (closes.size == 1) return closes[0]
        if (closes.size > 1) return null
        // Then a confirm, and only on a screen with exactly one clickable thing on it. A confirm
        // beside anything else is a choice, and a choice is his to make.
        val confirms = small.filter { isConfirmWord(it.text) }
        if (confirms.size != 1) return null
        // A tree holding nothing but that button is a screen whose question the app cannot read. This
        // game draws its screens - TreeSnapshot.offersNothing exists for exactly that - and the purchase
        // sheet is one node on an otherwise empty tree: «تم» alone is what a spend looks like, and the
        // runner's own note beside the purchase stop says the tree may be empty there. The confirm rule
        // was written for a dialog whose question is readable; pressing the only button on a screen
        // nobody can read is a guess. A stop he can see and re-run costs a run; a spend is gone.
        if (nodes.size <= 1) {
            blockedConfirm = confirms[0].text.trim()
            blockedConfirmAlone = true
            return null
        }
        if (clickableCount != 1) {
            // Said out loud for the log: a stopped run should say it saw a confirm it would not take.
            blockedConfirm = confirms[0].text.trim()
            blockedConfirmAlone = false
            return null
        }
        return confirms[0]
    }

    /** True when the node's words mean "go away" and nothing else. */
    fun isCloseWord(text: String): Boolean {
        val t = text.trim().lowercase()
        if (t.isEmpty()) return false
        return CLOSE_WORDS.any { w -> t == w }
    }

    /** True when the node's words are a confirm - the word that agrees to something. */
    fun isConfirmWord(text: String): Boolean {
        val t = text.trim().lowercase()
        if (t.isEmpty()) return false
        return CONFIRM_WORDS.any { w -> t == w } || PURCHASE_CONFIRM.any { w -> t == w }
    }

    /**
     * The words that say the game is asking him something, or null when it is only showing him
     * something.
     *
     * The caller stops the run on a non-null answer: it is never dismissed and never acknowledged,
     * and never after a dismissal budget - a challenge that arrives as the twenty-first dialog is
     * the one that matters most, and this presses nothing, so there is nothing to ration.
     * Every node's text is read, not only the clickable ones, because the question sits on its own
     * label above the buttons - the button alone says «تم» and nothing else.
     */
    fun notice(nodes: List<TreeSnapshot.Node>): String? {
        val texts = nodes.map { it.text.trim() }.filter { it.isNotEmpty() }
        if (texts.isEmpty()) return null
        texts.firstOrNull { isNoticeWord(it) }?.let { return it }
        // A phrase can arrive split across two labels, so the whole screen is read as one line
        // before the answer is no.
        val joined = texts.joinToString(" ")
        if (isNoticeWord(joined)) {
            val t = joined.lowercase().replace(Regex("\\s+"), " ")
            return NOTICE_ARABIC.firstOrNull { t.contains(it) } ?: NOTICE_LATIN.find(t)?.value ?: joined
        }
        return null
    }

    /** True when these words are the game asking him to prove himself. */
    fun isNoticeWord(text: String): Boolean {
        val t = text.trim().lowercase().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return false
        if (NOTICE_ARABIC.any { t.contains(it) }) return true
        return NOTICE_LATIN.containsMatchIn(t)
    }

    /**
     * True when anything on this screen is asking him to pay.
     *
     * Any node, not only the one that would be pressed: the price and the question sit on their own
     * label above the two buttons, so the button alone never says what it is agreeing to.
     */
    fun purchaseOffered(nodes: List<TreeSnapshot.Node>): Boolean =
        nodes.any { isPurchaseWord(it.text) }

    /**
     * The word on this screen that asks him to spend, or null when nothing does.
     *
     * Any node, like [purchaseOffered], because the question sits on its own label above the two buttons -
     * the button alone says «تم» and never says what it is agreeing to.
     */
    fun spendAsked(nodes: List<TreeSnapshot.Node>): String? {
        for (n in nodes) {
            val t = n.text.trim().lowercase().replace(Regex("\\s+"), " ")
            if (t.isEmpty()) continue
            SPEND_ARABIC.firstOrNull { t.contains(it) }?.let { return it }
            if (SPEND_LATIN.containsMatchIn(t)) return t
        }
        return null
    }

    /**
     * True when this screen is asking him to spend: a spend word AND a word that agrees to it.
     *
     * Both, not either. The spend words are nouns as often as they are questions - a page that lists his
     * «عناصر» is telling him something - and a screen is only dangerous when it also carries the confirm
     * that would spend them. Requiring both keeps the guard off every listing and leaves it on the one
     * shape that costs him.
     */
    fun spendOffered(nodes: List<TreeSnapshot.Node>): Boolean =
        spendAsked(nodes) != null && nodes.any { isConfirmWord(it.text) }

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
