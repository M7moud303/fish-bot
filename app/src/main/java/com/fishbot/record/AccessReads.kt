package com.fishbot.record

/**
 * Whether the accessibility service may read the screen's tree, and whether it may read the account.
 *
 * Both readings were unconditional: they ran on every window change and every content change, for as
 * long as the service was on. Counted from the code, that is up to 150 walks of the tree a minute at
 * 300 nodes each from the account read (SCREEN_READ_MS 400), plus up to 40 a minute at 400 nodes from
 * the snapshot path (throttled at 1500ms), for the whole session - while nothing is recording and
 * nothing is running. The game animates, so a content-changed event arrives on every tick and the
 * throttle is the real rate, not the exception.
 *
 * Each reading answers one question, and neither question exists when nothing is happening:
 * - the account is read so a teach lands in the right account's folder, so it matters while a run or
 *   a teach is going, and not otherwise;
 * - the tree snapshot exists for the names offered while teaching and for the popup gate, and both
 *   are about the game's own screen, so it is allowed there and nowhere else.
 *
 * The rule is here, apart from the service and the throttle, for the same reason ModeGate is: it is a
 * decision with three inputs, and it can be tested without a screen or a service. The service keeps
 * the timestamps and the cost; this keeps the answer.
 *
 * A reading that is refused costs nothing that has to be recovered: the next event after a run or a
 * teach starts reads the screen again. That is why the two throttles must be reset when recording
 * starts - a stale timestamp would skip the first screen of the session, and this rule cannot see it.
 */
object AccessReads {

    /**
     * Which page is in front.
     *
     * Our own pages are one value: the account is never read from any of them, because our settings
     * page lists account names as ordinary text and reading it as the game's screen is how a teach
     * landed in the wrong account's folder. There used to be a second value for the diagnostic page,
     * because the tree snapshot was allowed there - it is not any more: the walk is the game's page.
     */
    enum class Page { GAME, OURS_OTHER, OTHER_APP }

    /**
     * Which of those pages a package is, from the package the event named.
     *
     * The game is whatever [AutoRecord] would call the game, so this and the capture cannot disagree
     * about which app the bot plays. Anything that is not ours and not the game's is another app -
     * the phone's own dialogs, his messages, a browser - and neither reading is ever about one.
     *
     * The family is passed in, not compared here: [AutoRecord.isTheGamePackage] answers with every id
     * the game installs under, and comparing one id made this disagree with the capture on a phone
     * with the second listing - the tree walk was refused, the names offered while teaching came out
     * empty, and he typed a name by hand, which is a row that never matches.
     *
     * A phone with no game package yet (a fresh install, nothing taught, a profile that names none)
     * calls a package that is not ours the game's page. That is the state the first account is taught
     * in, and refusing there would stop an account ever being learned; the guess costs one reading
     * and is still gated on a run or a teach.
     */
    fun pageOf(
        pkg: String?,
        ownPackage: String,
        gamePackage: String,
        isTheGame: (String) -> Boolean = { it == gamePackage }
    ): Page = when {
        // An unknown package is not evidence that it is the game. It used to read as GAME here, ahead of
        // the own-package branch, so with the foreground unknown the account read was allowed while a run
        // or a teach was live - and our settings page lists account names as ordinary text, which is how a
        // teach lands in the wrong account's folder. The fresh-install guess below is a different case and
        // stays: there the game package is genuinely not known yet, and refusing would stop an account ever
        // being learned.
        pkg == null -> Page.OTHER_APP
        pkg == ownPackage -> Page.OURS_OTHER
        gamePackage.isBlank() -> Page.GAME
        isTheGame(pkg) -> Page.GAME
        else -> Page.OTHER_APP
    }

    /**
     * Whether the tree may be walked: on the game's page, and nowhere else.
     *
     * This used to ask whether a run or a teach was active, with our diagnostic page as the third
     * exception - and that gate cut the event names off the teaching page. «سجّل حدث جديد» opens
     * before the teach starts, so with no run going the walk was refused, WindowNames.recent stayed
     * empty, and the name he had to type by hand is the one field a row cannot be repaired for: a name
     * typed by hand is a row that never matches. What the walk is for - the names offered while
     * teaching, and the popup gate's per-press read - is all about the game's own screen, so the page
     * is the whole question. The cadence below it is unchanged: the fast one during a run or a teach,
     * the slow one otherwise.
     *
     * The page alone was not the whole question while the game was still unknown. [pageOf] answers GAME
     * for every package that is not ours when no game package is known - that guess is what lets the
     * first account be taught - so on a phone that has not learned its game yet this rule walked the
     * tree of whatever app he opened: his messages, his browser, the phone's own screens, four hundred
     * nodes every second and a half after a window change and every twenty seconds while nothing
     * happened. The walk is the game's screen and nothing else, and that text is what the names offered
     * while teaching and the label at a press read, so another app's words arrived as the game's.
     *
     * [gameKnown], [aimed] and [phoneSaysGame] are the three facts that make the guess honest, and the
     * guess counts only while one of them holds: the game is known (so [pageOf] compared and did not
     * guess), a run or a teach is aimed (the session the guess was written for), or the phone itself
     * lists the app as a game. The last one is what keeps the names on a fresh install, where the walk
     * before the teach is the only thing that ever offers them.
     */
    fun mayWalkTree(
        page: Page,
        gameKnown: Boolean,
        aimed: Boolean,
        phoneSaysGame: Boolean
    ): Boolean = page == Page.GAME && (gameKnown || aimed || phoneSaysGame)

    /**
     * Whether the account may be read from the screen.
     *
     * Only while a run or a teach is going, and only from the game's own page: the account is read to
     * decide which folder a teach lands in, and there is no folder to decide when nothing is being
     * taught or run. Reading it from one of our own pages is refused even then, because our page is
     * not the game's screen however many account names it shows.
     *
     * This is the rule [com.fishbot.capture.FishAccessibilityService] asks before it walks the tree for
     * an account, and [pageOf] is how it names the page it is on.
     */
    fun mayReadAccount(
        runActive: Boolean,
        teachActive: Boolean,
        page: Page,
        gameKnown: Boolean = true,
        phoneSaysGame: Boolean = false,
        /**
         * The package this session is playing on, and the package of the page in front.
         *
         * The fact that keeps the first teach working on a fresh install: no game is learned yet, and a
         * game the phone does not file under CATEGORY_GAME would be refused by the two facts beside this
         * one - so the account read stops and the run stops on «الحساب مش معروف من الشاشة». When they are
         * equal the page in front is the one he started the session on, which is a fact about his own act
         * and not a guess about a category.
         */
        pressPackage: String = "",
        pagePackage: String = ""
    ): Boolean = (runActive || teachActive) && page == Page.GAME &&
        (gameKnown || phoneSaysGame || (pressPackage.isNotBlank() && pressPackage == pagePackage))
}
