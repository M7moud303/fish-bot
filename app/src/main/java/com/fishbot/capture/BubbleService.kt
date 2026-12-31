package com.fishbot.capture

import com.fishbot.ui.NavTrace
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*
import com.fishbot.R

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Floating control over whatever is on screen.
 *
 * Collapsed it is one small disc whose colour is the state (green capturing, amber paused,
 * grey off). Tapping it opens a compact glass panel with every action: resume, pause, record,
 * take one frame now, open the app, and the one action that really frees the projection.
 * Pausing keeps the projection and the virtual display alive, so resuming never needs the app
 * or a new consent dialog.
 */
class BubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var bubble: BubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    /** How long the dim behind the open panel may live, even if nothing is tapped. */
    private val SCRIM_MAX_MS = 20_000L

    private var panel: android.widget.FrameLayout? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var scrim: View? = null // kept only so older panels can still be torn down

    /**
     * The geometry the panel window was actually given, written to the log wherever it changes.
     *
     * It used to be set and read by nobody - no SafetyLog, no log(), no page - so the AT_MOST fault that sized the
     * panel to the screen and a correct measure were the same thing to him, and the one number that settles this seam
     * never left the process. It follows the window now: both the open and every relayout that moves it write it.
     */
    @JvmField
    var lastPanelGeometry: String = ""

    private var rowResume: View? = null
    private var rowPause: View? = null
    private var rowRecord: View? = null
    private var rowRemove: android.widget.LinearLayout? = null
    private var rowRecordState: TextView? = null
    /** The record row's own label, so the gold accent can move onto it while it is the next press. */
    private var rowRecordLabel: TextView? = null
    private var rowSnapshot: View? = null
    private var panelState: TextView? = null
    private var panelRates: TextView? = null
    private var panelBody: LinearLayout? = null
    private var panelChevron: ImageView? = null

    /** True when the rows are folded away and only the state bar is showing. */
    private var bodyCollapsed = false

    private var expanded = false

    /** Whether the bubble has already been moved out of a press's way this run: see [moveOffPress]. */
    private var movedOffPress = false

    /**
     * The visibility decision, with a settle period.
     *
     * applyVisibility runs on a 400ms tick and its inputs can flap - a foreground package that
     * alternates, a capture session that is being restarted - so a single reading used to add and
     * remove the window 400ms apart, which is unusable whatever is causing it. The window now follows
     * a wanted state only once it has held for a second; a value that changes and changes back inside
     * that second moves nothing.
     */
    private val visibility = VisibilitySettle()

    /** True while an activity of this app is in front; the bubble belongs to the game, not to it. */
    @Volatile
    private var appForeground = false

    private val handler = Handler(Looper.getMainLooper())
    private val touchSlop: Int by lazy { ViewConfiguration.get(this).scaledTouchSlop }

    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false

    private val ticker = object : Runnable {
        override fun run() {
            applyState()
            // Capture may have started or stopped since the last tick; that decides visibility.
            applyVisibility()
            handler.postDelayed(this, 400)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // A bubble over the screen is the last thing a phone in safe mode needs.
        if (SafetyGuard.safeMode(this)) {
            stopSelf()
            return
        }
        running = true
        instance = this
        pendingForeground?.let { wanted ->
            appForeground = wanted
            pendingForeground = null
        }
        val ok = runCatching { startForeground(NOTIFICATION_ID, buildNotification()) }.isSuccess
        if (!ok) {
            // A bubble that never appeared used to be a line in a file and nothing else: the switch
            // went back to off and he was left with a press that did nothing. The reason is said on
            // the screen that pressed, and kept for the page that shows the bubble's state.
            SafetyLog.write(this, "bubble: foreground refused")
            com.fishbot.capture.BubbleControl.noteRefusal("النظام رفض تشغيل الفقاعة — جرّب تاني")
            com.fishbot.ui.Say.refuse(
                this,
                "الفقاعة ما ظهرتش — النظام رفض تشغيلها. اقفل الإشعارات وافتحها، وبعدين جرّب تاني"
            )
            stopSelf()
            return
        }
        com.fishbot.capture.BubbleControl.clearRefusal()
        applyVisibility()
        handler.post(ticker)
        // Always start closed. A panel that remembers being open is a window that comes back on
        // every restart, and the one thing it must never do is sit over the screen taking touches.
        prefs().edit().putBoolean(KEY_EXPANDED, false).apply()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.bubble_channel), NotificationManager.IMPORTANCE_LOW)
        )
        // Its own text says tapping it opens the controls, and until now it had no content intent at
        // all, so a tap did nothing. It opens the app, which is where the controls are.
        val open = android.app.PendingIntent.getActivity(
            this,
            0,
            android.content.Intent(this, com.fishbot.ui.HomeActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.bubble_notification))
            .setSmallIcon(android.R.drawable.presence_online)
            .setContentIntent(open)
            .build()
    }

    /**
     * The bubble is the control over the game: it exists only while this app is away AND capture is
     * running. Inside the app, or with capture stopped, there is nothing for it to do.
     */
    private fun applyVisibility() {
        // Off means off: the service stops rather than lingering with nothing to show.
        // Through the switch's own reader: the value, and the marker that says he chose it.
        if (!BubbleControl.wantedStored(this)) {
            removeBubble()
            stopSelf()
            return
        }
        // The window is added through the accessibility service's own window manager, so it lives exactly
        // as long as that service. Switching the service off takes the window off the screen with nothing
        // said to this one - see dropIfHostGone.
        dropIfHostGone()
        val wanted = !appForeground && CaptureService.running
        if (!visibility.shouldAct(wanted, android.os.SystemClock.elapsedRealtime())) return
        if (!wanted) {
            if (bubble != null) SafetyLog.write(this, "bubble: hidden (run=" + CaptureService.running + ")")
            removeBubble()
            if (!CaptureService.running) stopSelf()
        } else if (bubble == null) {
            SafetyLog.write(this, "bubble: shown")
            addBubble()
        }
    }

    /**
     * The task going away is not the session going away.
     *
     * The capture is a service of its own and a run keeps playing in the game after the app's card is swiped
     * away, so taking the bubble down here took the control off the screen while the run it controls went on -
     * and nothing put it back for the rest of the session: the bubble's own visibility tick had stopped with
     * the service, and the notification was the only control left. It goes when there is no session left to
     * control; while there is one, the next window report or tick shows it again.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!CaptureService.running) {
            removeBubble()
            stopSelf()
        } else {
            // Our window went with the task, so this app is not the one in front any more.
            appForeground = false
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun removeBubble() {
        val view = bubble ?: return
        bubble = null
        bubbleParams = null
        // Where our windows are goes with the window, on this path and not only on the one that tears the
        // panel down. A bubble hidden because he opened the app leaves the service running, and the map the
        // tap path reads still held its rect: a press there was refused as «the bubble» with no bubble left
        // to move - moveOffPress answers false for a view that is not on the screen - so the step it belonged
        // to never pressed at all, and the refusal named a window that was not there.
        if (expanded) collapsePanel() else publishGeometry()
        try {
            windowManager?.removeView(view)
        } catch (e: Exception) {
            // The window may already be gone; nothing to do and nothing to crash on.
        }
    }

    /**
     * Forgets a bubble whose window the accessibility service took with it, so the next tick can add it again.
     *
     * The window is added through the accessibility service's own window manager, so it lives exactly as long as
     * that service: switching the service off - his own hand in the settings, or the service's own disableSelf
     * when it finds touch exploration or an input flag - takes the window off the screen. Nothing tells this
     * service, and the field kept the view it had added, so `bubble != null` answered "it is on the screen" for
     * a window that was gone, and nothing put it back: the bubble returned only by stopping the capture or by
     * flipping the switch twice. The listeners go with it, because the next add registers them again and one
     * left in place would be a second listener on the same object that nothing removes.
     */
    private fun dropIfHostGone() {
        val host = bubbleHost ?: return
        if (FishAccessibilityService.instance === host) return
        SafetyLog.write(this, "bubble: the accessibility service it was added to is gone")
        bubbleHost = null
        removeBubble()
        windowManager = null
        foregroundListener?.let { ForegroundApp.removeListener(it) }
        foregroundListener = null
    }

    // ---------------------------------------------------------------- bubble

    private fun addBubble() {
        // One window, whatever asks for it: a second add is a second view on the screen and only one
        // of them is ever removed.
        if (bubble != null) return
        // The bubble is deliberately dark, in both themes: it floats over whatever the game is
        // showing, and a light pill disappears on a light game. Its panels carry those colours
        // themselves (Surface.bubblePanel) rather than the process-wide theme flag - setting that
        // here turned every page behind the bubble night and left it there until the next window.
        // A trusted accessibility overlay has to come from the accessibility service's own window
        // manager. Without it there is no bubble at all rather than an untrusted one: an untrusted
        // window is what puts FLAG_WINDOW_IS_PARTIALLY_OBSCURED on every touch the game receives for
        // the whole of a run, and the bot cannot press without accessibility anyway.
        val wm = trustedWindowManager()
        if (wm == null) {
            // No accessibility service, so there is no trusted window manager to add it to - and an
            // untrusted window is worse than none, as below. This used to stop the service, and that is what
            // made one trip through the settings cost him the bubble for the rest of the session: the only
            // things that start it again are a new session and the switch. It waits instead, says so once,
            // and the tick after the service is back on puts the bubble up.
            if (!waitingForAccessibility) {
                waitingForAccessibility = true
                SafetyLog.write(this, "bubble: no accessibility service, so no trusted window")
                Say.show(this, "الفقاعة محتاجة خدمة Accessibility — شغّلها من الإعدادات")
            }
            return
        }
        waitingForAccessibility = false
        windowManager = wm
        val size = dp(56)
        val view = BubbleView(this).apply {
            contentDescription = getString(R.string.bubble_desc)
            setOnTouchListener { v, event -> onBubbleTouch(v, event) }
        }
        val p = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // One grid with the run pill: 14dp from the edge, and at mid-height on the side, clear
            // of the status bar and of anything an app draws across its top.
            val defaultX = resources.displayMetrics.widthPixels - size - dp(14)
            val defaultY = (resources.displayMetrics.heightPixels * 0.45f).toInt()
            // Where he left it, unless that place is in the top band: a position saved by an older
            // build (or before the screen size was known) is not a position he chose.
            val savedY = prefs().getInt(KEY_Y, -1)
            val topBand = (resources.displayMetrics.heightPixels * 0.12f).toInt()
            x = prefs().getInt(KEY_X, defaultX)
            y = if (savedY < topBand) defaultY else savedY
        }
        clamp(p)
        try {
            wm.addView(view, p)
        } catch (e: Exception) {
            // A refused add used to stop the service in silence. On a phone that refuses overlays
            // during a window transition this is a loop - add refused, service stopped, the system
            // restarts it, add refused - and it is exactly the shape of a bubble that appears and
            // disappears. It is written down now, with the exception, so the log settles it.
            SafetyLog.write(
                this,
                "bubble: add refused: ${e.javaClass.simpleName}: ${e.message}"
            )
            // And said, not only written. The notification was up and the switch was on, so the app looked
            // healthy while nothing was on the screen: the press that asked for it got no sentence, and the
            // cell and the diagnosis page had no reason to show - the same silence the foreground refusal in
            // onCreate was fixed for. The line stays for the page, and the press hears it once.
            BubbleControl.noteRefusal("النظام رفض رسم الفقاعة — جرّب تاني")
            Say.refuse(this, "الفقاعة ما ظهرتش — النظام رفض رسمها على الشاشة. جرّب تاني")
            stopSelf()
            return
        }
        bubble = view
        bubbleParams = p
        // And where it is, before anything can press into it. The map the tap path reads was published on a
        // drag, an expand, a collapse and a rotation - never on the add - so a bubble that had just come up
        // and had not been touched was not in it at all, and TapGate.overlayRefusal answered "clear" for a
        // press that lands on the disc. Android gives that press to the bubble: the disc reads it as a tap
        // and opens the panel, the dim behind the panel covers the game, and every later tap of the run is
        // eaten by the dim or lands on the panel's own rows. That is the one failure the whole map exists to
        // prevent, on the ordinary path - the bubble comes up when he switches to the game, and the event
        // presses a button that the bubble happens to sit over.
        publishGeometry()
        // Whose window this is: the one fact that says whether it is still on the screen.
        bubbleHost = FishAccessibilityService.instance
        applyState()
        watchScreen(true)
        if (foregroundListener == null) {
            val listener: (String) -> Unit = { pkg -> applyForeground(pkg) }
            foregroundListener = listener
            ForegroundApp.addListener(listener)
        }
        // A bubble created while our own app is in front - the ordinary case, because the session is
        // started from home - was added VISIBLE and waited for a window report that may not come until
        // he switches apps. «الزرار العايم بيظهر وانا ف التطبيق» is that frame, and every frame after
        // it. The rule is the same one applyForeground applies: visible means a run outside the app.
        applyForeground(ForegroundApp.current)
    }

    /**
     * The settle in front of the bubble's own visibility.
     *
     * Separate from the one applyVisibility uses: they answer different questions - "is he in our app" and
     * "should this window exist at all" - and one state machine cannot track two answers.
     */
    private val foregroundSettle = VisibilitySettle()

    private var foregroundListener: ((String) -> Unit)? = null

    /** The second look the visibility settle needs before it can act (see applyForeground). */
    private val foregroundRecheck = Runnable { applyForeground(ForegroundApp.current) }
    private var screenReceiver: android.content.BroadcastReceiver? = null

    /** The accessibility service whose window manager holds the bubble, or null when there is no bubble. */
    private var bubbleHost: FishAccessibilityService? = null

    /** True while the bubble waits for the accessibility service that is the only thing it can be added to. */
    private var waitingForAccessibility = false

    /**
     * Over the app's own pages the bubble goes away; anywhere else it is there. Anything that is
     * not this package counts as outside, so the launcher, the recents screen, the game and the
     * lock screen all bring it back - it can never be left hidden while he is outside the app.
     */
    private fun applyForeground(pkg: String) {
        val view = bubble ?: return
        // Visible means one thing: a session is live and he is not looking at us. A bubble over a phone
        // with nothing running is a control with nothing behind it, and over our own page it is a
        // window in the way of the page he opened.
        val outside = bubbleVisibleFor(pkg, packageName) ?: return
        val want = outside && sessionLive()
        val ours = !want
        if (ours && expanded) collapsePanel()
        // The answer has to hold before the window follows it. Every window state change is reported, ours
        // included - the bubble's own window, the marker layer, a system dialog - so one report saying
        // "ours" is not evidence that he opened the app. Following each report flashed the bubble on and
        // off while he sat on the game doing nothing, and the settle that guards the capture half of this
        // decision never guarded this half.
        if (!foregroundSettle.shouldAct(want, android.os.SystemClock.elapsedRealtime())) {
            // The settle answers "has this been the answer long enough", so it needs to be asked again
            // to give it. A window report arrives once per change and nothing reports a steady state,
            // so the first answer - "not yet, ask me in a second" - was the last one ever asked for:
            // the bubble sat on our own page until he happened to switch apps twice. Ask once more
            // after the settle window, which is the call that lets it act.
            handler.removeCallbacks(foregroundRecheck)
            handler.postDelayed(foregroundRecheck, SETTLE_MS + 100L)
            return
        }
        appForeground = ours
        view.visibility = if (want) View.VISIBLE else View.GONE
        // Coming back to our own window releases the screen, going to the game takes it.
        applyKeepScreenOn()
    }

    /**
     * The screen going off and on again is the one switch the accessibility service may not report,
     * so it is watched here: waking up re-reads the last package and never leaves the bubble hidden
     * by a stale value.
     */
    /**
     * Whether there is a session for the bubble to be the control of: a capture run, or a teach.
     *
     * The bubble is his stop control for both, so it is up for both - and only for them. His rule, in
     * his words: it is not floating over a phone where nothing is happening.
     */
    private fun sessionLive(): Boolean =
        CaptureService.running || com.fishbot.record.EventRecorder.active

    private fun watchScreen(on: Boolean) {
        if (screenReceiver != null) return
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
                if (intent?.action == android.content.Intent.ACTION_SCREEN_ON) {
                    applyForeground(ForegroundApp.current)
                } else if (intent?.action == android.content.Intent.ACTION_USER_PRESENT) {
                    applyForeground(ForegroundApp.current)
                }
            }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_SCREEN_ON)
            addAction(android.content.Intent.ACTION_USER_PRESENT)
        }
        // Android 14 refuses an unexported-flag registration for a runtime receiver, and inside a
        // runCatching that refusal was silent: the bubble just stopped reacting to the screen.
        val ok = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, filter)
            }
        }.isSuccess
        if (!ok) com.fishbot.safety.SafetyLog.write(this, "bubble: screen receiver did not register")
        screenReceiver = receiver
    }

    /** Drag follows the finger exactly; a tap that never left the slop opens the panel. */
    private var downAt = 0L

    private fun onBubbleTouch(view: View, event: MotionEvent): Boolean {
        val p = bubbleParams ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startX = p.x
                startY = p.y
                dragging = false
                downAt = event.eventTime
                view.alpha = 0.82f
                (view as? BubbleView)?.lightAt(event.x, event.y)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = (event.rawX - downRawX).toInt()
                val dy = (event.rawY - downRawY).toInt()
                if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                    dragging = true
                    if (expanded) collapsePanel()
                }
                (view as? BubbleView)?.lightAt(event.x, event.y)
                if (dragging) {
                    p.x = startX + dx
                    p.y = startY + dy
                    clamp(p)
                    windowManager?.updateViewLayout(view, p)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                view.alpha = 1f
                (view as? BubbleView)?.lightRest()
                if (dragging) {
                    dragging = false
                    snapToEdge(view, p)
                    savePosition(p)
                } else if (BubbleGestures.isStopHold(downAt, event.eventTime, dragging)) {
                    // Held down: the bubble is a stop button for a live run, whatever else is stuck.
                    CaptureService.abortFromUserTouch("ضغطة طويلة على الفقاعة")
                } else {
                    togglePanel()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                view.alpha = 1f
                dragging = false
                (view as? BubbleView)?.lightRest()
                return true
            }
        }
        return false
    }

    // ---------------------------------------------------------------- panel

    /**
     * The dim behind the open panel. It exists only while the panel is open, it takes exactly one
     * kind of touch, the one that closes the panel, and it removes itself even if nothing is
     * tapped. It is never restored from a saved state, so it cannot outlive the panel the way the
     * old scrim did.
     */
    private fun showScrim(wm: WindowManager) {
        if (scrim != null) return
        val v = View(this).apply {
            // A light dim, not a blackout: the game behind the glass must still be there.
            setBackgroundColor(0x40000000)
            isClickable = true
            contentDescription = getString(R.string.bubble_collapse)
            setOnClickListener { collapsePanel() }
        }
        try {
            wm.addView(v, OverlayWindows.scrim())
            scrim = v
        } catch (e: Exception) {
            return
        }
        raiseOverDim(wm, panel, panelParams)
        handler.postDelayed(scrimTimeout, SCRIM_MAX_MS)
    }

    private val scrimTimeout = Runnable { collapsePanel() }


    private fun togglePanel() {
        if (expanded) collapsePanel() else expandPanel()
    }

    /**
     * Where the panel sits for a given bubble: on the side with room, and inside the screen.
     *
     * Its own function because two callers need the same rule now: opening the panel, and a screen
     * that changed size under a panel that is already open. Two copies of the rule would drift, and
     * the one that drifted would be the rotation, which is the rare path nobody watches.
     */
    private fun panelSpot(bp: WindowManager.LayoutParams, panelW: Int, panelH: Int): Point {
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val gap = dp(6)
        // Open on the side of the bubble that has room; the screen edge wins over the bubble.
        var px = if (screenW - (bp.x + bp.width) >= panelW + gap) bp.x + bp.width + gap
        else bp.x - panelW - gap
        px = max(dp(4), min(px, screenW - panelW - dp(4)))
        var py = bp.y + bp.height / 2 - panelH / 2
        py = max(dp(8), min(py, screenH - panelH - dp(8)))
        return Point(px, py)
    }

    /**
     * A rotation is a new screen under windows that have not moved.
     *
     * The bubble is added at an absolute x/y in the display's coordinates, and a rotation changes
     * those coordinates without moving the window: the default spot is 45% of the screen's height,
     * which is 1080 on a 1080x2400 phone - the full height of that same phone in landscape - so the
     * bubble that was at mid-height on the side ends up below the bottom edge the moment the game
     * turns the screen, and the only control he has over a live run is off the screen. Nothing here
     * re-ran the rule that keeps it inside the safe area, because the only paths that call it are his
     * own finger on the bubble, and a rotation is not a touch.
     *
     * The panel goes with it. Its position is derived from the bubble's, so a panel that was open
     * across the rotation is left hanging over the old spot, and the tap path's record of where our
     * own windows are ([AppOverlay]) is republished for the same reason: a press judged against a
     * window that has moved is a press that opens his panel in the middle of a run.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = bubble ?: return
        val bp = bubbleParams ?: return
        clamp(bp)
        runCatching { windowManager?.updateViewLayout(view, bp) }
        val pv = panel
        val pp = panelParams
        if (expanded && pv != null && pp != null) {
            val spot = panelSpot(bp, pp.width, pp.height)
            pp.x = spot.x
            pp.y = spot.y
            runCatching { windowManager?.updateViewLayout(pv, pp) }
        }
        publishGeometry()
    }

    private fun expandPanel() {
        if (expanded) return
        val wm = windowManager ?: return
        val bp = bubbleParams ?: return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val panelW = dp(212)

        val p = buildPanel()
        // UNSPECIFIED, not AT_MOST: the panel's own background view is MATCH_PARENT, and an AT_MOST
        // pass let it fill the screen, so the window was a full-height glass column with the rows at
        // the top. With no ceiling the panel measures to the rows it actually shows.
        p.measure(
            View.MeasureSpec.makeMeasureSpec(panelW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val panelH = p.measuredHeight
        val spot = panelSpot(bp, panelW, panelH)
        val px = spot.x
        val py = spot.y

        val pp = OverlayWindows.panel(panelW, panelH.coerceAtLeast(dp(80)), px, py)

        try {
            wm.addView(p, pp)
        } catch (e: Exception) {
            // A panel that could not be added takes its dim with it: the old return left a scrim
            // over the game with nothing behind it.
            collapsePanel()
            return
        }
        // The numbers the window really gets, so they can be read back instead of guessed.
        lastPanelGeometry = "panel=${panelW}x$panelH at ($px,$py) " +
            "bubble=${bp.width}x${bp.height} at (${bp.x},${bp.y}) screen=${screenW}x$screenH"
        com.fishbot.safety.SafetyLog.write(this, "panel: $lastPanelGeometry")
        panel = p
        panelParams = pp
        expanded = true
        // The dim goes on only after the panel is really there. It used to go on first, so a panel
        // that failed to add left a dim over the game with nothing behind it.
        showScrim(wm)
        publishGeometry()
        // It comes out of the bubble: a short grow from the bubble's side, not a window that
        // appears beside it.
        val fromRight = px < bp.x
        p.pivotX = if (fromRight) panelW.toFloat() else 0f
        p.pivotY = (bp.y + bp.height / 2f - py).coerceIn(0f, panelH.toFloat())
        p.scaleX = 0.86f
        p.scaleY = 0.86f
        p.alpha = 0f
        p.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220L).start()
        prefs().edit().putBoolean(KEY_EXPANDED, true).apply()
        refreshPanel()
    }

    private fun collapsePanel() {
        val wm = windowManager
        handler.removeCallbacks(scrimTimeout)
        panel?.let { v -> runCatching { wm?.removeView(v) } }
        scrim?.let { v -> runCatching { wm?.removeView(v) } }
        panel = null
        scrim = null
        panelParams = null
        expanded = false
        // He has taken the bubble over, so the next press that finds it in the way may move it again.
        movedOffPress = false
        publishGeometry()
        rowResume = null
        rowPause = null
        rowRecord = null
        rowRecordState = null
        rowRecordLabel = null
        rowSnapshot = null
        panelState = null
        panelRates = null
        panelBody = null
        panelChevron = null
        bodyCollapsed = false
        prefs().edit().putBoolean(KEY_EXPANDED, false).apply()
    }

    private fun buildPanel(): android.widget.FrameLayout {
        // Glass, not a slab: the panel is a see-through sheet with the app's own field colour and its
        // soft bubbles inside it, so what is behind it - the game - is still there, softened. The
        // rows sit on the same translucent material as every row in the app.
        val root = android.widget.FrameLayout(this).apply {
            background = com.fishbot.ui.Surface.bubblePanel(this@BubbleService, 16f)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: android.graphics.Outline) {
                    // The same radius the body draws, so the outline clips the sheet to its own curve.
                    outline.setRoundRect(0, 0, v.width, v.height, dp(16).toFloat())
                }
            }
        }
        root.addView(
            com.fishbot.ui.SoftBubblesView(this),
            android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        root.addView(column, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val rootColumn = column

        // Compact status header: the state, then the two live readouts on one line. Tapping the
        // header folds the rows away, so the panel can sit over the game as a small bar.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(9))
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.bubble_collapse)
            setOnClickListener { toggleBody() }
        }
        val headTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        panelState = TextView(this).apply {
            setTextColor(SECONDARY)
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.HEADLINE)
            text = getString(R.string.state_stopped)
            gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        panelChevron = ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_up)
            setColorFilter(SECONDARY)
            layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).also { it.marginStart = dp(8) }
        }
        headTop.addView(panelState)
        headTop.addView(panelChevron)
        panelRates = TextView(this).apply {
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
            setTextColor(SECONDARY)
            gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = dp(3) }
        }
        header.addView(headTop)
        header.addView(panelRates)
        rootColumn.addView(header)

        // Everything under the header folds away together, so the bar that is left is the state.
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panelBody = body
        body.addView(hairline())
        rootColumn.addView(body)

        // Two blocks, not seven equal rows: what changes the state, then what records, then the ending.
        rowResume = actionRow(body, R.drawable.ic_line_play, getString(R.string.bubble_resume), LABEL) {
            CaptureService.resume()
            refreshPanel()
        }
        rowPause = actionRow(body, R.drawable.ic_line_pause, getString(R.string.bubble_pause), LABEL) {
            CaptureService.pause()
            refreshPanel()
        }
        body.addView(hairline())
        rowRecord = actionRow(body, R.drawable.ic_line_record, getString(R.string.bubble_record), LABEL) {
            if (!CaptureService.running) {
                toast(getString(R.string.msg_start_first))
            } else {
                if (CaptureService.paused) CaptureService.resume()
                CaptureService.toggleRecording(this@BubbleService)
                refreshPanel()
            }
        }.also { row ->
            rowRecordState = TextView(this).apply {
                com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
                setTextColor(SECONDARY)
                gravity = Gravity.START
            }
            rowRecordLabel = row.getChildAt(1) as? TextView
            row.addView(
                rowRecordState,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).also { it.marginStart = dp(6) }
            )
        }
        rowSnapshot = actionRow(body, R.drawable.ic_line_camera, getString(R.string.bubble_snapshot), LABEL) {
            if (CaptureService.snapshot()) toast(getString(R.string.bubble_snapshot_queued))
            else toast(getString(R.string.msg_start_first))
        }
        actionRow(body, R.drawable.ic_line_app, getString(R.string.bubble_open_app), LABEL) {
            collapsePanel()
            openApp()
        }
        // The one tinted row: the action that ends capture for good.
        actionRow(
            body, R.drawable.ic_line_power, getString(R.string.bubble_stop), RED
        ) {
            collapsePanel()
            stopService(Intent(this, CaptureService::class.java))
            applyState()
        }

        body.addView(hairline())
        rowRemove = actionRow(body, R.drawable.ic_line_remove, getString(R.string.bubble_remove), SECONDARY) {
            removeBubbleForGood()
        }
        return root
    }

    /** The hairline between blocks: one light segment, never a full edge. */
    private fun hairline(): View = View(this).apply {
        setBackgroundColor(0x1FFFFFFF)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, (resources.displayMetrics.density * 0.5f).toInt().coerceAtLeast(1)
        ).also { it.setMargins(dp(12), dp(4), dp(12), dp(4)) }
    }

    /**
     * Takes the overlay off the screen for good: the window is removed, not hidden, and the switch
     * on the app's main screen is the way to bring it back. Capture itself keeps running.
     */
    private fun removeBubbleForGood() {
        // The switch goes off here without going through BubbleControl.set, so the refusal it keeps has
        // to be cleared here too: a line about a bubble that failed to start must not sit under a switch
        // that is off.
        BubbleControl.clearRefusal()
        prefs().edit()
            .putBoolean(KEY_BUBBLE_ON, false)
            .putBoolean(KEY_BUBBLE_CHOSEN, true)
            .putBoolean(KEY_EXPANDED, false)
            .commit()
        collapsePanel()
        val wm = windowManager
        bubble?.let { view -> runCatching { wm?.removeView(view) } }
        bubble = null
        bubbleParams = null
        toast(getString(R.string.bubble_removed))
        stopSelf()
    }

    /**
     * Folds the rows away and leaves the state bar on screen, so the panel can stay open over the
     * game without covering it. The dim goes with the rows: a bar is not a modal.
     */
    private fun toggleBody() {
        bodyCollapsed = !bodyCollapsed
        panelBody?.visibility = if (bodyCollapsed) View.GONE else View.VISIBLE
        panelChevron?.rotation = if (bodyCollapsed) 180f else 0f
        val wm = windowManager
        if (bodyCollapsed) {
            handler.removeCallbacks(scrimTimeout)
            scrim?.let { v -> runCatching { wm?.removeView(v) } }
            scrim = null
        } else if (wm != null) {
            showScrim(wm)
        }
        relayoutPanel()
        // Both halves of what this fold changed go out together: the dim is gone and the panel is now the bar's
        // height, and the map the tap path reads had neither. The publish at expand wrote scrim = true, so the
        // guard's first line answered "panel" for the rest of the panel's life - every press refused with «لوحة
        // التحكم في نص الدوسة» - and the panel rect was still the full-height one, so a press where the rows used
        // to be was refused too. The fold exists so the panel can stay open over the game without covering it,
        // and it was the one control that guaranteed nothing got through.
        publishGeometry()
    }

    /**
     * Re-measures the panel after its rows change, and keeps it inside the screen.
     *
     * The panel's length belongs to the rows it is showing, and those change with the session: the pause row is not
     * drawn for the length of a run, and «شيل البالونة» is not drawn while a recording is live. Measured once at
     * expandPanel and never again, the window kept the length it opened at - a gap where the pause row had been
     * during a run, and, when the run ended and the row came back, a column that grew a row inside a window that did
     * not, so the last row was clipped off the bottom and a control on his own panel could not be pressed.
     *
     * Nothing happens when the length has not moved: the panel is redrawn on a tick while a session runs, and a
     * window call every tick for a picture that is the same is a layout for nothing.
     *
     * Measured with UNSPECIFIED, the spec expandPanel opens with, and that is load-bearing: the panel's background
     * child is MATCH_PARENT, so an AT_MOST pass lets it fill the screen - the window then becomes a full-height glass
     * column with the rows at the top, the clamp moves it to the top edge, and the rect published for the tap path
     * covers the screen, so every press is refused while the panel is open. The length is a fact about this view, and
     * two modes of measuring it here are two answers.
     */
    private fun relayoutPanel() {
        val wm = windowManager ?: return
        val v = panel ?: return
        val pp = panelParams ?: return
        val screenH = resources.displayMetrics.heightPixels
        val width = dp(212)
        v.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val height = v.measuredHeight.coerceAtLeast(dp(80))
        if (pp.width == width && pp.height == height) return
        pp.width = width
        pp.height = height
        pp.y = max(dp(8), min(pp.y, screenH - height - dp(8)))
        runCatching { wm.updateViewLayout(v, pp) }
        // The window really moved, so the line follows it: this is the number that says whether the panel is the rows
        // or the screen, and it is worth nothing if it only records the open. Not per tick - the early return above
        // means this runs only when the length changed.
        lastPanelGeometry = "panel=${width}x$height at (${pp.x},${pp.y}) relayout screen=${screenH}"
        com.fishbot.safety.SafetyLog.write(this, "panel: $lastPanelGeometry")
        // The press path reads where our windows are to keep the bot's press off them: a rect that moved without
        // being published is a press refused over the panel's old shape, or one let through its new one.
        publishGeometry()
    }

    private fun actionRow(
        root: LinearLayout,
        icon: Int,
        label: CharSequence,
        tint: Int,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
            ).also { it.setMargins(0, dp(2), 0, dp(2)) }
            // The row material the pages use, at a radius that belongs to a 44dp row. It used to be
            // the panel drawable at 10dp with a per-row fill - a flat tile, which is the look he
            // called the old one.
            background = com.fishbot.ui.Surface.bubbleRow(this@BubbleService)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val iv = ImageView(this).apply {
            setImageResource(icon)
            setColorFilter(tint)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).also { it.marginEnd = dp(9) }
        }
        val tv = TextView(this).apply {
            text = label
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.BODY)
            setTextColor(tint)
            gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        row.addView(iv)
        row.addView(tv)
        root.addView(row)
        return row
    }

    /** Keeps every row's enabled state and the header status in step with the service. */
    private fun refreshPanel() {
        val runningNow = CaptureService.running
        val paused = CaptureService.paused
        // One control for the state the panel is in, not two opposing ones side by side: the header
        // already says which state it is («متوقف» / «بيصور»), so offering «استئناف» and «إيقاف مؤقت»
        // together made the panel disagree with itself. The one that does not apply is not drawn.
        // And never while a runner is alive: pause() refuses that state, because pausing the frames stops
        // the run dead. The panel's own rule is that the control which does not apply is not drawn, and this
        // is the one state it forgot - «إيقاف مؤقت» was drawn through every run, and its press answered
        // «فيه رن شغال — اقفله الأول» about a row he had just pressed on the panel.
        val canPause = runningNow && !paused && !CaptureService.runLive
        rowResume?.visibility = if (runningNow && paused) View.VISIBLE else View.GONE
        rowPause?.visibility = if (canPause) View.VISIBLE else View.GONE
        rowResume?.isEnabled = runningNow && paused
        rowPause?.isEnabled = canPause
        rowRecord?.apply {
            isEnabled = runningNow
            alpha = if (runningNow) 1f else 0.35f
        }
        rowSnapshot?.apply {
            isEnabled = runningNow
            alpha = if (runningNow) 1f else 0.35f
        }
        // While a recording is live the bubble is the indicator he asked for, and the one thing that
        // could take it off the screen is not offered: a recording with nothing on screen saying so is
        // the state he complained about in the first place.
        rowRemove?.visibility = if (CaptureService.recording) View.GONE else View.VISIBLE
        rowRecordState?.text = when {
            !runningNow -> getString(R.string.bubble_off)
            CaptureService.recording -> getString(R.string.bubble_on)
            else -> getString(R.string.bubble_off)
        }
        rowRecordState?.setTextColor(
            if (runningNow && CaptureService.recording) com.fishbot.ui.Surface.stateColor(
                this, com.fishbot.ui.Surface.State.RECORDING
            ) else SECONDARY
        )
        val captureRate = String.format(Locale.US, "%.1f", CaptureService.measuredCaptureRate())
        val saveRate = String.format(Locale.US, "%.1f", CaptureService.measuredSaveRate())
        panelRates?.text = getString(R.string.bubble_capture_rate, captureRate) +
            "  ·  " + getString(R.string.bubble_saved_rate, saveRate)
        // While a run is live the header says where it is, not that it exists: «خطوة 7 من 20» is
        // the one thing he cannot get from the bubble otherwise, and the state word («بيصور») said
        // nothing about how far through a long run he was. The panel is 212dp, so it carries the
        // step alone; the tail of a miss stays on the app's own page, which has the room.
        val flow = com.fishbot.capture.CaptureService.flowStatus
        val label = com.fishbot.capture.CaptureService.recordingLabel
        panelState?.text = when {
            !runningNow -> getString(R.string.state_stopped)
            paused -> getString(R.string.state_paused)
            flow.isNotBlank() -> com.fishbot.ui.RunLine.stepOnly(flow)
            // What is being recorded, not only that something is: the panel is 212dp and the name is the
            // one fact he needs while the app is behind the game.
            CaptureService.recording && label.isNotBlank() -> label
            else -> getString(R.string.state_running)
        }
        panelState?.setTextColor(
            com.fishbot.ui.Surface.stateColor(
                this,
                when {
                    !runningNow -> com.fishbot.ui.Surface.State.REST
                    paused -> com.fishbot.ui.Surface.State.PAUSED
                    CaptureService.recording -> com.fishbot.ui.Surface.State.RECORDING
                    else -> com.fishbot.ui.Surface.State.RUNNING
                }
            )
        )
        // The gold accent, on the one row that is the thing to press: recording, when capture is up
        // and it is not recording yet. The disc and the 303 rectangle already speak in these colours,
        // so the panel's primary action does too rather than being another white label.
        rowRecordLabel?.setTextColor(
            if (runningNow && !CaptureService.recording) GOLD else LABEL
        )
        // And the window's length follows the rows that are actually drawn: the pause row and «شيل البالونة» come
        // and go with the session, and a window measured once kept the length it opened at - a gap during a run,
        // and the last row clipped off the bottom once the run ended.
        relayoutPanel()
    }

    private fun applyState() {
        // The session is what the bubble's visibility follows, and this is the one place that hears a
        // session start or stop: without this the rule only reached the bubble on the next window
        // report, which for a run started from our own page is the next time he switches apps.
        if (bubble != null) applyForeground(ForegroundApp.current)
        bubble?.state = when {
            !CaptureService.running -> BubbleView.IDLE
            CaptureService.paused -> BubbleView.PAUSED
            CaptureService.recording -> BubbleView.RECORDING
            else -> BubbleView.CAPTURING
        }
        applyKeepScreenOn()
        if (expanded) refreshPanel()
    }

    /**
     * Holds the screen on while a run is live and the app is not in front.
     *
     * On Android 15 the screen going to sleep ends the projection, and a projection that stops takes
     * the run with it: he starts a run, puts the phone down, and the bot stops pressing when the
     * screen dims. The flag lives on the bubble's own window - a window the app owns and keeps while
     * the game is in front - so it is held exactly while there is a run and no app window of ours on
     * screen. With the bubble off there is no window to hold it, and nothing is claimed.
     */
    private fun applyKeepScreenOn() {
        val manager = windowManager ?: return
        val view = bubble ?: return
        val params = bubbleParams ?: return
        // Nothing to update before the window is really there: applyState runs during the bubble's
        // own creation, and an updateViewLayout on a view that is not attached is a crash on a path
        // that exists to keep the screen on, not to end the app.
        if (!view.isAttachedToWindow) return
        val ours = ForegroundApp.current == packageName || ForegroundApp.current.startsWith("$packageName.")
        // The work: a run is live, or a teach is recording. Not the capture session, which is running whenever the
        // game is open and is not work by itself.
        //
        // TapGate.runActive is the autopilot's own flag, set by both paths and released the moment a run ends,
        // and it was the one missing: the hold covered a mode run and a teach, and not the autopilot run - the
        // one he starts and then puts the phone down. On Android 15 the screen sleeping ends the projection and
        // takes the run with it, so the case the hold exists for was the case it did not cover.
        val busy = ModeRun.running != null || EventRecorder.active || TapGate.runActive
        val want = keepsScreenOn(busy, ours)
        val has = (params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        if (want == has) return
        params.flags = keepScreenOnFlags(params.flags, want)
        runCatching { manager.updateViewLayout(view, params) }
    }

    // ---------------------------------------------------------------- helpers

    private fun openApp() {
        // The home page, which is what the row says. It carried EXTRA_OPEN_SETTINGS, and that extra
        // opened the events list at LEVEL_TREE - «ما يراه البوت», a diagnostic page. A row called
        // «افتح التطبيق» that lands him on the bot's own tree is a promise it does not keep; the home
        // page is the app's front door and every other screen is one tap from it.
        NavTrace.begin("الرئيسية", NavTrace.Source.BUBBLE, 0, "0,0")
        val i = Intent(this, HomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        try {
            startActivity(i)
        } catch (e: Exception) {
            // the bubble stays put
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun snapToEdge(view: View, p: WindowManager.LayoutParams) {
        val width = resources.displayMetrics.widthPixels
        val margin = dp(8)
        p.x = if (p.x + p.width / 2 < width / 2) margin else width - p.width - margin
        clamp(p)
        windowManager?.updateViewLayout(view, p)
        publishGeometry()
    }

    /**
     * Keeps the bubble inside the safe area: off the status bar and the top of the screen, off the
     * navigation bar at the bottom, and never half off either side.
     */
    private fun clamp(p: WindowManager.LayoutParams) {
        val width = resources.displayMetrics.widthPixels
        p.x = max(0, min(p.x, width - p.width))
        val top = topLimit()
        p.y = max(top, min(p.y, max(top, bottomLimit(p.height))))
    }

    /** The highest the bubble's top edge may sit: below the status bar and anything drawn across the top. */
    private fun topLimit(): Int =
        max(dp(24), (resources.displayMetrics.heightPixels * 0.12f).toInt())

    /** The lowest its top edge may sit, with the navigation bar's height left clear. */
    private fun bottomLimit(height: Int): Int =
        resources.displayMetrics.heightPixels - height - dp(56)

    /**
     * Gets the bubble out of the way of a press, and says whether it had to move.
     *
     * The press is not cancelled and not retried somewhere else: the bubble moves, clamp() still
     * decides where it may sit, and the press goes through at the point the step asked for. The
     * moved position is deliberately not saved - the saved one is the spot he put it in, and a run
     * moving his bubble for good is a change he never asked for.
     */
    private fun nudgeOff(target: Rect): Boolean {
        val view = bubble ?: return false
        val p = bubbleParams ?: return false
        val metrics = resources.displayMetrics
        val now = Rect(p.x, p.y, p.x + p.width, p.y + p.height)
        // The safe area is part of the answer and not a correction applied after it: a move the top band
        // raises back onto the press is not a move, and answering "moved" for it sent the press into the
        // bubble. See bubbleNudge.
        val move = bubbleNudge(
            now,
            target,
            metrics.widthPixels,
            metrics.heightPixels,
            dp(4),
            topLimit(),
            bottomLimit(p.height)
        ) ?: return false
        p.x = move.x
        p.y = move.y
        runCatching { windowManager?.updateViewLayout(view, p) }
        publishGeometry()
        return true
    }

    /**
     * Publishes where the bubble and the panel are, for the tap path to read.
     *
     * Android gives an injected gesture to the topmost touchable window at that point, exactly as it
     * gives a finger - so the tap path has to know where this app's own windows are, or a press aimed at
     * a button inside the bubble opens the panel instead. Called wherever a window of ours appears,
     * moves, opens or goes: an add, a drag that snapped, an expand, a collapse, a remove.
     */
    private fun publishGeometry() {
        val bp = bubbleParams
        val pp = panelParams
        val bubbleRect = if (bubble != null && bp != null) {
            Rect(bp.x, bp.y, bp.x + bp.width, bp.y + bp.height)
        } else null
        val panelRect = if (expanded && pp != null) {
            Rect(pp.x, pp.y, pp.x + pp.width, pp.y + pp.height)
        } else null
        AppOverlay.publish(bubbleRect, panelRect, scrim != null)
    }

    /**
     * Moves the bubble off a press, once per run, and says whether it moved.
     *
     * The press is not sent somewhere else and the bubble's own spot is not saved: it goes to the nearest
     * free edge that still lands on the screen, which is [bubbleClearOf]'s rule, and it stays there.
     * Moving it back would be a second jump while he is watching, and the spot it left is the one he
     * chose - if he wants it back he drags it.
     *
     * Once per run, not once per step: a bubble parked on a button must cost one move, not one per step
     * of every round. The flag is cleared when the panel collapses, which is the moment he has taken the
     * bubble over himself.
     *
     * When there is nowhere to move it to, this answers false and the press is refused rather than sent
     * into the bubble. That is the honest answer: a press that would open his panel is not a press.
     */
    fun moveOffPress(x: Float, y: Float): Boolean {
        if (movedOffPress) return false
        val target = Rect(x.toInt(), y.toInt(), x.toInt(), y.toInt())
        val moved = nudgeOff(target)
        if (moved) {
            movedOffPress = true
            publishGeometry()
            // The screen under the press just changed, so the clearance the guard wrote a moment ago was
            // about a screen that no longer exists: it read the bubble where the finger is going and
            // answered "not the button". The press is judged again on the next frame, against the real one.
            com.fishbot.safety.TapGate.clearGuard()
        }
        return moved
    }

    private fun savePosition(p: WindowManager.LayoutParams) {
        prefs().edit().putInt(KEY_X, p.x).putInt(KEY_Y, p.y).apply()
    }

    /**
     * The window manager a TYPE_ACCESSIBILITY_OVERLAY window has to be added through.
     *
     * Null when the accessibility service is not connected: that is a refusal, not a reason to fall
     * back to the untrusted type this app is moving away from.
     */
    /**
     * A window manager for tests only, and null everywhere else.
     *
     * The bubble is built from the accessibility service's own window manager, because an untrusted overlay puts
     * FLAG_WINDOW_IS_PARTIALLY_OBSCURED on every touch the game receives for the whole of a run. A unit test has no
     * accessibility service, so the harness has no way in - and the four behaviour tests were dying on a null bubble
     * because of it, which is why this seam exists at all.
     *
     * Production needs no seam: this is null there, and [trustedWindowManager] then answers exactly what it answered
     * before - the accessibility service's manager, or null.
     */
    internal var windowManagerForTest: WindowManager? = null

    private fun trustedWindowManager(): WindowManager? = try {
        (FishAccessibilityService.instance?.getSystemService(WINDOW_SERVICE) as? WindowManager)
            ?: windowManagerForTest
    } catch (e: Throwable) {
        windowManagerForTest
    }

    private fun prefs() = getSharedPreferences(PREFS, MODE_PRIVATE)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        running = false
        instance = null
        foregroundListener?.let { ForegroundApp.removeListener(it) }
        foregroundListener = null
        screenReceiver?.let { runCatching { unregisterReceiver(it) } }
        screenReceiver = null
        handler.removeCallbacksAndMessages(null)
        // Whatever state the panel is in, the dim goes with the service. It used to be removed
        // only when expanded was true, so a dim left behind by a half-built panel stayed on the
        // screen over the game with nothing behind it.
        handler.removeCallbacks(scrimTimeout)
        scrim?.let { v -> runCatching { windowManager?.removeView(v) } }
        scrim = null
        if (expanded) collapsePanel()
        bubble?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (e: Exception) {
                // already detached
            }
        }
        bubble = null
        bubbleParams = null
        // And the map goes last, after the panel's own teardown and not before it. collapsePanel()
        // publishes where our windows are, and it runs further down this function with the bubble's
        // fields still set - so a clear at the top was undone a few lines later by the panel being put
        // away, and the map came out of the teardown holding the rect of a bubble that no longer exists.
        //
        // The map is what the next session reads. A stale rect in it refuses a press as «the bubble» with
        // no bubble on the screen and nothing to move - moveOffPress answers false for a view that is not
        // there - so the step never presses, and if the bubble stays switched off for that session nothing
        // publishes over it again: the refusal lasts as long as the run does. A teach press in that area
        // is dropped the same way, as «our own overlay».
        AppOverlay.clear()
        super.onDestroy()
    }

    companion object {
        const val PREFS = "fishbot"
        const val KEY_BUBBLE_ON = "bubble_on"

        /** Written beside the value the first time he touches the switch. See BubbleControl.wantedStored. */
        const val KEY_BUBBLE_CHOSEN = "bubble_on.chosen"

        /** «فوق التطبيقات»: the app's own choice, separate from the system permission. */
        const val KEY_OVERLAY_ON = "overlay_on"

        /** «الاشعارات»: whether the app may talk to him unprompted. The service notification is not this. */
        const val KEY_SAY_ON = "say_on"
        const val KEY_X = "bubble_x"
        const val KEY_Y = "bubble_y"
        const val KEY_EXPANDED = "bubble_expanded"

        private const val CHANNEL = "bubble"
        private const val NOTIFICATION_ID = 2

        /** The bubble is the control outside the app, so it is on unless he turns it off. */
        const val BUBBLE_DEFAULT_ON = true

        /**
         * The activity reports when it is in front. The bubble only exists while this app is not,
         * so it never sits over its own screen and capture is untouched by the switch.
         */
        @JvmStatic
        /**
         * Asks the bubble to clear a press that would land on it. False when there is no bubble, or
         * when the press is already clear of it - which is the ordinary case and costs one rect test.
         */
        fun clearOfGesture(target: Rect): Boolean = instance?.nudgeOff(target) ?: false

        fun setAppForeground(foreground: Boolean) {
            val service = instance
            if (service == null) {
                pendingForeground = foreground
                return
            }
            service.appForeground = foreground
            service.handler.post { service.applyVisibility() }
        }

        private val GREEN: Int = 0xFF3FD0C9.toInt()
        private val AMBER: Int = 0xFF9C9BFF.toInt()
        private val RED: Int = 0xFFE0708A.toInt()
        private val BLUE: Int = 0xFF4C8DFF.toInt()
        private val LABEL: Int = 0xFFFFFFFF.toInt()
        private val SECONDARY: Int = 0xFFB9C4D6.toInt()
        /** The 303 gold, on the one row that is the thing to press. */
        private val GOLD: Int = 0xFFF7E3AE.toInt()

        @Volatile
        var running: Boolean = false
            private set

        /** The live bubble service, or null. Read by the tap path to move the bubble off a press. */
        @Volatile
        internal var instance: BubbleService? = null

        @Volatile
        private var pendingForeground: Boolean? = null
    }
}

/**
 * Puts [view] back above the dim that was just added.
 *
 * Both the panel and the dim are TYPE_ACCESSIBILITY_OVERLAY, and of two windows of the same type
 * the one added later is drawn above the other. The dim has to be added after the panel (a
 * panel that fails to add must not leave a dim behind), so the panel is re-added with the same
 * params to become the newer window again. Without this the dim covered the panel: its rows sat
 * under a 25% wash and every tap on إيقاف، سجل، صورة الآن hit the dim and only closed the
 * panel. A ViewManager parameter, not a WindowManager, so the order is testable.
 */
internal fun raiseOverDim(manager: android.view.ViewManager?, view: View?, params: WindowManager.LayoutParams?) {
    if (manager == null || view == null || params == null) return
    runCatching {
        manager.removeView(view)
        manager.addView(view, params)
    }
}

/**
 * True when the bubble window should hold the screen awake: work is happening and none of our own windows is in
 * front. Our app in front means he is looking at us, not at the game, and nothing is being pressed for him.
 *
 * [busy] is the work, not the capture session. It used to be CaptureService.running, which is true whenever the
 * capture is on - and the capture is on the whole time the game is open - so the screen was held awake for as long
 * as he had the game up, whether or not a run or a teach was doing anything. A phone whose screen never sleeps
 * while a game is open is a battery complaint waiting to happen, and nothing was being kept awake for.
 */
internal fun keepsScreenOn(busy: Boolean, oursInFront: Boolean): Boolean = busy && !oursInFront

/** The bubble window's flags with FLAG_KEEP_SCREEN_ON set or cleared, and nothing else touched. */
internal fun keepScreenOnFlags(flags: Int, want: Boolean): Int = if (want) {
    flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
} else {
    flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
}

/**
 * When a visibility decision may be acted on.
 *
 * The window used to follow every reading, and its inputs are read on a 400ms tick: a foreground
 * package that alternates between our app and another, or a capture session being restarted, added and
 * removed the bubble 400ms apart. A wanted state now has to hold for [settleMs] before the window
 * follows it, and a value that changes and changes back inside that window moves nothing at all.
 *
 * Pure and time-injected, so the rule can be tested without a service or a screen.
 */
/** How long an answer has to hold before the bubble follows it. One number, read by both sides. */
internal const val SETTLE_MS = 1_000L

internal class VisibilitySettle(private val settleMs: Long = SETTLE_MS) {

    private var last = false
    private var since = 0L
    private var primed = false

    /** True when [want] has been the wanted state for long enough to act on it now. */
    fun shouldAct(want: Boolean, nowMs: Long): Boolean {
        if (!primed) {
            primed = true
            last = want
            since = nowMs
            return false
        }
        if (want != last) {
            last = want
            since = nowMs
            return false
        }
        return nowMs - since >= settleMs
    }
}

/**
 * Where the bubble has to sit so a press gets past it, or null when it is already clear.
 *
 * A tap that lands inside the bubble's square never reaches the game: the bubble is touchable, because
 * it is his stop button, and it is the window on top at that point. The press is then lost - and the
 * dead-tap watchdog reads a lost press as a run that has stopped working, so a press the bot aimed at a
 * button and the bubble swallowed can end a session.
 *
 * The nearest free edge wins: whichever of the four directions clears the target with the smallest
 * move and still lands on the screen. When none of them fits - a target as wide as the screen, a crop
 * taught over the whole width - the bubble goes to the side with the most room, because half a nudge
 * still beats sitting on the press. Pure, so this can be tested without a window or a screen.
 */
internal fun bubbleClearOf(
    bubble: Rect,
    target: Rect,
    screenW: Int,
    screenH: Int,
    margin: Int = 0
): Point? {
    if (!boxesOverlap(bubble, target)) return null
    val w = bubble.width()
    val h = bubble.height()
    val moves = ArrayList<IntArray>(4)
    val leftX = target.left - w - margin
    if (leftX >= 0) moves.add(intArrayOf(leftX, bubble.top, abs(leftX - bubble.left)))
    val rightX = target.right + margin
    if (rightX + w <= screenW) moves.add(intArrayOf(rightX, bubble.top, abs(rightX - bubble.left)))
    val upY = target.top - h - margin
    if (upY >= 0) moves.add(intArrayOf(bubble.left, upY, abs(upY - bubble.top)))
    val downY = target.bottom + margin
    if (downY + h <= screenH) moves.add(intArrayOf(bubble.left, downY, abs(downY - bubble.top)))
    var best: IntArray? = null
    for (move in moves) {
        if (best == null || move[2] < best[2]) best = move
    }
    if (best != null) return Point(best[0], best[1])

    val leftRoom = target.left
    val rightRoom = screenW - target.right
    val upRoom = target.top
    val downRoom = screenH - target.bottom
    val room = maxOf(leftRoom, rightRoom, upRoom, downRoom)
    return when (room) {
        rightRoom -> Point((screenW - w).coerceAtLeast(0), bubble.top)
        upRoom -> Point(bubble.left, 0)
        downRoom -> Point(bubble.left, (screenH - h).coerceAtLeast(0))
        else -> Point(0, bubble.top)
    }
}

/**
 * Whether a press box and a window box meet at all.
 *
 * Written out rather than Rect.intersects: a tap is a zero-width box, and Rect.intersects answers false
 * for any empty rect - so the one case this exists for, a tap on the bubble, would have been reported
 * clear and left where it was. One rule, because two callers ask it now: where the bubble may move to,
 * and whether the place it ends up in is still the press.
 */
internal fun boxesOverlap(a: Rect, b: Rect): Boolean =
    b.left <= a.right && b.right >= a.left && b.top <= a.bottom && b.bottom >= a.top

/**
 * Where the bubble goes for a press, after the safe area has had its say.
 *
 * [bubbleClearOf] answers for a bubble that may sit anywhere on the screen. The real window may not:
 * the bubble is kept out of the top band and off the bottom, and a move upward that cleared the press is
 * raised straight back onto it when the band is nearer than the press is. That position is not a move.
 *
 * The tap path takes a move as "the way is clear now": it drops the overlay refusal, waits for the window
 * to land and sends the press. A press at a point the bubble is sitting on goes into the bubble - which
 * reads it as a tap and opens the panel, and the dim behind the panel then eats every later tap of the
 * run. Null is the honest answer there, and the press is refused instead of being fed to our own window.
 *
 * Pure, so the safe area can be checked without a window or a screen.
 */
internal fun bubbleNudge(
    bubble: Rect,
    target: Rect,
    screenW: Int,
    screenH: Int,
    margin: Int,
    topLimit: Int,
    bottomLimit: Int
): Point? {
    val move = bubbleClearOf(bubble, target, screenW, screenH, margin) ?: return null
    val x = move.x.coerceIn(0, (screenW - bubble.width()).coerceAtLeast(0))
    val top = max(topLimit, min(move.y, max(topLimit, bottomLimit)))
    val landed = Rect(x, top, x + bubble.width(), top + bubble.height())
    if (boxesOverlap(landed, target)) return null
    return Point(x, top)
}

/**
 * Should the bubble be visible, given the app in front?
 *
 * Null means no answer: a blank package is the accessibility service not having said where he is, and acting
 * on it hid the bubble for no reason. Our own app - the main process or a sub-process of it - is the one case
 * where the bubble gets out of the way, because then he is looking at us and not at the game.
 *
 * Pure, so the rule can be tested without a service, a window or a screen.
 */
internal fun bubbleVisibleFor(pkg: String, ourPackage: String): Boolean? {
    if (pkg.isBlank()) return null
    if (ourPackage.isEmpty()) return true
    val ours = pkg == ourPackage ||
        pkg.startsWith("$ourPackage.") ||
        pkg.startsWith("$ourPackage:")
    return !ours
}
