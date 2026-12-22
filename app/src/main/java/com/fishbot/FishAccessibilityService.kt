package com.fishbot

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
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

class FishAccessibilityService : AccessibilityService() {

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

    /**
     * Keeps one bounded picture of the tree for the diagnostic page. Reading only: it never taps,
     * never records and never holds a bitmap.
     */
    private fun snapshotTree(pkg: String?) {
        if (pkg == null || pkg == this.packageName) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastTreeAt < 1500L) return
        lastTreeAt = now
        TreeSnapshot.capture(this, pkg)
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
                if (pkg != null && pkg != this.packageName) {
                    lastForegroundPackage = pkg
                    AutoRecord.onForegroundPackage(this, pkg)
                }
                snapshotTree(pkg)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // The page he reads is filled while the game is in front, so it is refreshed here
                // too, throttled, and only for an app that is not ours.
                snapshotTree(event.packageName?.toString())
            }
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START -> {
                RecordDiag.touchStarts++
                LiveStatus.onTouch("لمسة")
                pendingDiffFrom = EventRecorder.latestFrame()
            }
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_END -> {
                RecordDiag.touchEnds++
                captureFrame(force = true)
            }
        }

        // Which account the screen is showing: read once per screen change, never per frame.
        if (event != null) {
            val type = event.eventType
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            ) {
                readAccount()
            }
        }
        if (event == null || !EventRecorder.active) return

        // Frames come from the service's own screenshot, throttled, so recording no longer needs
        // the capture service running.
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
                if (!bounds.isEmpty) {
                    EventRecorder.onTap(bounds.exactCenterX(), bounds.exactCenterY())
                    if (EventRecorder.isIdentityCapture) {
                        val saved = EventRecorder.finishIdentity(this)
                        stopTapCapture()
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
            if (result.ok) {
                val scale = resources.displayMetrics.widthPixels.toFloat() / after.width.coerceAtLeast(1)
                RecordDiag.diffsAccepted++
                LiveStatus.onStepSaved()
                EventRecorder.onTap(result.x * scale, result.y * scale)
                SafetyLog.write(this, "tap from screen change at ${result.x},${result.y}")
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
     * Reads the account the screen shows, from the text the tree offers. One decision per screen:
     * the same texts seen again decide nothing.
     */
    private fun readAccount() {
        val now = SystemClock.uptimeMillis()
        if (now - lastScreenReadAt < SCREEN_READ_MS) return
        lastScreenReadAt = now
        val texts = screenTexts()
        val signature = texts.sorted().joinToString("|").hashCode().toString()
        if (!AccountResolver.isNewScreen(signature)) return
        try {
            if (texts.isNotEmpty()) {
                AccountResolver.observe(this, texts)
                return
            }
            // Nothing readable in the tree: fall back to the taught identity crop on the frame.
            val frame = EventRecorder.latestFrame() ?: return
            try {
                AccountResolver.observeFrame(this, frame)
            } finally {
                frame.recycle()
            }
        } catch (t: Throwable) {
            SafetyLog.write(this, "account read failed: ${t.javaClass.simpleName}: ${t.message}")
        }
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
            node.text?.toString()?.let { out.add(it) }
            node.contentDescription?.toString()?.let { out.add(it) }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return out
    }

    /** True when the service can actually see the screen it is asked to record. */
    fun canRecordFrames(): Boolean = Build.VERSION.SDK_INT >= 30

    private var lastFrameAt = 0L
    private var frameFailureLogged = false

    private fun captureFrame(force: Boolean = false) {
        if (Build.VERSION.SDK_INT < 30) return
        val now = SystemClock.uptimeMillis()
        // Faster while recording, so a quick tap cannot fall between two frames; slower otherwise.
        val interval = if (EventRecorder.active) FRAME_INTERVAL_RECORDING_MS else FRAME_INTERVAL_MS
        if (!force && now - lastFrameAt < interval) return
        lastFrameAt = now
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                Handler(Looper.getMainLooper())::post,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        val buffer = result.hardwareBuffer
                        try {
                            val wrapped = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            val soft = wrapped?.copy(Bitmap.Config.ARGB_8888, false) ?: return
                            val screenW = resources.displayMetrics.widthPixels.toFloat()
                            RecordDiag.frames++
                            EventRecorder.onFrame(
                                soft, System.currentTimeMillis(),
                                if (soft.width > 0) screenW / soft.width else 1f
                            )
                            resolvePendingDiff(soft)
                        } catch (t: Throwable) {
                            Log.w(TAG, "frame failed: ${t.message}")
                        } finally {
                            try {
                                buffer.close()
                            } catch (ignored: Throwable) {
                            }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        if (!frameFailureLogged) {
                            frameFailureLogged = true
                            Log.w(TAG, "screenshot refused, code $errorCode")
                            SafetyLog.write(this@FishAccessibilityService, "frame capture refused: $errorCode")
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
            // A state we could not read is written down, and the service keeps working: it is a
            // reader, and switching it off silently is worse than saying what went wrong.
            Log.w(TAG, "safety: could not read service state: ${t.message}")
            SafetyLog.write(this, "state unreadable, service kept on: ${t.javaClass.simpleName}: ${t.message}")
            true
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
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
        hideMarkers()
    }

    // The service does NOT subscribe to motion events any more. FLAG_SEND_MOTION_EVENTS with
    // motionEventSources puts the service in the path of every touchscreen event on Android 13+,
    // and on his phone that left the screen dead to touch. Reading the screen is done with
    // accessibility events and screenshots only.
    /** Called by the system for every touchscreen event while the sources above are subscribed. */
    override fun onMotionEvent(event: MotionEvent) {
        super.onMotionEvent(event)
        // His own finger on the screen during a run: everything stops, at once, and stays stopped.
        // Our injected touches are told apart by the dispatch timestamp, so a tap the bot makes can
        // never be mistaken for his hand.
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            TapGate.runActive &&
            SystemClock.uptimeMillis() - TapGate.lastDispatchAt > 250L
        ) {
            CaptureService.abortFromUserTouch("لمست الشاشة")
        }
        if (!tapCapture || !EventRecorder.active) return
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            EventRecorder.onTap(event.rawX, event.rawY)
            markerOverlay?.add(event.rawX, event.rawY)
            if (EventRecorder.isIdentityCapture) {
                // One tap is all an identity needs: the crop around it becomes the account's mark.
                val saved = EventRecorder.finishIdentity(this)
                stopTapCapture()
                Log.i(TAG, if (saved) "account identity saved" else "account identity not saved")
            }
        }
    }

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
        // The one gate every gesture passes: monitor mode, a stopped run, or the autopilot switch
        // being off all refuse here, and a refusal is written down so it can be read later.
        if (TapGate.monitorOnly || !TapGate.runActive) {
            SafetyLog.write(this, "gesture refused: monitor mode or no live run")
            return false
        }
        if (!CaptureService.isAutopilotOn()) {
            SafetyLog.write(this, "gesture refused: autopilot is off")
            return false
        }
        val duration = durationMs ?: BotConfigLoader.load(this).swipeDurationMs
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        SafetyLog.write(
            this,
            "gesture: ${if (x1 == x2 && y1 == y2) "tap" else "swipe"} " +
                "(${x1.toInt()},${y1.toInt()})->(${x2.toInt()},${y2.toInt()}) " +
                "${duration}ms account=${AccountStore.activeLabel(this)}"
        )
        TapGate.lastDispatchAt = SystemClock.uptimeMillis()
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                callback?.invoke(true)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                callback?.invoke(false)
            }
        }, null)
    }

    /**
     * Hardware stop: two presses of a volume key in quick succession stop a live run. The key is
     * always passed on to the system, so this can never block a button.
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            val now = SystemClock.uptimeMillis()
            if (now - lastVolumeKeyAt < 1200L) {
                lastVolumeKeyAt = 0L
                CaptureService.abortFromUserTouch("زرار الصوت")
            } else {
                lastVolumeKeyAt = now
            }
        }
        return false
    }

    private var lastVolumeKeyAt = 0L

    /** A tap is a fishing action, so it is refused once the session has reached the catch limit. */
    /**
     * Taps the screen. [respectCatchLimit] keeps the fishing catch-limit gate for the legacy fishing
     * path; a profile flow passes false, because what it is allowed to touch is decided by the
     * profile's own steps, not by a fishing number.
     */
    fun tap(x: Float, y: Float, durationMs: Long? = null, respectCatchLimit: Boolean = true): Boolean {
        // The last gate before a finger moves on his screen. Monitor mode and a stopped run both
        // refuse here even if a caller upstream made a mistake.
        if (TapGate.monitorOnly || !TapGate.runActive) return false
        if (!CaptureService.isAutopilotOn()) return false
        if (respectCatchLimit && !CaptureService.fishingAllowed()) return false
        val duration = durationMs ?: BotConfigLoader.load(this).tapDurationMs
        return swipe(x, y, x, y, duration)
    }

    companion object {
        private const val TAG = "FishBotA11y"

        /** Two frames a second is plenty to crop a step from, and cheap enough to leave running. */
        private const val FRAME_INTERVAL_MS = 1000L

        /** Four frames a second while recording, so a quick tap cannot slip between two of them. */
        private const val FRAME_INTERVAL_RECORDING_MS = 250L

        /** How often the screen's account text may be read. */
        private const val SCREEN_READ_MS = 400L

        /** How much of a window tree is walked for text before giving up. */
        private const val SCREEN_NODE_LIMIT = 300

        @Volatile
        var instance: FishAccessibilityService? = null
            private set

        val isConnected: Boolean get() = instance != null
    }

}
