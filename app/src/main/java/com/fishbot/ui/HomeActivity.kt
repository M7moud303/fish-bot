package com.fishbot.ui

import com.fishbot.R
import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.iosfeel.IosTypography
import com.iosfeel.IosTypography.Style
import java.util.Locale

/**
 * The one screen: what the app is doing right now, three figures, one action worth pressing, and the
 * events he teaches and runs. Everything else lives behind the gear.
 *
 * The shape is fixed: a header card that holds the wordmark, the state and every warning line; a row
 * of three figures; one primary action; then the events. Row actions are secondary by design, so
 * nothing on this screen shouts as loudly as the thing he should press.
 */
/** One height for the three figures and for the bar under them, so the row reads as one rhythm. */
private const val KPI_HEIGHT_DP = Rows.HEIGHT_DP

/**
 * The strip above the pinned 303 card, in dp: one row tall as the card was when he asked for it.
 *
 * It borrowed Rows.HEIGHT_DP, so when the cards went 84 → 56 the strip shrank with them and the card's top edge moved
 * with the strip. His word is that the card stays where it is: 84 is the row height it was measured against, and this
 * constant keeps that measurement while the cards below it take the new one.
 */
private const val TOP_STRIP_DP = 84

/** How much gold the 303 card's glass carries: 24 read as grey over the black field. */
private const val GOLD_GLASS_TINT = 130

class HomeActivity : Activity(), PageHost {

    /**
     * Every screen is built on the context the theme asks for: one night flag, set before anything
     * is inflated, so the first frame is already the right theme.
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(Theme.wrap(newBase))
    }

    // The deck's pages ask the window for the few things a page cannot do itself.
    override val activity: Activity get() = this

    override fun startForResult(intent: Intent, requestCode: Int) {
        @Suppress("DEPRECATION")
        startActivityForResult(intent, requestCode)
    }

    override fun closePage() {
        // A page over home is what closes first: the deck has nothing to close any more.
        if (closeTopOverHome()) return
        deck?.close()
    }

    /** The deck is the transition: no window starts or finishes on a page move. */
    override val inDeck: Boolean get() = true

    /** The deck's settle ends the move; no window finishes on a page over home. */
    override val closesWindow: Boolean get() = false

    // Two helpers stood here with nothing calling them: openTreeWindow, whose only job was to reach
    // the openLevel override below, and an empty openGalleryWindow. The tree and the gallery are
    // pages over home now (openTreePage, openGalleryPage), which is the shape every sub-page has.

    private lateinit var root: LinearLayout
    /** The page's own scroller: the blur behind the card is refreshed when it stops. */
    private lateinit var pageScroll: ScrollView
    private lateinit var wordmark: TextView
    private lateinit var badge: FrameLayout
    /** The one word the capsule shows while the bot is working. */
    private lateinit var liveLabel: TextView
    private lateinit var stopMark: TextView

    /** The banner's one line of numbers: events, steps, session images. */
    private lateinit var countsRow: LinearLayout
    private val countValues = arrayOfNulls<TextView>(3)
    private lateinit var badgeGlassA: GlassView
    private lateinit var badgeGlassB: GlassView
    private var badgeRes = 0

    /** Where the pinned card actually landed, for the render harness. -1 until it is placed. */
    @JvmField
    var debugCardTop: Int = -1

    @JvmField
    var debugCardHeight: Int = -1

    @JvmField
    var debugCardY: Int = -1

    @JvmField
    var debugCardTranslation: Float = 0f
    private var consentPending = false
    private var pendingBadgeStart = false
    /**
     * The autopilot row was tapped and the capture session it needs is still being asked for. The
     * autopilot is only enabled once the session actually starts.
     */
    private var pendingAutopilot = false
    private lateinit var statusSub: TextView

    /** The start row's two lines and the verdict its press reads; see [refreshStartRow]. */
    private var startRowTitle: TextView? = null
    private var startRowSub: TextView? = null
    private var startRowVerdict: Gates.StartButton? = null
    private lateinit var warnLine: TextView
    private lateinit var metricCapture: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var pendingRow: String? = null

    // Reading the rows is a file read per row; it never runs on the thread that draws the screen.
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var rows: List<EventRow> = emptyList()
    private var rowsLoaded = false

    /** The row read threw: the page says so instead of sitting on a loading line for ever. */
    private var rowsFailed = false

    // The two selectors: which event the run action points at, and which account is chosen.
    private var chosenRowId: String? = null
    /**
     * The events are the first thing on the page: the list starts open, one row per event, and
     * folds back to its key with a tap. It is the only thing on this screen he has asked for by
     * name, so it does not start hidden behind a key.
     */
    private var eventsOpen = true
    /** Which event row is open. One at a time: opening another closes the one before it. */
    private var openEventId: String? = null
    /**
     * The row whose page is open over home, or null. «بدّلها» records with the game in front, so
     * the answer comes back to a page that is already behind him: this is how resume finds it.
     */
    private var detailRowId: String? = null

    /** The bar every page over home wears, so home's own status pass can turn its word over. */
    private var pageBar: PageBar? = null
    /** The one field behind the page. */
    private var field: AppBackdrop? = null
    private var liveShown = false

    private val ticker = object : Runnable {
        override fun run() {
            renderStatus()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Nothing that happens while a page is being built may take the app down silently: if it
        // throws, he gets the exception and its first frames on a plain black screen, and the same
        // text goes to a file so it survives the next launch. The screen is built from code only -
        // no resources, no theme, no store - so it cannot fail the way the page just did.
        try {
            onCreateBody(savedInstanceState)
        } catch (t: Throwable) {
            showLaunchCrash(t)
        }
    }

    /**
     * The last thing between a broken page and a closed app.
     *
     * Built from code: a TextView with the exception, its message and the first ten frames, on black,
     * selectable so he can copy it. It writes the same text to launch-crash.txt first, because a
     * screen can be dismissed and a file cannot.
     */
    private fun showLaunchCrash(t: Throwable) {
        val text = buildString {
            append(t.javaClass.name)
            t.message?.let { append(": ").append(it) }
            append("\n\n")
            t.stackTrace.take(10).forEach { append(it.toString()).append('\n') }
        }
        runCatching { java.io.File(filesDir, "launch-crash.txt").writeText(text) }
        runCatching { com.fishbot.safety.SafetyLog.write(this, "launch crash: " + t.javaClass.name) }
        runCatching {
            val tv = android.widget.TextView(this).apply {
                setText(text)
                setTextColor(android.graphics.Color.WHITE)
                setBackgroundColor(android.graphics.Color.BLACK)
                com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
                setPadding(32, 120, 32, 32)
                setTextIsSelectable(true)
            }
            setContentView(android.widget.ScrollView(this).apply { addView(tv) })
        }
    }

    private fun onCreateBody(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A theme change recreates this activity. The page he was on is part of what he asked to
        // keep, and the deck came back on home every time.
        pendingDeckPage = savedInstanceState?.getInt(STATE_DECK_PAGE, 0) ?: 0
        // The same for a start in flight: see STATE_PENDING_BADGE.
        pendingBadgeStart = savedInstanceState?.getBoolean(STATE_PENDING_BADGE, false) ?: false
        pendingRow = savedInstanceState?.getString(STATE_PENDING_ROW)
        consentPending = savedInstanceState?.getBoolean(STATE_CONSENT_PENDING, false) ?: false
        pendingAutopilot = savedInstanceState?.getBoolean(STATE_PENDING_AUTOPILOT, false) ?: false
        // What the last launch died of, in one line, read from the file the handler already writes:
        // he can read it back instead of us guessing at it again.
        com.fishbot.ui.Crash.unreportedLine(this)?.let { line ->
            Say.refuse(this, "آخر مرة التطبيق وقع: " + line.take(160))
        }
        // Predictive back is the platform's here: home registers a back callback only while one of
        // its own panels is open (see syncBackCallback), so with nothing open the system's own
        // predictive back takes the gesture and goes to the launcher, as it should.
        Crash.install(this)
        // A teach stopped by a kill comes back as far as its taps go, off the main thread.
        Thread {
            val n = runCatching { com.fishbot.record.AutoRecord.recoverDraft(applicationContext) }.getOrDefault(0)
            if (n > 0) runOnUiThread {
                Say.refuse(this, "التعليم اللي اتقطع اتحفظ: " + Steps.of(n) + " من غير صور — علّمهم تاني بالصور")
            }
        }.start()
        // Android 13+ will not show a notification without this, and the capture session's
        // notification is the stop control: without it a run can be started with nothing on screen
        // to end it. Asked once, with the app's own sentence, never blocking anything.
        if (android.os.Build.VERSION.SDK_INT >= 33 && !notificationsGranted()) {
            val asked = getSharedPreferences("fishbot", MODE_PRIVATE)
                .getBoolean(KEY_NOTIF_ASKED, false)
            // Once. After that the line is enough - a dialog he already denied twice is not a
            // dialog any more, and asking again on every launch is nagging.
            if (!asked) {
                Say.refuse(this, "محتاج إذن الإشعارات — من غيره زرار الإيقاف مش بيظهر")
                getSharedPreferences("fishbot", MODE_PRIVATE).edit().putBoolean(KEY_NOTIF_ASKED, true).apply()
                runCatching {
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
                }
            }
        }
        val scroll = ScrollView(this)
        pageScroll = scroll
        // Named so the render tests can find it: this page is built in code, so there is no layout id
        // to look up, and five shots scrolled the page by id. Without it the whole test source set did
        // not compile - which CI never saw, because CI builds an APK and runs no tests.
        scroll.id = R.id.homeScroll
        // No scrollbar: it draws a line down the right edge, and on this page the rule is no lines.
        scroll.isVerticalScrollBarEnabled = false
        // This page's surfaces share one blurred capture of this scroll: the glass is installed here,
        // per page, which is also the switch that keeps it off every page that has not asked for it.
        PageGlass.install(scroll)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // One inset for every page and every bar on it: see PageInset.
            setPadding(dp(PageInset.DP), dp(10), dp(PageInset.DP), dp(96))
        }
        scroll.addView(root)
        val newDeck = PageDeck(this)
        newDeck.homeSlot.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        deck = newDeck
        // Home is black, by his word: «حط خلفيه سوده للرئيسيه و جلاس بلور للفرعيه». The game behind
        // the page belongs to the sub-screens now, so nothing is drawn behind home.
        // Home stands on a live backdrop too, for one material everywhere. Its field is black, so
        // there is nothing for the blur to show through - the surfaces sample the node and the page
        // looks exactly as it does today. It is wired so that home is not the one page that would
        // fall behind if the material changes again.
        val shell = com.fishbot.ui.BackdropHost(this)
        // His instruction: «حط خلفيه سوده للرئيسيه». The field is black, and the glass over it reads
        // as black - which is why a still of a page over home cannot show the transparency at all.
        // The harness sets this to a light colour for those frames; the app never does.
        shell.setBackgroundColor(forceShellColor ?: 0xFF000000.toInt())
        shell.addView(newDeck, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setContentView(shell)
        // The fog at the top edge: one opaque ramp, the mirror of the bottom band, and nothing else.
        //
        // What was here was PageBands.top - a 96dp band with a blurred backdrop and a gradient
        // scrim, the last survivor of the band he told us to delete. It drew OVER everything the
        // page put there, which is why two rounds of work on the top fog changed nothing: measured
        // on three frames, the top read the same bowl every time - 13, 11, back up to 13, then a
        // cliff at 96dp - because that band's scrim was what we were looking at. It is gone, and the
        // edge is the bottom band's own construction: the field's colour to black, opaque, so no
        // layer under it can lift it back up.
        run {
            val d = resources.displayMetrics.density
            shell.addView(View(this).apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(TopScrim.EDGE, 0xFF000000.toInt())
                )
                isClickable = false
                elevation = 24f * d
            }, android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                (TopScrim.HEIGHT_DP * d).toInt()
            ).apply { gravity = android.view.Gravity.TOP })
        }
        // The pinned card and its fog live in the deck's home slot, so they are created once the
        // page is in its window.
        newDeck.post { pinCard() }
        newDeck.post { buildEventsPage() }
        // The field the glass sits on: one surface for the whole app, behind every page, drawn by
        // the page container rather than painted per page. Nothing blurs and nothing runs per frame.
        // It goes on after the page is set, or the page's own content lands on top of the glows.
        field = AppBackdrop.install(this)
        // One shared set of events across every account. The migration copies what he already
        // taught and leaves the old files alone; off the main thread, because it is file work.
        // The harness draws one frame and never starts a run: the file work would only make it
        // wait. On a phone this is off the main thread and idempotent.
        if (PageTransition.enabled) {
            Thread {
                runCatching { com.fishbot.store.GlobalEvents.migrate(this) }
                runCatching { com.fishbot.store.SharedStore.migrate(this) }
            }.start()
        }
        // The field runs from the top edge to the bottom edge, status bar included.
        EdgeToEdge.setup(this, scroll, bottomBand = false)
        // The two edges fade, so cards slide under the bars instead of being cut at them.
        Surface.applyTo(this, scroll)
        // One field for the whole app: the backdrop installed on the window is what shows here too.
        // This page used to paint its own opaque gradient over it, which made home the one page with
        // a different background from settings, browse and gallery. It is transparent now, so the
        // same colour carries from page to page instead of changing when he moves.
        scroll.background = null
        handleStartIntent(intent)
        // The launch build is not timed here: it draws home with no rows yet, and refresh() only
        // hands the load to a thread. The number that page shows is the build that renders his
        // events, timed where that build runs - see refresh().
        build()
        refresh()
        UiFrames.attach()
        PageTransition.enter(this, scroll)
    }

    override fun onResume() {
        super.onResume()
        // He may have granted the notification permission in the system screen; the stored "asked"
        // flag is cleared so the next launch does not repeat a line that is no longer true.
        if (notificationsGranted()) {
            getSharedPreferences("fishbot", MODE_PRIVATE).edit().putBoolean(KEY_NOTIF_ASKED, false).apply()
        }
        build()
        refresh()
        // A step he replaced while the game was in front lands here, not in a callback: the record
        // ends itself on the first landed press, so the page that armed it only learns on resume.
        consumeStepRepair()
        // And a page that stayed open through a teach redraws when he comes back to it, which is the only
        // thing that tells him the path was saved: the row read «مفيش مسار لسه» and the button still said
        // «علّم», so he taught the same path twice.
        browsePageOnDoor()?.refreshOnReturn()
        // The events list has no door of its own to ask, and the comparison cannot be made here: the
        // rows are read on a thread that refresh() has only just posted, so both sides of the stamp are
        // computed from the list the page was already built with, they match, and nothing rebuilds. It
        // is asked after the rows are in hand instead - see rebuildEventsListIfStale, called from every
        // path of refresh() once its build has run.
        handler.post(ticker)
        UiFrames.attach()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        // The frame sampler used to run for the life of the process, one callback per frame,
        // even with the app in the background. It only means anything while the page is up.
        UiFrames.detach()
    }

    override fun onDestroy() {
        super.onDestroy()
        backUnregister?.invoke()
        backUnregister = null
        // Every page still in the deck goes with the window, and each one shuts itself down.
        deck?.releasePages()
        // A gallery still on the door when the window dies goes with it, and takes its back
        // callback, its pool and its thumbnail cache with it.
        runCatching {
            (window?.decorView ?: findViewById<android.view.ViewGroup>(android.R.id.content))
                ?.let { findGalleryPage(it)?.detach() }
        }
        dropPage(preparedTree)
        preparedTree = null
        handler.removeCallbacksAndMessages(null)
        io.shutdownNow()
    }

    /** Removes home's back callback, when it has one. */
    private var backUnregister: (() -> Unit)? = null

    /**
     * Home only claims the back gesture while a panel of its own is open: then back closes the
     * panel. With nothing open it claims nothing, so the system plays its predictive back animation
     * and leaves the app.
     */
    /**
     * One back callback, always registered on Android 13+.
     *
     * It used to be registered only while a panel or a sub-page was open. With nothing registered
     * the platform finishes the activity itself, so a single back on home left the app and the
     * "press again" guard in pressBack() never ran - it only ever worked below 13. A stray back
     * during a running session costs him the session; the predictive preview it gives up on home
     * only ever previews the launcher, which is the least informative preview in the app.
     *
     * Below 13 Back.install is a no-op and onBackPressed() -> pressBack() does the same job.
     */
    private fun syncBackCallback() {
        if (backUnregister != null) return
        // The deck follows the platform's gesture frame by frame on Android 14, so a back swipe
        // tracks his finger instead of jumping after he lets go. On 13 the platform only commits,
        // and below 13 this registers nothing at all - the old path is unchanged there.
        backUnregister = Back.install(
            this,
            onProgress = { p -> deck?.previewBack(p) },
            onCancel = { deck?.previewCancel() },
            onBack = { backOnce() }
        )
    }

    /**
     * One back: the deck first, then the panel, then the exit that asks for a second press.
     *
     * The installed callback had this body and onBackPressed() called pressBack() directly, so the
     * same gesture did two different things depending on the Android version. Both callers run it
     * now, so there is one way back and not two.
     */
    private fun backOnce() {
        // A page standing over home is the top of the stack: back closes it before anything else,
        // and before the press that asks for a second one. Home has no page beside it any more, so
        // this is the only thing between the page and leaving the app.
        if (closeTopOverHome()) return
        val d = deck
        if (d != null && (d.currentPage > 0 || d.progress > 0f)) {
            d.close()
        } else {
            // The panel first, then the exit that asks for a second press.
            pressBack()
        }
    }

    /** The page standing over home, if there is one: the bot page is added last, so it is on top. */
    private fun closeTopOverHome(): Boolean {
        // The door is a child of the window's decor, not of the content area: it is added there so
        // its glass reaches the status bar. This searched inside content, found nothing, and every
        // back with a page standing over home fell through to the exit prompt with the page still
        // there. It also removes the view directly, which skips closeOverHome - the one path that
        // lets a page go (the gallery detaches itself there, and a page that is only removed leaves
        // its back callback on the dispatcher, shadowing home's own).
        val decor = window?.decorView as? android.view.ViewGroup ?: return false
        // The door that closes is the one on top, and on top means added last. Walking the tag list
        // in its own order closed the wrong page when two stood: the event page is opened from a row
        // on the events list, so both doors are in the decor, and back closed the list underneath
        // while the page he was looking at stayed up. The order of a list must never decide this.
        for (i in decor.childCount - 1 downTo 0) {
            val tag = decor.getChildAt(i).tag as? String ?: continue
            if (tag !in OVER_HOME_TAGS) continue
            // A teach that belongs to the page being closed stops with it - and only then. This used
            // to run before the search, so any back press closed and saved a recording even with no
            // page open, and the session he needs while he is out in the game died with it.
            stopTeachOfPage(tag)
            closeOverHome(tag)
            return true
        }
        return false
    }

    /**
     * Stops the teach that belongs to a page which is going away.
     *
     * One rule for every way out of a page, and it lives here because there are three doors now: the
     * system back and the swipe reach it through [closeTopOverHome], and the chevron used to close its
     * page and leave a live teach running - the same exit, two states. The plain [closeOverHome] stays
     * for the code that closes a page on purpose while a teach runs: the teach's own STARTED branch
     * sends him into the game and closes the page behind him.
     */
    private fun stopTeachOfPage(page: String?) {
        // Whose teach is it. The condition used to be "a recording is running and it has a target",
        // which is every teach: a teach started from the event's own page closes that page on STARTED,
        // so it runs with no page at all, and any page he opened afterwards and closed - the gallery,
        // the backup page - stopped and saved a half-finished path. The row was left with a broken one
        // and three failed runs bench it.
        if (page == null) return
        if (com.fishbot.record.AutoRecord.teachPage != page) return
        if (com.fishbot.record.EventRecorder.active && com.fishbot.record.AutoRecord.hasTarget()) {
            com.fishbot.record.AutoRecord.stopAndSave(this)
        }
    }

    /** The page standing over home, if there is one, for a test that needs to see it go. */
    fun pageOverHomeForTest(): android.view.View? {
        val decor = window?.decorView as? android.view.ViewGroup ?: return null
        for (tag in OVER_HOME_TAGS) {
            decor.findViewWithTag<android.view.View>(tag)?.let { return it }
        }
        return null
    }

    /**
     * Rebuilds the events list when what it was built from has changed, and leaves his place alone when
     * it has not.
     *
     * Asked after the rows are in memory, never on the way in: refresh() hands the read to a thread and
     * returns, and the rows are only written inside handler.post, so a comparison made in onResume reads
     * the same pre-teach list on both sides of the stamp, finds them equal, and rebuilds nothing. That is
     * why the teach path failed - startPlayTeach closes the event page at STARTED, so the events list is
     * what stands behind the game, and on the way back it still said «مفيش مسار لسه» on the row he had
     * just taught.
     *
     * No loop: buildEventsListPage writes the stamp it was built from, so the second call matches.
     */
    private fun rebuildEventsListIfStale() {
        if (openPageOverHome() != EVENTS_LIST_TAG) return
        if (eventsListStamp == rowsStamp()) return
        // His place across the rebuild. The page is closed and built again, and the list came back at the top: a
        // return after a teach dropped him to the first row of a list he had been reading from the middle. Only
        // when the rebuild actually happens - a return with nothing changed never reaches this line and does not
        // move him at all.
        val before = eventsListScrollY()
        closeOverHome(EVENTS_LIST_TAG)
        openEventsListPage()
        if (before > 0) handler.post { eventsListScrollTo(before) }
    }

    /** The events list's scroll position, or 0 when the page is not standing. */
    private fun eventsListScrollY(): Int {
        val page = window?.decorView as? android.view.ViewGroup ?: return 0
        val list = page.findViewWithTag<android.view.View>(EVENTS_LIST_TAG) ?: return 0
        return (findScrollIn(list) as? android.widget.ScrollView)?.scrollY ?: 0
    }

    /** Puts the events list back where it was, after a rebuild. */
    private fun eventsListScrollTo(y: Int) {
        val page = window?.decorView as? android.view.ViewGroup ?: return
        val list = page.findViewWithTag<android.view.View>(EVENTS_LIST_TAG) ?: return
        (findScrollIn(list) as? android.widget.ScrollView)?.scrollTo(0, y)
    }

    /**
     * Loads the profiles and the rows off the main thread, then redraws once they are in. On a phone
     * with a dozen taught rows the old way read every one of them before the first frame.
     */
    private fun refresh() {
        // The harness draws one frame and never runs a bot: load on the spot instead of handing the
        // work to a thread it would then have to wait for.
        if (!PageTransition.enabled) {
            val loaded = try { GameProfiles.load(this); EventRows.list(this) } catch (e: Exception) { null }
            if (loaded != null) {
                rows = loaded
                rowsLoaded = true
                rowsFailed = false   // the read in hand worked; the failure sentence is about a read that did not
                val at = System.nanoTime()
                build()
                PageTrace.built(PageTrace.HOME, (System.nanoTime() - at) / 1_000_000L)
                rebuildEventsListIfStale()
            }
            return
        }
        io.execute {
            val loaded = try {
                GameProfiles.load(this)
                EventRows.list(this)
            } catch (e: Exception) {
                null
            }
            if (loaded == null) {
                // The loading line is not an answer. A read that threw used to leave the page on it for
                // ever, with no start button and nothing saying why - the button that would have been
                // there is the one that starts everything. Said once, and the page becomes usable.
                handler.post {
                    if (isFinishing || isDestroyed) return@post
                    rowsFailed = true
                    rows = emptyList()
                    rowsLoaded = true
                    build()
                    rebuildEventsListIfStale()
                }
                return@execute
            }
            handler.post {
                if (isFinishing || isDestroyed) return@post
                rows = loaded
                rowsLoaded = true
                rowsFailed = false   // the read in hand worked; the failure sentence is about a read that did not
                // The build that actually renders his events, timed here because this is where it
                // runs: the launch measurement timed build() plus a refresh() that only posted the
                // work, so it recorded an empty page from the first frame and never moved again -
                // it could not show the build getting slower, which is the only reason it exists.
                val at = System.nanoTime()
                build()
                PageTrace.built(PageTrace.HOME, (System.nanoTime() - at) / 1_000_000L)
                // After the build, and only here: this is the first moment the rows in memory are the
                // ones the read returned, so this is the first moment the two stamps mean anything.
                rebuildEventsListIfStale()
            }
        }
    }

    private var backPressedAt = 0L    /**
     * On the main screen back never leaves by accident: it says so once, then closes.
     *
     * Below 13 this is the only route back; from 13 the platform calls the installed callback
     * instead. Both run [backOnce] now: before, this one skipped the deck, so a back on settings
     * left the app on the older versions and went home on the newer ones.
     */
    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        backOnce()
    }

    /**
     * Spec 8.2: an open sheet closes first, then the page is the last thing before the app exits.
     * Home never leaves by accident: the exit itself still asks for a second press.
     */
    private fun pressBack() {
        if (closeTopPanel()) return
        val now = System.currentTimeMillis()
        if (now - backPressedAt < 2000L) {
            finish()
            return
        }
        backPressedAt = now
        Say.show(this, getString(R.string.home_back_again))
    }

    // ---------------------------------------------------------------- the screen

    private fun build() {
        // The render harness opens the list so the accordion can be looked at; nothing sets this in
        // the app itself.
        // The render harness asks for one of the two shapes of this page; nothing sets it in the
        // app itself, where the list simply starts open and he folds it.
        if (forceList >= 0) {
            eventsOpen = forceList == 1
            if (eventsOpen && openEventId == null && rows.isNotEmpty()) openEventId = rows.first().id
        }
        root.removeAllViews()
        root.addView(headerBlock())
        // Hoist the card out of the column HERE, before anything can return. The card lives in the
        // pinned overlay; the column's copy is a duplicate. Every rebuild makes a new card, and the
        // two early returns below (not loaded, nothing taught) used to skip the hoist - so the new
        // card stayed in the column while the pinned one from the previous build was still in the
        // overlay, and he saw two 303 cards stacked. That is what he photographed.
        if (::cardOverlay.isInitialized && ::badge.isInitialized) {
            hoistCard(badge, resources.displayMetrics.density)
        }
        // The rows are read on a thread, and this build runs before the read is back: a button built
        // from an empty list answers «علّم حدث» and its press opens the new-event dialog, so the first
        // screen of a cold start told him his events had no path when they were on disk and one thread
        // away. Home is the one screen that never got the loading line the events page has, and its
        // button is the one that lies.
        if (!rowsLoaded) {
            // The one loading builder, and the object's own name: this line was written by hand here while the
            // events page wrote its own.
            root.addView(com.fishbot.ui.Rows.loadingLine(this, "الأحداث"))
            renderStatus()
            syncBackCallback()
            return
        }
        // A read that threw is said here, on the page, and not only in the loading line: the failure
        // path marks the rows as loaded so the page stays usable, so a sentence inside that block could
        // never be drawn. It is drawn beside the button instead, which is what he sees when the events
        // could not be read at all.
        if (rowsFailed) {
            root.addView(TextView(this).apply {
                text = "مقدرتش أقرا الأحداث — جرّب تفتح الصفحة تاني"
                setTextColor(getColor(dev.glasskit.R.color.secondary))
                IosTypography.apply(this, Style.CAPTION)
                setPadding(dp(4), dp(10), dp(4), dp(2))
            })
        }
        // Anything missing before the bot can work is said here, on the page where he looks, with
        // the press that fixes it - not in a toast on the path that fails later.
        //
        // The judgement is one button, as he asked: «الحكم الأساسي من زرار واحد». It starts the run
        // when nothing stands in the way, and when something does it names it in its own line and
        // its press opens the one screen that fixes it. The switches stay below it and are not the
        // judgement: they are how a thing is set, not whether the bot may start.
        root.addView(startButton())
        // The frame a farm gave up on, with the one question that turns its ending from a shrug into a
        // fact. Nothing is written to the row or the mode until he answers yes.
        drainedCard()?.let { root.addView(it) }
        // The area above the list is for the switches and nothing else: the run row and the three
        // stat tiles came off the page. The run is the banner's own tap and the أوتوبايليت cell,
        // and the three numbers are the banner's line.
        root.addView(behaviourSwitches())
        // No standalone run row: an event is run from the events list like every other event, and
        // no event gets a row of its own. Navigation is the swipe, so there is no settings row
        // either - a row whose only job is to open another screen is a button we removed on purpose.

        // Nothing taught yet: the primary button and its caption are the whole story, so the list
        // does not repeat them with an empty heading.
        if (rows.isEmpty()) {
            // Nothing taught: the events list is empty, and the way to teach is the last row of
            // that list - so it is the one row here. Without it a fresh install has no way to start.
            // One card, not two. The start button above already names the missing thing and its press
            // opens the teach, and this block used to add a second card that did the same thing - two
            // cards, both opening the teach, both carrying a round mark that made them read as a choice
            // between two options. He asked what the second one did, which is the answer: nothing the
            // first does not.
            root.addView(toolsCard())
            root.addView(treeRow())
            // «متقدم» belongs here too. It used to be added only after the events list, so on a
            // first install the six numeric settings and the action rows had no writer anywhere in
            // the app: they were readable by the capture path and settable by nobody. The empty
            // state keeps its own look otherwise - the primary button, the tools card, the
            // preconditions block - and this card simply follows them.
            root.addView(advancedCard())
            renderStatus()
            syncBackCallback()
            installBottomFog()
            return
        }
        root.addView(eventsKey())
        root.addView(toolsCard())
        root.addView(treeRow())
        root.addView(advancedCard())
        // The state belongs on the first frame, not one tick later.
        renderStatus()
        syncBackCallback()
        installBottomFog()
    }

    /**
     * The wordmark alone, floating at the top centre: no surface, no label, no button. The digits
     * carry the state colour and nothing else on the page wears it.
     */
    /**
     * One switch on home: the bot's two behaviours he wants at hand - automatic recording, and
     * monitor-only. They are the same switches that lived in settings and in the events list, moved
     * here with their state and their text; there is no second copy left behind.
     */
    private fun switchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout =
        Rows.toggle(this, title, subtitle, checked, topMarginDp = 0, onChange = onChange)

    /**
     * The one button that decides: it starts the run, or it names what is missing and opens the place
     * that fixes it.
     *
     * The verdict itself is [Gates.startButton], so the words are the same every time and can be
     * tested without a screen. Nothing here remembers a failed attempt: the label is computed on every
     * render from what is true now, so a condition that was fixed after a refusal is one press away
     * from a start - a button that stayed in its refusal was the thing he complained about.
     */
    /**
     * The judgement the one button carries right now, read from the gates themselves.
     *
     * Its own function because two controls now wear it: home's card, and the small control in the
     * page bar ([PageBar]). A verdict built twice is a verdict that can disagree with itself, and the
     * one thing he was promised is that the button says what the press will do.
     */
    private fun startVerdict(): Gates.StartButton = Gates.startButton(
            Gates.StartState(
                running = com.fishbot.capture.CaptureService.running,
                // The gates' own reads, so the button names the state the press will actually meet:
                // «listed in the system's list» is not the same thing as «connected right now».
                serviceUp = com.fishbot.capture.FishAccessibilityService.instance != null,
                serviceListed = com.fishbot.capture.FishAccessibilityService.instance == null &&
                    com.fishbot.capture.BubbleControl.accessibilityOn(this),
                overlay = android.provider.Settings.canDrawOverlays(this),
                notifications = runNotificationOn(),
                batteryFree = ignoresBatteryOptimizations(),
                // The fifth gate, and the one the verdict did not read: safe mode refuses the press
                // until a check that actually passes clears it.
                safeMode = com.fishbot.safety.SafetyGuard.safeMode(this),
                // And the check's own answer, which the press meets on every start since 22f5e070 - the one gate
                // the button did not name, so a failing build showed the same «ابدأ» as a passing one.
                safetyFailed = !com.fishbot.safety.SafetyCheck.ensure(this).passed,
                // The sixth gate: with the autopilot off a run cannot press at all, so the button has
                // to name it instead of starting a session that does nothing.
                autopilot = com.fishbot.store.BotConfigLoader.load(this).autopilot,
                // The session's own read, so the button names the stop the press will actually meet: the account
                // is unknown until it is identified on the screen, and switching account clears it again.
                accountKnown = com.fishbot.store.AccountStore.identityKnown(this),
                // And the monitor switch, so the autopilot gate stays out of the way of a session that
                // films and never presses.
                monitor = com.fishbot.record.FlowPrefs.monitorOnly(this),
                rows = rows.size,
                // A read that threw is not an empty store: the button said «سجّل حدث الأول» and the press opened
                // teaching over rows that are on disk, while the caption above it said they could not be read.
                rowsUnreadable = rowsFailed,
                // Rows that can actually play. A row with nothing taught on it is a name and no
                // path, and a start over one of those plays nothing at all.
                // A benched row is out for the reason the queue drops it: the run will not play it,
                // so counting it promised a start over nothing. And a row with only its inside steps
                // taught has no way in - the bot cannot reach the event, so the first picture it
                // looks for can never appear - which is why the path is the half that counts.
                taught = rows.count { it.pathTaught && !it.benched },
                // The same decision the press makes, so the sentence and the page cannot disagree:
                // «موقوفة» is said only when the row the press would open is the benched one.
                teachBenched = teachRow()?.benched == true,
                // The gate's own one-press flags: once the screen has been opened the press starts
                // the session, and the button has to say that instead of promising a screen.
                // The warning's own flag, the same one the gate reads - not askForOverlayPermission's,
                // which decides whether the next press shows the unlock dialog instead of the page.
                overlayAsked = overlayWarned(),
                batteryAsked = batteryAttempted(),
                // Counted over the rows that will actually play, which means the benched ones are out:
                // the queue drops them before anything else, so a count that included them promised «2»
                // and played one. The other two exclusions in that loop - a row with no identifying
                // picture, a row inside its cooldown - are left in on purpose: both change on their own,
                // and a number that moves while he is reading it is worse than one that is a little high.
                selected = com.fishbot.store.RunPick.live(
                    this, rows.filter { !it.benched }.map { it.id }
                ).size,
                // The row a tap selected, by name. It is read from the config, not from chosenRowId:
                // that field is memory, so it is gone after the app is closed while the pick is not -
                // and the button has to name the row the run will actually play.
                // And a mode, when no row is picked: a mode pick is stored in the config now and the
                // next session plays it, so a button that named only rows said «كل الأحداث» over a run
                // of one mode. The row wins, because that is the order the service reads them in.
                picked = runCatching {
                    val config = com.fishbot.store.BotConfigLoader.load(this)
                    val id = config.runEvent
                    val rowName =
                        if (id.isBlank()) "" else rows.firstOrNull { it.id == id }?.name.orEmpty()
                    if (rowName.isNotBlank()) rowName
                    else if (config.runMode.isNotBlank()) {
                        com.fishbot.record.ModeCatalogue.entry(this, config.runMode)?.mode?.name.orEmpty()
                    } else ""
                }.getOrDefault("")
            )
    )

    /**
     * The primary control: built once, re-read on every pass.
     *
     * It used to capture startVerdict() when the row was built and hand that same verdict to the press.
     * renderStatus - the pass that runs every second and again after every press - refreshes the page bar,
     * the counters, the status line and the badge's stop mark, and never touched this row. So a session
     * started without rebuilding home left the row reading «ابدأ» with «التشغيل والتسجيل يبدأوا على طول —
     * كل الأحداث» while the badge a few dp above had already turned into a stop mark, and a press on the
     * row ran startPress(Opens.START) → startCaptureChecked, which sees CaptureService.running and stops
     * the session. The primary control said it would start the bot and its press ended the run, on the
     * screen he is on constantly.
     *
     * The verdict is now read at press time from the field refreshStartRow writes, and both lines are
     * refreshed with the rest of the page: one writer for the word, read every pass.
     */
    private fun startButton(): LinearLayout {
        val verdict = startVerdict()
        startRowVerdict = verdict
        val row = action(verdict.title, verdict.subtitle) {
            // At press time, not captured when the row was built.
            startRowVerdict?.let { startPress(it) }
            renderStatus()
        }
        val labels = row.getChildAt(1) as? LinearLayout
        startRowTitle = labels?.getChildAt(0) as? TextView
        startRowSub = labels?.getChildAt(1) as? TextView
        return row
    }

    /**
     * The start row's two lines, and the verdict its press will read, re-read from the same judgement
     * the badge above it is drawn from. Called from renderStatus.
     *
     * A row built with no subtitle keeps none: startVerdict's subtitle is never blank, so the second
     * child is there, and adding one here would need the styling Rows.labels owns.
     */
    private fun refreshStartRow() {
        val verdict = startVerdict()
        startRowVerdict = verdict
        startRowTitle?.let { setTextIfChanged(it, verdict.title) }
        startRowSub?.let { setTextIfChanged(it, verdict.subtitle) }
    }

    /**
     * What a press on that judgement does, whichever control carried it.
     *
     * One body for both, so the small control in the bar cannot open a screen the big one would have
     * started, or start a run the big one would have refused.
     */
    /** The rows as the teach decision sees them, in the order the page draws them. */
    private fun teachRow(): Gates.TeachRow? = Gates.teachTarget(
        rows.map { Gates.TeachRow(it.id, it.pathTaught, it.playTaught, it.benched) }
    )

    private fun startPress(verdict: Gates.StartButton) {
        when (verdict.opens) {
            // A row that exists with nothing taught is taught from its own page, not by naming a
            // new one: that page carries the two teach buttons, and naming a second row left the
            // first one exactly as empty as it was. The tree page was the wrong door - it has
            // three buttons and none of them teaches a row - so the press opens the row itself.
            //
            // Three shapes reach here, and only one of them needs a new name. Since the path became
            // the half the count reads, a row taught inside the event and never given a way in is
            // refused by this button too - and the old lookup only knew the empty row, so it fell
            // through to the dialog and he named a second event while the stuck one sat there. A
            // row that is taught but benched is the third: its page is the one with «اعتمده» on it.
            Gates.Opens.TEACH -> {
                // One decision, shared with the sentence: Gates.teachTarget. A new name is only for the
                // phone with no rows at all - every other shape has a row whose own page fixes it.
                val target = teachRow()
                if (target != null) openRowPage(target.id) else askRowName()
            }
            Gates.Opens.START -> {
                // A safety net only: the verdict names the autopilot before it reaches here, so a press
                // that lands with the switch off starts nothing and says why.
                if (!com.fishbot.store.BotConfigLoader.load(this).autopilot &&
                    !com.fishbot.record.FlowPrefs.monitorOnly(this)
                ) {
                    Say.refuse(this, "الأوتوبايليت مقفول — شغّله من مفتاحه تحت، وبعدها ابدأ")
                } else {
                    onBadgeTap()
                }
            }
            Gates.Opens.ACCOUNT -> {
                // The page the stop sentence names: «اللي البوت شايفه على الشاشة», whose own button teaches the
                // account from the screen. Opened rather than started, because a session that begins here stops
                // before it presses anything.
                closeAnyPageOverHome()
                openTreePage()
            }
            Gates.Opens.AUTOPILOT -> {
                // The press does not move the switch any more. It wrote the autopilot on and started
                // the run in the same press, so the primary button turned a switch on behind him -
                // the one thing on this page he never pressed - and a run that films without pressing
                // was one mis-tap away either way. Said in the same words the START safety net uses,
                // so the two branches cannot disagree about what is shut and who opens it.
                // The switch is on home and the sentence points at it, so home has to be the page he is
                // looking at. The page bar carries this same gate and stands at the bottom of every page
                // over home, where there is nothing under it: from the gallery the press named a shut
                // gate and pointed at a switch that was not on that screen. The other five shut gates
                // open the screen that fixes them; this one's fix is a page he has to be standing on.
                closeAnyPageOverHome()
                Say.refuse(this, "الأوتوبايليت مقفول — شغّله من مفتاحه تحت، وبعدها ابدأ")
                renderStatus()
            }
            // Stop, and every shut gate: the badge path asks them in the gates' own order and
            // opens the screen that fixes the first one that is shut, which is the one this
            // button just named.
            else -> onBadgeTap()
        }
    }

    /**
     * The six switches, in one bar under the run block: two rows of three cells, the label above
     * the switch, and the whole cell pressable.
     *
     * Three of them are settings, two are system permissions and one is the running session's own
     * flag, so each cell does the thing its backing actually supports rather than all six pretending
     * to be the same kind of switch. A permission cell opens the system screen for that permission
     * and the cell shows what the system says when he comes back - a cell that flips on while the
     * permission is still refused is a switch that lies, and the app then fails where it needs it.
     */
    private fun behaviourSwitches(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = surface()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Rows.GAP_DP) }
        }
        val profile = GameProfiles.current().id
        // The permission the bubble needs, read here because the cell is on only when it is granted and the switch
        // is on: the cell's own line says why when it is not, and the caption under the bar is where the permission
        // itself is reported and asked for.
        val overlayPerm = android.provider.Settings.canDrawOverlays(this)
        // «الاشعارات» is the app's own voice: the toasts and the standing lines. The capture
        // notification is a foreground-service notification and stays whatever this says.
        val notif = Say.enabled(this)
        // A switch that is on while something outside the app blocks it says so, rather than sitting
        // there looking on: the permission, or the system's own notification setting.
        cellBlocked.clear()
        // The bubble row and the overlay row are one permission seen twice. A bubble that is switched on
        // but cannot draw over the game is not on, and a page that shows it on and says nothing is what
        // left him with a switch that did nothing.
        // Said whether the switch reads on or off, and read whenever the bubble is wanted - not only
        // while the overlay permission is the missing piece. It used to sit inside that branch, so the
        // one refusal that arrives with every gate open - the phone refusing the bubble's own
        // notification or window, which BubbleControl keeps in lastRefusal - left the cell reading on
        // with nothing on the screen and no line under it. The press says it once as a toast; the page
        // had nothing, so a toast he missed was the whole story.
        if (com.fishbot.capture.BubbleControl.isWanted(this)) {
            com.fishbot.capture.BubbleControl.missing(this)?.let { why ->
                cellBlocked["الفقاعة العائمة"] = why
            }
        }
        // The gate's question, not half of it: the app switch and the capture channel are two switches
        // and the button asks both. This note asked only the first, so with the channel blocked the
        // cell carried no line at all while the button named the notifications as what was missing.
        //
        // And the voice is not part of the question at all. Asked as `notif && blocked`, the one state left
        // out was voice off with the system blocking: the cell showed off and carried no line, the start
        // button said «ناقص: الإشعارات», and a press on that off cell opened a system page instead of
        // turning the voice on - the press branch below was corrected for exactly this state, and the line
        // beside it still asked the old question.
        if (!runNotificationOn()) {
            cellBlocked["الاشعارات"] =
                if (!notificationsOn()) "إشعارات النظام مقفولة"
                else "قناة التشغيل مقفولة — من صفحة إشعارات التطبيق"
        }
        val bubble = com.fishbot.capture.BubbleControl.isOn(this) && overlayPerm
        val monitor = FlowPrefs.monitorOnly(this)
        // The switch reads the value the cell writes, and only that value: the stored choice.
        //
        // It used to read the service's runtime flag while a session was up, and that flag is turned
        // off by the run itself - CaptureService clears it when a flow ends and when a session stops -
        // while the stored choice stays on. Any rebuild after that (a resume, a tap on any other cell)
        // then drew this switch OFF under a value he never touched, which is what «الزراير دي بتشتغل
        // لوحدها و تقفل لوحدها» is. What the running session is actually doing goes in the line under
        // the switch instead, because that is a fact about the run, not a setting he owns.
        val pilot = com.fishbot.store.BotConfigLoader.load(this).autopilot
        if (com.fishbot.capture.CaptureService.running &&
            com.fishbot.capture.CaptureService.isAutopilotOn() != pilot
        ) {
            cellBlocked["أوتوبايليت"] =
                if (pilot) "متسجل شغال — الجلسة دي مش ماشية بيه"
                else "متسجل مقفول — الجلسة دي ماشية بيه"
        }

        fun cells(vararg specs: Pair<String, Pair<Boolean, () -> Unit>>): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(Rows.HEIGHT_DP)
                )
            }
            specs.forEachIndexed { i, spec ->
                // No divider between cells: «مفيش خطوط ولا حدود في أي مكان» - a vertical line between
                // two switches is a line, and the spacing already says where one cell ends.
                row.addView(switchCell(spec.first, spec.second.first, spec.second.second))
            }
            return row
        }

        bar.addView(
            cells(
                "أوتوبايليت" to (pilot to {
                    // Read at the press, not from the build: a page built before the value changed wrote
                    // the value that was already stored, and the press did nothing.
                    val on = com.fishbot.store.BotConfigLoader.load(this).autopilot
                    if (CaptureService.running) {
                        com.fishbot.capture.CaptureService.setAutopilot(!on)
                    } else if (onBadgeTap()) {
                        pendingAutopilot = true
                    }
                    // The config is the record: the runtime flag dies with the process, so a
                    // switch that only set that came back off on every launch.
                    com.fishbot.store.BotConfigLoader.setAutopilot(this, !on)
                    build()
                }),
                "مراقبة فقط" to (monitor to {
                    // Read at the press, like the other cells: the value the page was built with can be
                    // older than the one stored, and the press then wrote what was already there.
                    FlowPrefs.setMonitorOnly(this, !FlowPrefs.monitorOnly(this))
                    build()
                })
            )
        )
        // No line between the two rows of cells either: the card is one surface, and the spacing
        // says where one row ends. «مفيش خطوط ولا حدود في أي مكان».
        bar.addView(
            cells(
                "الفقاعة العائمة" to (bubble to {
                    // Read at the press, and the permission asked for rather than passed over: the cell
                    // used to send the opposite of a value from build time, so a press on a switch the
                    // page had drawn before the bubble was turned on asked to turn it on again.
                    val on = com.fishbot.capture.BubbleControl.isWanted(this)
                    when (val state = com.fishbot.capture.BubbleControl.set(this, !on)) {
                        com.fishbot.capture.BubbleControl.State.NEEDS_OVERLAY,
                        com.fishbot.capture.BubbleControl.State.NEEDS_ACCESSIBILITY ->
                            com.fishbot.capture.BubbleControl.askFor(this, state)
                        // The press also turned «فوق التطبيقات» back on, and that has to be said: a
                        // switch that came on beside the one he pressed, in silence, is the app
                        // changing something he did not ask for.
                        com.fishbot.capture.BubbleControl.State.ON_AND_OVERLAY ->
                            Say.show(this, "الفقاعة اشتغلت، و«فوق التطبيقات» كان مقفول ففتحته معاها")
                        else -> {}
                    }
                    build()
                }),
                "الاشعارات" to (notif to {
                    // Two different switches wear this one cell. The switch is the app's own voice; the
                    // line under it is the system's refusal of the app's notifications, which is a switch
                    // on a page this one cannot flip. Turning the voice off in that state changed the wrong
                    // thing and took the line with it, so the page stopped naming the fault it had just
                    // pointed at - and the cell, which reads the voice, showed off as if the notification
                    // gate had been dealt with. While the system is the one blocking, the press opens the
                    // page that holds that switch, which is what the other permission cells do.
                    // Both switches the gate reads, not only the app's: a blocked capture channel is the
                    // state the start button calls «ناقص: الإشعارات», and pressing this cell in that state
                    // turned the app's own voice off instead - the exact wrong press this branch was added
                    // to remove, still there for the channel. Both faults live on the same system page,
                    // which is where the press goes.
                    // The system first, not the voice. Asked as `voice && blocked`, the one state left
                    // out was voice off and the channel blocked: the branch was false, so the press
                    // flipped the app's own voice on - a switch he did not press - while the line under
                    // the cell kept naming the system and the start button kept saying «ناقص: الإشعارات».
                    // A second press was needed to reach the page that holds the real switch.
                    val voice = Say.enabled(this)
                    if (!runNotificationOn()) {
                        Say.show(
                            this,
                            // What actually opened: the app's own page, or the settings list it fell
                            // back to. Naming the first when the second came up is a sentence that
                            // points at a page he is not looking at.
                            when (openNotificationSettings()) {
                                NotifyScreen.APP -> "فتحت صفحة إشعارات التطبيق — فعّلها وارجع"
                                NotifyScreen.ROOT ->
                                    "فتحت الإعدادات — إشعارات ← " + runCatching {
                                        packageManager.getApplicationLabel(applicationInfo).toString()
                                    }.getOrDefault(packageName)
                                NotifyScreen.NONE ->
                                    "مقدرتش أفتح صفحة الإشعارات — إعدادات النظام ← الإشعارات"
                            }
                        )
                    } else {
                        Say.set(this, !voice)
                    }
                    build()
                })
            )
        )
        // The overlay permission, as a line under the switch it belongs to. It was a second switch beside
        // «الفقاعة العائمة», which read as two things to turn on: it is one thing, and this permission is what the
        // bubble needs to stand over the game. A phone that has it reads a quiet line. A phone without it reads a
        // sentence that says what pressing it does and presses it - a caption that only reports a state he cannot
        // change from here is a dead end.
        val overlayNow = android.provider.Settings.canDrawOverlays(this)
        bar.addView(TextView(this).apply {
            text = if (overlayNow) "فوق التطبيقات: مفتوح — الفقاعة تقدر تظهر فوق اللعبة"
            else "محتاج إذن الظهور فوق التطبيقات — اضغط هنا"
            setTextColor(
                getColor(if (overlayNow) dev.glasskit.R.color.muted else dev.glasskit.R.color.orange)
            )
            IosTypography.apply(this, Style.CAPTION)
            setPadding(dp(16), dp(6), dp(16), 0)
            if (!overlayNow) {
                isClickable = true
                isFocusable = true
                setOnClickListener { askForOverlayPermission() }
            }
        })
        return bar
    }

    /**
     * What is missing before anything can run, each as a row with the press that fixes it.
     *
     * With nothing set up the page used to show the card, the switches and the list and say nothing
     * about the accessibility service, the overlay permission or an unconfirmed account - so his
     * first press did nothing and the reason was in a toast on a path he never reached.
     */
    private fun preconditions(): LinearLayout? {
        data class Missing(val label: String, val fix: () -> Unit)
        val missing = ArrayList<Missing>()
        // Accessibility is not listed here: it has one row in the «متقدم» card that carries its
        // state and opens the setting. Two rows leading to the same screen said the same thing
        // twice and made it look like two different problems.
        // «لتنين دول اشتالهم»: the two standing notices are gone from the page. The gates they
        // announced are not: a start still refuses without the overlay permission and still refuses
        // with no known account, and the refusal says what to do at the moment he tries to run.
        // A notice he has already read is not protection; it is a row that sits there for ever.
        if (missing.isEmpty()) return null
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Rows.GAP_DP) }
        }
        // One card holding the rows, divided, the way the reference groups them: three separate
        // cards for three lines of the same list read as three unrelated things.
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = surface()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Rows.GAP_DP) }
        }
        missing.forEachIndexed { i, m ->
            if (i > 0) {
                card.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)
                    ).apply { marginStart = dp(16); marginEnd = dp(16) }
                    setBackgroundColor(if (Surface.day) 0x1A000000 else 0x1AFFFFFF)
                })
            }
            card.addView(
                LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        m.fix()
                        build()
                    }
                    addView(TextView(this@HomeActivity).apply {
                        text = m.label
                        setTextColor(getColor(dev.glasskit.R.color.label))
                        IosTypography.apply(this, Style.BODY)
                        layoutParams = LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                        )
                    })
                    addView(android.widget.ImageView(this@HomeActivity).apply {
                        setImageResource(dev.glasskit.R.drawable.ic_chevron)
                        rotation = 90f
                        setColorFilter(getColor(dev.glasskit.R.color.muted))
                        layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
                    })
                }
            )
        }
        box.addView(card)
        return box
    }

    /** One cell of the switch bar: label above, switch under it, the whole cell pressable. */
    /**
     * What each cell governs, in his words where he has them. A switch that does not say what it
     * turns off is the thing he called decorative, so every cell carries its own line.
     */
    /** Set per build when a switch is on but something outside the app is blocking it. */
    private val cellBlocked = HashMap<String, String>()

    private fun switchHint(label: String): String? = cellBlocked[label] ?: when (label) {
        "أوتوبايليت" -> "البوت يدوس لوحده"
        "مراقبة فقط" -> "البوت يشوف ومش يدوس"
        "الفقاعة العائمة" -> "دايرة تحكم عايمة"
        "الاشعارات" -> "رسايل التطبيق بس"
        else -> null
    }

    private fun switchCell(label: String, on: Boolean, onTap: () -> Unit): LinearLayout {
        val hint = switchHint(label)
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            // 56 both ways, the one card height. The line under it already said so while the code said 52 and 66 -
            // a cell with a hint was a third height on a page whose cards are 56, and the sentence beside it
            // promised the number the code did not use.
            layoutParams = LinearLayout.LayoutParams(0, dp(Rows.HEIGHT_DP), 1f)
            isClickable = true
            isFocusable = true
            setOnClickListener { onTap() }
        }
        cell.addView(TextView(this).apply {
            text = label
            // CAPTION, the app's own small size, not a 9sp written here: one type scale, and the
            // cell is 56dp like every other card now.
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
            gravity = android.view.Gravity.CENTER
            setTextColor(getColor(dev.glasskit.R.color.secondary))
        })
        val sw = dev.glasskit.GlassSwitch(this).apply {
            isChecked = on
            // The cell is the target, not the switch: one press, one action, and the switch is the
            // state readout. A switch that also takes touches would swallow the press on its half.
            isClickable = false
            isFocusable = false
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(22)).apply { topMargin = dp(4) }
        }
        cell.addView(sw)
        if (hint != null) {
            cell.addView(TextView(this).apply {
                text = hint
                com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
                gravity = android.view.Gravity.CENTER
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(getColor(dev.glasskit.R.color.muted))
                setPadding(dp(2), dp(3), dp(2), 0)
            })
        }
        return cell
    }

    /**
     * A 1dp divider inside the switch bar: the rows and the cells are separated by a line rather
     * than by a gap, so the bar stays one piece of material instead of six tiles.
     */
    private fun hairline(vertical: Boolean): View = View(this).apply {
        if (vertical) {
            layoutParams = LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT)
                .apply { topMargin = dp(8); bottomMargin = dp(8) }
        } else {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                .apply { leftMargin = dp(14); rightMargin = dp(14) }
        }
        setBackgroundColor(0x2EFFFFFF)
    }

    /**
     * A gold card floats: the page shows under its soft shadow, and the blur behind it reads as
     * depth under a pane rather than as paint on the page. Elevation only, so no row below moves.
     */
    private fun floatAbovePage(card: View) {
        val density = resources.displayMetrics.density
        val radius = Surface.ROW_RADIUS_DP * density
        card.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radius)
            }
        }
        card.clipToOutline = false
        // Elevation is the one thing that is expensive to draw in software; the render harness has
        // no GPU, so it is switched off there and left on for the phone.
        // No elevation shadow: black, and it showed outside the card's curve at the four corners.
        // The haze around the card carries the depth instead.
        card.elevation = 0f
        card.invalidateOutline()
    }

    /** The autopilot card is a gold card too, so it gets the same glass and the same float. */
    private fun floatingGold(row: View) {
        val density = resources.displayMetrics.density
        row.background = GoldPlate(density)
        // The autopilot card is a slab too, so its content moves up to the face by the same half
        // thickness the 303 card's does - one rule, every gold card.
        val faceShift = GoldPlate.contentShiftPx(density)
        (row as? ViewGroup)?.let { group ->
            for (i in 0 until group.childCount) group.getChildAt(i).translationY = -faceShift
        }
        floatAbovePage(row)
    }

    private fun headerBlock(): LinearLayout {
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // No horizontal padding: the 303 card spans the page exactly like the cards below it.
            // The card is 90dp now and starts at the page's own top padding, with 4dp under it
            // before the switches: «كارت ٣٠٣ من ٣٢٤×١٣٨ لـ ٣٢٤×٩٠».
            setPadding(0, 0, 0, dp(4))
            // The card floats in a pool of its own gold: «حطه عايم و حوله ضباب». A radial gradient,
            // not a blur pass - it is the only glow on home, and the black field around it is what
            // makes it read.
            background = GoldHalo(resources.displayMetrics.density)
            // The floating card's shadow is drawn outside its bounds; clipping it away is what made
            // the lift invisible.
            clipChildren = false
            clipToPadding = false
        }

        // The badge: the number in a small rounded rectangle that hugs the digits, state colour on
        // the edge. The height stays 64dp so nothing below it moves; the width follows the digits.
        badge = FrameLayout(this).apply {
            // The height is set further down, once the badge is on the page's grid: this parameter
            // is overwritten there, and for three attempts today it was the one being edited while
            // the card on screen stayed exactly as it was.
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        // Water glass: a blurred glass layer carries the fill and the state colour, the digits sit
        // above it crisp. Below Android 12 the same drawable is plain glass with no blur.
        // Two glass layers so the state colour can cross-fade: the incoming layer fades up over
        // the outgoing one, quick and flat - no bounce, no glow.
        // He pointed at this card and said he wants everything like it, so the glass stack is the
        // default. The flat card of build 175 is kept behind Chrome.cardMaterial: both compile and
        // both render, and switching is that one constant.
        // Dark metal with gold light on it, not a gold fill: a deep base, one bright specular band
        // across the upper third, a light top rim and a dark bottom one.
        if (false) {
            val glassLp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            // The same 5-layer glass the bubble wears: body tint, refraction rim, specular light
            // from the upper left. Two layers so the state colour can cross-fade between them.
            badgeGlassA = GlassView(this, Mark303.RADIUS_DP, GOLD_GLASS_TINT).apply { layoutParams = glassLp }
            badgeGlassB = GlassView(this, Mark303.RADIUS_DP, GOLD_GLASS_TINT).apply {
                layoutParams = glassLp
                alpha = 0f
            }
            badge.addView(badgeGlassA)
            badge.addView(badgeGlassB)
            badgeRes = 0
        }
        wordmark = TextView(this).apply {
            text = "303"
            // Centred in the badge, no nudge: the digits are their own view in the row, so their
            // position comes from the row's gravity and the badge's padding, not from a fixed
            // translation that would mean something different at every text size.
            if (Chrome.heroGlass) {
                // The locked banner numeral: #3A2C0E at 31pt, dark on the gold rather than a light
                // numeral with a shadow under it.
                // «كبر ٣٠٣» and metal: 70dp, and the glyph itself carries a vertical gradient -
                // 255,250,219 at the top of the letterforms down to 198,146,46 at the bottom. A
                // single fill reads as paint; the gradient across the letters is what reads as
                // metal. The paint's colour is white so the shader's own colours arrive intact.
                // Sized by the numbers, not by eye: a 26dp cap height is a 34dp font, and the
                // glyph's baseline lands at 42dp from the card's top edge. The baseline is set
                // from the font's own ascent below, so the size can change without the number
                // walking off the card.
                setTextColor(0xFFE6C56B.toInt())
                // The same style the gold branch below already used: a number that is a KPI on one path and a
                // hand-set 26sp on the other is two sizes for one figure.
                IosTypography.apply(this, Style.KPI_NUMBER)
            } else {
                setTextColor(com.iosfeel.IosColors.GOLD_ACCENT)
                IosTypography.apply(this, Style.KPI_NUMBER)
            }
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            // The row is a LinearLayout, so a FrameLayout.LayoutParams here was ignored and the
            // numeral laid out 1dp wide - its box said nothing about where the glyph was, which is
            // why the counters kept landing on top of it. The box is the measured glyph.
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        // The rectangle hugs the digits: width comes from the number itself, with the stop-mark
        // space always reserved so a state change never resizes it.
        wordmark.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        // Metal, on the glyph itself: one vertical gradient from 255,250,219 at the top of the
        // letterforms to 198,146,46 at the bottom. It is set from the measured height - a height
        // known at measure time - rather than from a layout callback, because the callback version
        // produced a numeral that never appeared in the frame.
        if (Chrome.heroGlass) {
            wordmark.paint.shader = android.graphics.LinearGradient(
                0f, 0f, 0f, wordmark.measuredHeight.toFloat(),
                0xFFFFFADB.toInt(), 0xFFC6922E.toInt(),
                android.graphics.Shader.TileMode.CLAMP
            )
        }
        // The mark is a card on the page's own grid now: the full width every other card takes, the
        // same height, the same gap under it. It keeps the gold glass and its state cross-fade, and
        // elevation lifts it off the page so it reads as floating rather than as one more row.
        // The one height that reaches the pixels - today's 112, 128 and 136 were written into the
        // parameter above and thrown away here, which is why the card never changed size on screen.
        // 72dp is the card's height: the numeral, its gradient, the halo and the plate all stay, and
        // the card loses the 18dp of body it was carrying around them. He asked for the card itself to
        // be smaller, not for the block to stop being a hero card - «اقصد الكارت نفسه» - so this is a
        // trim and not a redesign. The 112, 128 and 136 that used to sit in this comment were never
        // drawn: the height below is the one that reaches pixels.
        badge.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(72)
        ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        badge.elevation = 9f * resources.displayMetrics.density
        // Glass, not a flat fill: the card shows a real blur of whatever is behind it, with the
        // gold light laid over that blur instead of over a solid colour.
        // The body is a tint, not a fill: over an opaque blurred capture it is what makes the card
        // read as glass instead of as a flat panel. At 0.5 the body transmitted 0.60 of the blur and
        // the interior measured flat; at 0.15 it transmits 0.88, so the rows behind arrive as shapes
        // at nearly their own strength while the gold still carries the card's colour.
        // The glass stays on the 303 card - "لااااا" when it was about to be taken off. What was
        // wrong is the colour: his gold over the new glass floor reads dark where it used to read
        // olive. The floor and the glass under it stay; the gold is the knob, and it is set in
        // GoldPlate.goldAlpha to match the pre-glass frame.
        CardBlur.install(this, badge, if (::pageScroll.isInitialized) pageScroll else null)
        // The glass sits inside the card rather than filling it: 14dp of body above it and 4dp
        // below, so the surface is 72dp of the card's 90 and the gold reads as a frame around it.
        // No inset: the gold plate and the glass surface now share the card's own bounds and its
        // 28dp corner, so no dark face can show between them at a corner. The 14dp/4dp inset was
        // what left the wedge he circled - the plate's gold stopped short of the card's outline.
        badge.setPadding(0, 0, 0, 0)
        floatAbovePage(badge)

        // The badge is the capture control: a tap starts the session (system consent first) and a
        // tap while it runs ends it. The stop mark is the affordance; the edge colour is the state.
        val badgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
            )
        }
        // The live indicator: a soft round dot in the state colour, in a fixed slot so the chip
        // never grows or spills. It pulses while the bot works, the way the phone's own does.
        stopMark = TextView(this).apply {
            text = ""
            background = Surface.dot(this@HomeActivity, getColor(dev.glasskit.R.color.emerald_light))
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply {
                marginStart = dp(8)
                marginEnd = dp(2)
            }
            visibility = android.view.View.GONE
        }
        // The wordmark is the card's «303» numeral, not a page title - it stays. What was removed
        // from this page is the band's title, which is a different view.
        badgeRow.addView(wordmark)
        badgeRow.addView(stopMark)
        // The capsule widens to say what the bot is doing, the way the island does: 303 alone at
        // rest, 303 plus one live word while it works. The tap stays the capture control.
        liveLabel = TextView(this).apply {
            text = ""
            setTextColor(getColor(dev.glasskit.R.color.label))
            IosTypography.apply(this, Style.CAPTION)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, 0, 0)
            visibility = android.view.View.GONE
        }
        badgeRow.addView(liveLabel)
        badge.addView(badgeRow)
        // The three counts on one line under the digits, the way the frame has them: one muted line,
        // middle-dot separated, and a dash where a number has never been recorded rather than a zero
        // that reads as a measurement.
        // Three columns inside the card, not one line: each number over its own label, with a thin
        // divider between them. This is the reference's stats row and it is the shape he pointed at.
        countsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            // The bottom strip, not the middle: the numeral owns the upper band.
            // Pinned from the top, not the bottom: the row's own box is taller than its two lines,
            // so anchoring it to the bottom edge put the visible text up where the numeral is.
            // 56dp from the card's top edge leaves the numeral its air and puts the counters' text
            // where his 62dp lands.
            // A fixed 34dp box on the card's bottom edge: the row's content is two short lines, but
            // its measured box was 40dp and the text sits at the box's top, which is what kept
            // putting the counters under the numeral. 34dp from the bottom puts the values at 54dp
            // from the card's top, below the 34dp numeral's descender.
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(30),
                Gravity.BOTTOM
            ).apply { bottomMargin = dp(14); marginStart = dp(20); marginEnd = dp(20) }
        }
        val labels = arrayOf("أحداث", "خطوات", "صور")
        for (i in 0 until 3) {
            // No dividers: one gold tone across the card, and the text is what tells the three
            // apart («خلي كله لون واحد»).
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val value = TextView(this).apply {
                text = "—"
                setTextColor(0xFF000000.toInt())
                // «صغرهم شويه»: one step down from the labels' size, which is what CAPTION is.
                IosTypography.apply(this, Style.CAPTION)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                // No extra line padding: the default font padding made the counters' box 46dp tall
                // for two short lines, which pushed the visible text up into the numeral.
                includeFontPadding = false
            }
            countValues[i] = value
            column.addView(value)
            column.addView(TextView(this).apply {
                text = labels[i]
                // «الخط مطفي»: the labels were near-black on gold and read as grime. 45,32,10 is
                // still dark, but it reads as ink rather than as a smudge.
                setTextColor(0xFF2D200A.toInt())
                IosTypography.apply(this, Style.CAPTION)
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(0, dp(1), 0, 0)
            })
            countsRow.addView(column)
        }
        badge.addView(countsRow)
        // The card is a slab: its face is half a thickness above the view's centre, so content
        // centred in the view sits low on the face. The digits move up by that half thickness and
        // by another 8dp, which is 14dp lower than they sat before today's attempts («٣٠٣ عايزه
        // تنزل تحت شويه»). The card draws at 112dp, so 8dp leaves gold above the digits and a gap
        // under them before the strip; at 14dp up the strip's count landed under the numeral's tail.
        // 30dp up, not 8: the surface's 14dp inset moves everything inside the card down, and the
        // label has to land 8dp below the surface top, which is y=46 on the page.
        // Baseline at 42dp from the card's top edge: the row sits at the badge's 14dp padding, so
        // it moves by (42 - 14) minus the glyph's ascent, read from the paint rather than guessed.
        // No padding on the card now, so the baseline is measured from the card's own top edge.
        // 16dp, not 42: with the inset gone the numeral rendered 26dp lower than this number asked
        // for (its glyph bottom landed at 73.7dp from the card's top edge, measured on the frame),
        // which put «10» straight on top of the «0». 42 - 26 = 16 puts the glyph bottom at 48dp and
        // leaves the counters, pinned to the card's bottom edge, 12dp of air under it.
        badgeRow.translationY = dp(16) + wordmark.paint.fontMetrics.ascent
        // Nothing inside the chip may be drawn outside it.
        badge.clipChildren = true
        badge.isClickable = true
        badge.setOnClickListener { onBadgeTap() }
        // A fresh badge starts at rest, and at rest it is MATCH_PARENT: there is no resting width to
        // measure any more, because the number that was measured here is what shrank the card.
        liveShown = false
        head.addView(badge)

        statusSub = TextView(this).apply {
            setPadding(dp(16), 0, dp(16), 0)
            setTextColor(getColor(dev.glasskit.R.color.muted))
            IosTypography.apply(this, Style.CAPTION)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, 0)
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        head.addView(statusSub)

        warnLine = TextView(this).apply {
            setPadding(dp(16), 0, dp(16), 0)
            setTextColor(getColor(dev.glasskit.R.color.amber))
            IosTypography.apply(this, Style.CAPTION)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, 0)
            visibility = android.view.View.GONE
        }
        head.addView(warnLine)

        // A crash belongs in the log, never on his screen: no exception text is drawn here.
        return head
    }

    /** Three figures, all of them counted: taught rows, taught steps, and whether capture is live. */
    /**
     * Home's card material: the app's row glass, with the page's one blurred capture under it.
     *
     * Home only, on purpose. The shared [Surface.row] is used by every page, and he asked for home
     * to be finished before any other page is touched - so the frost is put on here, at the one
     * place home asks for its surfaces, and the other pages keep the material they have today.
     */
    /**
     * Home's card body.
     *
     * He pointed at the four tiles and said the rest should be like them, then extended it: their
     * bodies have to be real too. So every card on home is one object - the tiles, the permission
     * box, the events box, the event rows and the «متقدم» block - with the same body, the same
     * thickness along its bottom edge and the same rim, in the dark metal. The gold card keeps its
     * own body; that one is the exception by his word.
     */
    private fun surface(): android.graphics.drawable.Drawable = FrostCard(
        SlabFace(resources.displayMetrics.density, Surface.ROW_RADIUS_DP),
        Surface.ROW_RADIUS_DP * resources.displayMetrics.density
    )

    /** The same frost at the card radius, for home's larger cards. */
    private fun glassCard(): android.graphics.drawable.Drawable = FrostCard(
        SlabFace(resources.displayMetrics.density, Surface.CARD_RADIUS_DP),
        Surface.CARD_RADIUS_DP * resources.displayMetrics.density
    )

    /**
     * One of home's action rows, in the card's material instead of the row's.
     *
     * The shared builder is left exactly as it is - every other page uses it, and he asked for home
     * to be finished before anything else is touched. The row is built by it and then given home's
     * body and frost, so the change cannot reach a page it was not meant for.
     */
    private fun action(
        label: String,
        subtitle: String? = null,
        topMarginDp: Int = com.fishbot.ui.Rows.GAP_DP,
        onClick: () -> Unit
    ): LinearLayout {
        val row = com.fishbot.ui.Rows.action(this, label, subtitle, topMarginDp, onClick)
        row.background = surface()
        return row
    }

    /** A control: one step lighter than a readout, so "this opens something" reads at a glance. */
    private fun control(): android.graphics.drawable.Drawable = Surface.control(this)

    /** Equal columns, 10dp apart: the spec's gap between the KPI cards, 5dp on each side. */
    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        .apply { marginStart = dp(5); marginEnd = dp(5) }

    /** The round icon holder, in the kit's roundest squircle. */
    private fun circle(lit: Boolean): android.graphics.drawable.Drawable = Surface.disc(this, lit)

    /**
     * The active event: an ordinary row with the gold on its edge. It used to be a filled gold
     * capsule, which read as a block laid over the row above it.
     */
    private fun gold(): android.graphics.drawable.Drawable = Surface.gold(this)

    /**
     * One action, and only one. It is the teach when nothing is taught, and the run of the row that
     * has a path when there is one; its caption says which row, so its meaning is never a guess.
     */
    /**
     * Closes what is open on the page and says whether it did. The way back always works, and with the
     * events list open the way back is that list closing rather than the page changing.
     *
     * One panel, and the code says one: this used to check and clear runOpen and accountsOpen as well,
     * and neither can ever be true - there is no run panel and no accounts panel in this file. A close
     * path that reads as covering three panels while covering one is what the next section added beside
     * the events list would have found, under a sentence claiming it was covered. If a second panel
     * comes back, it belongs in one field that both the open and the close path read.
     */
    private fun closeTopPanel(): Boolean {
        if (!eventsOpen) return false
        eventsOpen = false
        build()
        return true
    }

    /** The deck: home and settings, side by side in this window. */
    private var deck: PageDeck? = null

    /** Tag on the «اللي البوت شايفه» overlay, so a second tap does not stack a second page. */

    /** Tag on the «الأحداث» page over home, so a second tap does not stack a second copy. */
    private val EVENTS_LIST_TAG = "events-list-page"

    /** Tag on the gallery page over home. */
    private val GALLERY_TAG = "gallery-page"

    /** Tag on «نسخة احتياطية», the page that saves his taught work to a file and loads it back. */
    private val BACKUP_TAG = "backup-page"

    /**
     * Every page that can stand over home, in the order back closes them.
     *
     * Two readers walk this list: closeTopOverHome and pageOverHomeForTest. They used to hold their
     * own copies of three tags, so the event page - opened with a fourth - was invisible to both and
     * system back fell through to the exit prompt with the page still up. One list, both readers, and
     * a page added here is a page back knows about.
     */
    private val OVER_HOME_TAGS =
        listOf(BACKUP_TAG, GALLERY_TAG, EVENTS_LIST_TAG, EVENT_DETAIL_TAG, TREE_TAG)

    private var browsePage: BrowsePage? = null
    // Built ahead of the tap and held off the deck: the page's own build is the slow part of going
    // forward, and on a tap it lands on the frame that has to move.
    private var preparedTree: android.widget.FrameLayout? = null
    /** The page the deck was on before this window was built, restored once settings exists. */
    private var pendingDeckPage: Int = 0
    private val STATE_DECK_PAGE = "deck_page"

    /**
     * A start that is still waiting for the system's consent prompt.
     *
     * That prompt is an activity of the system's, and this page is recreated behind it when the phone is turned
     * or the theme changes - the manifest gives it no configChanges. Everything that makes up "a start is in
     * flight" lived in instance fields, so the answer came back to an instance that had armed nothing: a granted
     * consent fell into the row branch, which had no row, and the session he had just approved never started.
     * The badge was worse off - it still believed a prompt was open, so every later press returned at the
     * consentPending check and did nothing, with no sentence, until the page was recreated again.
     */
    private val STATE_PENDING_BADGE = "pending_badge_start"
    private val STATE_PENDING_ROW = "pending_row"
    private val STATE_CONSENT_PENDING = "consent_pending"
    private val STATE_PENDING_AUTOPILOT = "pending_autopilot"

    /**
     * The 303 card stays where it is while the page moves under it.
     *
     * A translation against the scroll was not enough: the card is rebuilt with the page, and the
     * instance being moved was not the one on screen. So the card is lifted out of the scrolling
     * column into a fixed overlay at the top of the page, and the column itself is pushed down to
     * the card's bottom edge - the list starts under the card, and the rows pass under it.
     */
    private lateinit var cardOverlay: FrameLayout
    /**
     * The fog band that used to sit behind the card. It is gone: he asked for the layers behind the
     * card to be removed, and it was also what darkened everything around the card to fake
     * separation. The card now sits on the page by its own edge and its own light. The field stays
     * nullable so the placement code that still asks about it can answer "nothing there".
     */
    private var underCardFog: EdgeFogView? = null
    /**
     * The band above and around the banner, dimmed into the page's own colour.
     *
     * He marked six points along the top of the screen and said "مكان ما انا حاطط نقط اعملها ضبابيه
     * و تعتيم بنفس الخلفيه": the row behind the banner was peeking out there as pale patches of
     * letters and edges. It is not a glow and it is not a stain - it is the page showing - and the
     * answer is the same as for the cards: nothing pale above the card, the row dissolves into the
     * page. The band is the page's own colour, #14171C, at full strength down to the card's bottom
     * edge and fading out just below it, so there is no line where it stops.
     */
    private var topScrim: View? = null

    /** The band at the screen's bottom edge: the page's own colour, fading to nothing upward. */
    private var bottomFog: View? = null

    fun pinCard() {
        val d = deck ?: return
        val card = if (::badge.isInitialized) badge else return
        val density = resources.displayMetrics.density
        if (!::cardOverlay.isInitialized) {
            cardOverlay = FrameLayout(this)
            // Above the band, not under it: the card moves up toward the top edge, and the band is
            // drawn over the deck, so a card in the deck is a card the band paints over. The
            // window's content is the one place above both.
            val cardHost: android.view.ViewGroup =
                findViewById<android.view.ViewGroup>(android.R.id.content) ?: d.homeSlot
            cardHost.addView(cardOverlay, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
            // Above everything, in the content view: the strip is the last thing drawn in its own
            // band, so nothing in the list can paint over it. It is not a sibling of the card any
            // more - it was being composited UNDER the list, which is why every measurement said it
            // was present and every frame showed the row's text crisply through it. It cannot cover
            // the card either: its band stops exactly on the card's top edge.
            val scrim = TopScrim(this).apply {
                host = if (::pageScroll.isInitialized) pageScroll else null
            }
            val contentRoot = findViewById<android.view.ViewGroup>(android.R.id.content)
            contentRoot?.addView(scrim, android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            ))
            topScrim = scrim
            // The band and the card are one object. Whatever lifts or translates the card, the band
            // takes the same translation on the same frame, so the seam he circled - the strip
            // staying put while the banner rises - cannot open. A pre-draw copy rather than a
            // sibling that happens to line up at rest: it holds for any future animation too.
            (findViewById<View>(android.R.id.content) ?: cardOverlay).viewTreeObserver.addOnPreDrawListener(
                object : android.view.ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        val band = topScrim
                        if (band is TopScrim && ::pageScroll.isInitialized) {
                            // A new capture means the frost is stale: redraw the band on the frame
                            // the capture lands, not on the next thing that happens to move.
                            if (PageGlass.hostFor(pageScroll)?.bitmap !== band.frostFor) band.invalidate()
                        }
                        if (band != null && ::badge.isInitialized) {
                            if (band.translationY != badge.translationY) {
                                band.translationY = badge.translationY
                            }
                            if (band.translationX != badge.translationX) {
                                band.translationX = badge.translationX
                            }
                        }
                        return true
                    }
                }
            )
        }
        hoistCard(card, density)

    }

    /** Moves the card out of the column. The column's top margin is what stands in for it. */
    private fun hoistCard(card: View, density: Float) {
        // One card in the overlay, ever. A rebuild makes a new card, and the old one used to stay
        // where it was, so copies stacked on top of each other over time.
        for (i in cardOverlay.childCount - 1 downTo 0) {
            val child = cardOverlay.getChildAt(i)
            if (child !== underCardFog && child !== card && child !== topScrim && child !== bottomFog) cardOverlay.removeViewAt(i)
        }
        val parent = card.parent as? ViewGroup ?: return
        val lp = card.layoutParams
        parent.removeView(card)
        // Nothing is left in the column where the card was. placeCard already moves the whole column
        // down by the card's own bottom (top + height), so the column's top edge IS the card's bottom
        // edge; a spacer of the card's height here would reserve that space a second time and open
        // home with a dead band the height of the card. The hole is the column's top margin now.

        val cardHeight = lp.height.takeIf { it > 0 } ?: (84 * density).toInt()
        card.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, cardHeight
        )
        cardOverlay.addView(card)

        // The card sits where it sat before it was hoisted: at the top of the page's content, which
        // starts below the status bar. A flat 14dp put its rim against the window edge and cut it.
        placeCard(cardHeight)
        pageScroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeCard(cardHeight) }
        // The card's own height too. The column's top padding is the card's bottom edge, and it is
        // computed from a height that is only real once the card has been laid out - so on the first
        // pass the padding can be short and the first row sits under the card with its title cut.
        // The card's layout change is the signal that the number is finally true.
        card.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) placeCard(bottom - top)
        }

    }

    /**
     * The band at the screen's bottom edge.
     *
     * It goes on the window's content view and is brought to the front, not into the card's
     * overlay: the home slot is as tall as its content, so a band pinned to the bottom of that slot
     * sits below the window and never draws. This is the layer the window itself ends at.
     */
    /**
     * Home's bottom fog.
     *
     * The mirror of the strip above the card: the page's own field at the screen's bottom edge,
     * graduating to nothing upward. It was flat black, and on a black page that draws nothing at all
     * - measured, the last two hundred rows were 0,0,0. The field colour graduates instead, so the
     * fog is there to see and has no edge where it ends.
     */
    private fun installBottomFog() {
        val host = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val band = bottomFog ?: com.fishbot.ui.PageBands.footBand(this)
        if (band.parent == null) {
            host.addView(band, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(com.fishbot.ui.PageBands.RAMP_DP)
            ).apply { gravity = android.view.Gravity.BOTTOM })
            bottomFog = band
        }
        // No bringToFront(): the band is added last on this path, and a door opened later must
        // cover it - the page he is on is drawn over the page he came from, band and all.
    }

    /** Puts the pinned card and its fog at the page's own top offset, whatever the insets are. */
    private fun placeCard(height: Int) {
        if (!::cardOverlay.isInitialized) return
        val density = resources.displayMetrics.density
        // The scroll's padding already carries the status bar plus the page's own 12dp, which is
        // exactly where the card lived before it was lifted out.
        // Lower than the page's content top: he has asked twice, and the clip below is what makes
        // it safe - nothing can draw above the card however low it sits.
        // Below the band, not under it. The band is the page's own top edge now, and a card that
        // starts at the old 42dp sits inside it with the title drawn across its face - the same
        // "title dropped on the content" he rejected, one layer down.
        // The card takes the wordmark's place: the top of the page, with the list passing under it.
        // It starts where the band ends - the band's body is drawn over the deck, so a card inside
        // the band is a card half-hidden behind it.
        // Below the status bar, not at a flat number: at 56dp the card's top went under the window's
        // own inset and the numeral was clipped off the top of the screen.
        val top = com.fishbot.ui.FloatingBack.statusBarInset(this) + (10 * density).toInt()
        (cardOverlay.getChildAt(cardOverlay.childCount - 1).layoutParams as? FrameLayout.LayoutParams)
            ?.let { lp -> lp.topMargin = top; cardOverlay.getChildAt(cardOverlay.childCount - 1).layoutParams = lp }

        // The card's REAL height, measured after layout, not the height its layout params asked
        // for: a card that lays out taller than its params leaves the column starting inside it, and
        // the first row then shows through the card. This is the number that was a constant and
        // should never have been.
        val card = cardOverlay.getChildAt(cardOverlay.childCount - 1)
        val realHeight = if (card.height > 0) card.height else height
        // The numbers, for the render harness: two raises were guessed from a screenshot and both
        // were wrong, so the frame's own report says where the card actually landed.
        debugCardTop = top
        debugCardHeight = realHeight
        debugCardY = card.top
        debugCardTranslation = card.translationY

        (topScrim as? TopScrim)?.let {
            // A strip one row tall, stuck to the card's top edge and flush with it: "خليها عائمه
            // لازقه ف الكارت ٣٠٣". It starts a row's height above the card and ends exactly on the
            // card's own top, so there is no gap and nothing of it lands on the card's face.
            if (it.host == null && ::pageScroll.isInitialized) it.host = pageScroll
            // Top of the stack, every layout. It is added to the content view when the card is
            // pinned, which can happen before the page finishes building - and anything added to
            // the content after it then draws over it. That is why the black dimmed the row's text
            // (it was above it at one point in the stack) and the frost never covered it: the strip
            // has to be the last child, not merely a child.
            (it.parent as? android.view.ViewGroup)?.bringChildToFront(it)
            // Its own height, not the row height: the strip was sized to the card as it was, and the cards shrank.
            val band = (TOP_STRIP_DP * density).toInt()
            val start = (top - band).coerceAtLeast(0)
            val end = top
            if (it.topPx != start.toFloat() || it.bottomPx != end.toFloat()) {
                it.topPx = start.toFloat()
                it.bottomPx = end.toFloat()
                it.invalidate()
            }
        }

        // The list runs under the card now instead of stopping at its bottom edge. It used to start
        // at the card's bottom, which is why the glass could only ever photograph an empty page: no
        // row was behind it, at rest or while scrolling. The scroll begins at the page's top and the
        // column's own top padding is what puts the first row below the card at rest, so a row
        // scrolled up travels behind the glass and the blur has something to show.
        (pageScroll.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            if (lp.topMargin != 0) {
                lp.topMargin = 0
                pageScroll.layoutParams = lp
            }
        }
        // The column's top padding is the card's bottom edge, measured from the scroll's own content
        // top: the scroll's padding already moves the column down, so it comes off this number.
        // Plus a gap: the first row used to touch the card's bottom edge, which reads as one object
        // rather than as a floating surface over a list.
        val columnTop = (top + realHeight - pageScroll.paddingTop + (12 * density).toInt())
            .coerceAtLeast(0)
        (pageScroll.getChildAt(0) as? View)?.let { column ->
            if (column.paddingTop != columnTop) {
                column.setPadding(
                    column.paddingLeft, columnTop, column.paddingRight, column.paddingBottom
                )
            }
        }
        // The rounded cut belonged to the list's old top edge, which was the card's bottom. The list
        // starts at the page's top now and that edge is behind the card, so the cut is off: it would
        // only shave the corners of rows nobody can see.
        // Nothing to switch off here: topRadiusPx is initialised to 0f and nothing in this app ever sets
        // it above zero, so the guard that used to sit here (`if (it.topRadiusPx != 0f) it.topRadiusPx = 0f`)
        // could not be true and read as «the cut is on and this turns it off». The class stays - deleting
        // it invites someone re-adding it - and this is the place they would look for the reason.
    }

    /**
     * A page opened over home, the way «اللي البوت شايفه» is: its own layer, its own way out.
     *
     * Home is alone in the deck now, so a page is not something the deck travels to - it is added
     * over home and taken away again. One place adds it, one place removes it, so every door on
     * home opens the same kind of thing.
     */
    private fun openOverHome(
        tag: String,
        title: String? = null,
        /** One opaque pure black layer behind everything the page draws, instead of the wash. */
        opaqueBlack: Boolean = false,
        /** False for a page that draws no band at all: no body, no fade, no title. */
        band: Boolean = true,
        /** True for a page whose own surface is the glass: no black, no wash, the page shows home. */
        glassLayer: Boolean = false,
        /**
         * False for a page that builds its own bottom fog under its own control.
         *
         * The door adds its bands after the page, so a door band is a sibling that draws over the
         * whole page subtree - the record control included. The events page builds the fog its pill
         * stands in, inside the page, and a second band on the door put the one action on that page
         * under an 88dp blur and darkened the page's foot twice.
         */
        foot: Boolean = true,
        /**
         * Which of the five pages this is, for the bar's own lit word. Null for a page that is not
         * one of the five: the bar is still there, because every page has to reach the others, and
         * none of its words is the page he is standing on.
         */
        slot: PageBar.Slot? = null,
        build: (android.view.ViewGroup) -> android.view.View
    ) {
        val host = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        // The guard has to look where the door goes. It searched the content area while the door is
        // added to the decor view, so two taps on «الأحداث» stacked two doors, two glasses and two
        // back buttons, and closing removed only the top one.
        val windowNow = window.decorView as? android.view.ViewGroup
        if (windowNow?.findViewWithTag<android.view.View>(tag) != null) return
        // The swipe is a way out he uses with one thumb, not a page closing itself, so it answers
        // like the back gesture and the chevron: a teach that belongs to this page is stopped and
        // saved before the page goes. It used to be the one exit that left the recording running with
        // the page that started it gone.
        val door = com.fishbot.ui.DoorFrame(this) { stopTeachOfPage(tag); closeOverHome(tag) }
        door.tag = tag
        // The shared shell: every page over home is built here, so every page gets the same glass
        // standing on home, the same floating back button in the same place, and the same swipe
        // away. A page cannot be added without them because there is no other way to add one.
        val page = build(host)
        val glass = com.fishbot.ui.BlurPageSurface(this).apply {
            // The whole of home, not its first child: the 303 card is an overlay on the content view,
            // so capturing child 0 left the card - the one bright thing behind this page - out of the
            // capture, and the frost had nothing but the page's black to blur. The door is on the
            // window, not on the content view, so capturing the content view cannot photograph it.
            source = host
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
            post { refresh(this@HomeActivity) }
        }
        door.addView(glass)
        // The page's own layer, under everything it draws.
        //
        // «خلفيه شفافه» was the ask, and over a black home a transparent page reads black; the wash
        // that followed it moved the page by 3/255 a step and he rejected it - «دي متنفعش». What he
        // asked for instead is one opaque pure black layer for the whole page: not glass, not a
        // wash, not a tint over something else, and not several stacked surfaces. The pages that
        // have not been converted still carry the low white wash.
        val layer = android.view.View(this).apply {
            setBackgroundColor(
                when {
                    // The page's own surface is the glass: nothing is painted here, so the blurred
                    // home underneath is what the page's cards stand on.
                    glassLayer -> 0x00000000
                    opaqueBlack -> 0xFF000000.toInt()
                    else -> android.graphics.Color.argb((255 * pageWash).toInt(), 255, 255, 255)
                }
            )
            // No elevation: elevation decides the draw order among siblings, and at 1f this layer
            // painted over the page it is supposed to sit behind - the first frame with the black
            // page showed the title and the chevron and nothing else.
        }
        door.addView(layer, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        // Every page opened from home stands on a live backdrop: one RenderNode of the page's own
        // content, blurred by the GPU on API 31 and up, which every surface on it samples. One host
        // here covers event detail, the events list and recorded images together - they are all
        // pages on this door - so a page cannot be wired and its neighbour forgotten.
        val backdrop = BackdropHost(this)
        backdrop.addView(page, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        door.addView(backdrop, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        // The bands: a fixed frosted top band with the page's title in it, and a frosted bottom
        // zone, both photographing the page under them. His rule, on every page over home: nothing
        // is drawn over the list unblurred, and the title never scrolls away with the content.
        val scrollUnder = findScrollIn(page)
        // Every page over home refreshes its glass as it scrolls, not only when it is built: the
        // capture is what the page's cards stand on, and a capture taken once shows the top of the
        // list under a scrolled page. The browse and gallery pages already did this for themselves.
        scrollUnder?.viewTreeObserver?.addOnScrollChangedListener { glass.refresh(this) }
        val d0 = resources.displayMetrics.density
        // The bands are drawn above the page, not inside it, and the page's own cards cannot climb
        // over them: elevation decides the order among siblings here, and a card inside the page
        // that sets one used to paint over the band and leave the title looking like it sat inside
        // the list. The band and the title are the topmost things on the page, always.
        // A page with its own opaque black layer has nothing for the scrim to darken, so it asks for
        // none and keeps the blur: the blur is what stops the tiles cutting through the title.
        // One darkness for both ends, and it is the measured one: every page reads 80.3 at the
        // edge of either band. There is no second scrim number to choose from any more.
        val bandScrim = if (opaqueBlack) com.fishbot.ui.PageBands.NO_SCRIM
        else com.fishbot.ui.PageBands.FOOT_SCRIM
        // No band on a page that asks for none: «شيل أي بار على الشاشة». The page is on the door and
        // nothing is drawn over it, so the list runs from the status bar down and the chevron floats
        // over it with nothing behind it; the page's own top inset keeps the first row clear of both.
        if (!band) {
            // The system every page without a band wears, in one place so the pages cannot drift:
            // a light fog at the top edge and its mirror at the bottom edge, both behind everything
            // the page draws, and the title floating centred on the chevron's line with no bar and
            // no surface behind it.
            val df = resources.displayMetrics.density
            fun dpf(v: Int) = (v * df).toInt()
            // The same fog home wears, the same numbers: the field's colour at full strength on
            // the screen's edge, nothing by 96dp, one gradient and no second layer. The old pair
            // here were 55% and 30% black - a darkening, not a fog - and a page over home stands on
            // home's own black field, so the two now measure the same as home does.
            door.addView(com.fishbot.ui.PageBands.top(this), FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dpf(com.fishbot.ui.PageBands.RAMP_DP)
            ).apply { gravity = android.view.Gravity.TOP })
            door.addView(com.fishbot.ui.PageBands.footBand(this), FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dpf(com.fishbot.ui.PageBands.RAMP_DP)
            ).apply { gravity = android.view.Gravity.BOTTOM })
            // «الضباب تحت الازرار العائمه»: the fog is behind everything the page draws, so a floating
            // pill or a card crossing the band is its own colour and not the fog's value at that row.
            // The strips are added above the page and the page is lifted back over them here, which
            // leaves the order: home's glass, the fog, the page, then the title and the way back.
            // The page now lives inside its backdrop host, so the thing to lift above the fog is the
            // host, not the page: a page that is not a child of the door cannot be moved in it.
            door.bringChildToFront(backdrop)
            if (title != null) {
                door.addView(TextView(this).apply {
                    text = title
                    setTextColor(0xFFFFFFFF.toInt())
                    IosTypography.apply(this, Style.TITLE)
                    setTypeface(typeface, Typeface.BOLD)
                    setShadowLayer(dpf(10).toFloat(), 0f, dpf(2).toFloat(), 0xE6000000.toInt())
                    gravity = android.view.Gravity.CENTER
                    setPadding(dpf(24), 0, dpf(24), 0)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    isClickable = false
                }, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, dpf(44)
                ).apply {
                    gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
                    topMargin = com.fishbot.ui.FloatingBack.statusBarInset(this@HomeActivity) + dpf(24)
                })
            }
        }
        // The band stands on the door beside the page, so it cannot find the page's node by walking
        // up the tree: it is handed the node. Without this it photographed the page instead, and a
        // photograph of a scroll is what «دا رسمه وبتتعمل عليها بلور» means.
        // No elevation on the band: it is added after the page, so the order alone keeps it above the
        // list, and elevation here bought it a shadow and the right to paint over the way back. A
        // chevron at 0 behind a band at 24 is a chevron that is not there.
        // The top fog takes its own, heavier start: 30% over a near-black page is a ramp nobody can
        // see, and the distance is fixed by where the fog ends.
        val headScrim = bandScrim
        val topBand = if (band) com.fishbot.ui.PageBands.top(this, headScrim).apply {
            source = scrollUnder
            live = backdrop
            elevation = 0f
        } else null
        if (topBand != null) door.addView(topBand, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            // The same fade as the foot, measured from the screen's own top edge: the strip is
            // inside it, not added to it, or the top ramp is longer than the bottom one.
            (com.fishbot.ui.PageBands.RAMP_DP * d0).toInt()
        ).apply { gravity = android.view.Gravity.TOP })
        // The bottom fog takes its own, heavier darkness: the shape is the top's, mirrored, but the
        // top's 30% sits over a blur and this one sits over rows that are already near-black.
        val footScrim = bandScrim
        // Held in a val: the foot band photographs the page too, and the page's one scroll listener
        // has to tell it to shoot again. Without that it kept the first frame while the list moved.
        val footBand = if (band && foot) com.fishbot.ui.PageBands.footBand(this, footScrim).apply {
            source = scrollUnder
            live = backdrop
            elevation = 0f
        } else null
        if (footBand != null) door.addView(footBand, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            (com.fishbot.ui.PageBands.RAMP_DP * d0).toInt()
        ).apply { gravity = android.view.Gravity.BOTTOM })
        // The band's title is part of the band: on a page without one the door draws the floating
        // title instead, and drawing both put the name on the page twice, one over the other.
        if (band && title != null) {
            val bandTitle = com.fishbot.ui.PageBands.title(this, title).apply { elevation = 0f }
            door.addView(bandTitle)
            // It starts low in the band and climbs onto the bar as the list moves, where it stays.
            com.fishbot.ui.PageBands.pinTitle(bandTitle, scrollUnder, topBand, footBand)
        }
        // The arrow is the same exit as the back gesture, so it answers the same way: a live teach that
        // belongs to this page is stopped and saved before the page goes, which the system back and the
        // swipe already do (closeTopOverHome) and this door did not - so the same exit left two states,
        // and this one kept recording after the page that started it was gone.
        val back = com.fishbot.ui.FloatingBack.button(this) { stopTeachOfPage(tag); closeOverHome(tag) }
        if (band) (back.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            // A 48dp bar holds a 44dp circle with 2dp at each end, and that centring is deliberate:
            // the name ends on this line too, so the two share it.
            lp.topMargin = com.fishbot.ui.FloatingBack.statusBarInset(this) + (2 * d0).toInt()
            back.layoutParams = lp
        }
        // On a banded page the button belongs to the page's own layer: it is added last, at the same
        // elevation as the band and the title, so it sits on the bar with no shadow of its own.
        // Without a band it keeps its lift, because then there is nothing behind it but the list.
        back.elevation = if (band) 0f else 28f * d0
        if (opaqueBlack) {
            // The shell's circle is a surface with a rim, and on this page the only lines allowed
            // are the floating bar, the pictures, the date and the title. The chevron stands alone.
            back.background = null
        }
        door.addView(back)
        // A page that draws itself inside a WindowFrame wears the button on the window's corner,
        // not the screen's: on the gallery it sat half outside the glass.
        //
        // The page may not have built its window yet when it is added - the gallery builds one when
        // it attaches - so this is done here and again on the next frame, once. A page cannot seat
        // this button itself: the door adds it after the page, and chasing it from the page is how
        // it ended up half outside in the first place.
        val seatBack = Runnable {
            findWindowFrame(page)?.let { frame ->
                // «خلي الصفحه دي من غير الحواف»: no rim on any page standing over home.
                frame.showRim = false
                // No sheet of its own: the page over home is glass.
                frame.showFace = false
                // And no second fog: the door already fogs this page, top and bottom.
                frame.showFog = false
                val d = resources.displayMetrics.density
                (back.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                    // Only the button's own margin: the window's inset is the door's, applied as a
                    // translation when the door lays out (see DoorFrame.onLayout).
                    val wantEnd = (com.fishbot.ui.FloatingBack.MARGIN_START_DP * d).toInt()
                    val wantTop = ((if (band) 2 else com.fishbot.ui.FloatingBack.MARGIN_TOP_DP) * d).toInt() +
                        com.fishbot.ui.FloatingBack.statusBarInset(this)
                    if (lp.marginEnd != wantEnd || lp.topMargin != wantTop) {
                        lp.marginEnd = wantEnd
                        lp.topMargin = wantTop
                        back.layoutParams = lp
                    }
                }
                frame
            }
        }
        seatBack.run()
        door.post(seatBack)
        // The way between the pages, in the door's own layer and last, so no page's content can draw
        // over it. The page is handed a shorter box by the backdrop's bottom margin: its own bottom
        // control - the gallery's bar, the event's gold pill - then stands above this one, and nothing
        // inside the page had to change for that.
        val bar = PageBar(this, slot, ::startVerdict, {
            // A press on the bar's run control is the same press home's card makes. The one thing it
            // has to do first is step off the page when the verdict opens a page of its own - a teach
            // opens the row, and the door it is standing on would swallow that press.
            val now = startVerdict()
            if (now.opens == Gates.Opens.TEACH) closeAnyPageOverHome()
            startPress(now)
            pageBar?.refresh()
            renderStatus()
        }, ::onBarPick)
        pageBar = bar
        // The page's box is shortened by the bar's own height, and that height is whatever the window
        // says the system strip is - not the framework dimen, which is not a promise under gesture
        // navigation. The bar reports the number once it has been laid out with the real insets, and
        // the page's own bottom control moves with it: one number for both, or one of them ends up in
        // the gesture area.
        fun seatBar(h: Int) {
            (backdrop.layoutParams as? FrameLayout.LayoutParams)?.let {
                if (it.bottomMargin == h) return
                it.bottomMargin = h
                backdrop.layoutParams = it
            }
            (bar.layoutParams as? FrameLayout.LayoutParams)?.let {
                if (it.height == h) return
                it.height = h
                bar.layoutParams = it
            }
        }
        bar.onHeight = { h -> seatBar(h) }
        seatBar(PageBar.heightPx(this))
        door.addView(bar, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, PageBar.heightPx(this)
        ).apply {
            gravity = android.view.Gravity.BOTTOM
            // The page's inset, not its own: the bar is a child of a layer that spans the window, so
            // nothing but this margin keeps it from being wider than the cards above it.
            marginStart = (PageInset.DP * d0).toInt()
            marginEnd = (PageInset.DP * d0).toInt()
        })
        // The window's own view, not the content area: content sits below the status bar, so a page
        // added there left the bar's strip showing black above the glass. The page's own chrome
        // clears the bar through FloatingBack.statusBarInset().
        val window = window.decorView as? android.view.ViewGroup ?: host
        window.addView(door, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    /** The scroll a page's content lives in, so the bands can photograph what passes under them. */
    private fun findScrollIn(v: android.view.View): android.view.View? = when (v) {
        is android.widget.ScrollView -> v
        is android.view.ViewGroup -> (0 until v.childCount)
            .firstNotNullOfOrNull { findScrollIn(v.getChildAt(it)) }
        else -> null
    }

    /** The window a page draws itself in, if it has one. */
    private fun findWindowFrame(v: android.view.View): com.fishbot.ui.WindowFrame? = when (v) {
        is com.fishbot.ui.WindowFrame -> v
        is android.view.ViewGroup -> (0 until v.childCount)
            .firstNotNullOfOrNull { findWindowFrame(v.getChildAt(it)) }
        else -> null
    }

    /** The read page standing on the door right now, if it is open. */
    private fun browsePageOnDoor(): com.fishbot.ui.BrowsePage? {
        val decor = window?.decorView as? android.view.ViewGroup ?: return null
        for (i in decor.childCount - 1 downTo 0) {
            val tag = decor.getChildAt(i).tag as? String ?: continue
            if (tag !in OVER_HOME_TAGS) continue
            findBrowsePage(decor.getChildAt(i))?.let { return it }
        }
        return null
    }

    /** The read page anywhere under [v]: it stands inside a BackdropHost, not as the door's child. */
    private fun findBrowsePage(v: android.view.View): com.fishbot.ui.BrowsePage? = when (v) {
        is com.fishbot.ui.BrowsePage -> v
        is android.view.ViewGroup -> (0 until v.childCount)
            .firstNotNullOfOrNull { findBrowsePage(v.getChildAt(it)) }
        else -> null
    }

    /**
     * The gallery page anywhere under [v], not only as a direct child.
     *
     * Every page opened from home stands inside a BackdropHost, so the gallery is a grandchild of
     * the door. The scan here looked at direct children only, found nothing, and the page's detach
     * - the back callback on this activity's dispatcher, the two-thread pool, the thumbnail cache -
     * never ran on the one route to the gallery the app uses.
     */
    private fun findGalleryPage(v: android.view.View): com.fishbot.ui.GalleryPage? = when (v) {
        is com.fishbot.ui.GalleryPage -> v
        is android.view.ViewGroup -> (0 until v.childCount)
            .firstNotNullOfOrNull { findGalleryPage(v.getChildAt(it)) }
        else -> null
    }

    /** Hides the system bars for a page that fills the screen, and puts them back afterwards. */
    private fun hideSystemBars(hide: Boolean) {
        val w = window ?: return
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val c = w.insetsController ?: return
            if (hide) c.hide(android.view.WindowInsets.Type.statusBars())
            else c.show(android.view.WindowInsets.Type.statusBars())
        } else {
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = if (hide) {
                android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            } else {
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            }
        }
    }

    private fun closeOverHome(tag: String) {
        val window = window?.decorView as? android.view.ViewGroup
        val host = window ?: findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val door = host.findViewWithTag<android.view.View>(tag) ?: return
        // Let the page go before the view goes: the gallery installs a back callback on this
        // activity's dispatcher and holds a two-thread pool, an image cache and a quarter-scale
        // bitmap. Removing the view alone left all of it behind, and at equal priority the
        // platform calls the most recently registered callback - so a closed gallery's dead
        // callback shadowed home's own and back stopped working for the rest of the session.
        if (tag == EVENTS_LIST_TAG) hideSystemBars(false)
        if (tag == EVENT_DETAIL_TAG) detailRowId = null
        findGalleryPage(door)?.detach()
        // Same reason as the gallery: a page that is only removed leaves its back callback on the
        // dispatcher, and the most recently registered one shadows home's own.
        findBrowsePage(door)?.detach()
        pageBar = null
        host.removeView(door)
        // The page under this one is what he comes back to, and a page changes things home draws: the
        // pick the start button names, the ticks, a row's benched state. The deck's own close refreshes
        // home and this door did not, so a row picked on the events page left the button saying «كل
        // الأحداث» over a run that played that row.
        refresh()
    }

    /**
     * The tag of the page standing on the door, if any, without closing it.
     *
     * The door on TOP, which means added last - not the first tag this file happens to list. Two doors
     * stand at once when the event page is opened from a row on the events list, and the list order
     * named the one underneath: the bar word then stopped the list's teach and closed both doors,
     * leaving the teach of the page he was looking at running with no page - the state the four door
     * fixes were written to end. Same walk as [closeTopOverHome], for the same reason.
     */
    private fun openPageOverHome(): String? {
        val decor = window?.decorView as? android.view.ViewGroup ?: return null
        for (i in decor.childCount - 1 downTo 0) {
            val tag = decor.getChildAt(i).tag as? String ?: continue
            if (tag in OVER_HOME_TAGS) return tag
        }
        return null
    }

    /** Shuts whichever page is standing on the door, if any. At most one is open. */
    private fun closeAnyPageOverHome() {
        val window = window?.decorView as? android.view.ViewGroup ?: return
        for (tag in listOf(TREE_TAG, GALLERY_TAG, EVENTS_LIST_TAG, EVENT_DETAIL_TAG, BACKUP_TAG)) {
            if (window.findViewWithTag<android.view.View>(tag) != null) closeOverHome(tag)
        }
    }

    /**
     * A word in the page bar: leave the page he is on and open the one he asked for.
     *
     * «٥ صفحات تابعين لبغض»: any page from any page, one press, and never through home. The page he
     * is already standing on is a no-op rather than a close-and-reopen, which would throw away the
     * scroll he was reading and detach a page for nothing. The log is the one word that is not a page
     * (see the body).
     */
    private fun onBarPick(slot: PageBar.Slot) {
        if (isFinishing) return
        val bar = pageBar ?: return
        if (bar.slot() == slot) return
        // «السجل» opens a panel, not a page: showAppLog is a GlassDialog over whatever is on screen.
        // Closing the page first threw away the place he was reading - and the bar with it - for a
        // panel he dismisses and comes back from, so the word that promises never to go through home
        // left him on home. The other four words are pages, and each of them carries this bar.
        if (slot == PageBar.Slot.LOG) {
            showAppLog()
            return
        }
        // The fourth way out of a page, and it answers like the other three: a teach that belongs to the
        // page being left is stopped and saved before the page goes. The system back, the swipe and the
        // chevron all do it (closeTopOverHome, and stopTeachOfPage on the arrow); this word closed the
        // page and left the recording running, which is the same exit in two states - the thing the
        // chevron fix was written to end.
        // «الحدث» is the one word that can point at nothing by the time it is pressed. Whether it is
        // drawn is decided once, when the bar is built, and the row it remembers can be deleted while
        // the page carrying the bar is open - «امسح الصف» on the row's own page does exactly that,
        // and the door he comes back to still wears the word. The close ran first and the open never
        // happened, so the press landed him on home: a word that promised a row and gave him the page
        // he did not ask for, with nothing said about why. Asked before the close, the press leaves
        // him where he was and says what happened.
        val row = if (slot == PageBar.Slot.ROW) PageBar.lastRow(this) else null
        if (slot == PageBar.Slot.ROW && row == null) {
            Say.refuse(this, "الحدث اللي كنت فيه اتشال — افتح حدث تاني من الشجرة")
            return
        }
        // The page standing on the door is the one whose teach this is, if any: the word closes it,
        // so it leaves the way the other three doors leave.
        stopTeachOfPage(openPageOverHome())
        closeAnyPageOverHome()
        when (slot) {
            PageBar.Slot.HOME -> Unit
            PageBar.Slot.TREE -> openTreePage()
            PageBar.Slot.ROW -> row?.let { openRowPage(it) }
            PageBar.Slot.GALLERY -> openGalleryPage()
            PageBar.Slot.LOG -> showAppLog()
        }
    }

    /**
     * The event's own page: «حدث 1» in his frame, opened by the row he taps.
     *
     * Built through the same shell as every other page, so it stands on home over the glass and
     * closes by the shell's back button, the swipe and system back. The pill at the bottom is the
     * only way a run starts from here, and it is his press.
     */
    fun openEventDetailPage(row: com.fishbot.store.EventRow) {
        if (isFinishing) return
        detailRowId = row.id
        PageBar.rememberRow(this, row.id)
        // The page's own column was already padded for a band (PageBands.TOP_DP + 16 at its top),
        // which is where its empty half-screen came from while the shell opened it with none.
        openOverHome(EVENT_DETAIL_TAG, title = row.name, glassLayer = true, band = true, foot = false,
            slot = PageBar.Slot.ROW) {
            // No run lambda any more: the page's pill is a tick now, so nothing in it could call one -
            // and a page that still looks like it can start a one-row run is the control the tick change
            // took away.
            com.fishbot.ui.EventDetailPage(this, row, onChanged = {
                // The row as it is now, not the copy this page was built from: a page rebuilt from
                // the old copy would still show the step he just dropped.
                //
                // On the worker, not here. EventRows.list opens with the store's migration pass and
                // then reads every row file and its failure streak, and this callback runs on the UI
                // thread on every step he drops - the first use after install would freeze the page
                // he is teaching on.
                io.execute {
                    val fresh = runCatching {
                        com.fishbot.store.EventRows.list(this).firstOrNull { it.id == row.id }
                    }.getOrNull()
                    // Back on the UI thread to touch the pages. If the read failed, the page closes
                    // and the list keeps its last known state - which may be the row before the
                    // change he just made, and is the honest outcome of a store that would not read
                    // rather than a page that claims the change landed.
                    runOnUiThread {
                        closeOverHome(EVENT_DETAIL_TAG)
                        if (fresh != null) openEventDetailPage(fresh)
                    }
                }
            }).view
        }
    }

    /**
     * A step he repaired in the game comes back here.
     *
     * «بدّلها» arms a record that runs with the game in front, so the page that armed it is behind
     * him when the press lands and no callback reaches it: the repair is read once, on resume, and
     * the page is rebuilt from the row as it is now. The line then says what the new picture scored,
     * so the press is not one he has to take on trust - a weak picture, or a control that appears
     * twice on that screen, is said out loud instead of «تمام».
     */
    private fun consumeStepRepair() {
        val id = detailRowId ?: return
        val repair = runCatching {
            com.fishbot.record.AutoRecord.takeStepRepair(id)
        }.getOrNull() ?: return
        if (!repair.ok) {
            // The row was not touched, so there is nothing to re-read: the step is still the one he
            // taught, and the line says the repair did not land rather than showing the old picture
            // as if it were new.
            Say.refuse(this, "الخطوة ما اتبدلتش — جرّب تاني")
            return
        }
        val fresh = runCatching { com.fishbot.store.EventRows.get(this, id) }.getOrNull() ?: return
        val notes = if (repair.side == com.fishbot.store.EventRows.KIND_PLAY) fresh.playNotes
        else fresh.pathNotes
        val note = notes.firstOrNull { it.id == repair.stepId }
        closeOverHome(EVENT_DETAIL_TAG)
        openEventDetailPage(fresh)
        Say.show(this, repairLine(note))
    }

    /** What the repaired picture scored, in his words. No number at all when nothing was measured. */
    private fun repairLine(note: com.fishbot.record.StepNote?): String {
        if (note == null || note.proof < 0.0) return "الخطوة اتبدلت"
        val pct = Math.round(note.proof * 100).toInt()
        val twin = com.fishbot.record.MatchThreshold.saysTwin(note.proof, note.runnerUp)
        return when {
            note.proof < com.fishbot.record.MatchThreshold.STEP ->
                "الخطوة اتبدلت بس الصورة ضعيفة ($pct%) — بدّلها تاني"
            twin -> "الخطوة اتبدلت ($pct%) · وفيه زرار تاني شبهها على الشاشة"
            else -> "الخطوة اتبدلت — الصورة الجديدة واخدة $pct%"
        }
    }

    /** «الأحداث»: the log and the record control, over home. */
    fun openEventsListPage() {
        if (isFinishing) return
        // The black layer, as on the gallery: the page's own sheet was the glass over home, which
        // over a black field reads as a grey panel - a background of the page's own, which the spec
        // does not allow. With the layer the page is black and only its cards are surfaces.
        // One line, the count with it: the band carries «الأحداث (10)» and the list no longer
        // repeats the word underneath it. The count is the rows home already loaded, so the two
        // screens cannot disagree about how many there are.
        // Full screen: nothing of the system sits on this page. The bars are hidden while it is
        // open and put back when it closes, and the list's inset is the cutout's, not a status
        // bar's.
        hideSystemBars(true)
        // Its own surface is the glass now: home stays visible behind it, and the page wears the
        // band the shell builds - the blur of its own list, with its name on it.
        // The count belongs on the same line as the word, which is what this page's own comment
        // has promised since the band was built: «الأحداث (10)» on the bar, and the list does not
        // repeat the word underneath it. The number is the rows home has already loaded - the same
        // list this page renders - so the two screens cannot disagree about it. With nothing
        // loaded the count is left out rather than printed as a zero: a zero on screen is a claim
        // about his data, and «الأحداث» alone claims nothing.
        val count = rows.size
        val name = if (count > 0) "الأحداث ($count)" else "الأحداث"
        // No foot band on the door: this page builds its own, under its control.
        openOverHome(EVENTS_LIST_TAG, title = name, glassLayer = true, band = true, foot = false) {
            buildEventsListPage()
        }
    }

    /**
     * «الصور المسجلة»: the gallery, as a page over home.
     *
     * It is built here rather than started as its own window: a page standing on home is what every
     * other page in the app is, and only a page inside this window can blur the home underneath it.
     */
    // ------------------------------------------------------------ نسخة احتياطية

    /** The file he picked, waiting for the second tap that confirms the restore. */
    private var pendingBackupUri: android.net.Uri? = null
    /** The name the save dialog was offered, for the line that says what landed. */
    private var pendingBackupName: String? = null
    /** The page's own status line, so both directions report where they landed. */
    private var backupStatus: android.widget.TextView? = null
    /** The confirm row: hidden until a backup has been read and says what it holds. */
    private var backupConfirm: android.view.View? = null
    /** The restart offered after a restore, when the settings that read once at launch need one. */
    private var restartAfterRestore: android.view.View? = null

    private fun openBackupPage() {
        if (isFinishing) return
        pendingBackupUri = null
        openOverHome(BACKUP_TAG, title = "نسخة احتياطية", glassLayer = true, band = true, foot = false) {
            buildBackupPage()
        }
    }

    private fun buildBackupPage(): android.view.View {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(16),
                dp(com.fishbot.ui.PageBands.CONTENT_TOP_DP),
                dp(16),
                dp(32)
            )
        }
        scroll.addView(
            column,
            android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassCard()
            setPadding(dp(8), dp(2), dp(8), dp(8))
        }
        card.addView(
            android.widget.TextView(this).apply {
                text = "كل اللي علّمته البوت: الأحداث وخطواتها وصورها، الأوضاع، الحسابات، والإعدادات."
                setTextColor(getColor(dev.glasskit.R.color.muted))
                IosTypography.apply(this, Style.CAPTION)
                setPadding(dp(8), dp(12), dp(8), dp(4))
            }
        )
        card.addView(
            android.widget.TextView(this).apply {
                // The one thing he might expect to find and will not, said before he looks for it. And what a
                // restore does to what is already on the phone: the button below says it per file, and a caption
                // that stopped at "it does not wipe" was the weaker half of the same fact.
                text = "صور اللي البوت شايفه يوم بيوم مش جواها — دي تسجيل للشاشة مش حاجة علّمتها. " +
                    "والرجوع من نسخة مش بيمسح حاجة: اللي في الملف بيتحط فوق اللي على الموبايل لو أحدث منه بس، " +
                    "واللي مش في الملف بيفضل زي ما هو."
                setTextColor(getColor(dev.glasskit.R.color.muted))
                IosTypography.apply(this, Style.CAPTION)
                setPadding(dp(8), dp(0), dp(8), dp(8))
            }
        )
        card.addView(
            action("احفظ نسخة", "بتختار مكانها — التنزيلات أو Drive أو فلاشة") { saveBackup() }
        )
        card.addView(
            action("رجّع من نسخة", "اختار ملف النسخة اللي حفظته") { pickBackup() }
        )
        // The caption used to promise a wipe: «هيتمسح اللي على الموبايل ويتحط مكانه اللي في الملف». A restore
        // does not wipe anything - Backup.restore walks the zip's entries and writes each one over whatever
        // sits at its path, and every delete() in it is on a temporary .restore file or on a rename target
        // that failed. Nothing removes a file that is on the phone and not in the zip.
        //
        // So a restore is a merge, and the promise mattered in the exact case this control is for: he backs
        // up work he trusts, teaches rows that come out bad, restores to get back - and the bad rows are
        // still there beside the good ones, with their bench, while the page told him they were erased. The
        // first run after that plays a mixture he did not ask for. The caption now says what happens.
        //
        // Erasing what is not in the backup is the other half and it is NOT done here: deleting his work is
        // his decision, not ours, and it is destructive. If it is ever built, the way back is the safety
        // backup every restore already takes (ok.safety, named in the line below).
        val confirm = action(
            "رجّع النسخة دي",
            "اللي في الملف هيتحط فوق اللي على الموبايل لو أحدث منه — واللي مش في الملف هيفضل زي ما هو"
        ) {
            restoreBackup()
        }
        confirm.visibility = android.view.View.GONE
        backupConfirm = confirm
        card.addView(confirm)
        // Shown only after a restore. The settings come back as files and the process keeps its own copy of
        // them in memory: reapplyPrefs puts back what can be put back, and what copied a value when it started
        // needs the app to start again. Offering the restart is the honest half of that - closing the app on
        // him was the other, and it took the line he was reading with it.
        val restart = action(
            "اقفل وافتح التطبيق",
            "الإعدادات اللي بتتقرا مرة واحدة عند التشغيل بتتغير بعد ما تفتحه تاني"
        ) {
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        restart.visibility = android.view.View.GONE
        restartAfterRestore = restart
        card.addView(restart)
        val status = android.widget.TextView(this).apply {
            setTextColor(getColor(dev.glasskit.R.color.muted))
            IosTypography.apply(this, Style.CAPTION)
            setPadding(dp(8), dp(10), dp(8), dp(10))
            text = ""
        }
        backupStatus = status
        card.addView(status)
        column.addView(card)
        return scroll
    }

    /**
     * Writes one backup to Downloads, on the worker: it walks every taught row and every picture, and
     * on the UI thread that is a frozen page for as long as the phone takes to write them.
     */
    private fun saveBackup() {
        // The system's own save dialog, not a path this app picks for him: below Android 10 there is
        // no Downloads table to insert into without a permission the app does not ask for, and the
        // folder it used instead is deleted with the app - so the one file he saved to survive an
        // uninstall went with it. Here the file lands wherever he chooses, Drive and a stick included.
        pendingBackupName = com.fishbot.store.Backup.PREFIX + com.fishbot.store.Backup.stamp() + ".zip"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, pendingBackupName)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_BACKUP_SAVE)
    }

    /** Writes the backup into the file he chose, on the worker: it walks every row and every picture. */
    private fun writeBackupTo(uri: android.net.Uri) {
        val status = backupStatus ?: return
        status.text = "بكتب النسخة…"
        io.execute {
            val ok = runCatching { com.fishbot.store.Backup.exportTo(this, uri) }.getOrDefault(false)
            val name = com.fishbot.store.Backup.displayName(this, uri)
                .ifBlank { pendingBackupName.orEmpty() }
            runOnUiThread {
                // The page is gone if he left while it wrote: the file still landed, and there is
                // nothing left to say it on.
                val line = backupStatus ?: return@runOnUiThread
                // And whether the half-written file is still there: he was told the save failed, so the
                // one thing he needs to know is whether there is anything to delete by hand. The export
                // removes its own document; a provider that refuses leaves it, and that is worth saying.
                val gone = !ok && !runCatching { com.fishbot.store.Backup.exists(this, uri) }.getOrDefault(true)
                line.text = if (ok) "اتحفظت: $name"
                else if (gone) "مقدرتش أكتب الملف — ومسحت اللي اتكتب، جرّب تاني"
                else "مقدرتش أكتب الملف — والملف الناقص لسه موجود، امسحه بنفسك وجرّب تاني"
            }
        }
    }

    private fun pickBackup() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            // Not "application/zip": a zip that came off a phone or a chat app is offered as
            // application/octet-stream as often as not, and a filter would hide the very file he
            // saved from this page.
            type = "*/*"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_BACKUP_LOAD)
    }

    /** Reads what he picked and says what is in it. Nothing is written until the confirm tap. */
    private fun readBackup(uri: android.net.Uri) {
        val status = backupStatus ?: return
        status.text = "بقرا النسخة…"
        io.execute {
            val summary = runCatching { com.fishbot.store.Backup.readManifest(this, uri) }.getOrNull()
            runOnUiThread {
                val line = backupStatus ?: return@runOnUiThread
                if (summary == null) {
                    pendingBackupUri = null
                    backupConfirm?.visibility = android.view.View.GONE
                    // Two different files, two different sentences. A backup this build cannot read is
                    // still his own: it was written by a newer build, and telling him it is not a backup
                    // of the app sends him to throw away the file he needs. The build that wrote it is on
                    // the manifest, so the page can say which one to install to restore it.
                    val header = runCatching { com.fishbot.store.Backup.headerOf(this, uri) }.getOrNull()
                    line.text = if (header != null && header.format > com.fishbot.store.Backup.FORMAT) {
                        val build = header.buildText()
                        "النسخة دي من إصدار أحدث من التطبيق — مش هتترجع هنا" +
                            (if (build.isBlank()) "" else " (اتعملت من إصدار " + build + ")")
                    } else {
                        "الملف ده مش نسخة من التطبيق"
                    }
                    return@runOnUiThread
                }
                pendingBackupUri = uri
                backupConfirm?.visibility = android.view.View.VISIBLE
                // Which build wrote it, when the file says. versionCode and versionName have been in the
                // manifest since the format existed, parseManifest has read them into the summary, and no
                // caller looked at either - so a backup written before an update could not say so at the
                // one moment it matters: before he confirms a restore over the work he has now. The
                // restore neither migrates nor refuses an older file, it merges it (see the caption on the
                // control), and that is a decision he should make knowing which build made the file.
                val wrote = if (summary.versionCode > 0L) {
                    " — من إصدار " + summary.versionName.ifBlank { "?" } +
                        "(" + summary.versionCode + ")"
                } else ""
                line.text = "النسخة دي فيها ${Counts.events(summary.rows)} و " +
                    "${Counts.images(summary.images)} (${summary.sizeText()}) — اتحفظت ${summary.created}" +
                    wrote
            }
        }
    }

    /**
     * Puts the backup on this phone, after the copy of what is here now.
     *
     * Refused while the bot is working: a session writing frames and rows into the folders a restore
     * is replacing is the one way to end up with neither the old work nor the new.
     */
    private fun restoreBackup() {
        val uri = pendingBackupUri ?: return
        val status = backupStatus ?: return
        if (com.fishbot.safety.TapGate.runActive || com.fishbot.capture.CaptureService.running ||
            com.fishbot.record.EventRecorder.active
        ) {
            Say.refuse(this, "البوت شغال — اقفله الأول وبعدين ارجع النسخة")
            return
        }
        backupConfirm?.visibility = android.view.View.GONE
        status.text = "برجع النسخة…"
        io.execute {
            val result = runCatching { com.fishbot.store.Backup.restore(this, uri) }
            runOnUiThread {
                val line = backupStatus ?: return@runOnUiThread
                val ok = result.getOrNull()
                if (ok == null) {
                    // Only the app's own sentence is a sentence for him. A library's message is not,
                    // and the page printed it verbatim - so a ZipException reached him in English, or
                    // as the bare fallback with nothing said about the state of his phone.
                    val said = result.exceptionOrNull()?.message.orEmpty()
                    line.text = if (said.startsWith("ال")) said else "مقدرتش أرجع النسخة — اللي على الموبايل زي ما هو"
                    return@runOnUiThread
                }
                pendingBackupUri = null
                // The settings came back as files, and this process has its own copy in memory: without this the
                // page draws the old numbers over a file that now holds different ones, and the next write saves
                // them back over the restore. What it cannot reach is said below, with the restart offered.
                val settings = runCatching { com.fishbot.store.Backup.reapplyPrefs(this) }.getOrDefault(0)
                // Said once here too, for the same reason the caption says it: a merge read as a wipe is a
                // page that lies about the rows he is about to play.
                line.text = "اترجعت ${ok.files} ملف" +
                    (if (ok.kept > 0) " · ${ok.kept} ملف عندك أحدث فسبته زي ما هو" else "") +
                    " — واللي كان على الموبايل ومش في النسخة فضل زي ما هو. " +
                    (if (settings > 0) "والإعدادات رجعت ($settings). " else "") +
                    "اللي كان على الموبايل اتحفظ في ${ok.safety}"
                restartAfterRestore?.visibility = android.view.View.VISIBLE
            }
        }
    }

    fun openGalleryPage() {
        if (isFinishing) return
        // The same system as the events and detail pages: the frosted home behind it, the band with
        // the page's name in it, and the name climbing onto the bar as the grid moves.
        openOverHome(GALLERY_TAG, title = "الصور المسجلة", glassLayer = true, band = true, foot = false,
            slot = PageBar.Slot.GALLERY) { host ->
            com.fishbot.ui.GalleryPage(this).apply {
                // The glass blurs the page underneath: home, which is what this page stands on.
                blurSource = host.getChildAt(0)
                attach()
                resume()
            }
        }
    }

    /**
     * One row's own page, over home, for the press that has to teach a row that exists.
     *
     * The same door and the same shell as the tree; only the level changes, and the row id travels in
     * the extra the row level reads.
     */
    fun openRowPage(rowId: String) {
        if (isFinishing) return
        // «الحدث» in the page bar opens the row he was last inside, so the bar knows it from here.
        PageBar.rememberRow(this, rowId)
        openOverHome(TREE_TAG, title = "الحدث", glassLayer = true, band = true, foot = false,
            slot = PageBar.Slot.ROW) {
            com.fishbot.ui.BrowsePage(
                DoorPageHost(this, TREE_TAG),
                android.content.Intent()
                    .putExtra(BrowseActivity.EXTRA_LEVEL, BrowsePage.LEVEL_ROW)
                    .putExtra(BrowseActivity.EXTRA_MODE, rowId)
            ).also { page ->
                page.ownSurface = false
                browsePage = page
                page.attach()
            }
        }
    }

    /** «الأحداث والأوضاع»: the tree, as its own window over home. */
    fun openTreePage() {
        if (isFinishing) return
        // The same door as the events list and the gallery: home stays behind it, the shell's glass is
        // the surface, and the way out is the shell's - not an activity finishing onto a photograph of
        // the screen it opened from. The page is the same BrowsePage; only its host changes.
        openOverHome(TREE_TAG, title = "ما يراه البوت", glassLayer = true, band = true, foot = false,
            slot = PageBar.Slot.TREE) {
            com.fishbot.ui.BrowsePage(
                DoorPageHost(this, TREE_TAG),
                android.content.Intent().putExtra(BrowseActivity.EXTRA_LEVEL, BrowsePage.LEVEL_TREE)
            ).also { page ->
                // The shell brings the glass, the field behind it and the way back: the page brings
                // only its own content, so it does not paint a surface over the door's.
                page.ownSurface = false
                browsePage = page
                page.attach()
            }
        }
    }

    /**
     * Closes a page standing on the door, for the page itself: it leaves the way the shell leaves.
     *
     * Which is two steps, not one. The shell's chevron and its swipe both stop the teach that belongs
     * to the page going away before they close it, and this door did not - so on Android 13 and up,
     * where the page's own back callback is registered after home's and the platform calls the most
     * recently registered one, the back gesture was the one exit that closed a page and left its
     * recording running with the page that started it gone. The stop is safe for the one page that
     * closes itself on purpose: the event's own page starts a teach that belongs to no page, so there
     * is nothing of its to stop, and the ownership check is what says so.
     */
    fun closePageOverHome(tag: String) {
        stopTeachOfPage(tag)
        closeOverHome(tag)
    }

    // The openLevel override stood here with the same body as PageHost's, and the only caller was
    // openTreeWindow above, which nothing called. PageHost's own answer is what the pages get.
    /**
     * Shuts a page down when the deck drops it.
     *
     * The deck hands back the slot it was given, so the page is the slot's only child. The page's
     * own detach takes its back callback out and stops its threads; the field that pointed at it is
     * cleared here too, because a dropped page left in browsePage is the page the
     * next blur source, the next onResult and the next debugPageCount reach for.
     */
    private fun dropPage(holder: android.view.View?) {
        val page = (holder as? android.view.ViewGroup)?.getChildAt(0)
        when (page) {
            is BrowsePage -> {
                if (browsePage === page) browsePage = null
                page.detach()
            }
        }
    }

    /**
     * Once the deck is at rest on settings, the two pages it can go deeper to are built here.
     *
     * The page behind the events list is built and not loaded.
     * called from onDeckSettled - because listing them here is I/O and memory for a page he may
     * never open.
     *
     * The tree does render here, and that is deliberate. Its data and its views are one pass, so
     * deferring the render to the landing would slide in a blank page for the whole move: a visible
     * regression bought to fix an invisible one. The cost of keeping it is one synchronous read of
     * the taught rows on the main thread, once per settle on settings; the alternative, building
     * the tree on the tap instead of preparing it, costs the frame the move starts on. Do not
     * "fix" the main-thread read by deferring the render.
     */
    /**
     * Lays the prepared page out at the deck's size while it is still off the deck: adding a view
     * that has never been measured makes the frame the move starts on do that work instead.
     */
    private fun layOut(page: android.view.View, deck: com.fishbot.ui.PageDeck) {
        if (deck.width <= 0 || deck.height <= 0) return
        page.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(deck.width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(deck.height, android.view.View.MeasureSpec.EXACTLY)
        )
        page.layout(0, 0, deck.width, deck.height)
    }

    /**
     * The harness asks for the deck to be marked ready without a finger.
     *
     * It used to build a second page into the deck; there is no second page now, so what it does is
     * tell the deck it is ready - which is the state a test needs before it can ask where the deck
     * is standing.
     */
    fun buildEventsPageForTest() = buildEventsPage()

        /**
     * Tells the deck that home is the only page it has.
     *
     * «الغي اي صفحه مع الرئيسيه»: there is no swipe to a second screen any more, and no gallery
     * page behind it - image recording was removed. Every other screen is a window opened from a
     * door on home, so the deck is marked ready with one page and nothing to drag into.
     */
    private fun buildEventsPage() {
        val d = deck ?: return
        if (d.ready) return
        // «الغي اي صفحه مع الرئيسيه»: home stands alone in the deck. The events log and the tree
        // are not deck pages any more - they are windows opened from a door on home - so the deck
        // is told it has one page and nothing can be dragged in beside it.
        d.homeAlone()
        d.onProgress = { p -> onDeckProgress(p) }
        d.onClosed = {
            syncBackCallback()
            refresh()
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        }
        d.onSettled = { page -> onDeckSettled(page) }
        d.onOpened = {
            syncBackCallback()
            handler.removeCallbacks(ticker)
        }
        if (pendingDeckPage > 0) {
            d.restore(pendingDeckPage.coerceAtMost(2))
            pendingDeckPage = 0
        }
    }

        /** The deck, for tests that need to look at where it is rather than at a picture of it. */
    fun deckForTest(): PageDeck? = deck

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_DECK_PAGE, deck?.currentPage ?: 0)
        // A consent prompt can be open while this happens; the answer must find the start it belongs to.
        outState.putBoolean(STATE_PENDING_BADGE, pendingBadgeStart)
        outState.putString(STATE_PENDING_ROW, pendingRow)
        outState.putBoolean(STATE_CONSENT_PENDING, consentPending)
        outState.putBoolean(STATE_PENDING_AUTOPILOT, pendingAutopilot)
    }

    /**
     * The deck came to rest.
     *
     * The page that just left registered a back callback of its own while it was on top. The deck
     * registers again now, so back on the page underneath is the deck's move and not a call into a
     * page that is no longer in the window.
     *
     * This used to trim every page above the one it landed on and shut the two prepared pages down
     * as well. The deck holds home and settings now and a sub-page is a window of its own, so there
     * is nothing above to trim and nothing prepared to shut down.
     */
    private fun onDeckSettled(page: Int) {
        val d = deck ?: return
        d.removePagesAbove(page.coerceAtLeast(1))
        backUnregister?.invoke()
        backUnregister = null
        syncBackCallback()
    }

    /**
     * The ticker follows the deck. The page is not rebuilt here any more.
     *
     * refresh() tears down and rebuilds the whole home page, and it used to run on the first frame
     * of every move - off the frame, but inside the move: every card was re-staggered while the
     * page slid, which is the most expensive thing the app did while the finger was moving. The
     * rebuild now happens when the move lands (onClosed), which is also when the home page becomes
     * the page you can read again.
     */
    private fun onDeckProgress(p: Float) {
        // The back callback follows the deck, and nothing else told it to. syncBackCallback used to
        // run only at the end of a rebuild, so opening a sub-page registered no callback at all and
        // on Android 13+ the system handled back itself: you could go somewhere and not come back.
        syncBackCallback()
        if (p >= 1f) {
            handler.removeCallbacks(ticker)
            return
        }
        if (p > 0f) handler.removeCallbacks(ticker)
    }

    /**
     * The four tools, in one card: two rows of two.
     *
     * They are the same four actions the settings page carries - the gallery, the browse tree, the
     * frame recording and the save rate - moved to where he uses them, with the same backing code.
     * Nothing new is invented here: each cell calls what the settings row calls.
     */
    private fun toolsCard(): LinearLayout {
        // A 2x2 grid of tiles, not a card of rows: each tile is its own card, carries its label on
        // top and its value under it, and opens the thing the value belongs to. The four are the
        // same four the settings page carried - the gallery, the browse tree, the frame recording
        // and the save rate - and each one calls what the settings row called.
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        fun tile(
            label: String,
            value: String?,
            switch: Boolean = false,
            // The state the switch is drawn with. It used to be a constant false, so the one switch this
            // builds - «تسجيل الصور» - read off while recording was running, and went back to off after
            // every press. Every other switch in the app is drawn from a stored value.
            switchOn: Boolean = false,
            /** A value he reads, not a control: no press, no press effect, and it does not take focus. */
            readout: Boolean = false,
            onTap: () -> Unit
        ): LinearLayout {
            val t = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                background = surface()
                isClickable = !readout
                isFocusable = !readout
                setPadding(dp(16), dp(8), dp(16), dp(8))
                if (!readout) {
                    setOnClickListener { onTap() }
                    com.iosfeel.IosMotion.applyPressEffect(this)
                }
            }
            t.addView(TextView(this).apply {
                text = label
                com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
                gravity = android.view.Gravity.CENTER
                setTextColor(getColor(dev.glasskit.R.color.secondary))
            })
            if (switch) {
                t.addView(dev.glasskit.GlassSwitch(this).apply {
                    isChecked = switchOn
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(6) }
                    onCheckedChange { onTap() }
                })
            } else if (value != null) {
                t.addView(TextView(this).apply {
                    text = value
                    IosTypography.apply(this, Style.TITLE)
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = android.view.Gravity.CENTER
                    setTextColor(getColor(dev.glasskit.R.color.label))
                    setPadding(0, dp(4), 0, 0)
                })
            }
            return t
        }
        /** Two tiles side by side. A row with one tile takes the full width instead of a gap. */
        fun gridRow(left: LinearLayout, right: LinearLayout?): LinearLayout {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            }
            left.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                .apply { if (right != null) marginEnd = dp(5) }
            r.addView(left)
            if (right != null) {
                right.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    .apply { marginStart = dp(5) }
                r.addView(right)
            }
            return r
        }

        // The recording tiles are back - «ايوا امال دول مهمين» - and they open as windows now, the
        // same way every other page does, because home is alone in the deck.
        val rateMs = com.fishbot.store.BotConfigLoader.load(this).frameSaveEveryMs
        val rateText = saveRates.firstOrNull { it.first == rateMs }?.second
            // The same shape as the list: a stored interval this tile never wrote - a config from an
            // older build - still reads as «كل ثانيتين», not as a number with the wrong plural.
            ?: "كل " + Counts.seconds((rateMs / 1000).toInt())
        grid.addView(
            gridRow(
                tile(getString(R.string.row_gallery), com.fishbot.capture.FrameStore.count(this).toString()) {
                    openGalleryPage()
                },
                // The log's own tile, beside the gallery: the card it used to sit in is «متقدم», and
                // he does not read that as the settings - he said so plainly. This grid is the row of
                // things he opens, so the log belongs here, one tap from the top of the page.
                tile("السجل", "نسخ وابعت") { showAppLog() }
            )
        )
        grid.addView(
            gridRow(
                tile("تسجيل الصور", null, switch = true, switchOn = CaptureService.recording) {
                    if (!CaptureService.running) {
                        // Recording is a thing a running session does. With no session there is
                        // nothing to record into, so the press starts one and says so rather than
                        // lighting a control that has nothing behind it.
                        Say.show(this, getString(R.string.msg_rec_starting))
                        onBadgeTap()
                    } else {
                        // The paused line names this tile - «رجّعه من «استئناف» في الفقاعة، أو من مفتاح
                        // «تسجيل الصور» هنا» - and what it promises is that the pictures start being saved again. The
                        // toggle did the opposite: in the ordinary case, a session that was recording and was paused
                        // from the bubble, the press resumed and then flipped recording off, and the toast said the
                        // pictures stopped. A press the line sends him to may not leave the symptom it was offered
                        // to fix.
                        if (CaptureService.paused) {
                            CaptureService.resume()
                            // Only when it is off: startRecording zeroes the saved count, and a session that was
                            // already recording would lose its number for a press that changed nothing about it.
                            if (!CaptureService.recording) CaptureService.startRecording(this)
                            Say.show(this, getString(R.string.msg_rec_on))
                        } else {
                            val on = CaptureService.toggleRecording(this)
                            Say.show(
                                this,
                                if (on) getString(R.string.msg_rec_on)
                                else getString(R.string.msg_rec_off, Counts.pictures(CaptureService.savedFrames))
                            )
                        }
                    }
                    build()
                },
                // A readout now, not a control: the rate is a setting he picks once, and it is picked in one place -
                // the row in «متقدم». A tile that also changed it was a second place to change one number, which is
                // how two surfaces end up disagreeing about it. The record switch beside this one stays a switch:
                // starting a session is not the same act as choosing a rate.
                tile("سرعة الحفظ", rateText, readout = true) {}
            )
        )
        // «نسخة احتياطية»: the one action that survives an uninstall, in the same row of things he
        // opens. It has its own page because it has two directions and each one says where it put
        // the file - a single tap that either saved or restored with no way to read which is not a
        // control he can trust with the work he taught.
        grid.addView(
            gridRow(
                tile("نسخة احتياطية", "احفظ ورجّع") { openBackupPage() },
                null
            )
        )
        // «الأحداث والأوضاع» is gone from home: he asked for the tile to go. The events page it
        // opened is still reachable from «الأحداث» in the log's own door.
        // «حط هنا ضباب»: fog under the tiles rectangle, between it and the row beneath - a soft
        // band that fades out downward, drawn rather than blurred so a software render shows it.
        grid.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x66000000, 0x2E000000, 0x00000000)
            )
        })
        return grid
    }

    /**
     * An hour of the day in his words: a twelve-hour clock with the part of the day named.
     *
     * 0 and 12 both read 12, so the part of the day is what tells them apart - «12 بالليل» and «12 الضهر».
     */
    private fun hourLabel(hour: Int): String {
        val h = hour.coerceIn(0, 23)
        val shown = if (h % 12 == 0) 12 else h % 12
        val part = when (h) {
            in 0..4 -> "بالليل"
            in 5..11 -> "الصبح"
            in 12..15 -> "الضهر"
            in 16..18 -> "بعد الضهر"
            else -> "بالليل"
        }
        return "$shown $part"
    }

    /**
     * The save speeds, slowest first, exactly what the save path supports. The «سرعة الحفظ» tile
     * cycles through this list and wraps.
     *
     * One shape for all five, in seconds between saves. The list named the first by its interval
     * («كل ثانية») and the other four by their rate («٢ صورة/ث»), and only those four carried
     * Arabic-Indic digits while every count in the app is Latin - so a control he cycles changed its
     * unit, and its numerals, under his thumb.
     */
    private val saveRates = listOf(
        1000L to "كل ثانية",
        500L to "كل نص ثانية",
        333L to "كل تلت ثانية",
        250L to "كل ربع ثانية",
        200L to "كل خُمس ثانية"
    )

    /**
     * «الأحداث» as its own page: the full log, with the record control floating at the bottom.
     *
     * His words: «خليه عايم تحت و مجسم و حواليه ضباب» - pinned at the bottom, raised off the surface,
     * with a soft halo around it. It is a button over the page, not a row in the list and not a bar.
     */
    /**
     * «اللي البوت شايفه» stands on home rather than replacing it: the page is added over the home
     * content, and its glass blurs that content instead of sitting on black.
     */
    /**
     * What the events list was built from, so a return can tell whether it is still true.
     *
     * The page is built once and nothing rebuilt it: a row created from its own «سجّل حدث جديد» pill, or one
     * taught while the page stood behind the game, left it showing the list from before - the new row was
     * not in it and the row just taught still said «مفيش مسار لسه». The tree page already redraws on return
     * (browsePageOnDoor()?.refreshOnReturn()); this is the same rule for the page that is not a BrowsePage,
     * with a stamp so a return with nothing changed keeps the scroll where it was.
     */
    private var eventsListStamp: Long = 0L

    // The arithmetic lives in RowsStamp, with the bench's own term and its reason: a bench writes no updatedAt, and
    // the list draws the bench three ways, so a run that benched a row left it looking playable.
    private fun rowsStamp(): Long {
        // Today's state is FlowState's, not the row file's, so the page has to be told which rows it is drawing that
        // way - the stamp cannot see it from the rows alone.
        val state = FlowState(this)
        val played = rows.filter {
            val today = state.status(it.id)
            today == FlowState.DONE || today == FlowState.UNCONFIRMED
        }.map { it.id }.toSet()
        return RowsStamp.of(rows, played)
    }

    private fun buildEventsListPage(): android.widget.FrameLayout {
        eventsListStamp = rowsStamp()
        val holder = android.widget.FrameLayout(this)
        holder.setBackgroundColor(0x00000000)
        // The same page as «اللي البوت شايفه»: a glass surface standing on home under everything,
        // the floating back button, a floating title, and the rows in a list of its own. Without
        // the surface the rows read as cards floating over home with no page holding them, which
        // is exactly what he saw.
        // The glass and the back button come from the door that holds this page - one shell, not
        // one per page.
        val scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true
            // He wants no lines anywhere, and the system scrollbar is a line down the edge of the
            // list that appears exactly while he is scrolling.
            isVerticalScrollBarEnabled = false
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Below the floating title, and clear of the bottom fade.
            // Under the shell's band: the title lives in the band, so the list starts below it.
            // No band on this page: the list starts under the status bar, and its first row clears
            // the floating chevron - the status bar inset plus the chevron's own row.
            // The chevron is 44dp tall and sits at the inset plus its own top margin; the list
            // starts just under it, so the first row is clear of the chevron and the empty band
            // above it is not a hole in the page.
            setPadding(
                dp(PageInset.DP),
                // The rows run up under the fog: a band over nothing is a band over black, and that
                // is the frame he circled. The list starts 8dp under the strip, so the ramp has the
                // page to darken from the very top and the name sits on the rows, inside the fog.
                com.fishbot.ui.FloatingBack.statusBarInset(this@HomeActivity) +
                    dp(com.fishbot.ui.PageBands.CONTENT_TOP_DP),
                // Room under the last row for the pill and the fog it stands in.
                dp(18), dp(200)
            )
        }
        // No section label: the band's title already carries the word and the count, and printing
        // it twice four lines apart was the one thing he circled on this page.
        if (rows.isEmpty()) {
            // Not clickable: the fix is the pill below, not this line.
            column.addView(com.fishbot.ui.Rows.emptyLine(this, "لسه مفيش أحداث — سجّل أول حدث من الزرار تحت"))
        }
        // The one card this list draws, chosen from the data: the newest candidate any row holds. The card
        // used to be drawn only for the row he had pressed in home's box, and nothing wrote that id from a
        // failed run - so the two pictures the bot kept were on disk and reachable only by pressing that
        // same row somewhere he had no reason to press. More than one row can hold one, and each card
        // decodes two pictures at half the screen width on the main thread, so the limit is the stamp
        // FailedFrame already writes, not the order of this loop.
        val newestCard = rows
            .mapNotNull { r ->
                com.fishbot.record.FailedFrame.pending(this, r.id)?.let { r.id to it.at }
            }
            .maxByOrNull { it.second }
            ?.first
        for (row in rows) {
            column.addView(eventOption(row))
            if (row.id == newestCard) {
                candidateCard(row)?.let { column.addView(it) }
                // «زرار ممنوع» moved into the event's own page: a safety setting is about the event he is
                // looking at, and it was sitting in the list under the rows like a second list.
            }
        }
        scroll.addView(column)
        holder.addView(scroll, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT
        ))
        // The control: the words and the circle with their own body, floating over the list. No bar
        // and no full-width surface - he removed both - and the two fogs at the page's edges are the
        // door's, not this page's.
        val wrap = android.widget.FrameLayout(this).apply {
            clipChildren = false
        }
        // The control hugs «سجّل حدث جديد» and nothing else. It was built from Rows.action, whose
        // label column carries weight 1 - inside a wrapping parent a weighted child fills whatever
        // width it is offered, so the "pill" came out full-bleed with zero margin on either side and
        // cut by the screen edge. The label is measured now, not weighted, so the body is the words
        // and their padding and nothing more.
        val button = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            // The one button shape, the same 48dp pill every other press in the app wears. It was
            // Surface.floating with 22/16 of its own padding and an elevation, so the page's most pressed control
            // was a third pill size - and the audit's own rule is one button object: 48dp high, a pill on its short
            // side, 24dp of air each side. It still stands over the list: position and the foot band place it, not
            // a shadow.
            background = Surface.button(this@HomeActivity)
            setPadding(dp(Surface.ButtonSpec.SIDE_DP), 0, dp(Surface.ButtonSpec.SIDE_DP), 0)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                askRowName()
            }
            com.iosfeel.IosMotion.applyPressEffect(this)
            addView(TextView(this@HomeActivity).apply {
                text = "سجّل حدث جديد"
                setTextColor(getColor(dev.glasskit.R.color.label))
                IosTypography.apply(this, Style.HEADLINE)
            })
            addView(com.fishbot.ui.Rows.Icon(this@HomeActivity).apply {
                (layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(14)
            })
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(Surface.ButtonSpec.HEIGHT_DP)
            ).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL }
        }
        wrap.addView(button)
        // The fog the control stands in: the top fog's mirror, and added before the control so the
        // pill stands in it crisp. A band on the door would paint over the pill - the door adds its
        // bands after the page - and the control would be the one thing in the fog that is dark.
        holder.addView(com.fishbot.ui.PageBands.footBand(this), android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            dp(com.fishbot.ui.PageBands.RAMP_DP)
        ).apply { gravity = android.view.Gravity.BOTTOM })
        // Edge to edge, like the gallery's bar: one full-width floating bar with no side margins.
        // It was a rounded card inset by 10dp on each side, which reads as one more card on the page
        // rather than as the page's own action.
        holder.addView(wrap, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = android.view.Gravity.BOTTOM
            // On the fog, not floating in the list: the fog is the last 88dp and the pill comes down
            // to its own 12dp of air, so it stands in the fog instead of above it.
            bottomMargin = dp(12)
            // The page's own inset, which it had none of: this control was the one bar on a page that
            // ran to both window edges, so a long label was cut at the edge he holds the phone by.
            marginStart = dp(PageInset.DP)
            marginEnd = dp(PageInset.DP)
        })
        return holder
    }

    /**
     * «متقدم»: everything the settings page could set that home did not carry yet.
     *
     * He asked for the settings page gone and for its content on home as cards; this is the last
     * block of that content. Deleting the page also deleted the only writers for the numeric
     * settings below, so they live here with their current values and a dialog that saves them, or
     * a setting would be readable and unsettable.
     *
     * Two of the six this used to name are not read by the capture path at all - maxDepth and
     * seats appear in the run path only in one log line (CaptureService.kt:1011) - and
     * matchThreshold has no reader anywhere. What is read: tapDurationMs and swipeDurationMs, by
     * the tap and the swipe themselves (FishAccessibilityService.kt:767 and :677).
     *
     * Closed by default and remembers being open, the way the page did.
     */
    /**
     * The door to the tree: one row of its own, between the last card and «متقدم».
     *
     * The tile that used to open this page was removed at his word, and the page went with it - the
     * one screen that shows what the bot actually reads had no way in from the app at all. He asked
     * for it back as a row, above the advanced section rather than inside it, and its words say what
     * it shows rather than naming the tile he took away.
     */
    private fun treeRow(): LinearLayout = action(
        "اللي البوت شايفه على الشاشة",
        "الشجرة والأحداث اللي اتقروا من اللعبة",
        topMarginDp = com.fishbot.ui.Rows.GAP_DP
    ) { openTreePage() }

    /**
     * Today's play, as [PlayBudget] has counted it, in one line - or null when nothing was played.
     *
     * The budget has measured this since it was written: minutes and events, per account, per day, a
     * fortnight kept. Its own header says the number is "measured and shown", and its only reader was
     * the report he has to build and share before he can read it - so the day he just had was missing
     * from the one card that offers that report. Read where the page is built, so a refresh re-reads.
     *
     * Nothing is invented for a day with nothing in it: null keeps the card's own words rather than a
     * «0 دقيقة» that reads like a measurement. A run under a minute is counted in events and not in
     * minutes - the minute count is whole minutes - so that day is under one, not a zero.
     */
    private fun playedTodayLine(): String? {
        val minutes = runCatching { PlayBudget.minutesToday(this) }.getOrDefault(0)
        val events = runCatching { PlayBudget.eventsToday(this) }.getOrDefault(0)
        if (minutes <= 0 && events <= 0) return null
        val parts = ArrayList<String>()
        parts.add(if (minutes > 0) Counts.minutes(minutes) else "أقل من دقيقة")
        // «محسوبة», the same word the report uses for this number: it is what PlayBudget credits, not the count of
        // event lines, and «أحداث» was the word the file uses for that larger one.
        if (events > 0) parts.add(Counts.credited(events))
        return "النهاردة: " + parts.joinToString(" · ")
    }

    private fun advancedCard(): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassCard()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Rows.GAP_DP) }
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        // «متقدم» is not an expander any more: every row is on the page, always. He asked twice,
        // and a section that hides what it holds behind a tap is a section he has to remember.
        val header = TextView(this).apply {
            text = "متقدم"
            setTextColor(getColor(dev.glasskit.R.color.muted))
            IosTypography.apply(this, Style.CAPTION)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8), dp(12), dp(8), dp(6))
        }
        card.addView(header)

        val cfg = com.fishbot.store.BotConfigLoader.load(this)
        // «الي انا عامل عليهم مربع دول ادمجهم مع بعض»: the two timing settings are one row carrying
        // both values, and its dialog walks through them one after another so a single tap still
        // reaches every value.
        //
        // «أقصى عمق» is gone from here: it is stored and it is settable, and nothing in a run reads it
        // - its only appearance in the capture path is one log line. A number he can change that
        // changes nothing is a promise the app does not keep, so the row no longer offers it. The
        // stored key stays where it is.
        //
        // Each value carries its own name and unit: «500 · 300 مللي ثانية · 120 بكسل» read as one
        // number and one unit for two settings, and neither of them said which setting it was.
        // «مدة السحب» is gone for the reason «أقصى عمق» went: nothing in the app ever swipes. There is
        // one dispatchGesture and one stroke, built inside FishAccessibilityService.swipe, and its only
        // caller is tap - which passes the same point twice (FishAccessibilityService.kt:916). So the
        // number was settable and read by nothing he could see: a swipe duration for a gesture the bot
        // never makes. The key and the swipe path stay where they are, so a swipe step has somewhere to
        // land when one exists; only the row stops offering it.
        // Frame saving's own setting, in one place: the row opens the five speeds the save path supports and writes
        // the one he picks. The tools grid's tile reads it and no longer changes it.
        card.addView(
            com.fishbot.ui.Rows.plain(
                this,
                "سرعة حفظ الصور",
                saveRates.firstOrNull { it.first == cfg.frameSaveEveryMs }?.second
                    ?: "كل " + Counts.seconds((cfg.frameSaveEveryMs / 1000).toInt())
            ) {
                val current = com.fishbot.store.BotConfigLoader.load(this).frameSaveEveryMs
                GlassDialog.menu(
                    this,
                    "سرعة حفظ الصور",
                    saveRates.map { (ms, label) ->
                        if (ms == current) "$label ✓" else label
                    },
                    saveRates.indexOfFirst { it.first == current }
                ) { pick ->
                    val next = saveRates.getOrNull(pick) ?: return@menu
                    if (!CaptureService.setImageSaveInterval(this, next.first)) {
                        Say.refuse(this, getString(R.string.save_rate_failed))
                    }
                    build()
                }
            }
        )
        // The hour the app's day starts. The game's day does not begin at local midnight, and between the two a row
        // it had finished flipped back to «لسه» and the nightly run replayed it for nothing. 0 is local midnight,
        // which is what every build before this did, and nothing is preselected for him: the row says where it
        // stands and opens the hours.
        val dayStartsAt = com.fishbot.record.FlowPrefs.dayStartHour(this)
        card.addView(
            com.fishbot.ui.Rows.plain(
                this,
                "بداية اليوم",
                "بيبدأ " + hourLabel(dayStartsAt) +
                    " — البوت بيحسب اليوم من الساعة دي، فاللي خلصه يفضل خلصان لحد ما الساعة دي تيجي"
            ) {
                val current = com.fishbot.record.FlowPrefs.dayStartHour(this)
                val hours = (0..23).map { hourLabel(it) }
                GlassDialog.menu(
                    this,
                    "بداية اليوم",
                    hours.mapIndexed { hour, label -> if (hour == current) "$label ✓" else label },
                    current
                ) { pick ->
                    com.fishbot.record.FlowPrefs.setDayStartHour(this, pick)
                    // The next press has to use the new boundary, not the reading this process already holds.
                    com.fishbot.record.TodaySource.refresh(this)
                    build()
                }
            }
        )
        card.addView(
            com.fishbot.ui.Rows.plain(this, 
                "مدة الضغط",
                "ضغط ${trimNumber(cfg.tapDurationMs.toDouble())} مللي ثانية"
            ) {
                askNumber("مدة الضغط", "tapDurationMs", cfg.tapDurationMs.toDouble(), "مللي ثانية") { }
            }
        )
        // «والي انا مشخبط هليهم دول احذفهم لان البوت دا مش لحدث الصيد بس»: المقاعد, حد المطابقة
        // and حد الصيد are fishing-only, so their rows are gone from this page. The keys and the
        // capture path that reads them are untouched - only the rows are removed.

        // The file leaves through a sheet, not through a path. This row printed the folder it had
        // written, and on Android 11+ that fallback folder is one no file manager on his phone can open
        // - the row below it already carried the sentence saying why that is the one thing not to do.
        card.addView(com.fishbot.ui.Rows.plain(this,  "سجل الحركة", "بتصدّره ملف وتتبعتله") {
            val file = runCatching { NavTrace.exportFile(this) }.getOrNull()
            if (file == null) {
                android.widget.Toast.makeText(
                    this, "مقدرتش أكتب الملف", android.widget.Toast.LENGTH_LONG
                ).show()
            } else if (!com.fishbot.record.LedgerShare.shareFile(this, file)) {
                android.widget.Toast.makeText(
                    this, "مقدرتش أفتح المشاركة — الملف اتحفظ، جرّب تاني", android.widget.Toast.LENGTH_LONG
                ).show()
            }
        })
        card.addView(com.fishbot.ui.Rows.plain(this,  "شارك سجل التشغيل", playedTodayLine() ?: "ملف اليوم: الأحداث والنتايج والانهيارات") {
            // The report reads the whole ledger and two files per row: on this thread that is a
            // visible freeze on a tap. It is built on a worker; only the share sheet comes back.
            android.widget.Toast.makeText(this, "بجهّز الملف…", android.widget.Toast.LENGTH_SHORT).show()
            val app = applicationContext
            Thread {
                val file = runCatching { com.fishbot.record.LedgerShare.report(app) }.getOrNull()
                runOnUiThread {
                    val said = when {
                        file == null -> "مفيش سجل تشغيل لسه"
                        com.fishbot.record.LedgerShare.shareFile(this, file) -> null
                        // The folder is app-private - files/runledger, which no file manager on his
                        // phone can open - so naming it handed him an instruction he could not follow,
                        // the one thing StopWhy's header says a sentence must never do. The report is
                        // written; what failed is the sheet, and the sheet is what to try again.
                        else -> "مقدرتش أفتح المشاركة — الملف اتحفظ، جرّب تاني"
                    }
                    if (said != null) {
                        android.widget.Toast.makeText(this, said, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        })
        // One row, and it carries the state: «مقفولة» is the thing he needs to see, not a second
        // row saying the same thing somewhere else. Pressing it goes where both rows used to go.
        val a11yOn = com.fishbot.capture.BubbleControl.accessibilityOn(this)
        // The system's switch being on is not the same thing as the app being connected to the
        // service: an OEM battery saver leaves the service in the system's list and kills the
        // process, and at that moment this row said «مفتوحة — البوت بيقرأ الشاشة» while the start
        // button one line away said «الخدمة مفتوحة بس مش واصلة». Two sentences on one page, both
        // about the same service, and the row's was the false one. The same test the button uses.
        val a11yConnected = com.fishbot.capture.FishAccessibilityService.instance != null
        if (a11yOn) clearUnlockSent()
        card.addView(
            com.fishbot.ui.Rows.plain(this, 
                "خدمة Accessibility",
                when {
                    a11yOn && a11yConnected -> "مفتوحة — البوت بيقرأ الشاشة"
                    // The one sentence the button also wears, from Gates, so the two surfaces cannot
                    // disagree about the same service in the same moment.
                    a11yOn -> Gates.SERVICE_LISTED_LINE
                    // Still off after he was sent for the unlock is the one signature the system gives
                    // us, and it names the step instead of saying «مقفولة» a second time.
                    unlockSent() -> "مقفولة — لسه محتاج «السماح بالإعدادات المقيدة» من صفحة التطبيق"
                    else -> "مقفولة — دوس تفتحها"
                }
            ) {
                if (a11yOn) {
                    runCatching {
                        startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                } else {
                    askForAccessibility()
                }
            }
        )
        // The permission the bubble needs, as a row that carries its state and opens the system
        // screen for it. He went looking for «الظهور فوق التطبيقات» and there was no row: the
        // notice that used to be here was removed by his own word, and the switch cell only says
        // «محتاج إذن النظام». A gate the app needs and cannot point at is a gate it does not have.
        val overlayGranted = android.provider.Settings.canDrawOverlays(this)
        card.addView(
            com.fishbot.ui.Rows.plain(this, 
                "الظهور فوق التطبيقات",
                if (overlayGranted) "مفتوح — الفقاعة تقدر تظهر فوق اللعبة" else "مقفول — دوس تفتحه"
            ) {
                askForOverlayPermission()
            }
        )
        // «الحساب» lives in this card now, next to the accessibility row it belongs with: they are
        // the same kind of thing - what is missing before anything can run. Battery optimisation is
        // the third of those: it is what stops a foreground service in the middle of a run, and the
        // start gate refuses on it, so the row that carries its state is next to the others.
        val batteryFree = ignoresBatteryOptimizations()
        card.addView(
            com.fishbot.ui.Rows.plain(this, 
                "توفير الطاقة",
                if (batteryFree) "مفتوح — النظام سايب البوت يشتغل" else "مقفول — دوس تفتحه"
            ) {
                android.widget.Toast.makeText(this, askIgnoreBattery(), android.widget.Toast.LENGTH_LONG).show()
            }.apply {
                // A row that reads «مفتوح» is not a press. The overlay row above is built the same way and
                // already refuses to be pressed once it is granted; this one opened the system's battery
                // page over a switch that was already set and then told him «دوس «مش محسّن» وارجع» about
                // the one thing he had done. The sentence belongs to the screen, so it goes with it.
                if (batteryFree) {
                    isClickable = false
                    isFocusable = false
                }
            }
        )
        preconditions()?.let { card.addView(it) }
        return card
    }

    /**
     * The app's own log, as he asked for it: one file, three lenses, and a way to copy it or send it.
     *
     * The three switches dial the volume by kind rather than turning the whole thing off, because the
     * volume is what comes off when the app is stable and the three questions stay: what went wrong,
     * how it works, and what he saw.
     */
    private fun showAppLog() {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // The whole session as a file, which is what he asked for: pasting 1800 lines into a chat in ten
        // chunks is a cost he has been paying for our bugs. The file holds only what came after the last
        // one, so the file he sends describes the run he is reporting.
        content.addView(
            com.fishbot.ui.Rows.action(
                this,
                "احفظ السجل ملف",
                if (com.fishbot.record.AppLog.pendingLines(this) > 0) {
                    "اللي بعده هيبقى فيه ${com.fishbot.record.AppLog.pendingLines(this)} سطر — من آخر مرة حفظت"
                } else {
                    "مفيش جديد من آخر مرة حفظت"
                },
                0
            ) {
                val file = runCatching { com.fishbot.record.AppLog.exportFile(this) }.getOrNull()
                if (file == null) {
                    Say.refuse(this, "مفيش سطور جديدة من آخر مرة حفظت")
                } else if (!shareLogFile(file)) {
                    // The file is on the phone either way, and the name is said rather than a share sheet that did
                    // not open. Refused, not shown: this is the row where nothing happened - the file was written and
                    // no app took it - and Say.show returns early with «الإشعارات» off, so with the switch off he
                    // pressed, the file was written, no sheet opened, and nothing was said, with the name of the file
                    // he now owns never mentioned. Its two sibling rows already say their failures this way. The
                    // success branch below stays on Say.show: a success is chatter, and silence for it is the switch.
                    Say.refuse(this, "الملف اتحفظ: ${file.name} — مش لاقي برنامج يبعته")
                } else {
                    Say.show(this, "الملف جاهز — اختار اللي تبعته بيه")
                }
            }
        )
        // The files he already has, newest first: the export writes into a folder no file manager shows him,
        // so without this list a share sheet that closed without a pick leaves him a name he cannot reach.
        val allSaved = com.fishbot.record.AppLog.exportedFiles(this)
        val saved = allSaved.take(5)
        if (saved.isNotEmpty()) {
            // The list is a window, not the folder: five of them on the page, twenty kept, and the sentence
            // says which, so a file missing from the page is never read as a file that never existed.
            content.addView(
                android.widget.TextView(this).apply {
                    text = if (allSaved.size > saved.size) {
                        "آخر ${saved.size} ملف من ${allSaved.size} — الأقدم بيتشال لما يزيد عن " +
                            "${com.fishbot.record.AppLog.KEEP_EXPORTS}"
                    } else {
                        "الملفات المحفوظة (${allSaved.size})"
                    }
                    setTextColor(getColor(dev.glasskit.R.color.muted))
                    IosTypography.apply(this, Style.CAPTION)
                    setPadding(dp(8), dp(4), dp(8), dp(2))
                }
            )
        }
        for (file in saved) {
            content.addView(
                com.fishbot.ui.Rows.action(
                    this,
                    file.name.removePrefix("fishbot-log-").removeSuffix(".txt"),
                    "نسخة محفوظة — دوس تبعتها تاني",
                    4
                ) {
                    if (!com.fishbot.record.LedgerShare.shareFile(this, file)) {
                        Say.refuse(this, "مش لاقي برنامج يبعته")
                    }
                }
            )
        }
        for (lens in com.fishbot.record.AppLog.Lens.values()) {
            content.addView(
                com.fishbot.ui.Rows.toggle(
                    this,
                    lens.label,
                    "",
                    com.fishbot.record.AppLog.enabled(this, lens),
                    topMarginDp = 0
                ) { on -> com.fishbot.record.AppLog.setEnabled(this, lens, on) }
            )
        }
        val body = TextView(this).apply {
            // The head describes the slice: build, device, how many of how many, and which lenses are
            // on. An empty body used to print «مفيش سطور لسه» even when it was empty because every
            // lens was off, which reads as a day with no faults.
            text = com.fishbot.record.AppLog.report(this@HomeActivity, 400)
            setTextColor(getColor(dev.glasskit.R.color.label))
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
            setTextIsSelectable(true)
            setPadding(dp(4), dp(8), dp(4), dp(4))
        }
        content.addView(ScrollView(this).apply {
            addView(body)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(300)
            ).apply { topMargin = dp(8) }
        })
        GlassDialog.custom(
            this,
            "سجل التطبيق",
            "سطر لكل حدث: الوقت، العدسة، والكلام. «نسخ» بيحطه في الحافظة، و«مشاركة» بيبعته زي ما هو. " +
                "«احفظ السجل ملف» بيحفظ الجديد بس، والسجل بيبدأ من جديد بعده.",
            content,
            positiveLabel = "نسخ",
            neutralLabel = "مشاركة",
            onNeutral = { shareAppLog() },
            onPositive = {
                copyAppLog()
                true
            }
        )
    }

    /** The action the chooser answers on, so the export is confirmed by a send and not by a sheet opening. */
    private val logShareAction = "com.fishbot.LOG_SHARED"

    /**
     * Shares one saved log file and confirms the export only when the chooser says something was sent.
     *
     * `startActivity(createChooser(...))` returning true means the sheet opened, and the page read that as
     * "the lines left" - so opening the sheet and pressing back confirmed an export that never happened, and
     * the tile then said there was nothing new while nothing had gone. The chooser's own result is the only
     * signal the app has: on RESULT_OK the lines stop being pending, and on anything else they stay, which is
     * the safe direction - he re-sends from the saved list rather than losing the session.
     */
    private fun shareLogFile(file: java.io.File): Boolean {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context, intent: Intent) {
                runCatching { unregisterReceiver(this) }
                if (resultCode == RESULT_OK) com.fishbot.record.AppLog.confirmExported(this@HomeActivity)
            }
        }
        return try {
            val filter = android.content.IntentFilter(logShareAction)
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, filter)
            }
            val pending = android.app.PendingIntent.getBroadcast(
                this,
                0,
                Intent(logShareAction).setPackage(packageName),
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    // The chooser fills the result in, so the intent has to be mutable on 31 and up.
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE
                } else {
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
                }
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, com.fishbot.record.LedgerShare.uriFor(file))
                putExtra(Intent.EXTRA_SUBJECT, "fishbot log")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "شارك سجل التطبيق", pending.intentSender))
            true
        } catch (t: Throwable) {
            runCatching { unregisterReceiver(receiver) }
            false
        }
    }

    private fun copyAppLog() {
        // A copy is not a send, and it is not a file either: the same text goes to the saved list first,
        // the clipboard gets it second, and the watermark moves only after the clipboard has it. Consuming
        // before the copy lost the lines whenever the clipboard was unavailable, and a paste he never
        // made counted as if the lines had left the phone.
        val snapshot = com.fishbot.record.AppLog.copySnapshot(this, 400)
        if (snapshot == null) {
            Say.refuse(this, com.fishbot.record.AppLog.emptyReason(this))
            return
        }
        val text = snapshot.second
        val copied = runCatching {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("fishbot log", text))
        }.isSuccess
        if (copied) {
            // Only now: the clipboard has the text, and the file it came from stays in the saved list.
            com.fishbot.record.AppLog.confirmExported(this)
            Say.show(this, "اتنسخ — الصقه وابعته")
        } else {
            // Nothing is gone: the file is in the saved list either way, so say what did work.
            Say.show(this, "النسخ ما اشتغلش — السجل اتحفظ في القايمة، ابعت من هناك")
        }
    }

    private fun shareAppLog() {
        // The head travels with the body: what comes back to me has to say which build and which day
        // it is, and how much of the file it is.
        val text = com.fishbot.record.AppLog.report(this, 400)
        if (com.fishbot.record.AppLog.pendingLines(this) == 0) {
            Say.refuse(this, com.fishbot.record.AppLog.emptyReason(this))
            return
        }
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra(Intent.EXTRA_SUBJECT, "fishbot log " + com.fishbot.record.RunLedger.buildTag(this@HomeActivity))
            }
            startActivity(Intent.createChooser(send, "شارك سجل التطبيق"))
        }
    }

    /** One number, its current value, and a dialog that writes it back to the config. */
    private fun askNumber(label: String, key: String, value: Double, unit: String, then: (() -> Unit)? = null) {
        val input = android.widget.EditText(this).apply {
            setText(trimNumber(value))
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSelectAllOnFocus(true)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("$label ($unit)")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val typed = input.text?.toString()?.trim()?.replace(",", ".")?.toDoubleOrNull()
                if (typed == null) {
                    android.widget.Toast.makeText(this, "مش رقم", android.widget.Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                // A refusal has to be visible: a value that is out of range used to close the
                // dialog, redraw the old number and say nothing, which looks like the app ignored
                // him rather than like the value being wrong.
                val saved = com.fishbot.store.BotConfigLoader.setNumericSetting(this, key, typed)
                if (!saved) {
                    // The reason, not only the verdict: a number outside the range and a number with a
                    // fraction in it were the same sentence, so he retyped the same shape and was refused
                    // the same way. The range is the store's own, read here rather than written again.
                    val range = com.fishbot.store.BotConfigLoader.rangeOf(key)
                    val why = when (com.fishbot.store.BotConfigLoader.numericRefusal(key, typed)) {
                        com.fishbot.store.BotConfigLoader.NumberRefusal.NOT_WHOLE ->
                            "مش مقبولة — رقم صحيح من غير كسور"
                        com.fishbot.store.BotConfigLoader.NumberRefusal.OUT_OF_RANGE ->
                            if (range == null) "مش مقبولة"
                            else "مش مقبولة — المسموح من ${trimNumber(range.start)} لـ " +
                                "${trimNumber(range.endInclusive)} $unit"
                        null -> "مش مقبولة"
                    }
                    android.widget.Toast.makeText(
                        this, "$why، ولسه على ${trimNumber(value)} $unit",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return@setPositiveButton
                }
                // A merged row carries three values, so its dialog hands off to the next one
                // before the page redraws with the new number.
                then?.invoke()
                build()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun trimNumber(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

    /** The pinned header of the events box, and the number its height is computed from. */
    private val HEADER_DP = 44

    private fun eventsKey(): LinearLayout {
        // One glass rectangle holding the events, with a pinned 44dp header and the list scrolling
        // inside it. Its height is the header plus the two rows it shows, computed from the card
        // numbers rather than written as a 194dp that had to be re-measured by hand whenever a row
        // changed height - the last time it was, the box was taller than the two rows it held and
        // the third one peeked through the edge.
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = surface()
            clipToOutline = true
        }
        // Header plus the two rows it shows, each with the gap above it: a row's own margin is part of the
        // space it takes, so counting the gap once left the second row 8dp short and clipToOutline cut it.
        box.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(HEADER_DP + (Rows.GAP_DP + Rows.HEIGHT_DP) * 2)
        ).apply { topMargin = dp(Rows.GAP_DP) + dp(18) }

        val header = FrameLayout(this).apply {
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HEADER_DP)
            )
        }
        header.addView(TextView(this).apply {
            text = "الأحداث"
            setTextColor(0xFFFFFFFF.toInt())
            IosTypography.apply(this, Style.HEADLINE)
            setTypeface(typeface, Typeface.BOLD)
            // RTL: START is the right edge, which is where «الأحداث» sits; the pill takes END.
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            // Breathing room from the card's edge. setPadding's first value is the LEFT edge, and
            // the title sits at the RIGHT in RTL, so the 26dp never reached it and the word ran to
            // the card's edge and past it («كلمه الاحداث طالع منها برا الكارت»). Padding relative
            // to the layout direction puts it on the side the text is actually drawn from.
            setPaddingRelative(dp(26), 0, dp(26), 0)
            maxLines = 1
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        })
        // «الكل»: the way in to the events page. He put his finger on this corner of the real
        // frame - top-left of the header - so this is where the pill lives.
        header.addView(TextView(this).apply {
            text = "الكل"
            setTextColor(0xFFFFFFFF.toInt())
            IosTypography.apply(this, Style.CAPTION)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            // «انا اللون الاخضر عايزه يكون مجسم مبلور»: the pill is a piece, not a drawn outline.
            // The same material every button in the app gets - a body that falls away from the
            // light, a lit top rim and a dark bottom rim, with the page's capture laid under it for
            // the frost - instead of the flat 12% white with a hairline it had.
            background = Surface.pill(this@HomeActivity)
            // The chip's own numbers rather than a 66x24 written here: a chip is a small pill carrying a word,
            // and a size set at this one call site is how a page ends up with four of them. It stays inside the
            // header's 44dp - the events box's height is computed from that 44 and must not move.
            setPadding(dp(Surface.ChipSpec.SIDE_DP), dp(Surface.ChipSpec.VERTICAL_DP),
                dp(Surface.ChipSpec.SIDE_DP), dp(Surface.ChipSpec.VERTICAL_DP))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(14)
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            isClickable = true
            setOnClickListener { openEventsListPage() }
        })
        box.addView(header)

        // No divider under the header: he says no lines anywhere, and this one was the last on the
        // page - measured, a uniform 67 across the full width for three pixels, sitting between the
        // «الكل» chip and the first row. The header's own spacing is what separates them.

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(8))
        }
        // A fresh account has no rows, and the card used to be a blank 194dp box: the one place on
        // the first screen that should say what to do next said nothing at all, and the way in was a
        // pill in the corner. The line is the press itself and goes where the pill goes.
        if (rows.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "لسه مفيش أحداث — دوس هنا وسجّل أول حدث"
                // The raw 0xFF7E7E86 is gone: an empty line is `secondary` like every other one.
                setTextColor(getColor(dev.glasskit.R.color.secondary))
                IosTypography.apply(this, Style.CAPTION)
                gravity = Gravity.END
                setPadding(dp(4), dp(20), dp(4), 0)
                isClickable = true
                isFocusable = true
                setOnClickListener { openEventsListPage() }
            })
        }
        // The list no longer reads the ledger's open run. The begin line is written before the event is known, so an
        // open run belongs to no row at all - and handing it to every row made the whole list say «اتقطع قبل ما يخلص»
        // while a run was still going, including rows that had nothing to do with it. The row's own card passes null
        // for the same reason, and what is left is the row's own interrupted marker, which is bounded by
        // interruptedAt > lastRunAt inside RowVerdict.of. A run in progress has its own place: LiveStatus.
        val stampOf: (Long) -> String = { at ->
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(at))
        }
        for (row in rows) {
            val card = LinearLayout(this).apply {
                // Horizontal, because the row is a press and its words side by side: as a vertical
                // column the mark sat above the labels and the label column had no width.
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                // No material of its own: the box around it is the card, and a card inside a card read
                // as two objects where there is one (the audit's nesting pass, item 20). The padding
                // stays, because the words still need air from the box's edge.
                background = null
                setPadding(dp(16), dp(8), dp(16), dp(8))
                isClickable = true
                setOnClickListener {
                    openEventId = row.id
                    openEventsListPage()
                }
            }
            // The card numbers, from the one place that owns them - and the box above counts the same two,
            // so the box and its rows cannot disagree about how tall a row is.
            card.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(Rows.HEIGHT_DP)
            ).apply { topMargin = dp(Rows.GAP_DP) }
            // The press that picks the row. It went missing when the row was rebuilt as a card that
            // opens the log, and without it a taught event cannot be chosen from home at all - which is
            // what «no play mark for … on home, so nothing to press» was saying.
            //
            // It is drawn as the selection it is, not as a play mark: a «▶» that only selects is the
            // control saying one thing and doing another - the press writes the pick and nothing starts,
            // and the row looked exactly the same afterwards, so the list had no way to show which row
            // the one button would play. A tick marks the pick, and only the picked row carries one.
            val pickedHere = com.fishbot.store.BotConfigLoader.load(this@HomeActivity).runEvent == row.id
            val run = TextView(this).apply {
                text = if (pickedHere) "✓" else ""
                setTextColor(0xFFF7E3AE.toInt())
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                gravity = Gravity.CENTER
                // The same control as the list's box, at the same size and with the same inset: two sizes
                // for one control, and the smaller target sat on the card whose own press opens the
                // event's page.
                background = android.graphics.drawable.InsetDrawable(pickBox(pickedHere), 0, dp(10), 0, dp(10))
                contentDescription =
                    if (pickedHere) "متحدد — ${row.name}" else "اختار ${row.name} للتشغيل"
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(44)).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    marginEnd = dp(10)
                }
                setOnClickListener { pickRow(row) }
            }
            card.addView(run)
            card.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(this@HomeActivity).apply {
                    text = row.name
                    setTextColor(0xFFFFFCF4.toInt())
                    IosTypography.apply(this, Style.BODY)
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.END
                })
                addView(TextView(this@HomeActivity).apply {
                    // The sentence about the row's state is the verdict's, not this line's own. It
                    // used to print the stored stop note as a caption, which is a record of one
                    // moment rather than what the row is now, and it had no words for a run that
                    // was cut off or one that walked past a step.
                    //
                    // A row that cannot run at all keeps the line it had: the verdict is about a run,
                    // and a row with no path has not had one.
                    val lastRun = if (row.lastRunAt > 0L) {
                        com.fishbot.store.EventStore.LastRun(
                            at = row.lastRunAt,
                            ms = row.lastRunMs,
                            away = row.lastRunAway,
                            teach = row.lastRunTeach,
                            done = row.lastRunDone,
                            of = row.lastRunOf,
                            tries = row.lastRunTries,
                            first = row.lastRunFirst,
                            why = row.lastRunWhy,
                            skipped = row.lastRunSkipped,
                            // The flag the row carries: without it this list said «خلص تمام» about the
                            // same run the row's own meta line called «النهاية مش متأكدة».
                            unconfirmed = row.lastRunUnconfirmed
                        )
                    } else null
                    text = if (!row.pathTaught) getString(R.string.home_row_no_path)
                    else RowVerdict.of(
                        lastRun = lastRun,
                        unfinished = null,
                        // At least one: lastRunAt says it ran, and the row does not carry how many
                        // times yet. The short form prints no count, so nothing is invented.
                        runs = if (row.lastRunAt > 0L) 1 else 0,
                        lastRunAt = row.lastRunAt,
                        stopNote = row.stopNote,
                        interruptedAt = row.interruptedAt,
                        interruptedStep = row.interruptedStep,
                        stamp = stampOf
                    ).short
                    setTextColor(getColor(dev.glasskit.R.color.secondary))
                    IosTypography.apply(this, IosTypography.Style.CAPTION)
                    gravity = Gravity.END
                    setPadding(0, dp(2), 0, 0)
                })
            })
            list.addView(card)
        }
        // The list, with the card's own bottom fade drawn over it: a short band that graduates into
        // black, so the row under the fold dissolves instead of being cut by the card's edge.
        val holder = FrameLayout(this)
        holder.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        )
        holder.addView(ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
            isVerticalScrollBarEnabled = false
            // The list moves under the finger: a vertical drag inside the card scrolls the rows.
            isNestedScrollingEnabled = true
            overScrollMode = View.OVER_SCROLL_NEVER
            // Room at the bottom for the fade band: without it the last row's last line sat under
            // a fully opaque edge at the end of the scroll and could never be read.
            setPadding(0, 0, 0, dp(34))
            clipToPadding = false
            addView(list)
        })
        holder.addView(View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xFF000000.toInt(), 0xB3000000.toInt(), 0x00000000)
            )
            isClickable = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(26)
            ).apply { gravity = Gravity.BOTTOM }
        })
        box.addView(holder)
        return box
    }

    /**
     * «زرار ممنوع»: teach the press guard another button it must refuse.
     *
     * The guard held one picture - a crop of the «المرحلة المتقدمة» button shipped with the app - and
     * there was no way to give it a second, so a ticket button that looks different elsewhere was
     * not covered. A step's crop is exactly the right picture: it is the control he pressed, at its
     * own size, cut by the app itself. One press here adds that step's picture to the guard.
     *
     * It is not a ticket button only: a gem purchase or an entries button is the same kind of press -
     * it spends something he did not agree to spend - and the guard refuses it the same way, so the
     * row is named for what it does (ممنوع) rather than for one of the buttons it covers.
     *
     * Adding can only make the guard stricter: a press it refused is still refused, and a press it
     * would have cleared is now refused too if the screen shows this button under the finger.
     */
    internal fun ticketGuardSection(row: EventRow): LinearLayout? {
        val steps = (row.path + row.play).filter { !it.image.isNullOrBlank() }
        if (steps.isEmpty()) return null
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = surface()
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        card.addView(TextView(this).apply {
            text = "زرار ممنوع"
            IosTypography.apply(this, Style.CAPTION)
            setTextColor(getColor(dev.glasskit.R.color.secondary))
        })
        card.addView(TextView(this).apply {
            text = "أي زرار ممنوع تدوس عليه — تذكرة، أو شراء جواهر، أو دخول — علّمه هنا: صورة الخطوة اللي دُست عليها بقت صورة الزرار، والضغطة عليه بتترفض"
            IosTypography.apply(this, Style.CAPTION)
            setTextColor(getColor(dev.glasskit.R.color.secondary))
            setPadding(0, dp(4), 0, dp(8))
        })
        // What is already marked, with a way to take it back out: adding alone is a trap, because a
        // wrong press on a normal button would refuse every press on that button for good.
        for (picture in com.fishbot.safety.TicketGuard.marked(this)) {
            card.addView(TextView(this).apply {
                text = "شيل — ${picture.name}"
                IosTypography.apply(this, Style.CAPTION)
                setTextColor(getColor(dev.glasskit.R.color.secondary))
                background = surface()
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                isClickable = true
                setOnClickListener {
                    val gone = com.fishbot.safety.TicketGuard.remove(this@HomeActivity, picture)
                    Say.show(
                        this@HomeActivity,
                        if (gone) "شيلتها — الزرار ده مش ممنوع" else "مش قدرت أشيلها"
                    )
                    refreshLogPageIfOpen()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            })
        }
        for (step in steps) {
            // A step with no picture is a supported state - a tap with no frame, or a teach without
            // pictures. This used to dereference it for every step on the page and take the app down
            // the moment the page was built.
            val image = step.image ?: continue
            card.addView(markingButton("خلّيها زرار ممنوع — ${step.id}", image, row, com.fishbot.safety.TapGate.TICKET))
            card.addView(markingButton("علّمها زرار شراء — ${step.id}", image, row, com.fishbot.safety.TapGate.PURCHASE))
        }
        return card
    }

    /**
     * One marking action on the log page's card.
     *
     * Two kinds now, and the kind is what the refusal sentence names: the ticket button tells him to
     * wait for the tickets, and a purchase confirm tells him to close it himself. Marking is the only
     * way a picture gets into the guard - the guard never guesses - so a kind with no button is a kind
     * that can never exist.
     */
    private fun markingButton(
        label: String,
        image: String,
        row: EventRow,
        kind: String
    ): android.view.View = TextView(this).apply {
                text = label
                IosTypography.apply(this, Style.BODY)
                setTextColor(getColor(dev.glasskit.R.color.label))
                background = surface()
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                setOnClickListener {
                    val added = com.fishbot.safety.TicketGuard.addOrRekind(
                        this@HomeActivity, "${row.name} · ${image.substringAfterLast('/')}", java.io.File(image), kind
                    )
                    Say.show(
                        this@HomeActivity,
                        when (added) {
                            // The kind he pressed, not a constant: the same sentence serves both
                            // buttons, so marking a purchase confirm said «ممنوع» - the wrong
                            // thing about the one mark that protects his money.
                            com.fishbot.safety.TicketGuard.Add.ADDED ->
                                if (kind == com.fishbot.safety.TapGate.PURCHASE) "اتضافت — الزرار ده بيصرف"
                                else "اتضافت — الزرار ده ممنوع"
                            // The picture was already held as something else: say that it changed,
                            // not that it was added, or he never learns the sentence moved.
                            // The kind he actually set, not a constant: re-marking a purchase
                            // confirm as a ticket said «اتغيرت لزرار شراء», the opposite of what he
                            // had just done.
                            com.fishbot.safety.TicketGuard.Add.REKINDED ->
                                if (kind == com.fishbot.safety.TapGate.PURCHASE) "اتغيرت لزرار شراء"
                                else "اتغيرت لزرار التذاكر"
                            com.fishbot.safety.TicketGuard.Add.FAILED -> "مش قدرت أضيفها — الصورة مش موجودة"
                        }
                    )
                    refreshLogPageIfOpen()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
    }

    /** The card lives in the log page now, so answering it has to rebuild that page, not home. */
    private fun refreshLogPageIfOpen() {
        val window = window?.decorView as? android.view.ViewGroup ?: return
        if (window.findViewWithTag<android.view.View>(EVENTS_LIST_TAG) == null) return
        closeOverHome(EVENTS_LIST_TAG)
        openEventsListPage()
    }

    /**
     * «دي شاشة الخلاص؟»: the frame the farm stopped on, and the answer only he has.
     *
     * The reader and the two writers for a drained picture have been in the tree all along and no
     * writer was ever called, so every farm ended with «اللعبة مش رجعت لشاشة الوضع» - the app never
     * knew, because it never asked. A yes writes the picture the farm's own rule reads; a no clears the
     * question and leaves the ending exactly as it is.
     */
    private fun drainedCard(): LinearLayout? {
        val pending = com.fishbot.record.DrainedFrame.pending(this) ?: return null
        val halfPage = resources.displayMetrics.widthPixels / 2
        val shot = com.fishbot.capture.FrameStore.decodePath(pending.file.absolutePath, halfPage)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassCard()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(Rows.GAP_DP) }
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        card.addView(TextView(this).apply {
            text = "دي شاشة الخلاص؟"
            setTextColor(getColor(dev.glasskit.R.color.label))
            IosTypography.apply(this, IosTypography.Style.HEADLINE)
        })
        card.addView(TextView(this).apply {
            text = "الفارم وقف على الشاشة دي ومش عارف إذا كانت دي شاشة «محاولاتك خلصت». " +
                "لو هي، البوت هيقدر يقول «المحاولات خلصت» بدل «اللعبة مش رجعت لشاشة الوضع»."
            setTextColor(getColor(dev.glasskit.R.color.secondary))
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setPadding(0, dp(4), 0, dp(8))
        })
        if (shot != null) {
            card.addView(ImageView(this).apply {
                setImageBitmap(shot)
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
        }
        card.addView(com.fishbot.ui.Rows.plain(this, "أيوه، دي شاشة الخلاص", "هتتحفظ، والبوت هيعرف يقول «المحاولات خلصت»") {
            answerDrained(pending, yes = true)
        })
        card.addView(com.fishbot.ui.Rows.plain(this, "لأ، دي مش شاشة الخلاص", "هتتشال، والفارم هيفضل زي ما هو") {
            answerDrained(pending, yes = false)
        })
        return card
    }

    /** His answer to [drainedCard], written where the farm's own rule reads it. */
    private fun answerDrained(pending: com.fishbot.record.DrainedFrame.Pending, yes: Boolean) {
        if (yes) {
            val rowId = pending.rowId
            val modeId = pending.modeId
            Thread {
                val saved = if (rowId != null) {
                    com.fishbot.store.EventRows.saveDrainedFrame(this, rowId, pending.file) != null
                } else if (modeId != null) {
                    com.fishbot.record.ModeCatalogue.saveDrainedFrame(this, modeId, pending.file) != null
                } else {
                    false
                }
                com.fishbot.record.DrainedFrame.clear(this)
                handler.post {
                    if (saved) Say.show(this, "اتحفظت — البوت هيقدر يقول «المحاولات خلصت»")
                    else Say.refuse(this, "مقدرتش أحفظها — جرّب تاني")
                    build()
                }
            }.start()
        } else {
            com.fishbot.record.DrainedFrame.clear(this)
            build()
        }
    }

    /**
     * The picture the bot found, offered against the one he taught.
     *
     * A step whose art changed can only be fixed by teaching the whole event again, unless the
     * frame it failed on is offered back to him. The runner already keeps that frame and the best
     * placement it found on it; this is the press that turns it into the step's picture.
     *
     * It never changes anything by itself. Declining keeps what he taught and the row keeps failing
     * the same way, which the card says out loud - "لا" that costs something he did not expect is
     * worse than no card.
     *
     * The two pictures are the point, so they are drawn as large as the row can hold rather than as
     * thumbnails: a question asked with two pictures too small to judge is a guess wearing a
     * question's clothes.
     */
    private fun candidateCard(row: EventRow): LinearLayout? {
        val pending = com.fishbot.record.FailedFrame.pending(this, row.id) ?: return null
        val side = if (pending.stepId.startsWith(EventRows.KIND_PLAY)) row.play else row.path
        val step = side.firstOrNull { it.id == pending.stepId } ?: return null
        // The two pictures are drawn side by side, each half the page wide, and both files are whole
        // screen captures: decoding them at their own 1080px put 10.4MB on the main thread while the
        // list was built, to fill two columns about 540px across. Half the screen is the width they
        // are shown at, so that is what is decoded - and at that size the comparison he is looking at
        // loses nothing, because nothing is shown larger than this.
        val halfPage = resources.displayMetrics.widthPixels / 2
        // The image is nullable on the step: a step with none decodes to null and takes the broken
        // branch below, which says so instead of the card vanishing.
        val taught = com.fishbot.capture.FrameStore.decodePath(step.image.orEmpty(), halfPage)
        val found = com.fishbot.capture.FrameStore.decodePath(pending.file.absolutePath, halfPage)
        if (taught == null || found == null) {
            // A candidate that will not decode used to make the whole card vanish, which reads to
            // him as the row quietly doing nothing. One line says what happened instead, and the
            // press that clears it is still there.
            val broken = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = surface()
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }
            broken.addView(
                TextView(this).apply {
                    text = "في صورة للخطوة دي اتلقت بس مش قدرت أقراها — الصف فضل على اللي علّمته"
                    IosTypography.apply(this, Style.CAPTION)
                    setTextColor(getColor(dev.glasskit.R.color.secondary))
                }
            )
            broken.addView(
                TextView(this).apply {
                    text = "امسح الإشعار"
                    IosTypography.apply(this, Style.BODY)
                    setTextColor(getColor(dev.glasskit.R.color.label))
                    gravity = Gravity.CENTER
                    // The one button, not a card used as one: this press wore the row's frost card material at the
                    // card radius, so an answer in a dialog was a fourth button shape. ButtonSpec's height and air,
                    // a pill on its short side.
                    background = Surface.button(this@HomeActivity)
                    setPadding(dp(Surface.ButtonSpec.SIDE_DP), dp(4), dp(Surface.ButtonSpec.SIDE_DP), dp(4))
                    minHeight = dp(Surface.ButtonSpec.HEIGHT_DP)
                    isClickable = true
                    setOnClickListener {
                        com.fishbot.record.FailedFrame.forget(this@HomeActivity, row.id, pending.stepId)
                        openEventId = row.id
                        refresh()
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(8) }
                }
            )
            return broken
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = surface()
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        fun caption(text: String): TextView = TextView(this).apply {
            this.text = text
            IosTypography.apply(this, Style.CAPTION)
            setTextColor(getColor(dev.glasskit.R.color.secondary))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(4))
        }

        val pair = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        }
        fun picture(bitmap: android.graphics.Bitmap, label: String): LinearLayout {
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginStart = dp(4); marginEnd = dp(4) }
            }
            column.addView(caption(label))
            column.addView(
                android.widget.ImageView(this).apply {
                    setImageBitmap(bitmap)
                    // Its own shape, at the full width of the column: a fixed height letterboxed a
                    // wide crop into a thin band with empty space above and below it, which is
                    // exactly the thumbnail the card is supposed to avoid.
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    adjustViewBounds = true
                    background = surface()
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
            )
            return column
        }
        pair.addView(picture(taught, "اللي علّمتها"))
        pair.addView(
            picture(
                found,
                if (pending.look > 0.0) String.format(Locale.US, "اللي لقيتها · %.2f", pending.look)
                else "اللي لقيتها"
            )
        )
        card.addView(pair)

        fun line(text: String, gold: Boolean = false) {
            card.addView(
                TextView(this).apply {
                    this.text = text
                    IosTypography.apply(this, Style.CAPTION)
                    setTextColor(
                        getColor(
                            if (gold) dev.glasskit.R.color.gold_light else dev.glasskit.R.color.label
                        )
                    )
                    setPadding(0, dp(8), 0, 0)
                }
            )
        }
        // A step that lives in the shared library and is used by more than one row is one picture in
        // several places: fixing it here and fixing it there are two different answers, and the card
        // used to offer only the second one without saying that the first existed.
        val ref = step.ref
        val sharedUses = if (ref.isNullOrBlank()) 0 else runCatching {
            com.fishbot.store.StepLibrary.get(this, ref)?.uses ?: 0
        }.getOrDefault(0)
        val shared = !ref.isNullOrBlank() && sharedUses > 1
        if (shared) {
            line(
                "الخطوة دي مشتركة في ${Counts.rows(sharedUses)} — «حدّثها في كل الصفوف» تصلّحها فيهم كلهم، " +
                    "و«الصف ده بس» ياخد نسخة لوحده."
            )
        } else {
            line("لو قبلت: الخطوة هتدور على الصورة الجديدة بدل القديمة، والصف ده هيبقى معاه نسخته من الخطوة.")
            line("لو رفضت: اللي علّمته بيفضل زي ما هو، والصف هيفضل يفشل بنفس الطريقة.")
        }

        val presses = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(10), 0, 0)
        }
        // The third answer, when there is one, goes on its own line: three weighted presses side by
        // side in a card this wide would cut every one of their words.
        val lastPress = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(6), 0, 0)
        }
        fun press(label: String, gold: Boolean, into: LinearLayout = presses, run: () -> Unit) {
            into.addView(
                TextView(this).apply {
                    text = label
                    IosTypography.apply(this, Style.BODY)
                    setTextColor(
                        getColor(
                            if (gold) dev.glasskit.R.color.gold_light else dev.glasskit.R.color.label
                        )
                    )
                    gravity = Gravity.CENTER
                    background = surface()
                    setPadding(dp(16), dp(10), dp(16), dp(10))
                    isClickable = true
                    setOnClickListener { run() }
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { marginEnd = dp(6) }
                    maxLines = 2
                }
            )
        }
        // This row's own copy, and only this row's: the library entry and every other row that
        // carries the ref are left exactly as they were.
        fun acceptThisRow() {
            // Accept first, forget second: forget deletes the candidate file, and the accept is
            // what copies it into the row.
            val taken = EventRows.acceptCandidate(
                this, row.id, pending.stepId, pending.file, keepBorrow = false
            )
            if (taken) {
                EventStore.clearBench(this, row.id)
                Say.show(this, "الخطوة بقت على الصورة الجديدة — القناع القديم اتشال")
            } else {
                Say.refuse(this, "مش قدرت أستبدل الصورة — الصف زي ما هو")
            }
            com.fishbot.record.FailedFrame.forget(this, row.id, pending.stepId)
            openEventId = row.id
            refresh()
            refreshLogPageIfOpen()
        }
        // Leaving the picture alone: the same answer in both shapes, so it is written once.
        fun reject() {
            com.fishbot.record.FailedFrame.forget(this, row.id, pending.stepId)
            Say.show(this, "سبتها زي ما علّمتها")
            openEventId = row.id
            refresh()
            refreshLogPageIfOpen()
        }
        if (shared) {
            press("حدّثها في كل الصفوف", true) {
                Say.show(this, "بصلّحها في كل الصفوف…")
                val picture = pending.file
                val sharedRef = ref ?: ""
                // It reads every row, so it is not work for the thread that draws the page.
                Thread {
                    val done = com.fishbot.store.EventStore.repairSharedStep(
                        applicationContext, sharedRef, picture
                    )
                    runOnUiThread {
                        if (done) {
                            Say.show(this, "الخطوة اتصلحت في كل الصفوف اللي فيها")
                            com.fishbot.record.FailedFrame.forget(this, row.id, pending.stepId)
                        } else {
                            // Nothing was written, so the card stays exactly as it is: the picture is
                            // still there for him to try the other answer or look at it again.
                            Say.refuse(this, "مش قدرت أصلّحها — كل حاجة زي ما هي")
                        }
                        openEventId = row.id
                        refresh()
                        refreshLogPageIfOpen()
                    }
                }.start()
            }
            press("الصف ده بس", false) { acceptThisRow() }
            press("لا، سيبها", false, lastPress) { reject() }
            card.addView(presses)
            card.addView(lastPress)
        } else {
            // The single accept he already knows, untouched.
            press("اقبل", true) { acceptThisRow() }
            press("لا، سيبها", false) { reject() }
            card.addView(presses)
        }
        return card
    }

    /** Whether an event has a cover file, remembered for this window: a stat, not a decode. */
    private val coverPresence = HashMap<String, Boolean>()

    /** The cover generation the two caches below were filled at. */
    private var coverGeneration = -1
    private val coverCache = java.util.concurrent.ConcurrentHashMap<String, android.graphics.Bitmap>()
    private val coverLoading = java.util.Collections.synchronizedSet(HashSet<String>())

    private fun hasCover(id: String): Boolean {
        // A run that finished while the window was open wrote new covers, so what these caches hold
        // is from before it. The store says when it changed; nothing has to know when a run ended.
        refreshCoverCaches()
        return coverPresence.getOrPut(id) {
            runCatching {
                com.fishbot.record.EventCover.has(this, com.fishbot.store.AccountStore.active(this), id)
            }.getOrDefault(false)
        }
    }

    /** Drops both cover caches when the store has written a new cover since they were filled. */
    private fun refreshCoverCaches() {
        val now = com.fishbot.record.EventCover.generation()
        if (now == coverGeneration) return
        coverGeneration = now
        coverPresence.clear()
        // The bitmaps go with it: a row that is still on screen keeps its own reference, and the
        // rows built from here on decode the picture that is actually on disk.
        coverCache.clear()
    }

    /**
     * The cover, decoded once per event and off the main thread. The gallery loads its frames the
     * same way; this is the same shape rather than a second way of doing it.
     */
    private fun loadCoverInto(view: android.widget.ImageView, id: String) {
        coverCache[id]?.let { view.setImageBitmap(it); return }
        if (!coverLoading.add(id)) return
        Thread {
            val bmp = runCatching {
                com.fishbot.record.EventCover.load(this, com.fishbot.store.AccountStore.active(this), id)
            }.getOrNull()
            coverLoading.remove(id)
            if (bmp != null) {
                coverCache[id] = bmp
                runOnUiThread { view.setImageBitmap(bmp) }
            }
        }.start()
    }

    /**
     * The selection box, in both of its states, built one way.
     *
     * One function so the tick and the empty box cannot drift apart: the press draws it, and so does
     * the rebuild.
     */
    private fun pickBox(on: Boolean): android.graphics.drawable.Drawable = PickBox.drawable(this, on)

    private fun eventOption(row: EventRow): LinearLayout {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            // No material of its own: the row stands inside the events box, which is the one card, and a surface on
            // each row made a stack of five smaller cards inside it. The 8dp gaps between rows are what separates
            // them, and his rule on this page is that there are no lines anywhere.
            setPadding(dp(16), dp(8), dp(16), dp(8))
            isClickable = true
            // Tapping a row opens the event's own page - the one he asked for and did not get:
            // before this, the press only expanded the row in place and the detail it drew was dead code.
            setOnClickListener { openEventDetailPage(row) }
            // The kit's own press: a soft scale down and a spring back, with the kit's haptic.
            com.iosfeel.IosMotion.applyPressEffect(this)
        }
        // One height for every row, running or not: the row carrying the progress line used to be
        // given 68dp and the rest 60, so the list changed shape as a run moved down it. The progress
        // line fits inside the card's own 16/8, and the box above counts two of these. Fixed height,
        // not wrap-content, so a row cannot grow with its own text and push the list around.
        line.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(Rows.HEIGHT_DP)
        ).apply { topMargin = dp(Rows.GAP_DP) }
        // The box that says which events the one run button plays.
        //
        // «و الاحداث عشان اشغلها يكون ف مربع مع كل حدث»: the choice lives beside the event, so what a
        // run plays is something he can see and change without opening anything. Its own press, and
        // the row keeps its own: the box is a child of the row and takes the touch before the row's
        // own listener sees it.
        val picked = com.fishbot.store.RunPick.isOn(this, row.id)
        line.addView(TextView(this).apply {
            text = if (picked) "✓" else ""
            gravity = Gravity.CENTER
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF171008.toInt())
            // The box is drawn 24dp square and it was the whole target, so a thumb that missed it by
            // two points landed on the row's own press and opened the event's page instead of ticking
            // it. The view takes the touch over the row's whole height now, with the box still drawn
            // at 24dp inside it - same size, same place, and the row's width is untouched, because the
            // box's column is as wide as it was.
            background = android.graphics.drawable.InsetDrawable(pickBox(picked), 0, dp(10), 0, dp(10))
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(44)).apply { marginEnd = dp(10) }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                // The same rule the event page's pill follows: adding a tick to a row that cannot play
                // says why at the press, and taking one off is always allowed. The box used to toggle
                // whatever the row's state while the pill refused, so one action had two answers.
                val wasOn = com.fishbot.store.RunPick.isOn(this@HomeActivity, row.id)
                val refusal = com.fishbot.ui.RunRefusal.of(
                    row.path.size, row.pathTaught, row.play.size, row.playTaught, row.benched
                )
                if (!wasOn && refusal != null) {
                    Say.refuse(this@HomeActivity, refusal)
                    return@setOnClickListener
                }
                PickBox.toggle(this@HomeActivity, row.id)
                // The box turns over here, in his own press, and not only in the rebuild behind it: on
                // the events page this row is a view the page owns, and build() redraws home - so the
                // tick he made appeared nowhere, he pressed again and unticked it, and the box was
                // right only the next time he came back. One press, one visible answer.
                val on = com.fishbot.store.RunPick.isOn(this@HomeActivity, row.id)
                text = if (on) "✓" else ""
                background = android.graphics.drawable.InsetDrawable(
                    pickBox(on), 0, dp(10), 0, dp(10)
                )
                // And home's counter behind the page still follows: the button's own line says how many
                // the run will play, and a box ticked under a button that still says «كل الأحداث» is the
                // app disagreeing with itself.
                build()
            }
        })

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // What happened to this event today, from the state the runner writes and no page ever showed:
        // he opens the app in the evening with ten events in the list, and the only way to know which
        // of them already ran was the shared file. The runner's own two words are used, and a row
        // that has not run yet says nothing at all.
        val todayState = com.fishbot.record.FlowState(this).status(row.id)
        column.addView(
            TextView(this).apply {
                text = row.name
                setTextColor(getColor(dev.glasskit.R.color.label))
                IosTypography.apply(this, Style.BODY)
            }
        )
        column.addView(
            TextView(this).apply {
                // Facts, comma separated, the way the reference writes them: how many steps the
                // event has, then whatever else the app actually knows about it. Nothing here is
                // invented to fill the line.
                text = buildString {
                    if (row.pathTaught) {
                        append(Steps.of(row.path.size))
                    } else {
                        append(getString(R.string.home_row_no_path))
                    }
                    if (row.stopNote.isNotBlank()) {
                        append(", ")
                        append(row.stopNote)
                    } else if (row.benched) {
                        append(", ")
                        append(getString(R.string.home_row_benched, EventStore.FAILS_TO_BENCH))
                    }
                    when (todayState) {
                        com.fishbot.record.FlowState.DONE -> {
                            append(", ")
                            append("اتلعب النهاردة")
                        }
                        // Played, and nothing credited: not a skip, which is a decision, and not a
                        // finish, which the app could not confirm.
                        com.fishbot.record.FlowState.UNCONFIRMED -> {
                            append(", ")
                            append("اتلعب — " + com.fishbot.record.Marks.UNCONFIRMED)
                        }
                    }
                }
                // Grey, the spec's meta class. The green was ours: a green-dominance pass over his
                // five references returns no green pixels at all.
                setTextColor(
                    getColor(
                        if (row.benched) dev.glasskit.R.color.amber
                        else dev.glasskit.R.color.secondary
                    )
                )
                IosTypography.apply(this, Style.CAPTION)
                setPadding(0, dp(3), 0, 0)
            }
        )
        // The bar under the meta line: how much of the event has a reference picture, over the
        // steps it has. It is the only fraction this app can draw honestly - the run's own progress
        // is not stored per event, and a bar that looked like one would be a guess.
        val total = row.path.size
        val taught = if (total > 0) row.path.count { com.fishbot.store.EventRow.hasPicture(it) } else 0
        // Only a partly taught row carries a fraction. At 5 of 5 the bar was a full-width white line
        // under the row, which reads as an underline and says nothing - a row that is complete says
        // so by not having a bar at all.
        if (total > 0 && taught < total) {
            val frac = taught.toFloat() / total.toFloat()
            column.addView(
                LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(3)
                    ).apply { topMargin = dp(6) }
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dp(2).toFloat()
                        setColor(0x14000000)
                    }
                    addView(View(this@HomeActivity).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, frac.coerceIn(0f, 1f))
                        background = android.graphics.drawable.GradientDrawable().apply {
                            cornerRadius = dp(2).toFloat()
                            // White in night, the spec's bar; gold in day, where white on a white
                            // card is nothing and day is settled as it is.
                            setColor(
                                if (Surface.day) getColor(dev.glasskit.R.color.gold_light)
                                else 0xFFFFFFFF.toInt()
                            )
                        }
                    })
                    addView(View(this@HomeActivity).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, (1f - frac).coerceIn(0f, 1f))
                    })
                }
            )
        }
        line.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // The cover, on the trailing edge - the reference's side. Whether the row has one is a
        // file stat, remembered per event for the life of this window; the picture itself is
        // decoded on a worker and set when it arrives, so a list of twenty events costs twenty
        // stats once and no decode on the main thread at all.
        if (hasCover(row.id)) {
            val cover = android.widget.ImageView(this).apply {
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(0x00000000)
                }
                layoutParams = LinearLayout.LayoutParams(dp(50), dp(39)).apply { marginEnd = dp(10) }
            }
            line.addView(cover)
            loadCoverInto(cover, row.id)
        }

        // The row carries no controls: tapping it opens the event and that is the whole
        // affordance. It used to carry a play mark and a chevron, which said the same thing twice
        // and neither is in his reference.
        return line
    }

    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(getColor(dev.glasskit.R.color.muted))
        IosTypography.apply(this, Style.CAPTION)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(4), dp(20), dp(4), 0)
    }

    private fun body(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(getColor(dev.glasskit.R.color.muted))
        IosTypography.apply(this, Style.CAPTION)
        setPadding(dp(4), dp(8), dp(4), 0)
    }

    /** The one place the state is written, called on every tick and after every change. */
    private fun renderStatus() {
        // Before the early return: the bar's word is the same judgement, and a page standing over
        // home has no wordmark of its own to wait for.
        pageBar?.refresh()
        if (!::wordmark.isInitialized) return
        // The row that starts a session, re-read like the bar above it: it names the state the press
        // will meet, and that state changes without the row being rebuilt.
        refreshStartRow()
        if (::countsRow.isInitialized) {
            // Three counters, one shape: a number, or the same placeholder on all three. The photos
            // counter used to sit on a dash while the other two said 0, which reads as a different
            // kind of thing rather than as the same measurement not taken yet.
            val steps = rows.sumOf { it.path.size + it.play.size }
            val photos = runCatching { com.fishbot.capture.FrameStore.count(this) }.getOrDefault(0)
            countValues[0]?.let { setTextIfChanged(it, rows.size.toString()) }
            countValues[1]?.let { setTextIfChanged(it, steps.toString()) }
            countValues[2]?.let { setTextIfChanged(it, photos.toString()) }
        }
        val lines = LiveStatus.lines()
        val flow = CaptureService.flowStatus
        val running = CaptureService.running || flow.isNotBlank()
        // The rectangle's own material carries the state: gold at rest, light green while capture
        // runs, red only for a real fault. The flat card keeps one material and lets the dot and
        // the island word speak instead.
        if (Chrome.heroGlass && ::badgeGlassA.isInitialized) {
            val want = when {
                SafetyGuard.safeMode(this) -> getColor(dev.glasskit.R.color.rose)
                CaptureService.running -> getColor(dev.glasskit.R.color.emerald_light)
                else -> getColor(dev.glasskit.R.color.gold_light)
            }
            crossFadeBadge(want)
        }
        // The ring is the status: gold while stopped, light green while a run is live or recording.
        // Red stays for a real fault, so it never appears on this badge. While capture is actually
        // running the badge also carries a stop mark, so a tap reads as "end it", not "start again".
        if (::stopMark.isInitialized) {
            val live = CaptureService.running
            stopMark.visibility = if (live) android.view.View.VISIBLE else android.view.View.GONE
            pulseDot(live)
        }
        // Island behaviour: the capsule widens by one word while the bot is working, and settles
        // back to the digits alone when it stops. A still render can only show the resting shape.
        // The word names what a tap does, not what the app is doing: the card is the capture control
        // and the guide calls it «زرار الإيقاف», while the screen said nothing of the sort - the state
        // was an edge colour and a dot, and he was left looking for a stop button. Whether capture is
        // live is already the edge colour, the pulsing dot and the counts; the word is the control's.
        // Two answers, not three. A paused capture is still a running one - pause() refuses to start
        // otherwise, and only the teardown clears both - so the branch that used to stand between
        // these two, naming the pause as a state, could never be drawn. The word stays the control's,
        // which is the rule it was written under: a press on the card while paused stops the session,
        // and that is what «وقّف» promises. The pause itself is said in the line under the counts,
        // from LiveStatus, which is where every other state of the capture is said.
        val live = if (CaptureService.running) "وقّف" else "شغّل"
        setIsland(live)

        // During a run the line under the counts is the run's own sentence, the same one the
        // bubble shows a shorter version of: the page used to read flowStatus only to decide
        // whether a run existed, so the one screen he is on while a run starts said nothing about
        // where the bot had got to.
        //
        // During a run, and only then. flowStatus has two writers - the run-end callback and the
        // frame feed - and neither writes an empty string, so from the first run of a process onward
        // this slot held that run's last sentence for ever: the comment above says «while a run
        // starts», and lines() has a whole idle branch built to be the at-rest content, and neither
        // of them ever showed again. What it covered: the teach's «آخر لمسة», «التصوير: …», the
        // day's reading he circled, the recording-switch line and the account line - all replaced,
        // permanently, by a sentence about a run that had already finished.
        //
        // runActive is true only while a run is live (Safety.close clears it), and lines() already
        // asks it for the recording line. At rest the page shows lines(), which carries the last run
        // from LiveStatus.onLastRun set in closeRunRecord - so the fact survives, from one writer
        // instead of two.
        // And the switch's own sentence stays visible while a run is live. The slot shows the run's
        // sentence during a run, and the switch line lives in lines() - which is the at-rest content -
        // so a mode run with the switch off showed «٠ صور» with the reason hidden for the whole run.
        // That number is the one he circled: the answer has to be on the screen while he is looking at
        // it, not after he stops. LiveStatus.runSwitchLine is the one writer of that sentence, asked
        // here and inside lines().
        val shown = if (flow.isNotBlank() && TapGate.runActive) {
            val switchLine = LiveStatus.runSwitchLine()
            if (switchLine.isEmpty()) flow else flow + "\n" + switchLine
        } else lines
        setTextIfChanged(statusSub, shown)
        statusSub.visibility = if (shown.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
        // The teach's own last refusal; when there is none, the one thing wrong that no press inside
        // the app can fix. He pressed, played, and nothing was recorded - a page that says nothing
        // leaves him guessing between three faults that have three different fixes.
        val warning = TeachDiag.line.ifBlank { Diagnosis.blocked(this) }
        setTextIfChanged(warnLine, warning)
        warnLine.visibility = if (warning.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
        if (::metricCapture.isInitialized) {
            (metricCapture.getChildAt(0) as? TextView)?.let {
                setTextIfChanged(it, "${LiveStatus.framesThisSession()}")
            }
        }
    }

    /**
     * A text view that only takes a value it does not already show.
     *
     * This page ticks once a second, and every setText with a different CharSequence asks for a new
     * layout: a status line that said the same thing for an hour still relaid itself out 3,600 times,
     * and during a scroll each of those is a frame the list does not get. The tick itself is left
     * alone - the fix is not to write the same words again.
     */
    private fun setTextIfChanged(view: TextView, text: String) {
        if (view.text?.toString() == text) return
        view.text = text
    }

    /**
     * A slow breath on the live dot while the bot is working, and still when it is not. The view's
     * own animator, so nothing new runs per frame.
     */
    private var pulsing = false

    private fun pulseDot(live: Boolean) {
        // The harness renders one frame: a looping breath there would never settle.
        if (!PageTransition.enabled) return
        if (live) {
            // View.getAnimation() is always null for a ViewPropertyAnimator, so the old guard never
            // fired and every call started another infinite breath on top of the last one.
            if (pulsing) return
            pulsing = true
            stopMark.animate()
                .scaleX(0.72f).scaleY(0.72f).alpha(0.55f)
                .setDuration(760L)
                .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                .withEndAction {
                    stopMark.animate()
                        .scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(760L)
                        .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                        .withEndAction {
                            pulsing = false
                            if (CaptureService.running) pulseDot(true)
                        }
                        .start()
                }
                .start()
        } else {
            pulsing = false
            stopMark.animate().cancel()
            stopMark.scaleX = 1f
            stopMark.scaleY = 1f
            stopMark.alpha = 1f
        }
    }

    /**
     * Widens the capsule by one live word while the bot works, and puts it back when it stops.
     *
     * The closed state is not a width at all - it is MATCH_PARENT. It used to be written as an
     * absolute pixel value measured at whatever moment the island last changed, and the first run
     * replaced the card's match-parent with that number for good: «كارت ٣٠٣ بعد ما وقفت صغر». The
     * number is taken from the card's parent now, only for the open state's arithmetic, and the
     * closing animation ends by putting MATCH_PARENT back, so a rotation or a rebuild lays the card
     * out full width again.
     */
    private fun setIsland(live: String) {
        if (!::liveLabel.isInitialized || !::badge.isInitialized) return
        val open = live.isNotEmpty()
        if (open) liveLabel.text = live
        if (open == liveShown && liveLabel.text == live) return
        liveShown = open
        liveLabel.visibility = if (open) android.view.View.VISIBLE else android.view.View.GONE
        val rest = parentWidth()
        val target = if (open) rest + dp(76) else rest
        if (!PageTransition.enabled) {
            // No animator running (the render harness): land on the final shape, and the resting shape
            // is the parent's width rather than a number.
            setBadgeWidth(if (open) target else ViewGroup.LayoutParams.MATCH_PARENT)
            return
        }
        val from = if (badge.width > 0) badge.width else rest
        android.animation.ValueAnimator.ofInt(from, target).apply {
            duration = 240L
            interpolator = android.view.animation.OvershootInterpolator(1.2f)
            addUpdateListener { anim -> setBadgeWidth(anim.animatedValue as Int) }
            if (!open) {
                // The last animated pixel is not the resting state: MATCH_PARENT is.
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        setBadgeWidth(ViewGroup.LayoutParams.MATCH_PARENT)
                    }
                })
            }
            start()
        }
        com.iosfeel.IosHaptics.tick(badge)
    }

    /** The width the card has laid out full: its parent's content, less the parent's own padding. */
    private fun parentWidth(): Int {
        val parent = badge.parent as? android.view.View
        val width = (parent?.width ?: 0) - (parent?.paddingLeft ?: 0) - (parent?.paddingRight ?: 0)
        return if (width > 0) width else dp(324)
    }

    /**
     * The badge's width, whatever layout parameters it currently wears.
     *
     * The cast to LinearLayout.LayoutParams here is what took the app down one to two seconds after
     * he pressed the 303 card: hoistCard replaces the card's parameters with FrameLayout's when it
     * lifts the badge into cardOverlay, and the animator then threw ClassCastException on its first
     * frame. Setting the width on whatever parameters are there cannot fail.
     */
    private fun setBadgeWidth(w: Int) {
        val lp = badge.layoutParams ?: return
        lp.width = w
        badge.layoutParams = lp
    }

    // ---------------------------------------------------------------- actions

    /**
     * The name of the new row. The app has just read the events window, so it offers those names to
     * tap; typing stays as the fallback for when the read was empty. Retyping a name by hand is how
     * a row ends up taught for a window it will never match.
     */
    fun askRowName() {
        // A teach that is still running is asked about here, before the name dialog, not after it: the
        // refusal used to happen when the name was saved, so he typed a name, pressed, and lost it to a
        // message behind the dialog. One press now, and it says what to end.
        if (com.fishbot.record.EventRecorder.active) {
            Say.refuse(this, "فيه تعليم شغال دلوقتي — اقفله بـ$stopPhrase الأول، وبعدين اعمل الحدث")
            return
        }
        // And a run that is live, here rather than at the teach press: the same shape as the teach guard
        // above, and for the same reason. He typed a name, pressed, the row was created, and only then did
        // AutoRecord refuse with RUN_LIVE - an empty row in his list under the name he wanted, which then
        // blocked that name on the next try through «فيه صف بالاسم ده بالفعل».
        if (TapGate.runActive) {
            Say.refuse(this, "فيه تشغيل شغال دلوقتي — $stopPhrase الأول وبعدين اعمل الحدث")
            return
        }
        // The gates before the name, not after it. A teach that could not start used to be discovered on
        // the bounce: the name had been typed, the row had been created, «افتح اللعبة…» had been said,
        // and only then did the gate refuse and open a settings screen - an empty row in the list with no
        // steps, and two sentences about one press, the second contradicting the first. The events page
        // asks these gates before its own teach press for exactly this reason.
        if (!startAllowed()) return
        val names = WindowNames.recent(this)
        if (names.isNotEmpty()) {
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val dialog = GlassDialog.custom(
                this,
                "اسم الحدث",
                message = getString(R.string.home_names_read, WindowNames.age(this)),
                content = ScrollView(this).apply { addView(list) },
                neutralLabel = "اكتب الاسم بنفسي",
                onNeutral = { askRowNameTyped() }
            )
            for (name in names) {
                list.addView(
                    TextView(this).apply {
                        text = name
                        IosTypography.apply(this, Style.BODY)
                        setTextColor(getColor(dev.glasskit.R.color.label))
                        // A name he can tap is a control, so it carries the app's own row material.
                        background = Surface.row(this@HomeActivity)
                        setPadding(dp(16), dp(14), dp(16), dp(14))
                        layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
                        isClickable = true
                        isFocusable = true
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(6) }
                        setOnClickListener {
                            dialog.dismiss()
                            startRow(name)
                        }
                    }
                )
            }
            dialog.show()
            return
        }
        askRowNameTyped()
    }

    /** Creates the row with the name he chose and takes him straight into teaching it. */
    private fun startRow(name: String) {
        // The gates first, and before anything is created. The other two teach presses ask them
        // (BrowsePage.teach, EventDetailPage.startPlayTeach); this door asked none, and it is the one
        // the events page's «سجّل حدث جديد» comes through - the first teach a new install makes. A
        // teach that starts with the service off records nothing, and the sentence it leaves behind is
        // an instruction to press things in a game nothing is watching. Here, and not inside teachRow,
        // because the row is made first and taught second: a gate that refuses after the creation
        // leaves him an empty row with the name he typed, which is the shape the running-teach guard
        // below already exists to prevent.
        if (!startAllowed()) return
        // A name that already belongs to a row opens that row instead of making a second one. Two
        // rows with one name are two rows the run cannot tell apart, because it finds a row by
        // matching its name on screen.
        // The page's own list, not a store read: EventRows.list opens with a migration pass and then
        // reads every row file and its failure streak, which is work refresh() hands to a worker for
        // exactly this reason. On the first use after install that migration is the whole store, and a
        // dialog callback is the worst place on the main thread to run it.
        // A teach already running is refused before anything is created. The row was made first and taught
        // second, so pressing «سجّل حدث جديد» during a live teach made an empty row with the name he typed and then
        // taught nothing: one session can only have one target, and the new one was never going to start.
        if (com.fishbot.record.EventRecorder.active) {
            Say.refuse(this, "فيه تعليم شغال دلوقتي — اقفله الأول بـ$stopPhrase، وبعدين اعمل الصف")
            return
        }
        // A run is live: refuse here, where nothing has been written yet. startRowRecord refuses it too,
        // but by then the row exists, and a gate that refuses after the creation leaves him an empty row
        // with the name he typed - which is the shape the comment above says this guard exists to prevent.
        if (TapGate.runActive) {
            Say.refuse(this, "فيه تشغيل شغال دلوقتي — $stopPhrase الأول وبعدين اعمل الصف")
            return
        }
        val existing = rows.firstOrNull { RowNames.same(it.name, name) }
        if (existing != null) {
            Say.refuse(this, "فيه صف بالاسم ده بالفعل — فتحته بدل ما أعمل واحد جديد")
            build()
            refresh()
            teachRow(existing)
            return
        }
        // Milliseconds, not seconds: the id was cut to whole seconds and two rows made in the same
        // second shared one, so the second teach wrote over the first row.
        val id = "row-" + System.currentTimeMillis()
        EventRows.rename(this, id, name)
        build()
        refresh()
        teachRow(EventRows.get(this, id) ?: return)
    }

    private fun askRowNameTyped() {
        val input = android.widget.EditText(this).apply {
            hint = "اسم الحدث"
            setTextColor(getColor(dev.glasskit.R.color.label))
            setHintTextColor(getColor(dev.glasskit.R.color.muted))
            // The app's own field inside the app's own dialog, not the platform underline.
            background = Surface.row(this@HomeActivity)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        GlassDialog.custom(
            this,
            "اسم الحدث",
            message = "اكتب اسم الحدث. ده أول حدث، والاسم بيتكتب هنا مرة واحدة.\n" +
                "الاسم ليك وبيفرّق الأحداث عن بعض، والبوت بيلاقي الحدث من الصورة اللي هتعلّمها، مش من الاسم.",
            content = input,
            positiveLabel = "تمام"
        ) {
            val name = input.text?.toString()?.trim().orEmpty()
            // The hint is not a value. An event named «اسم الحدث» is on his phone, which is this field's
            // own hint text saved as a name - however it got there, a name equal to the hint is not a name
            // he typed, and it must be refused rather than written into the list.
            if (name.isBlank() || name == input.hint?.toString()) {
                Say.refuse(this, "الاسم فاضي — مش هعمل حدث من غير اسم")
                false
            } else {
                startRow(name)
                true
            }
        }
    }

    private fun teachRow(row: EventRow) {
        // The bubble's panel names what is being recorded: the row is known here, before the first frame.
        com.fishbot.capture.CaptureService.recordingLabel = row.name
        // The teach path is where it threw for him: «بذات عشان تشغل البوت و يتعلم». The record of a
        // failure goes to the app's own file, and the screen gets one plain line, never the exit.
        try {
            val wasRunning = com.fishbot.record.EventRecorder.active
            // The page that started it, so leaving that page can stop it. The tree's four teach presses
            // pass TREE_TAG and this one passed nothing, so a teach started from the events page was the
            // one teach no page closing could stop: it went on recording after the page that started it
            // was gone, while the same teach started from the tree stopped with its page. Null on home,
            // where no page owns it - which is what AutoRecord.teachPage means.
            AutoRecord.startRowRecord(
                this, row.id, row.name, EventRows.KIND_PATH, page = openPageOverHome()
            )
            val verdict = com.fishbot.record.TeachStartVerdict.of(
                wasRunning = wasRunning,
                active = com.fishbot.record.EventRecorder.active,
                awaitingConsent = AutoRecord.awaitingConsent,
                serviceUp = com.fishbot.capture.FishAccessibilityService.instance != null,
                startRefused = AutoRecord.startRefused,
                runLive = AutoRecord.startRefusedLive
            )
            // The same five answers the other two teach presses read, in the same words. This door used
            // to say «افتح الحدث ودوس…» whatever had happened - over a consent dialog nobody had
            // answered, over a service that was off, and over a recorder that refused because the phone
            // cannot take pictures. All three read to him as a teach that started.
            if (verdict != com.fishbot.record.TeachStartVerdict.Verdict.STARTED) {
                when (verdict) {
                    // The same rule as the branch below it: a teach that is running is stopped from the bubble
                    // when the bubble is on, and from the notification when it is not. This line named the bubble
                    // to a phone that may have none - a fresh install - which is the drift `stopPhrase` exists to
                    // end, and the sibling branch already reads it.
                    com.fishbot.record.TeachStartVerdict.Verdict.RUNNING ->
                        Say.refuse(this, "فيه تعليم شغال بالفعل — $stopPhrase الأول")
                    com.fishbot.record.TeachStartVerdict.Verdict.RUN_LIVE ->
                        Say.refuse(this, "فيه تشغيل شغال دلوقتي — $stopPhrase الأول وبعدين علّم")
                    com.fishbot.record.TeachStartVerdict.Verdict.WAITING_FOR_CONSENT ->
                        Say.show(this, "وافق على إذن الالتقاط والتسجيل يبدأ")
                    com.fishbot.record.TeachStartVerdict.Verdict.NO_SERVICE -> {
                        Say.refuse(this, "التعليم مبدأش — خدمة Accessibility مقفولة. شغّلها وارجع")
                        askForAccessibility()
                    }
                    com.fishbot.record.TeachStartVerdict.Verdict.REFUSED ->
                        Say.refuse(this, "مش هيتسجل — الصور محتاجة أندرويد ١١ أو أحدث")
                    else -> Unit
                }
                return
            }
            // Where he ends the teach depends on whether the bubble can exist at all. The bubble
            // needs the overlay permission and the accessibility service, and overlay is no longer a
            // hard gate: StartGates warns and lets the next press through. So on a fresh install the
            // ordinary path is a teach with no bubble on the screen, and this sentence used to send
            // him to «اقفل التسجيل» from a bubble that was never there. The notification is the
            // guaranteed control, because it is what the refusal gate leaves him with.
            // The word and the place come from whether the bubble is actually on, not from the overlay
            // permission: on a fresh install the permission is granted by the start gate while the
            // bubble's own switch is off and nothing starts it, which is the one combination where the
            // old test named a bubble that was never there. The notification's label and this sentence
            // read the same string, so the word he is told matches the button he finds.
            Say.instruction(
                this,
                TeachWords.hint(
                    // On his screen, not merely switched on - the same answer the refusal beside it
                    // gives, so one screen cannot say two things about where he stops the teach.
                    hasBubble = com.fishbot.capture.BubbleControl.onScreen(this),
                    bubbleStop = getString(R.string.bubble_stop),
                    noticeAction = getString(R.string.notice_stop_action),
                    // The teach press opens the game itself, so «افتح اللعبة» would be a step he
                    // cannot take.
                    opensGame = true
                )
            )
        } catch (e: Throwable) {
            Crash.note(this, e)
            Say.refuse(this, getString(R.string.msg_teach_failed))
        }
    }

    /**
     * He picked this row: it is what the one run button will play, and nothing starts here.
     *
     * The pick is written to the config the moment it is made, not when a session happens to start:
     * it has to survive the app being closed between picking a row and opening the game, and the
     * run itself reads it there and clears it when the row's run ends. chosenRowId stays in memory
     * for the circle on the row.
     *
     * It does not start anything. This used to go straight on to asking the system for capture and
     * starting the service, which made a tap on a row one of three places a run began - the card, a
     * row here, and a row on the events page - and that is what he described as «كل واحد بيشتغل
     * بكيفه». One button starts a run in this app; every other press says what it is for.
     */
    private fun pickRow(row: EventRow) {
        // A row that cannot run says which, and nothing is picked - asked of the object that owns the
        // rule, so this press and the pill on the row's page cannot answer differently. This tested two
        // of the three shapes and never read playTaught: a row whose play steps have no pictures was
        // picked, the button named it, and the run stopped half way with a sentence about pictures.
        val refusal = com.fishbot.ui.RunRefusal.of(
            row.path.size, row.pathTaught, row.play.size, row.playTaught, row.benched
        )
        if (refusal != null) {
            com.fishbot.store.BotConfigLoader.setRunEvent(this, "")
            Say.show(this, refusal)
            return
        }
        chosenRowId = row.id
        com.fishbot.store.BotConfigLoader.setRunEvent(this, row.id)
        // One selection at a time: the ticks are ignored while a row is picked (pickFor's singleRow), and
        // a gold tick the run does not read is the app drawing a choice it has already dropped.
        com.fishbot.store.RunPick.clear(this)
        // And the mode he picked on the modes page, which is the same choice in its other shape. It was
        // cleared when a mode was picked and not when a row was, so a mode armed before this press stayed
        // armed behind the row: the row wins the session it was picked for, and the start after it played
        // the mode nobody asked for then - two stored choices where one silently wins.
        com.fishbot.store.BotConfigLoader.setRunMode(this, "")
        build()
        if (CaptureService.running) {
            // A paused capture gives the redirected run no frame at all, so the sentence has to be said here rather
            // than by a dead man five seconds after «رايح X». This door never asked startGates, and a redirect is not a
            // start - but it is the same promise, so it is the same line: the one startGates asks, and the one the
            // page's own switch is named with.
            com.fishbot.ui.Gates.pausedStartLine(CaptureService.paused)?.let { paused ->
                com.fishbot.store.BotConfigLoader.setRunEvent(this, "")
                Say.refuse(this, paused)
                return
            }
            // A session that is already running is redirected, not restarted: that is a control of the
            // run he started, not a second start. A hand-started run never arms the automatic path, so
            // with the switch off this says so instead of quietly turning it on to make the row work.
            if (!CaptureService.isAutopilotOn()) {
                com.fishbot.store.BotConfigLoader.setRunEvent(this, "")
                Say.refuse(this, "الأوتوبايليت مقفول — شغّله من المفتاح")
                return
            }
            ModeRun.requestRow(row.id)
            Say.show(this, "رايح ${row.name}")
            return
        }
        Say.show(this, "«${row.name}» اتحدد — دوس شغّل")
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) = try {
        handleActivityResult(requestCode, resultCode, data)
    } catch (e: Throwable) {
        Crash.note(this, e)
        // It used to say «دوس على السطر اللي فوق», and there is no such line: the record goes to a
        // file, and nothing on this page draws it. A refusal that sends him to press something that
        // is not there is worse than one that says where the reason actually is.
        Say.refuse(this, "مش قادر أبدأ الالتقاط — السبب اتسجل في ملف التشغيل، جرّب تاني")
        renderStatus()
    }

    /**
     * The gallery's migration ask, answered, in the window home draws the gallery in.
     *
     * The same answer the gallery's own window routes to its page: granted, the old frames come over now rather
     * than on the next open; refused, nothing happens and a later open asks again.
     */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == com.fishbot.ui.GalleryPage.REQUEST_MIGRATE) {
            findGalleryPage(window.decorView)?.onMigrationAnswered()
        }
    }

    private fun handleActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        // The backup picker's answer, before any page's own: it is home's, not a page's, and it is
        // not the projection consent below.
        if (requestCode == REQUEST_BACKUP_LOAD) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) readBackup(uri)
            return
        }
        if (requestCode == REQUEST_BACKUP_SAVE) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) writeBackupTo(uri)
            return
        }
        val top = deck?.pageOnTop()
        when (top) {
            is BrowsePage -> top.onResult(requestCode, resultCode, data)
        }
        // The read page is not in the deck any more: it stands on the door, and its own result route
        // has to follow it there or a level it opens comes back to nothing. Only one of the two ever
        // gets the result - a page in the deck is not the page on the door.
        if (top !is BrowsePage) browsePageOnDoor()?.onResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PROJECTION) return
        if (pendingBadgeStart) {
            // The consent answer can arrive twice; the running check is what keeps one session.
            pendingBadgeStart = false
            consentPending = false
            if (resultCode == RESULT_OK && data != null) {
                if (!CaptureService.running) {
                    val i = Intent(this, CaptureService::class.java)
                    i.putExtra("code", resultCode)
                    i.putExtra("data", data)
                    if (runCatching { startForegroundService(i) }.isFailure) {
                        Say.refuse(this, "النظام رفض تشغيل الخدمة — جرّب تاني")
                    }
                }
                if (AutoRecord.awaitingConsent) AutoRecord.onConsentGranted(this)
                if (pendingAutopilot) {
                    // The switch already wrote the config; the service loads it when it starts. This
                    // path reads the switch, it never sets it - one writer for the autopilot.
                    pendingAutopilot = false
                    val pilot = com.fishbot.store.BotConfigLoader.load(this).autopilot
                    Say.show(
                        this,
                        if (pilot) "الأوتوبايليت اشتغل مع الجلسة" else "الالتقاط بدأ — الأوتوبايليت مقفول"
                    )
                }
            } else {
                if (AutoRecord.awaitingConsent) AutoRecord.onConsentDenied(this)
                if (pendingAutopilot) {
                    pendingAutopilot = false
                    Say.refuse(this, "الأوتوبايليت مش شغال — الإذن مرفوض")
                } else {
                    Say.refuse(this, "الالتقاط ما بدأش — الإذن مرفوض")
                }
            }
            // This answer was for the badge, so any row that was armed before it is not what the
            // session is for: the badge starts a plain capture, and leaving the row armed here is
            // how the next capture result started a run he never asked for.
            pendingRow = null
            renderStatus()
            return
        }
        val row = pendingRow
        pendingRow = null
        if (resultCode != RESULT_OK || data == null || row == null) {
            // The same stale target as the browse page's cancelled start: home arms a row too, and a
            // refused consent has to disarm it or the next session carries the row he never ran.
            com.fishbot.record.AutoRecord.cancelModeRecord()
            TeachDiag.report(this, TeachDiag.Cause.CAPTURE_REFUSED)
            // No session, so no run: the pick goes with it, or the next unattended run would start
            // narrowed to a row he never actually ran.
            com.fishbot.store.BotConfigLoader.setRunEvent(this, "")
            // And one line, because every other start in this app says one. The events page answers the
            // same refusal with «من غير إذن التقاط الشاشة مفيش مسار بيتشغل»; here it was silent, so a row
            // he pressed and then refused the consent for did nothing at all - the dead button these
            // pages keep fixing. [row] is the press: a result this page never armed (the window was
            // rebuilt, the answer is not ours) has nothing to say and stays quiet.
            if (row != null) {
                Say.refuse(
                    this,
                    if (resultCode == RESULT_OK) "النظام رجّع إذن التقاط من غير صور — دوس على الصف تاني"
                    else "من غير إذن التقاط الشاشة مفيش مسار بيتشغل"
                )
            }
            return
        }
        val i = Intent(this, CaptureService::class.java)
        i.putExtra("code", resultCode)
        i.putExtra("data", data)
        i.putExtra("forMode", true)
        // Armed before the service starts: the first frame can arrive before the arming, and a session
        // that finds no request runs with the autopilot off and presses nothing - a press that produces
        // neither a press nor a word. On a refusal nothing may stay armed, or the next session of any
        // kind picks up the row he gave up on.
        ModeRun.requestRow(row)
        if (runCatching { startForegroundService(i) }.isFailure) {
            ModeRun.cancel()
            Say.refuse(this, "النظام رفض تشغيل التقاط الشاشة")
            return
        }
        finish()
    }

    /** Arabic counts, said properly. */
    private fun dpF(v: Float): Float = v * resources.displayMetrics.density

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** Quick flat cross-fade between the two glass layers; no bounce and no glow pulse. */
    /**
     * The state colour moves onto the digits, because the glass itself is clear now: gold at rest,
     * green while capture runs, red only for a fault. The fade is the same 170ms it always was.
     */
    private fun crossFadeBadge(want: Int) {
        if (want == badgeRes) return
        badgeRes = want
        if (!::wordmark.isInitialized) return
        val from = wordmark.currentTextColor
        android.animation.ValueAnimator.ofArgb(from, want).apply {
            duration = 170L
            addUpdateListener { a ->
                val c = a.animatedValue as Int
                wordmark.setTextColor(c)
                if (::stopMark.isInitialized) stopMark.setTextColor(c)
            }
            start()
        }
    }

    /**
     * The 303 rectangle is the capture control. While capture runs a tap stops it; otherwise a tap
     * asks the system for consent and starts the same service the app always used. It never starts
     * a second session and it never starts anything while accessibility is off - it says why.
     */
    /**
     * True when the tap got as far as asking the system for consent, which is the only point from
     * which a session can start. Every early return says why it could not, and returns false so a
     * caller never claims a start that did not happen.
     */
    private fun onBadgeTap(): Boolean = try {
        startCaptureChecked()
    } catch (e: Throwable) {
        // He must never lose the app to a button press. The failure says so in one line, and the
        // record goes to a file no page draws, so the line says where the reason is instead of
        // pointing at a row above it that does not exist.
        Crash.note(this, e)
        Say.refuse(this, "مش قادر أبدأ الالتقاط — السبب اتسجل في ملف التشغيل، جرّب تاني")
        renderStatus()
        false
    }

    private fun startCaptureChecked(): Boolean {
        if (CaptureService.running) {
            stopService(Intent(this, CaptureService::class.java))
            Say.show(this, getString(R.string.msg_stopped_final))
            renderStatus()
            return false
        }
        if (consentPending) return false
        if (!startAllowed()) {
            // The gates refused, so the start never happened and nothing may stay armed: the row and
            // the badge flags used to survive a refused press, and the next press then turned into a
            // start aimed at the row he had already given up on.
            pendingRow = null
            pendingBadgeStart = false
            pendingAutopilot = false
            return false
        }
        // After the gates, not before them: the button's own order is gates first - `Gates.startButton` puts
        // rowsUnreadable after the service, the overlay, the notifications and safe mode - and safe mode is cleared
        // by a check this very press runs. Refusing here first left a phone in safe mode with a failing row read
        // unable to reach the check the button named: the button said «الدوسة بتعمل فحص الأمان» and the press answered
        // «مقدرتش أقرا الأحداث» without ever running it, so safe mode stayed stuck and nothing started. The same
        // mismatch on the overlay and the notifications, where the button said the press opens something and the press
        // opened nothing.
        //
        // Still ahead of the verdict dispatch, so teaching never opens over a list that was not read: the refusal has
        // to stand between the gates and the teaching branch.
        if (rowsFailed) {
            Say.refuse(this, "مقدرتش أقرا الأحداث — اقفل الصفحة وافتحها تاني")
            return false
        }
        // The gates can change the state the verdict was read from, and safe mode is the one gate a
        // press clears by itself. So the verdict is read again once they have had their say: a phone
        // in safe mode with nothing taught answered «الوضع الآمن شغال — الدوسة بتعمل فحص الأمان» by
        // clearing safe mode and starting a capture session with no row to play - the dead session the
        // rows gate exists to stop, reached by the one press that gate cannot refuse.
        val afterGates = startVerdict()
        // Any verdict that is still not START goes back to the same dispatcher. The gates change what
        // the press means - safe mode is cleared by a check that passes, battery by asking - and only
        // TEACH used to be handled here. AUTOPILOT fell through to the start below: a phone with safe
        // mode on and the switch off cleared safe mode, answered AUTOPILOT on the second read, and
        // started a capture session that filmed and never pressed - the one state the autopilot gate
        // exists to prevent - while pendingAutopilot only ever reads the key. BATTERY fell through the
        // same way and started a run instead of opening the screen its own sentence names.
        //
        // No loop: the AUTOPILOT branch calls back with the gates already passed, so the verdict it
        // reads is START, and every other branch either opens a screen or refuses.
        if (afterGates.opens != Gates.Opens.START) {
            pendingRow = null
            pendingBadgeStart = false
            pendingAutopilot = false
            renderStatus()
            startPress(afterGates)
            return false
        }
        pendingBadgeStart = true
        // The banner is the run: it starts the session AND arms the autopilot, exactly as the
        // أوتوبايليت cell does. Starting a session with the autopilot off left his most prominent
        // control doing half its job - the card went live and nothing played, silently.
        pendingAutopilot = true
        requestProjection()
        return true
    }

    /**
     * What every start has to pass first, whichever control asked for it. The gates themselves live
     * in StartGates so the events page, which is its own window with its own host, asks the same
     * ones: it used to ask none, and a run could begin with no hands.
     */
    override fun startAllowed(): Boolean = startGates(::renderStatus)

    /**
     * The control that ends a running teach, and where it is: the bubble when it is on the screen, the
     * notification when it is not.
     *
     * Both refusals below used to say «من الفقاعة» to a phone whose bubble was switched off - the state
     * a fresh install is in - so he was sent to a control that was not there.
     */
    private val stopPhrase: String
        get() = TeachWords.stopPhrase(
            BubbleControl.onScreen(this),
            getString(R.string.bubble_stop),
            getString(R.string.notice_stop_action)
        )

    private fun unlockSent(): Boolean =
        getSharedPreferences("fishbot", MODE_PRIVATE).getBoolean(KEY_UNLOCK_SENT, false)

    private fun clearUnlockSent() {
        getSharedPreferences("fishbot", MODE_PRIVATE).edit().putBoolean(KEY_UNLOCK_SENT, false).apply()
    }

    private fun requestProjection() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        consentPending = true
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQUEST_PROJECTION)
    }

    companion object {
        const val EVENT_DETAIL_TAG = "event_detail"

        /** «ما يراه البوت», standing on the door like the events list and the gallery. */
        const val TREE_TAG = "tree_page"

        /** Render-harness only: opens the events list with its first row expanded. */
        @JvmField
        var forceList = -1

        /**
         * Auto-record asked for a session: the same start the 303 card does, consent and all.
         *
         * Deliberately not MainActivity's "start_capture": SettingsPage reads that key from its
         * host's intent and would ask for a second consent behind this one.
         */
        const val EXTRA_START_CAPTURE = "home_start_capture"

        private const val REQUEST_PROJECTION = 51

        /** The white wash every page over home wears: «خلفيه شفافه» over a black home. */
        @JvmField
        var pageWash: Float = 0.06f

        /** Render harness only: the shell's field colour. Null in the app, which is always black. */
        @JvmField
        var forceShellColor: Int? = null

        /** POST_NOTIFICATIONS, asked once on Android 13+. */
        internal const val REQUEST_NOTIFICATIONS = 52

        /** The backup file he picks to restore from. */
        private const val REQUEST_BACKUP_LOAD = 53

        /** The file the system's save dialog makes for a backup. */
        private const val REQUEST_BACKUP_SAVE = 54

        /** Set when he was sent to the app page for «السماح بالإعدادات المقيدة». */
        internal const val KEY_UNLOCK_SENT = "a11y_unlock_sent"

        /**
         * The POST_NOTIFICATIONS ask has been spent. One key, because two readers decide from it:
         * the launch ask here, and the start gate, which has to know whether a dialog is still
         * available before it decides between the dialog and the app's notification page.
         */
        internal const val KEY_NOTIF_ASKED = "notif_asked"

        /** Set when he was sent to the overlay page and came back without the permission. */
        internal const val KEY_OVERLAY_SENT = "overlay_unlock_sent"
    }

    /**
     * A start from outside this screen: auto-record asking for a session.
     *
     * The bubble's «افتح التطبيق» used to arrive here too, with EXTRA_OPEN_SETTINGS, and this is
     * where it was turned into the events list at LEVEL_TREE - so a row that says "open the app"
     * opened the bot's tree instead of the home page it names. The extra is gone with that handler:
     * launching this screen is opening the app.
     */
    private fun handleStartIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_START_CAPTURE, false)) {
            intent.removeExtra(EXTRA_START_CAPTURE)
            // The badge's own start: accessibility, safe mode, then the consent the system asks
            // for. AutoRecord takes over on the answer, exactly as it does for a tap on the badge.
            //
            // Only if nothing is running: this lands a frame after the request, and a session that
            // came up in between - his own tap on the badge, an earlier start - must not be
            // stopped by a request that only ever meant "start one". onBadgeTap's first branch is
            // the stop branch.
            window.decorView.post {
                if (CaptureService.running) return@post
                // The badge's own answer is whether it got as far as asking the system for capture, which
                // is the only point a session can start from. A gate that refused on the way never put
                // anything to the system, so the request that bounced here has no dialog coming and must
                // not stay armed: the page would answer «وافق على إذن الالتقاط» about a dialog that does
                // not exist, and the next consent he answered would be read as this teach's.
                if (!onBadgeTap()) com.fishbot.record.AutoRecord.onConsentNeverAsked()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Tapping the launcher icon while the app is still running brings this task forward on whatever
        // page he left open - Android's own behaviour, and no code of ours restores anything on that path.
        // From his side the app «مش بتفتح علي الرئيسية». A launcher intent lands on home; nothing else
        // does, so rotating the screen and coming back from the game both keep his place.
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            landOnHome()
        }
        handleStartIntent(intent)
        refresh()
    }

    /**
     * The same two steps back takes, without the exit: close the page standing over home, else close the
     * deck page. Back's own version ends by asking for a second press to leave, which is not what a
     * launcher tap means.
     */
    private fun landOnHome() {
        if (closeTopOverHome()) return
        deck?.let { if (it.currentPage > 0 || it.progress > 0f) it.close() }
    }

/**
 * The page's own colour over the top of the screen, fading out below the card.
 *
 * Not a glow and not a shadow: the same colour the page already is, so whatever is behind the card
 * at the top - a row scrolled up, the letters of the autopilot row - stops being visible without
 * anything being painted on top of it.
 */
class TopScrim(context: android.content.Context) : View(context) {
    /** Where the band starts, in pixels from this view's top. */
    var topPx: Float = 0f
    /** Where the band ends - the card's own top edge, so the strip sits flush on it. */
    var bottomPx: Float = 0f

    private val paint = android.graphics.Paint()
    /** The mask that thins the frost with the fog: the blur has to end where the fog ends. */
    private val maskPaint = android.graphics.Paint()

    init {
        // A plain View is WILL_NOT_DRAW, so onDraw is never called and the band never appears -
        // which is why the layer he asked for was missing from the render while every number in it
        // was right.
        setWillNotDraw(false)
    }

    /** The page the band photographs: the scroll the glass uses, so there is one capture. */
    var host: View? = null

    /** True when the last draw actually had a capture to frost with. For the render harness. */
    @JvmField
    var lastFrosted: Boolean = false

    private val floorPaint = android.graphics.Paint()
    private val frost = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    private var frostShader: android.graphics.BitmapShader? = null
    /** The capture the frost is drawn from, so the band can redraw when a new one lands. */
    var frostFor: android.graphics.Bitmap? = null
        private set
    private val frostMatrix = android.graphics.Matrix()

    override fun onDraw(canvas: android.graphics.Canvas) {
        // If nothing has set the band's end yet, it still covers the strip above the card rather
        // than drawing nothing: an unset band that silently draws no pixels is how this layer went
        // missing four times while every number in it was right.
        val start = topPx.coerceIn(0f, height.toFloat())
        val end = bottomPx.coerceIn(0f, height.toFloat())
        if (end - start <= 1f || width <= 0) return

        // ONE ramp, and it is opaque, so nothing under it can lift it back up.
        //
        // Every version before this drew several layers here - the field, the frost, then black -
        // and each layer's own shape showed through the others: measured, the top read 13, 11, then
        // back up to 13 and off a cliff, which is a bowl, not a ramp. He named the rule exactly:
        // one monotonic ramp, 13 at the edge, only ever decreasing, no rise anywhere. A single
        // opaque gradient from the field's colour to black cannot do anything else, and it is the
        // same construction as the bottom band, which he says reads right.
        paint.shader = android.graphics.LinearGradient(
            0f, start, 0f, end,
            intArrayOf(EDGE, 0xFF000000.toInt()), null,
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, start, width.toFloat(), end, paint)
        paint.shader = null

        // The capture is still resolved so the band knows when a new one lands; it is not drawn.
        // The fog is a ramp now, and a blur under an opaque ramp can never show.
        lastFrosted = false
        val h = host
        if (h != null) {
            val bmp = PageGlass.hostFor(h)?.bitmap
            if (bmp != null && !bmp.isRecycled) frostFor = bmp
        }
    }

    companion object {

        /**
         * The fog's colour at the screen's edge: the page's own field, held back to 70%.
         *
         * It is the colour the strip above the card already measured at - 13,13,15 - so the edge
         * looks exactly as it did and only the shape of it changed: graduated now, flat before.
         */
        const val EDGE = 0xFF0E1014.toInt()

        /** How far the fog reaches in from the edge, both edges. 96dp, the same at top and bottom. */
        const val HEIGHT_DP = 96

    }
}

}
