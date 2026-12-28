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
 * - the tree snapshot exists for the diagnostic page, so it is allowed while that page is in front as
 *   well as during a run or a teach.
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
     * [OURS_DIAGNOSTIC] is our own diagnostic page, the one the tree snapshot is for. It is separate
     * from [OURS_OTHER] because a snapshot is wanted there and the account is never read from any of
     * our pages: our settings page lists account names as ordinary text, and reading it as the game's
     * screen is how a teach landed in the wrong account's folder.
     */
    enum class Page { GAME, OURS_DIAGNOSTIC, OURS_OTHER, OTHER_APP }

    /**
     * Which of those pages a package is, from the package the event named.
     *
     * The game is whatever [AutoRecord] would call the game, so this and the capture cannot disagree
     * about which app the bot plays. Anything that is not ours and not the game's is another app -
     * the phone's own dialogs, his messages, a browser - and neither reading is ever about one.
     *
     * A phone with no game package yet (a fresh install, nothing taught, a profile that names none)
     * calls a package that is not ours the game's page. That is the state the first account is taught
     * in, and refusing there would stop an account ever being learned; the guess costs one reading
     * and is still gated on a run or a teach.
     */
    fun pageOf(pkg: String?, ownPackage: String, gamePackage: String): Page = when {
        pkg == null -> Page.GAME
        pkg == ownPackage -> Page.OURS_OTHER
        gamePackage.isBlank() -> Page.GAME
        pkg == gamePackage -> Page.GAME
        else -> Page.OTHER_APP
    }

    /**
     * Whether the tree may be walked for the diagnostic snapshot.
     *
     * A run and a teach are both times the screen is being read for a reason; the diagnostic page is
     * the third. Everything else - the phone sitting on the game's menu, another app, our own list -
     * answers no.
     */
    fun mayWalkTree(runActive: Boolean, teachActive: Boolean, page: Page): Boolean =
        runActive || teachActive || page == Page.OURS_DIAGNOSTIC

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
    fun mayReadAccount(runActive: Boolean, teachActive: Boolean, page: Page): Boolean =
        (runActive || teachActive) && page == Page.GAME
}
