package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/**
 * What the accessibility tree offered on the last screen the game was showing. It exists so he can
 * see, in one page, whether the game hands its text to Android or draws it into its own surface.
 *
 * It only reads: nothing here taps, records or keeps a picture. The list is replaced, never grown.
 */
object TreeSnapshot {

    data class Node(
        val text: String,
        val bounds: String,
        val clickable: Boolean,
        val kind: String,
        /** The same rectangle as [bounds], in pixels: what a point can be tested against. */
        val left: Int = 0,
        val top: Int = 0,
        val width: Int = 0,
        val height: Int = 0
    )

    /**
     * One published tree, whole.
     *
     * The five facts a reader needs - which package, what nodes, how many were visited, how many are
     * clickable, and when it was taken - were five separate @Volatile fields written one after another,
     * with the timestamp written before the nodes. A reader on the capture thread could therefore pass
     * the freshness test and the "is it the game" gate while still holding the previous screen's nodes:
     * WindowNames.of gates on `packageName` and then walks `nodes`, so on the frame it lands it could
     * read another app's node texts and treat them as the game's. One store, one tree: a fresh [Snap.at]
     * is now a statement about the nodes beside it.
     *
     * The five names stay as accessors so no reader changes.
     */
    data class Snap(
        val pkg: String,
        val nodes: List<Node>,
        val visited: Int,
        val clickable: Int,
        val at: Long,
        /**
         * The same moment on the monotonic clock, for the three readers that ask how old this tree is.
         *
         * [at] is wall clock - it is compared across launches and shown - and a duration is not wall
         * clock: a correction moved `now - at` negative (a tree that never ages, so a press lands on the
         * screen before the change) or made every tree stale (the bot stops pressing until the next walk).
         * [treeUsable], [labelAt] and the account read all ask a duration, and all three read this.
         */
        val atUp: Long = 0L
    )

    @Volatile
    private var snap: Snap = Snap("", emptyList(), 0, 0, 0L)

    val packageName: String get() = snap.pkg
    val takenAt: Long get() = snap.at

    /** The same moment on the monotonic clock: what the age checks compare against. */
    val takenAtUp: Long get() = snap.atUp
    val nodes: List<Node> get() = snap.nodes
    val visited: Int get() = snap.visited
    val clickableCount: Int get() = snap.clickable

    /**
     * The whole tree, in one read, for a caller that needs more than one fact from it.
     *
     * The five accessors above are five reads of one store, which is the point of [Snap] - but a caller
     * that reads two of them takes them at two moments, and a tree published between the two hands it one
     * screen's nodes beside another's count. That is the mismatch the store was made one field to prevent,
     * and the confirm rule asks both: it decides whether «تم» is the only clickable thing on the screen.
     */
    fun taken(): Snap = snap

    /** Publishes one whole tree in one store, so no reader can hold two screens at once. */
    private fun publish(
        pkg: String,
        nodes: List<Node>,
        visited: Int,
        clickable: Int,
        at: Long,
        atUp: Long = SystemClock.elapsedRealtime()
    ) {
        snap = Snap(pkg, nodes, visited, clickable, at, atUp)
    }

    private const val MAX_NODES = 400
    private const val MAX_DEPTH = 30

    /**
     * What the tree of one game's screen actually offered: nodes with text, and clickable nodes.
     *
     * The list of nodes answers "what is there"; this answers the question the app keeps re-litigating
     * - can this game be read at all? A Cocos2d-x game draws everything into one GL surface, so the
     * expected verdict is 0 and 0, and that is a fact about the game rather than an assumption. It is
     * kept per package so the answer travels with the game it is about, and it is written once to the
     * log the first time it is learned, so a later round can read the answer instead of asking again.
     */
    data class Verdict(val text: Int, val clickable: Int, val at: Long)

    /** How long a measured verdict is trusted before one walk re-learns it. */
    const val VERDICT_MAX_AGE_MS = 5 * 60_000L

    @Volatile
    var verdicts: Map<String, Verdict> = emptyMap()
        private set

    /** One walk of the screen in front. Cheap, bounded, and never recursive past [MAX_DEPTH]. */
    fun capture(service: android.accessibilityservice.AccessibilityService, pkg: String) {
        val root = try {
            service.rootInActiveWindow
        } catch (e: Throwable) {
            null
        } ?: return
        val found = ArrayList<Node>()
        var seen = 0
        var clickable = 0
        try {
            val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
            stack.addLast(root to 0)
            while (stack.isNotEmpty() && seen < MAX_NODES) {
                val (node, depth) = stack.removeLast()
                seen++
                val label = buildString {
                    val text = node.text?.toString()?.trim().orEmpty()
                    val desc = node.contentDescription?.toString()?.trim().orEmpty()
                    if (text.isNotEmpty()) append(text)
                    if (desc.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append(desc)
                    }
                }
                if (label.isNotEmpty()) {
                    val bounds = android.graphics.Rect()
                    node.getBoundsInScreen(bounds)
                    if (node.isClickable) clickable++
                    found.add(
                        Node(
                            text = label,
                            bounds = "${bounds.left},${bounds.top} ${bounds.width()}×${bounds.height()}",
                            clickable = node.isClickable,
                            kind = node.className?.toString()?.substringAfterLast('.') ?: "",
                            left = bounds.left,
                            top = bounds.top,
                            width = bounds.width(),
                            height = bounds.height()
                        )
                    )
                } else if (node.isClickable) {
                    clickable++
                }
                if (depth < MAX_DEPTH) {
                    for (i in 0 until node.childCount) {
                        val child = try {
                            node.getChild(i)
                        } catch (e: Throwable) {
                            null
                        } ?: continue
                        stack.addLast(child to depth + 1)
                    }
                }
            }
        } catch (e: Throwable) {
            SafetyLog.write(service, "tree walk stopped: ${e.message}")
        } finally {
            runCatching { root.recycle() }
        }
        // One store: the package, the nodes, the counts and the time they were taken, published together.
        // The order used to be packageName, then takenAt, then nodes - the timestamp before the payload,
        // so a reader could see a fresh time over the previous screen. seedForTest below always published
        // the payload first, which is the right order and the one thing that says the production order
        // was never chosen.
        val at = System.currentTimeMillis()
        publish(pkg, found, seen, clickable, at)
        // The verdict, kept per package and said once: "0 nodes with text, 0 clickable" is the record
        // that this game cannot be read from the tree, which is the answer to a question the app would
        // otherwise keep asking.
        val learned = Verdict(text = found.size, clickable = clickable, at = at)
        val previous = verdicts[pkg]
        if (previous == null || previous.text != learned.text || previous.clickable != learned.clickable) {
            verdicts = verdicts + (pkg to learned)
            SafetyLog.write(service, treeVerdictLine(pkg, learned.text, learned.clickable))
        }
    }

    /**
     * Lets a test stand in for a screen the game would have shown.
     *
     * [atUp] is the same moment on the monotonic clock, and it is a parameter because the age checks read
     * that one: a seed that set only the wall clock was a tree that was always fresh to [labelAt] and to
     * [treeUsable], however old the instant it named - so the staleness rule had no test that could fail.
     */
    internal fun seedForTest(
        pkg: String,
        found: List<Node>,
        at: Long = System.currentTimeMillis(),
        atUp: Long = SystemClock.elapsedRealtime()
    ) {
        publish(pkg, found, found.size, found.count { it.clickable }, at, atUp)
    }

    /**
     * The label of the control at a point on the screen, or "" when nothing there says anything.
     *
     * This is how a taught step learns the words on the control he pressed: the tree the service
     * already keeps is at most a second and a half old at teach time, and a point test against it
     * costs a walk of at most 400 nodes, with no pixels read at all. The smallest node that covers
     * the point wins - a button sits inside the row that contains it, and the button is the thing
     * he pressed.
     *
     * [freshMs] is a refusal, not a preference: a tree from before the screen changed describes
     * controls that are no longer there, and a label recorded from it would send a later run to the
     * wrong place.
     */
    fun labelAt(x: Float, y: Float, freshMs: Long = 3000L): String {
        if (nodes.isEmpty()) return ""
        if (takenAtUp <= 0L || SystemClock.elapsedRealtime() - takenAtUp > freshMs) return ""
        var best: Node? = null
        for (n in nodes) {
            if (n.text.isBlank() || n.width <= 0 || n.height <= 0) continue
            if (x < n.left || y < n.top || x >= n.left + n.width || y >= n.top + n.height) continue
            val current = best
            if (current == null || n.width.toLong() * n.height < current.width.toLong() * current.height) {
                best = n
            }
        }
        return best?.text?.trim().orEmpty()
    }

    /** What the tree of [pkg] offered the last time it was walked, or null when it never was. */
    fun verdictFor(pkg: String): Verdict? = verdicts[pkg]

    /**
     * True when this package's tree was walked and offered nothing at all: no text, nothing clickable.
     *
     * The one answer that makes another walk pointless. A game that draws its whole screen into a GL
     * surface hands Android an empty tree, and the account read - which is about text - would walk up to
     * 300 nodes every 400ms to be told that again, on the thread the accessibility events arrive on.
     *
     * Nothing is lost by trusting it: a walk with no text and nothing clickable has nothing a second
     * walk could find, and the verdict is learned again by every snapshot walk the service takes, so a
     * game that starts offering nodes stops being empty here by itself.
     */
    fun offersNothing(pkg: String): Boolean =
        verdicts[pkg]?.let { it.text == 0 && it.clickable == 0 } ?: false

    /**
     * The verdict on this package, but only while it is still worth trusting.
     *
     * A verdict was kept for ever: a package measured empty while the app sat idle stayed "empty" through
     * a reinstall or a game update, and the slow cadence it bought was never re-measured. [maxAgeMs] is
     * the app's own five-minute bound - the same age the names offered at teach time accept - past which
     * the answer is unknown again and one walk re-learns it.
     */
    fun offersNothing(pkg: String, now: Long, maxAgeMs: Long = VERDICT_MAX_AGE_MS): Boolean {
        val verdict = verdicts[pkg] ?: return false
        if (verdict.at > 0L && now - verdict.at > maxAgeMs) return false
        return verdict.text == 0 && verdict.clickable == 0
    }

    fun clear() {
        publish("", emptyList(), 0, 0, 0L)
    }
}

/**
 * The verdict in one line, for the log and for a page.
 *
 * Pure, so the wording can be tested: the point of the line is that "no text and nothing clickable"
 * reads as a fact about the game, not as a walk that failed.
 */
internal fun treeVerdictLine(pkg: String, text: Int, clickable: Int): String = when {
    text == 0 && clickable == 0 ->
        "tree: $pkg — 0 نص و 0 دوس: اللعبة دي مش بتقرا من شجرة الـaccessibility، الصور بس"
    text == 0 ->
        "tree: $pkg — 0 نص و $clickable دوس: مفيش كلام يتقري، فيه عناصر بتتدوس"
    else ->
        "tree: $pkg — $text نص و $clickable دوس"
}
