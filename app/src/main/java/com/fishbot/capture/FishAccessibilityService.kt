package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.graphics.PixelFormat
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.graphics.Path
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

/**
 * How often the tree is walked while a run or a recording is reading it.
 *
 * A run reads it per press through the popup gate, and a recording reads labels off it as he presses.
 */
private const val TREE_NEEDED_MS = 1_500L

/**
 * How often it is walked when nothing is reading it.
 *
 * Twenty seconds is most of the saving over a walk every second and a half, and it is still far inside
 * the five minutes the names offered at teach time accept: the list he picks a row name from is never
 * empty because the app stopped looking.
 */
private const val TREE_IDLE_MS = 20_000L

/**
 * How often a tree that has already been measured as offering nothing is walked again.
 *
 * No text and nothing clickable is a fact about a game that draws its whole screen into one surface, and
 * on his game it is the normal answer. Every reader of the tree then reads an empty list - the popup gate,
 * the recorder's label at a point, the page - so the walk was paying for a list nobody could use, at
 * [TREE_NEEDED_MS] for the whole of every run and every teach: up to four hundred nodes, one binder call
 * per child, on the thread the events arrive on. A minute is still often enough to notice a game that
 * starts offering nodes, because the walk is what re-learns the verdict - one that finds anything puts the
 * fast cadence back by itself.
 */
private const val TREE_EMPTY_MS = 60_000L

/**
 * Which cadence applies to one walk, from the three facts the caller already has.
 *
 * Pure and internal so the order can be asserted without a service, a phone or an event: the order is
 * the whole fix - a state change outranks the empty verdict, which outranks the run, which outranks idle.
 */
internal fun treeGapMs(stateChanged: Boolean, offersNothing: Boolean, needed: Boolean): Long = when {
    stateChanged -> TREE_NEEDED_MS
    offersNothing -> TREE_EMPTY_MS
    needed -> TREE_NEEDED_MS
    else -> TREE_IDLE_MS
}

class FishAccessibilityService : AccessibilityService() {

    /** One background thread for every frame this service decodes, diffed in order. */
    private var frameThread: android.os.HandlerThread? = null
    private var frameHandler: android.os.Handler? = null

    /** The thread the service's own callbacks arrive on, for the one post a nudged press needs. */
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    private fun frameExecutor(): android.os.Handler {
        val existing = frameHandler
        if (existing != null) return existing
        val thread = android.os.HandlerThread("fishbot-frames").apply { start() }
        val handler = android.os.Handler(thread.looper)
        frameThread = thread
        frameHandler = handler
        return handler
    }

    private fun stopFrameThread() {
        val t = frameThread
        t?.quitSafely()
        // Join before anything it reads is recycled: a frame still in flight touches both.
        runCatching { t?.join(400) }
        frameThread = null
        frameHandler = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        // Before any other work: if this service could ever sit in front of his input, it goes
        // away. Nothing is read, nothing is recorded, nothing is dispatched while it is unsafe.
        if (!inputIsSafe()) {
            disableSelf()
            return
        }
        instance = this
        // The game's own profile decides when a session starts, so it is read before any event.
        GameProfiles.load(this)
        Log.i(TAG, "FishAccessibilityService connected")
    }

    /**
     * Test seam: takes the connection the framework gives this service.
     *
     * onServiceConnected is protected, so a unit test cannot reach the code that needs a connected
     * service without a way in - and a pick made with no service connected is refused and cleared,
     * which is correct and cannot be asserted from outside. This does exactly what the framework
     * does and nothing else. Internal, like TreeSnapshot.seedForTest, so it is not part of the
     * app's own surface.
     */
    internal fun connectForTest() {
        onServiceConnected()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // A configuration change can turn touch exploration on under us; check again immediately.
        if (!inputIsSafe()) disableSelf()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            handleEvent(event)
        } catch (e: Throwable) {
            // A single malformed event must never take the service down with it.
            SafetyLog.write(this, "event skipped: ${e.message}")
        }
    }

    private var lastTreeAt = 0L

    /** One walk at a time: see [walkTree]. */
    private val treeWalk = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Keeps one bounded picture of the tree for the diagnostic page. Reading only: it never taps,
     * never records and never holds a bitmap.
     */
    private fun snapshotTree(pkg: String?, stateChanged: Boolean = false) {
        if (pkg == null || pkg == this.packageName) return
        val now = android.os.SystemClock.elapsedRealtime()
        // Two cadences, and a third for a tree with nothing to say. A run presses on the popup gate,
        // which reads this tree per press, and a recording reads labels off it as he presses - both want
        // it as fresh as the throttle allows. Nothing else does: the names he is offered while teaching
        // accept a tree up to five minutes old, so an idle phone with a game animating does not need a
        // walk every second and a half.
        //
        // A package whose tree was measured as offering nothing gets the slowest cadence of the three:
        // its list is empty, every reader of it gets nothing, and on this game that is the normal case.
        // The verdict is learned by the walk itself, so a game that starts offering nodes is back on the
        // fast cadence on the first walk that finds one.
        // A window state change is the one moment a new tree can appear - the game's web shop, a rate
        // dialog, an Android dialog owned by the game - and the empty verdict was checked before this,
        // so during every run the new window waited out a whole minute on the old empty tree. The popup
        // gate reads that tree per press and refuses anything over two seconds old, so it answered
        // "unknown" and a press that opened a sheet asking for money was written as landed. The order
        // is the fix: a state change first, then the empty verdict, then the run, then idle.
        //
        // The cadence is read before the page rule, not after it. This is called on every content change
        // of whatever is in front, and on his game that is sixty a second - and the page rule below asks
        // AutoRecord.gamePackage and then isTheGamePackage, which builds the game's whole package family
        // on every call: a preference read, a list, a distinct() and another list. A hundred and twenty
        // of those a second on the thread that dispatches presses, to answer a question the throttle
        // already answers sixty times less often. Nothing is stamped by returning here, so a refused
        // walk still leaves the next content change to walk at its own cadence.
        val needed = someoneNeedsTheTree()
        val gap = treeGapMs(
            stateChanged = stateChanged,
            offersNothing = TreeSnapshot.offersNothing(pkg, now),
            needed = needed
        )
        if (now - lastTreeAt < gap) return
        // Only the game's own page is read. The walk feeds the names offered while teaching and the
        // popup gate's per-press read, and both are about that screen - and the teaching page opens
        // before the teach starts, so gating on "a run or a teach is active" left the names empty
        // exactly when he needed them. The cadence above is what keeps an idle phone cheap.
        val gamePackage = AutoRecord.gamePackage(this)
        val page = AccessReads.pageOf(pkg, packageName, gamePackage) { AutoRecord.isTheGamePackage(this, it) }
        // The guess is not the page: see AccessReads.mayWalkTree. With no game package known, every app
        // that is not ours is the game's page, so this walk read his messages and his browser too.
        if (!AccessReads.mayWalkTree(
                page,
                gameKnown = gamePackage.isNotBlank(),
                aimed = needed,
                phoneSaysGame = phoneCallsItAGame(pkg)
            )
        ) return
        lastTreeAt = now
        walkTree(pkg)
    }

    /**
     * Whether anything is reading the tree right now.
     *
     * A run reads it per press through [PopupGate.purchaseOffered], and a recording reads labels off it
     * as he presses. With neither, the walk is only there for the page and for the names offered at
     * teach time, and the slow cadence covers both.
     */
    private fun someoneNeedsTheTree(): Boolean = TapGate.runActive || EventRecorder.active

    /**
     * One walk, and never two at once.
     *
     * The walk is bounded - four hundred nodes, thirty deep - but it is still work on whatever thread
     * calls it, and two callers exist: the event callback on the main thread and the capture thread
     * asking for one at the start of a run. [treeWalk] makes the second one a no-op instead of a second
     * walk over the same screen: the tree that is being built right now is the answer either is looking
     * for, and it lands when that walk finishes.
     */
    private fun walkTree(pkg: String) {
        // The page rule, inside the walk itself and not only at the door that asks it: a walk is the
        // game's tree and nothing else, and this is the one line every caller passes. [AccessReads]
        // says it - "on the game's page, and nowhere else" - and one door below was opened without it.
        // The three facts that make an unknown game's page the game's own are asked here too, so a
        // door added later cannot walk another app by skipping them: see AccessReads.mayWalkTree.
        if (!AccessReads.mayWalkTree(
                pageOf(pkg),
                gameKnown = AutoRecord.gamePackage(this).isNotBlank(),
                aimed = someoneNeedsTheTree(),
                phoneSaysGame = phoneCallsItAGame(pkg)
            )
        ) return
        if (!treeWalk.compareAndSet(false, true)) return
        try {
            TreeSnapshot.capture(this, pkg)
        } finally {
            treeWalk.set(false)
        }
    }

    /**
     * Walks the tree now, whatever the throttle says, for a run that is about to start.
     *
     * A run reads the popup gate on its first press, and the gate answers from this tree. Without this
     * the tree could be up to a second and a half old at the moment the first press leaves - the run
     * starts blind, and a purchase sheet already on the screen is not seen.
     *
     * It is posted to the main thread rather than walking from the capture thread: the walk asks the
     * framework for the root window, and every other walk in this service happens on main. It does not
     * wait for the throttle - [lastTreeAt] is moved forward first, so the next content change does not
     * walk again on top of it - and it does not wait for a walk already in flight either, because the
     * single-flight check drops the second one rather than queueing it. A walk that is running now is
     * the freshest answer either caller could get, and it finishes in the walk's own time, not a
     * throttle window.
     */
    fun walkTreeNow() {
        // The package in front NOW, not the last app that came to the front: the walk reads
        // [android.accessibilityservice.AccessibilityService.getRootInActiveWindow], so the name it
        // publishes under has to be the active window's. [lastForegroundPackage] is filtered to exclude
        // our own package - it exists for the bubble, which must not treat our pages as the app - so on
        // our own page it still holds the game. Every run starts from our own page, and both call sites
        // of this function are that moment: the page rule below was asked about the game and answered
        // yes, while the window the walk read was ours, and TreeSnapshot published our rows and buttons
        // as the game's tree - the one snapshot the popup gate, the label at a press and the names
        // offered while teaching all read. With the live answer the walk is skipped here and the
        // game's own window-state change takes it the moment the game is really in front, before the
        // first press and without this call having stamped the throttle.
        val pkg = ForegroundApp.current
        if (pkg.isEmpty() || pkg == this.packageName) return
        // The page rule, before the throttle is stamped: a run starting does not make whatever app is in
        // front the game. This door skipped it, and the package it walks is the last one that came to the
        // front - his messages, a browser, the phone's own dialogs, anything he looked at before pressing
        // play. The walk it made was stored as the game's tree, and that one snapshot is what the popup
        // gate, the label at a press and the names offered while teaching all read: another app's words
        // arrived as the game's screen. A refused walk does not stamp [lastTreeAt] either, so the next
        // content change still walks at its own cadence instead of waiting out a window this call spent
        // on nothing.
        if (!AccessReads.mayWalkTree(
                pageOf(pkg),
                gameKnown = AutoRecord.gamePackage(this).isNotBlank(),
                aimed = someoneNeedsTheTree(),
                phoneSaysGame = phoneCallsItAGame(pkg)
            )
        ) return
        lastTreeAt = android.os.SystemClock.elapsedRealtime()
        main.post { walkTree(pkg) }
    }

    /**
     * Whether the phone itself lists this package as a game.
     *
     * The fact that keeps the names offered while teaching on a phone that has not learned its game yet.
     * With no game package known, [AccessReads.pageOf] calls every app that is not ours the game's page -
     * that guess is what lets the first account be taught - and this is an answer about the app rather
     * than about the guess. Read from the package manager, and an app it will not describe is not called
     * a game: a package that is gone or unreadable says nothing about being a game.
     */
    /** The package this run or teach is playing on, while one is live. */
    @Volatile private var sessionPackage = ""

    private fun phoneCallsItAGame(pkg: String?): Boolean = try {
        pkg != null && packageManager.getApplicationInfo(pkg, 0).category ==
            android.content.pm.ApplicationInfo.CATEGORY_GAME
    } catch (t: Throwable) {
        false
    }

    private fun handleEvent(event: AccessibilityEvent?) {
        // The check is repeated here so the service can never stay in front of input for more
        // than a moment.
        if (!inputIsSafe()) {
            disableSelf()
            return
        }
        // The touch-interaction events say a finger touched the screen, and nothing else: no
        // coordinates, no interception, nothing in the path of the touch. The frames either side
        // of that moment are diffed to find where it happened.
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                // The game coming to the front starts recording; leaving it saves and stops.
                val pkg = event.packageName?.toString()
                // Every app switch, ours included: the bubble gets out of the way over our own
                // pages and comes back the moment he leaves them, whichever way he left.
                // A window-state change is reported for system surfaces too - the side-gesture pad, a
                // keyboard, the system UI - and taking those as "the app in front" made the page say the
                // game was not in front while the capture was reading it. Only an app he could open counts.
                if (pkg != null && !com.fishbot.record.AutoRecord.isSystemSurface(this, pkg)) {
                    ForegroundApp.set(pkg)
                }
                // The same test as the line above, for the same reason: the field is what the page
                // offers «اعتمدها كلعبة» from, and adopting a keyboard writes it in as the game for good,
                // because learning refuses to overwrite. A keyboard or the side pad is not what the
                // service saw him in - it is what sat over it.
                if (pkg != null && pkg != this.packageName &&
                    !com.fishbot.record.AutoRecord.isSystemSurface(this, pkg)
                ) {
                    lastForegroundPackage = pkg
                    AutoRecord.onForegroundPackage(this, pkg)
                    // A session can learn the game's package here, and the account read must not go on
                    // naming the old one.
                    gamePackageRead = ""
                }
                // A window state change: a new tree can be here, so the empty verdict does not hold it
                // back for a minute.
                snapshotTree(pkg, stateChanged = true)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // The page he reads is filled while the game is in front, so it is refreshed here
                // too, throttled, and only for an app that is not ours.
                snapshotTree(event.packageName?.toString())
            }
            // Both touch branches belong to recording only. They used to run before the recording
            // guard below, so every finger lift anywhere on the phone took a full screenshot with
            // force = true - which skips the throttle - and ran its decode on the frame thread,
            // with the accessibility service enabled for good. Nothing is recording most of the
            // time, and a screenshot per touch is real work for no answer.
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START -> {
                // Counted before the recording gate: a touch the service received while nothing was
                // recording is not a touch the phone failed to deliver, and the summary has to be able to
                // tell those apart. It is a session's count, though, not the day's: a touch after the
                // teach has ended is his finger on this app, and counting it made every teach read as if
                // it had lost the presses he made afterwards.
                // And only while the game is in front, on the same rule the click counter below applies.
                // The service has no package filter, so it is handed touches from every app: pulling the
                // shade or taking a call during a teach reported his touches there as presses the teach
                // had lost, and the gap between the two numbers grew with everything he did on the phone.
                // inTheGame answers true when the app cannot tell, so an unknown package still counts.
                RecordDiag.onTouch(
                    (com.fishbot.record.AutoRecord.hasTarget() || EventRecorder.active) && inTheGame()
                )
                if (EventRecorder.active) {
                    RecordDiag.touchStarts++
                    LiveStatus.onTouch("لمسة")
                    // A new touch before the last one resolved must not strand the old frame.
                    pendingDiffFrom?.recycle()
                    pendingDiffFrom = EventRecorder.latestFrame()
                }
            }
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_END -> {
                if (EventRecorder.active) {
                    RecordDiag.touchEnds++
                    // The one frame allowed to answer the pending pre-touch frame: this request goes out
                    // after his finger left, so the screen in it is the screen the press produced.
                    captureFrame(force = true, afterTouch = true)
                }
            }
        }

        // Which account the screen is showing: read once per screen change, never per frame.
        if (event != null) {
            val type = event.eventType
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            ) {
                readAccount(event)
            }
        }
        if (event == null || !EventRecorder.active) return

        // Frames come from the service's own screenshot, throttled, so recording no longer needs
        // the capture service running. A frame asked for here never answers a touch: the request goes
        // out on whatever event this is, and on the touch-start event it goes out while his finger is
        // still down - see captureFrame's afterTouch.
        captureFrame()

        // A tap is read from the event, never from the input stream: the clicked node's bounds
        // centre is where the finger went. Nothing is subscribed to and nothing is intercepted.
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED || type == AccessibilityEvent.TYPE_VIEW_SELECTED) {
            RecordDiag.clicks++
            LiveStatus.onTouch("ضغطة")
            val node = event.source ?: return
            try {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                if (!bounds.isEmpty && !inTheGame()) {
                    // Same rule on the node path: a click reported by another app is not a step.
                    //
                    // And when a game is already learned and it is not the app he just pressed in, that is
                    // the cause - the learned value is wrong - so the line says it and names the door that
                    // fixes it. «دوسة بره اللعبة» on its own names neither. The value is not rewritten
                    // here: any press in another app during a teach would become the game.
                    val pressed = event.packageName?.toString()
                    val learned = runCatching {
                        com.fishbot.record.AutoRecord.learnedGamePackage(this)
                    }.getOrDefault("")
                    RecordDiag.lastRefusal =
                        if (learned.isNotBlank() && pressed != null && pressed != learned) {
                            "دوسة بره اللعبة — المتعلّم إن اللعبة $learned، وانت دوست في $pressed. " +
                                "افتح «اللي البوت شايفه على الشاشة» واعتمد اللي قدامك كلعبة"
                        } else {
                            "دوسة بره اللعبة — مش هتتسجل كخطوة"
                        }
                    LiveStatus.onRefusal(RecordDiag.lastRefusal)
                    SafetyLog.write(this, "click refused: not in the game")
                    // And nothing is learned here, which is the whole point of this branch. A press in
                    // another app during a teach used to be read as the game by this very line, and since
                    // 62f90b58 a stored launcher no longer blocks the write - so a notification that
                    // pulled him into another app for one tap made that app the game for good, and every
                    // press in the real game was refused from then on. The empty family cannot reach this
                    // branch at all: isTheGame answers true when it cannot tell, so the only press that
                    // can learn is the one that lands inside the game, below.
                } else if (!bounds.isEmpty && com.fishbot.safety.TapGate.overlayRefusal(
                        bounds.exactCenterX(), bounds.exactCenterY()
                    ) != null
                ) {
                    // A press on our own panel or bubble is not a step he taught. Our windows are
                    // overlays over the game, so the game is still in front and the click passed the
                    // rule above: the recorder then cut a step at the panel's own coordinates, and that
                    // step's picture is our panel - it can never match, and on playback it benches a row
                    // he taught correctly. TapGate.overlayRefusal is the same answer the press path
                    // already uses for exactly this fact, and the refusal is recorded so a dropped
                    // teach press is visible rather than silent.
                    RecordDiag.lastRefusal = "دوسة على البانل — مش هتتسجل كخطوة"
                    LiveStatus.onRefusal(RecordDiag.lastRefusal)
                    SafetyLog.write(this, "click refused: our own overlay")
                } else if (!bounds.isEmpty) {
                    // The first press of a teach names the game: the app he is pressing in while a teach
                    // is recording is the game by his own act, and it is the only sighting that cannot
                    // be something he happened to have open before this one. Learning it from here is
                    // what makes a build the profile does not name a teach that works, instead of one
                    // where every press is refused as a press outside the game.
                    com.fishbot.record.AutoRecord.learnGamePackage(this, event.packageName?.toString())
                    EventRecorder.onTap(bounds.exactCenterX(), bounds.exactCenterY(), TapSource.CLICK)
                    if (EventRecorder.isIdentityCapture) {
                        val saved = EventRecorder.finishIdentity(this)
                        stopTapCapture()
                        // And the capture that existed for this one press goes with it. A teach that
                        // saved nothing ends here too: it is over either way, and a session left
                        // reading the screen for it is a projection he never asked to keep.
                        runCatching { CaptureService.endIdentityTeach() }
                        Log.i(TAG, if (saved) "account identity saved" else "account identity not saved")
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "could not read the clicked node: ${t.message}")
            } finally {
                try {
                    node.recycle()
                } catch (ignored: Throwable) {
                }
            }
        }
    }

    /** The frame from just before the last touch started, waiting for the frame after it. */
    private var pendingDiffFrom: Bitmap? = null

    /**
     * A touch finished and a fresh frame is in hand: diff it against the frame from before the
     * touch. A compact change is the tap point; anything ambiguous produces no step and says why.
     */
    private fun resolvePendingDiff(after: Bitmap) {
        val before = pendingDiffFrom ?: return
        pendingDiffFrom = null
        try {
            if (!EventRecorder.active) return
            val result = ScreenDiff.changedCentre(before, after)
            if (result.ok && !inTheGame()) {
                // A press on another app is not a step. He presses in the game, then the account banner
                // or the system dialog comes up, and the tap that dismissed it was recorded as a step with
                // its own picture - a row taught with a Google banner in it, four steps that were never
                // the game. Said, not swallowed: the reason is on the page he reads.
                RecordDiag.lastRefusal = "دوسة بره اللعبة — مش هتتسجل كخطوة"
                LiveStatus.onRefusal(RecordDiag.lastRefusal)
                SafetyLog.write(this, "tap refused: not in the game")
                return
            }
            if (result.ok) {
                // One factor per axis, the same rule the runner presses with: this screenshot is not
                // the display's own size, and its two axes are not shrunk by the same amount.
                val scale = resources.displayMetrics.widthPixels.toFloat() / after.width.coerceAtLeast(1)
                val scaleY = resources.displayMetrics.heightPixels.toFloat() / after.height.coerceAtLeast(1)
                RecordDiag.diffsAccepted++
                LiveStatus.onStepSaved()
                EventRecorder.onTap(result.x * scale, result.y * scaleY, TapSource.DIFF)
                // A mechanism line as well: the teach press that landed, not a fault.
                AppLog.write(this, AppLog.Lens.MECHANISM, "tap from screen change at ${result.x},${result.y}")
            } else {
                RecordDiag.lastRefusal = result.note
                LiveStatus.onRefusal(result.note)
                SafetyLog.write(this, "no step from touch: ${result.note}")
            }
        } catch (t: Throwable) {
            RecordDiag.lastRefusal = "diff failed"
            SafetyLog.write(this, "diff failed: ${t.javaClass.simpleName}")
        } finally {
            before.recycle()
        }
    }

    private var lastScreenReadAt = 0L

    /**
     * Both throttles start over.
     *
     * A reading refused while nothing was happening leaves its stamp behind, and the first screen of
     * the session that follows would be skipped by a stamp from before it. The rule in [AccessReads]
     * cannot see a stamp, which is why this is the service's job and it is called at every start.
     */
    fun resetReadClocks() {
        lastScreenReadAt = 0L
        lastTreeAt = 0L
    }

    /**
     * Reads the account the screen shows, from the text the tree offers. One decision per screen:
     * the same texts seen again decide nothing.
     *
     * Our own screens are skipped. This app prints the active account's label, and every row's
     * name, as ordinary text - so its settings page read as if it were the game's screen, and an
     * unconfirmed account could be switched, or a new one created and switched to, while he was
     * looking at our own list. A teach then landed in the wrong account's folder.
     *
     * The check is on the package of the window that changed, not of whatever is on top: the
     * bubble is ours and is always on top during a run, so asking the top window would stop the
     * reading altogether while the game is behind it.
     */
    private fun readAccount(event: AccessibilityEvent?) {
        val fromEvent = try {
            event?.packageName?.toString()
        } catch (t: Throwable) {
            null
        }
        val changed = fromEvent ?: try {
            rootInActiveWindow?.packageName?.toString()
        } catch (t: Throwable) {
            null
        }
        if (changed != null && changed == packageName) return
        // The no-text line is said once per run, so a new run starts with it unsaid.
        if (!EventRecorder.active) noTextSaid = false
        // The throttle first, the rule second. This is called on every content change of whatever is in
        // front - sixty a second on his game - and the rule below reads the page, which asks
        // AutoRecord.gamePackage and isTheGamePackage, and that one builds the game's whole package
        // family per call: a preference read, a list, a distinct() and another list. All of it to answer
        // a question that only matters when a read is due, two and a half times a second.
        //
        // The refusal still comes before the throttle is stamped: a refused read must not leave a
        // timestamp that makes the first screen of the next run look already read. Returning here stamps
        // nothing either, so the rule is asked again the moment the window opens.
        val now = SystemClock.uptimeMillis()
        if (now - lastScreenReadAt < SCREEN_READ_MS) return
        // Whether an account may be read at all, asked before anything is read. AccessReads is that
        // rule and it was written for this call; until now nothing called it, so every content change
        // of whatever app was in front walked up to 300 nodes (throttled to 400ms, for ever, run or
        // no run) for an answer that only decides which folder a teach lands in - and a text from
        // another app could reach AccountResolver and become an account, or switch the active one.
        val runActive = TapGate.runActive
        val teachActive = EventRecorder.active
        // The package this session is on, remembered from the moment it went live: the fact that keeps the
        // first teach's account read working where no game is learned and the phone does not file the game
        // under CATEGORY_GAME. Cleared when neither a run nor a teach is live.
        if (runActive || teachActive) {
            if (changed != null && changed != packageName) sessionPackage = changed
        } else {
            sessionPackage = ""
        }
        // The same three facts the walk asks, and one more: an unknown game is not every app's page.
        if (!AccessReads.mayReadAccount(
                runActive, teachActive, pageOf(changed),
                gameKnown = AutoRecord.gamePackage(this).isNotBlank(),
                phoneSaysGame = phoneCallsItAGame(changed),
                pressPackage = sessionPackage,
                pagePackage = changed ?: ""
            )
        ) return
        lastScreenReadAt = now
        // A walk that can only come back empty is 300 nodes of binder traffic every 400ms, on the
        // thread the events arrive on, for the whole of every run and every teach. TreeSnapshot has
        // already walked this game's tree and recorded what it offered: a tree with no text and
        // nothing clickable is a game that draws its whole screen into one surface, and on that game
        // the account is read from the frame anyway - the crop path below is what answers there. The
        // verdict is learned again by the snapshot walk, so a game that starts offering nodes puts
        // this walk back by itself.
        val texts = if (changed != null && TreeSnapshot.offersNothing(changed)) emptyList() else screenTexts()
        if (texts.isNotEmpty()) {
            // The tree said something, so the screen is its text and no frame is read for it.
            val signature = accountScreenSignature(texts, null) ?: return
            if (!AccountResolver.isNewScreen(signature)) return
            try {
                AccountResolver.observe(this, texts)
            } catch (t: Throwable) {
                SafetyLog.write(this, "account read failed: ${t.javaClass.simpleName}: ${t.message}")
            }
            return
        }
        // Nothing readable anywhere: this game draws its screens as pictures, so the only identity
        // there is, is the taught crop on the frame. With no crop taught for any account there is
        // nothing to recognise, and walking the tree every 400ms to find that out is work for no
        // answer - so the reading is skipped entirely rather than repeated to no effect.
        if (!anyIdentityTaught()) {
            sayNoTextOnce()
            return
        }
        // Before the copy, not after: a full-resolution copy of the screen is two and a half
        // megabytes, and with no taught identity crop the account read throws it away immediately.
        if (!AccountResolver.needsFrame(this)) return
        val frame = EventRecorder.latestFrame() ?: return
        try {
            val signature = accountScreenSignature(emptyList(), ScreenDiff.signature(frame)) ?: return
            // The throttle stays. This is the other half of it: the same screen photographed twice
            // is not a new screen, and reading the crop on every frame is how a 400ms throttle turns
            // into four expensive reads a second.
            if (sameAccountScreen(lastAccountScreen, signature)) return
            lastAccountScreen = signature
            AccountResolver.observeFrame(this, frame)
        } catch (t: Throwable) {
            SafetyLog.write(this, "account read failed: ${t.javaClass.simpleName}: ${t.message}")
        } finally {
            frame.recycle()
        }
    }

    /** The game's package, as AutoRecord would name it, kept until a window change may have taught another. */
    @Volatile
    private var gamePackageRead = ""

    /**
     * The page an event's package is, for [AccessReads].
     *
     * An empty answer is not cached: on a phone that has not learned its game yet, the read is a
     * preference lookup and the answer can change the moment a session learns the package.
     */
    private fun pageOf(pkg: String?): AccessReads.Page =
        AccessReads.pageOf(pkg, packageName, gamePackageReadOrNow()) { AutoRecord.isTheGamePackage(this, it) }

    private fun gamePackageReadOrNow(): String {
        val cached = gamePackageRead
        if (cached.isNotEmpty()) return cached
        val read = runCatching { AutoRecord.gamePackage(this) }.getOrDefault("")
        if (read.isNotEmpty()) gamePackageRead = read
        return read
    }

    /** The last screen the account crop was read from, when that screen had no text to name it. */
    private var lastAccountScreen: String? = null

    /** Said once per run: on this game every screen is a picture, and that is not a fault. */
    private var noTextSaid = false

    private fun sayNoTextOnce() {
        if (noTextSaid) return
        noTextSaid = true
        LiveStatus.onRefusal(NO_TEXT_LINE)
    }

    /** True when some account has a crop taught from a screen, so there is something to recognise. */
    private fun anyIdentityTaught(): Boolean {
        for (n in 1..AccountStore.count(this)) {
            if (AccountStore.identityFromScreen(this, "acc$n")) return true
        }
        return false
    }

    /** Every piece of text the current screen exposes, capped so a huge tree cannot stall us. */
    private fun screenTexts(): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = ArrayList<String>(64)
        val queue = ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < SCREEN_NODE_LIMIT) {
            val node = queue.removeFirst()
            visited++
            try {
                node.text?.toString()?.let { out.add(it) }
                node.contentDescription?.toString()?.let { out.add(it) }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            } finally {
                // Every node handed out by the framework is released again. This runs every 400ms
                // while a session records, and an unreleased node is a leak the framework cannot
                // take back: 300 of them per tick is how a long session ran out of memory.
                @Suppress("DEPRECATION")
                runCatching { node.recycle() }
            }
        }
        return out
    }

    /** True when the service can actually see the screen it is asked to record. */
    fun canRecordFrames(): Boolean = Build.VERSION.SDK_INT >= 30

    /** True when a press may leave: the game is the app in front, or the app cannot tell. */
    private fun inTheGame(): Boolean {
        // The whole family, not one id: a game listed under a regional package is still the game, and
        // this is the check that decides whether any press leaves at all.
        val games = runCatching { AutoRecord.gamePackages(this) }.getOrDefault(emptyList())
        return isTheGame(ForegroundApp.current, games)
    }

    private var lastFrameAt = 0L

    private fun captureFrame(
        force: Boolean = false,
        retried: Boolean = false,
        /**
         * This frame was asked for after the touch ended, so it may answer the pre-touch frame.
         *
         * Only the touch-end request sets it. Every other frame - the throttled one every event asks
         * for, which on the touch-start event goes out at the moment his finger lands - must not: it
         * is a picture of the screen before the press took effect, and resolving the diff with it lost
         * the press it was resolving. On a game that draws its own buttons and reports no nodes, the
         * touch-start event is the only thing asking for frames, so the throttle is free every time and
         * this is the ordinary case rather than a rare race: a game that shows nothing at touch-down
         * answered «no change» and the press was refused with a line, and a game that does show it gave
         * the step a centre read off a half-transitioned screen. The touch-end frame then had no frame
         * left to resolve, so the press that was actually made was the one that never became a step.
         */
        afterTouch: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT < 30) return
        val now = SystemClock.uptimeMillis()
        // Faster while recording, so a quick tap cannot fall between two frames; slower otherwise.
        val interval = if (EventRecorder.active) FRAME_INTERVAL_RECORDING_MS else FRAME_INTERVAL_MS
        if (!force && now - lastFrameAt < interval) return
        lastFrameAt = now
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                // The screenshot arrives on a thread of our own: decoding the hardware buffer, copying
                // the frame and diffing it are the three most expensive things this app does, and
                // none of them belongs on the thread that draws the screen.
                frameExecutor()::post,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        val buffer = result.hardwareBuffer
                        var wrapped: Bitmap? = null
                        var soft: Bitmap? = null
                        try {
                            wrapped = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            val full = wrapped?.copy(Bitmap.Config.ARGB_8888, false) ?: return
                            soft = full
                            // Half width, which is the unit the projection path already feeds. The
                            // matcher assumes a taught picture is in run-frame units, and a picture
                            // cropped from a full-width frame is twice the size of one cropped from the
                            // projection - so the same-size match was impossible for any step taught
                            // from this source, and only the half-scale route could find them. Every
                            // taught picture now comes from the same units, so the size guesses the
                            // matcher tries are a fallback again instead of a tax on every look.
                            //
                            // It is also the memory: a full-screen ARGB copy is 10.4 MB at this screen
                            // size, and this path made one every 340ms plus a second copy for the diff.
                            // A quarter of the pixels, before either copy, is what keeps a 2 GB phone
                            // out of an OOM loop while he is teaching.
                            val frame = Bitmap.createScaledBitmap(
                                full,
                                (full.width / 2).coerceAtLeast(1),
                                (full.height / 2).coerceAtLeast(1),
                                true
                            )
                            if (frame !== full) {
                                @Suppress("DEPRECATION")
                                runCatching { full.recycle() }
                                soft = frame
                            }
                            val screenW = resources.displayMetrics.widthPixels.toFloat()
                            val screenH = resources.displayMetrics.heightPixels.toFloat()
                            RecordDiag.frames++
                            // One factor per axis: this screenshot is not the display's own size, and
                            // its two axes need not be shrunk by the same amount.
                            EventRecorder.onFrame(
                                frame, System.currentTimeMillis(),
                                if (frame.width > 0) screenW / frame.width else 1f,
                                if (frame.height > 0) screenH / frame.height else 0f
                            )
                            // The pre-touch frame is answered by the touch-end frame and by nothing else:
                            // see afterTouch above for what answering it here cost.
                            if (afterTouch) resolvePendingDiff(frame)
                        } catch (t: Throwable) {
                            // Logcat is the one channel he cannot read on the phone, and a frame
                            // that never arrived is why a recording comes out short: it goes to the
                            // app's own log as well.
                            SafetyLog.write(
                                this@FishAccessibilityService,
                                "recording frame failed: ${t.javaClass.simpleName}: ${t.message}"
                            )
                            Log.w(TAG, "frame failed: ${t.message}")
                        } finally {
                            // Both bitmaps are ours and both are released: the hardware wrapper
                            // holds the buffer, and the software copy is a full-screen ARGB bitmap
                            // that used to be dropped on every frame, once every 400ms.
                            @Suppress("DEPRECATION")
                            runCatching { soft?.recycle() }
                            @Suppress("DEPRECATION")
                            runCatching { wrapped?.recycle() }
                            try {
                                buffer.close()
                            } catch (ignored: Throwable) {
                            }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        // The system's own reason, in his words and with its number: this is the one
                        // line that separates "the screen is protected" from "we asked too often"
                        // from "the service lost its access", and it belongs on the screen.
                        val meaning = screenshotRefusalLine(errorCode)
                        LiveStatus.onCaptureRefused(errorCode, meaning)
                        // Every refusal is logged: one silent failure is how a whole session looks
                        // like it never happened.
                        Log.w(TAG, "screenshot refused, code $errorCode")
                        SafetyLog.write(
                            this@FishAccessibilityService,
                            "frame capture refused: $errorCode — $meaning"
                        )
                        // A touch's after-frame cannot wait for the throttle - the picture has to be taken
                        // after the tap - so it is asked for at once, and a quick second tap asks sooner than
                        // the system's own floor and is refused with 3. That tap's step was lost with only
                        // this line to show for it: one retry goes out a floor later, which is the first
                        // moment the system will answer. Once, so a refusal that is not about timing cannot
                        // become a loop.
                        if (errorCode == SCREENSHOT_INTERVAL_TOO_SHORT && force && !retried) {
                            main.postDelayed({
                                if (pendingDiffFrom != null && EventRecorder.active) {
                                    // The same after-touch request, one floor later: the retry is still the
                                    // frame that answers the press, so it keeps the right to resolve it.
                                    captureFrame(force = true, retried = true, afterTouch = true)
                                }
                            }, FRAME_INTERVAL_RECORDING_MS)
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            Log.w(TAG, "screenshot unavailable: ${t.message}")
        }
    }

    /**
     * True only while this service is purely a reader. Touch exploration, key filtering, motion
     * event delivery and gesture injection are all input capture, and his phone must never be in
     * that state again: any of them turns the service off at once.
     */
    private fun inputIsSafe(): Boolean {
        return try {
            val manager = getSystemService(AccessibilityManager::class.java)
            if (manager != null && manager.isTouchExplorationEnabled) {
                val reason = "touch exploration is on"
                Log.w(TAG, "safety: $reason, disabling the service")
                SafetyLog.write(this, "service disabled: $reason")
                return false
            }
            val info = serviceInfo
            if (info != null) {
                val forbidden = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                    AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS or
                    AccessibilityServiceInfo.FLAG_SEND_MOTION_EVENTS
                if ((info.flags and forbidden) != 0) {
                    val reason = "service flags ask for input: 0x%02X".format(info.flags and forbidden)
                    Log.w(TAG, "safety: $reason, disabling the service")
                    SafetyLog.write(this, "service disabled: $reason")
                    return false
                }
            }
            true
        } catch (t: Throwable) {
            // Fail closed. A state that cannot be read is not evidence that the service is safe,
            // and the old answer here - keep it on - meant any exception left it running with
            // whatever flags it had.
            Log.w(TAG, "safety: could not read service state: ${t.message}")
            SafetyLog.write(this, "state unreadable, service disabled: ${t.javaClass.simpleName}: ${t.message}")
            false
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        // The app's hands are gone: every press and every read of the screen goes through this service, so a
        // run that is still live presses nothing and its step times out - and the record blames the step for a
        // service that was switched off.
        runCatching { CaptureService.onAccessibilityLost() }
        // The overlay outlives nothing: the service dying used to leave its marker window attached.
        runCatching { hideMarkers() }
        stopFrameThread()
        // The frame thread read pendingDiffFrom; it is joined before that bitmap is recycled.
        pendingDiffFrom?.recycle()
        pendingDiffFrom = null
        if (instance === this) instance = null
        super.onDestroy()
    }

    private var tapCapture = false

    /** The last app other than this one that came to the front, so the game can be learned. */
    @Volatile
    var lastForegroundPackage: String? = null
    private var markerOverlay: TapMarkerOverlay? = null

    /**
     * Records where he taps without ever taking the tap away from the game. From Android 13 the
     * service can subscribe to touchscreen motion events and still let them through; on older
     * versions there is no pass-through observation, so recording says so instead of stealing input.
     */
    /**
     * Recording needs two feeds: taps and frames. Taps come from accessibility click events and
     * frames from this service's own screenshot, so recording works on any version that can take
     * a screenshot, and it never subscribes to input. Returns false only when neither feed can
     * work, so the page can say so instead of showing "recording".
     */
    fun startTapCapture(requireFrames: Boolean = true): Boolean {
        // The session's first screen must not be skipped by a stamp left over from before it.
        resetReadClocks()
        if (tapCapture) return !requireFrames || canRecordFrames()
        if (requireFrames && !canRecordFrames()) {
            SafetyLog.write(this, "recording refused: screenshots need Android 11 or newer")
            return false
        }
        showMarkers()
        tapCapture = true
        return true
    }

    fun stopTapCapture() {
        tapCapture = false
        // The frame a touch is compared against is full resolution, and a session that stops
        // between a touch starting and its result arriving used to hold it until the next touch or
        // until the service died. Stopping the session is the end of the touch, so it goes back now.
        pendingDiffFrom?.recycle()
        pendingDiffFrom = null
        hideMarkers()
    }

    // The service does not subscribe to motion events, and it has no handler for them at all:
    // nothing here can ever be in the path of a touch. Reading the screen is done with
    // accessibility events and screenshots only.

    /** A pass-through layer that only paints the tap markers; it never receives touches. */
    private fun showMarkers() {
        if (markerOverlay != null) return
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager
        val overlay = TapMarkerOverlay(this)
        val params = OverlayWindows.marker()
        try {
            manager.addView(overlay, params)
            markerOverlay = overlay
        } catch (e: Exception) {
            Log.w(TAG, "marker overlay failed: ${e.message}")
        }
    }

    private fun hideMarkers() {
        val overlay = markerOverlay ?: return
        markerOverlay = null
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(overlay)
        } catch (e: Exception) {
            Log.w(TAG, "marker overlay remove failed: ${e.message}")
        }
    }

    fun swipe(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        durationMs: Long? = null,
        callback: ((Boolean) -> Unit)? = null
    ): Boolean {
        // The one gate every gesture passes, as one decision rather than four checks in a row.
        // Monitor mode, a stopped run, the autopilot switch, the app's own windows and the app in
        // front all refuse here, and which of them refused is a name now, so a test can ask and the
        // log says why. A swipe has no ticket clearance to show, so it does not ask for one: null is
        // "nothing asked", not "asked and refused".
        // The state a gesture is judged on, read fresh. Read twice: once now, and once when a press that
        // had to wait for the bubble has its turn - see the queued dispatch below.
        fun pressNow() = TapRule.Press(
            x1, y1,
            monitorOnly = TapGate.monitorOnly,
            runActive = TapGate.runActive,
            cleared = null,
            autopilot = CaptureService.isAutopilotOn(),
            // At the point the gesture starts: a swipe that begins inside the bubble is the
            // bubble's, and one that begins on the panel is the panel's.
            overlay = TapGate.overlayRefusal(x1, y1),
            foreground = ForegroundApp.current,
            theGame = inTheGame()
        )
        val press = pressNow()
        val verdict = TapRule.judge(press)
        if (!verdict.allowed) {
            // A press that set the moved-window flag and is refused before it leaves has no effect
            // reading to consume it: left set, it would mark the next press unchecked. The tap path
            // sets the flag and hands the gesture here, so this is where it is dropped.
            TapGate.takePressMovedOurWindow()
            return refuse(verdict, press)
        }
        val duration = durationMs ?: BotConfigLoader.load(this).swipeDurationMs
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        // The marker layer is attached for a recording session and nothing else, so a marker here is
        // the recording path asking: it draws the dot he never saw, at the point the gesture started
        // and at the point it ended when it moved. Posted, because add() invalidates a view.
        markerOverlay?.let { overlay ->
            for (point in markerPoints(x1, y1, x2, y2)) {
                overlay.post { overlay.add(point[0], point[1]) }
            }
        }
        // A press that lands on the bubble never reaches the game: the bubble is touchable - it is his
        // stop button - and it is the window on top at that point. The press is then lost, and the
        // dead-tap watchdog reads a lost press as a run that stopped working. So the bubble gets out of
        // the way of its own press, and the press goes through where the step asked for it.
        val target = Rect(
            minOf(x1, x2).toInt(),
            minOf(y1, y2).toInt(),
            maxOf(x1, x2).toInt(),
            maxOf(y1, y2).toInt()
        )
        val moveSettleMs = if (BubbleService.clearOfGesture(target)) MOVE_SETTLE_MS else 0L
        // Said out loud for the effect reading: our own window moved under this press, so the frame
        // before it and the frame after it differ for a reason that is not the game.
        if (moveSettleMs > 0L) TapGate.notePressMovedOurWindow()
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val dispatch = {
            // The two records of a press that left, and both of them here rather than beside the
            // judgement: a press the bubble had to move off waits, and a press that is refused when its
            // turn comes writes a refusal and no gesture. Written before the wait, the line said "gesture:
            // tap" for a finger that never moved - the log read as the bot pressing after he had stopped
            // it, which is the one thing it must never look like - and the stamp told the idle watchdog
            // and the rate limit that a press had gone out.
        // The mechanism lens, not safety.log. This line is written on every gesture, and safety.log is
        // 64KB with one previous copy - about eight hundred lines - so the presses alone wrapped it in
        // twenty to thirty minutes of play and pushed the refusals out of the file that exists to explain
        // them. It is also the wrong file: the ledger already writes a line per attempt with its outcome,
        // and the presses that failed have their own lines. A mechanism fact belongs where it can be
        // folded away, and the fault budget stays for faults.
            AppLog.write(
                this,
                AppLog.Lens.MECHANISM,
                "gesture: ${if (x1 == x2 && y1 == y2) "tap" else "swipe"} " +
                    "(${x1.toInt()},${y1.toInt()})->(${x2.toInt()},${y2.toInt()}) " +
                    "${duration}ms account=${AccountStore.activeLabel(this)}"
            )
            val taken = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    callback?.invoke(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    callback?.invoke(false)
                }
            }, null)
            // The two things that mean "a gesture left", written together and only after Android has
            // answered. The count is what the wire test asks about; the stamp is what the rate limit
            // and the idle check read, and both used to be written as if the press had gone out before
            // the call was even made. A gesture Android refuses therefore stamped a press that never
            // happened: the 700ms floor held the next press back for a press the game never saw, and
            // the idle check read the silence after it as "we pressed a moment ago" instead of as an
            // idle screen. A refusal has its own line below; it does not get to claim a press went out.
            if (taken) {
                TapGate.lastDispatchAt = SystemClock.elapsedRealtime()
                TapGate.gestureLeaving()
            }
            // The one press that left no record of its own. Android answers false when it will not take
            // the gesture - the service is not connected, another gesture is still in flight - and no
            // callback follows, so the press is neither completed nor cancelled: the "gesture:" line
            // above reads as a press that left, and the run's own stop says only that the tap was
            // refused. Said here, where the answer is known, so a log showing a press and no outcome can
            // be told from a press that did nothing.
            if (!taken) {
                SafetyLog.write(this, dispatchRefusedLine(x1.toInt(), y1.toInt()))
                // And the word the runner reads: the gate cleared this press and the system refused it,
                // which is a different sentence from "something refused the tap".
                TapGate.lastTapRefusal = TapGate.NOT_TAKEN
                // And the caller is told, because no callback will ever come for a gesture Android did
                // not take: the run would read the previous press's answer as this one's, and a press
                // that never left would be settled as one that finished.
                callback?.invoke(false)
                // The flag this press set when the bubble was moved out of its way goes with it: it is
                // read by the effect reading of a press that executed, and a press that never left has
                // no reading to read it - so left standing it would mark the next press unchecked.
                TapGate.takePressMovedOurWindow()
            }
            taken
        }
        if (moveSettleMs <= 0L) return dispatch()
        // The bubble had to move, and the move lands on the next window traversal. The press waits for
        // that traversal rather than being dispatched at a bubble that is still where it was. The
        // return is true because the press is queued, not because a finger has already moved.
        main.postDelayed({
            // Judged again, on the state the phone is in when the finger would actually move. The wait is
            // short, but the bubble that just moved off the press is also his stop button, so those
            // milliseconds are exactly when he may press it - and a gesture that leaves after the bot was
            // stopped is the one thing every gate on this path exists to prevent. The first judgement
            // cannot answer for the second: it was taken before the wait.
            val again = pressNow()
            val verdictNow = TapRule.judge(again)
            if (verdictNow.allowed) {
                dispatch()
            } else {
                // The press was answered true when it was queued, and this is its only outcome: the
                // caller is told before the refusal returns, or the run settles the press on whatever
                // the gesture before it answered.
                callback?.invoke(false)
                // Same as the dispatch Android refused: this press moved the bubble and never left, so
                // the flag it set has no reading of its own to consume it.
                TapGate.takePressMovedOurWindow()
                refuse(verdictNow, again)
            }
        }, moveSettleMs)
        return true
    }

    // The volume-key stop is gone. It could only ever fire if this service asked for
    // FLAG_REQUEST_FILTER_KEY_EVENTS, and accessibility_config.xml refuses key filtering on
    // purpose: the service must not sit in front of the keyboard. A stop path that cannot work
    // without taking his keys is not a stop path, so the documented choice wins and the code goes.
    // Every stop that does work stays: the notification button, the bubble, and the overlay's own
    // stop, all through CaptureService.abortRun / abortFromUserTouch.


    /**
     * Taps the screen.
     *
     * A profile flow decides what it is allowed to touch by its own steps; there is no fishing
     * number in front of this any more. The catch-limit gate that used to sit here could never
     * close - nothing in the app ever counted a catch - so it was removed rather than left looking
     * like a promise.
     */
    fun tap(
        x: Float,
        y: Float,
        durationMs: Long? = null,
        /**
         * The phone's own answer about the gesture, when the caller wants it.
         *
         * The Boolean this function returns means one thing: the gate cleared the press and the gesture was handed
         * to the system. Whether the system then completed it is a different fact, and it arrives later - a cancelled
         * gesture is what Android does when a finger touches during it, the screen locks, or another gesture starts.
         * Null keeps every existing caller exactly as it was.
         */
        callback: ((Boolean) -> Unit)? = null
    ): Boolean {
        // One decision, computed once and acted on once. The guard's clearance is asked here and
        // nowhere else, because a tap is the only gesture the guard clears.
        var press = tapPress(x, y, TapGate.overlayRefusal(x, y))
        var verdict = TapRule.judge(press)
        // Whether this press is the one that made the bubble move. Held out here because the press
        // that leaves below has to be told about it: a screen the app itself just moved is not the
        // screen this press is read against.
        var moved = false
        if (verdict == TapRule.Verdict.BUBBLE) {
            // A press inside the bubble never reaches the game - Android gives the touch to whichever
            // touchable window is on top, and the bubble is his stop button - so the bubble gets out of
            // the way of its own press and the press is judged again where it now is. This is the only
            // refusal with a side effect, which is why it is the last one judged.
            moved = BubbleService.instance?.moveOffPress(x, y) == true
            if (moved) {
                SafetyLog.write(this, "tap: the bubble was moved off the press at ($x,$y)")
                press = tapPress(x, y, null)
                verdict = TapRule.judge(press)
            }
        }
        if (!verdict.allowed) return refuse(verdict, press)
        TapGate.lastTapRefusal = ""
        val duration = durationMs ?: BotConfigLoader.load(this).tapDurationMs
        if (moved) {
            // The bubble's window lands on the next traversal, so the press waits for it instead of
            // leaving at a box the bubble may still be sitting in - a touch there is his stop button,
            // and the run ends on the bot's own press. The press also says the screen under it moved,
            // so the effect reading does not take the app's own move for something the press changed
            // in the game.
            //
            // This is the path the runner's presses take: the guard's verdict is asked here first, so
            // the bubble has already moved by the time swipe() reads it - swipe's own clearOfGesture
            // answers "already clear", skips its settle, and never learns that this press moved
            // anything. That is why the wait and the word belong here and not only there.
            TapGate.notePressMovedOurWindow()
            main.postDelayed({ swipe(x, y, x, y, duration, callback) }, MOVE_SETTLE_MS)
            return true
        }
        return swipe(x, y, x, y, duration, callback)
    }

    /** Everything the tap's verdict depends on, read once. */
    private fun tapPress(x: Float, y: Float, overlay: String?): TapRule.Press = TapRule.Press(
        x, y,
        monitorOnly = TapGate.monitorOnly,
        runActive = TapGate.runActive,
        cleared = TapGate.guardCovers(x, y),
        autopilot = CaptureService.isAutopilotOn(),
        overlay = overlay,
        foreground = ForegroundApp.current,
        theGame = inTheGame()
    )

    /**
     * A press that will not leave: one line, one word, and his own line when it is his to fix.
     *
     * Written here rather than at each refusal so no refusal can be refused silently, which is what
     * the autopilot check did before this - it returned false without a word, and a run that stopped
     * there looked like a run that simply did nothing.
     */
    private fun refuse(verdict: TapRule.Verdict, press: TapRule.Press): Boolean {
        SafetyLog.write(this, TapRule.line(verdict, press))
        TapGate.lastTapRefusal = verdict.refusal
        TapRule.userLine(verdict)?.let { LiveStatus.onRefusal(it) }
        return false
    }

    companion object {
        private const val TAG = "FishBotA11y"

        /** Two frames a second is plenty to crop a step from, and cheap enough to leave running. */
        internal const val FRAME_INTERVAL_MS = 1000L

        /**
         * The points a gesture should mark: where it started, and where it ended when it moved.
         *
         * Pure, so the rule can be tested without a service, a window or a touch. A tap is one point;
         * a swipe is two, in the order they happened.
         */
        internal fun markerPoints(x1: Float, y1: Float, x2: Float, y2: Float): List<FloatArray> =
            if (x1 == x2 && y1 == y2) {
                listOf(floatArrayOf(x1, y1))
            } else {
                listOf(floatArrayOf(x1, y1), floatArrayOf(x2, y2))
            }

        /**
         * The fastest the system will hand over screenshots: a request sooner than 333 ms after the
         * last one is refused with error 1, which this service reports as "asking faster than the
         * system allows".
         *
         * It used to ask every 250 ms while recording, so every other request was refused and the
         * session got fewer frames than it asked for - roughly two a second instead of three, plus a
         * refusal on the status line and a line in logcat for each one. 340 keeps a margin over the
         * floor for the clock the system measures with.
         */
        internal const val FRAME_INTERVAL_RECORDING_MS = 340L

        /**
         * The platform's own code for "you asked again too soon".
         *
         * AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT. Spelled out rather than referenced: it is
         * a constant of the framework, and the number is what [screenshotRefusalLine] already maps to «بطلب صور
         * أسرع من اللي النظام بيسمح بيه».
         */
        internal const val SCREENSHOT_INTERVAL_TOO_SHORT = 3

        /**
         * How long a press waits after the bubble moved out of its way: one window traversal, with a
         * frame of slack. Long enough that the press cannot land on the bubble's old box, short enough
         * that a step does not notice it.
         */
        internal const val MOVE_SETTLE_MS = 64L

        /** How often the screen's account text may be read. */
        private const val SCREEN_READ_MS = 400L

        /** How much of a window tree is walked for text before giving up. */
        private const val SCREEN_NODE_LIMIT = 300

        @Volatile
        var instance: FishAccessibilityService? = null
            private set

        val isConnected: Boolean get() = instance != null

        /**
         * Test seam: drops the connection that [connectForTest] took.
         *
         * [instance] is a static, so a test that connects a service hands every later test in the
         * run a live one - and a live service is what the guard, the recorder and the mode runner
         * check before they act. Without this a suite passes in one order and fails in another.
         * Same seam and same reason as connectForTest; it lives here rather than on the instance
         * because what it clears is the static.
         */
        internal fun disconnectForTest() {
            instance = null
        }
    }

}

/**
 * What a refused screenshot means, in his words, from the platform's own code.
 *
 * The numbers used to be read as if they were a different list: code 3 - which is what a capture
 * asking faster than the system allows gets - was shown as «خدمة Accessibility مش مفعّلة صح», and
 * code 1 as a throttle. Both sentences send him to the wrong place: one to a system setting that is
 * already fine, the other to wait out a throttle that is not happening, while the real answer (a
 * protected window, or lost access) never appears. The platform's list is: 1 internal error,
 * 2 no accessibility access, 3 interval too short, 4 invalid display, 5 invalid window
 * (Android 14+), 6 secure window (Android 14+).
 *
 * The numbers are spelled out rather than referenced through AccessibilityService: 5 and 6 are
 * fields that only exist from Android 14, and a field that is not there on an older phone is a
 * crash rather than a label.
 */
internal fun screenshotRefusalLine(errorCode: Int): String = when (errorCode) {
    1 -> "التصوير وقع من جوه النظام"
    2 -> "خدمة Accessibility مش مفعّلة صح"
    3 -> "بطلب صور أسرع من اللي النظام بيسمح بيه"
    4 -> "الشاشة اللي بحاول أصورها مش موجودة"
    5 -> "النافذة اللي بحاول أصورها مش موجودة"
    6 -> "النافذة دي محمية من التصوير"
    else -> "النظام رفض التصوير"
}

/**
 * What a screen is, for deciding whether the account crop has to be read again.
 *
 * The reader decided that from a hash of the screen's texts alone, and this game exposes none: every
 * screen hashed the same, that hash answered "new" exactly once per service lifetime, and the taught
 * crop was consulted once per process instead of once per screen. Teach account A, switch to B in the
 * game, and the app never looked at the picture again until the service restarted.
 *
 * Text decides when there is text. A screen with none is named by [ScreenDiff.signature], the
 * structure signature the teaching set already writes, so this app has one idea of what a screen
 * looks like and not two. Null is no answer, which is never the same thing as a new screen.
 */
internal fun accountScreenSignature(texts: List<String>, frameSignature: String?): String? =
    if (texts.isNotEmpty()) {
        "text:" + texts.sorted().joinToString("|").hashCode().toString(16)
    } else {
        frameSignature?.takeIf { it.isNotEmpty() }?.let { "frame:$it" }
    }

/**
 * Two of those signatures: the same screen, or not.
 *
 * Text is compared exactly - it either said the same thing or it did not. A picture is compared with
 * [ScreenDiff.sameScreen]'s own tolerance, because the same screen photographed twice differs a
 * little everywhere: an exact hash would call every frame a new screen and read the crop on every one.
 */
internal fun sameAccountScreen(a: String?, b: String?): Boolean {
    if (a == null || b == null) return false
    if (a == b) return true
    if (a.startsWith("text:") || b.startsWith("text:")) return false
    return ScreenDiff.sameScreen(a.removePrefix("frame:"), b.removePrefix("frame:"))
}

/**
 * Said once per run on the status line when the screen has no text at all.
 *
 * Four of the five text-reading paths are silently absent on this game, and a silent absence reads as
 * a bug the next time one of them is expected to work. It says what the bot is doing instead, so it
 * never reads as a failure when the state is normal.
 */
internal const val NO_TEXT_LINE = "الشاشة من غير نص — البوت شغال بالصور بس"

/**
 * Is [front] the game?
 *
 * A blank reading on either side is not evidence of anything, so it allows the press: refusing on it would
 * stop every press on a phone that cannot say which app is in front, and this app has to work on phones
 * that report nothing. A sub-process of the game - `pkg:remote`, which some builds run in - is the game.
 *
 * Pure, so the rule can be tested without a service, a window or a screen.
 */
internal fun isTheGame(front: String, game: String): Boolean = isTheGame(front, listOf(game))

/**
 * True when the app in front is the game, or when it cannot tell - which must never block a run.
 *
 * One id was not enough. A game can be published under more than one package - IGG ships this one as
 * com.igg.castleclash and, for the Arabic store listing, as com.igg.android.castleclasharb - and the
 * comparison is exact, so on a phone that installed the other listing every press was refused and the
 * run stopped with the world-gone reason while the game sat in front of him. The startsWith arm covers
 * the colon suffix Android uses for a secondary user, not a different id, so the family is a list.
 */
internal fun isTheGame(front: String, games: List<String>): Boolean {
    val known = games.filter { it.isNotBlank() }
    if (known.isEmpty() || front.isEmpty()) return true
    return known.any { front == it || front.startsWith("$it:") }
}

/**
 * The line for a gesture Android refused to take.
 *
 * The only press in the app that used to leave nothing behind: `dispatchGesture` answers false when it
 * will not take the gesture, no callback follows, and the "gesture:" line written just before it reads
 * as a press that left. Pure, so the shape of the line - the point, and the fact that no callback comes
 * - can be asserted without a service or a phone.
 */
internal fun dispatchRefusedLine(x: Int, y: Int): String =
    "gesture not taken by the system: tap ($x,$y) — no callback will come, so this press neither completed nor cancelled"
