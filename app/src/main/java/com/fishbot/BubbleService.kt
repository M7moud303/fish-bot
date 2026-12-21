package com.fishbot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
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

    private var panel: LinearLayout? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var scrim: View? = null

    private var rowResume: View? = null
    private var rowPause: View? = null
    private var rowRecord: View? = null
    private var rowRecordState: TextView? = null
    private var rowSnapshot: View? = null
    private var panelState: TextView? = null
    private var panelCaptureRate: TextView? = null
    private var panelSavedRate: TextView? = null

    private var expanded = false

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
        running = true
        instance = this
        pendingForeground?.let { wanted ->
            appForeground = wanted
            pendingForeground = null
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        applyVisibility()
        handler.post(ticker)
        if (prefs().getBoolean(KEY_EXPANDED, false)) handler.post { expandPanel() }
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.bubble_channel), NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(this, CHANNEL)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.bubble_notification))
            .setSmallIcon(android.R.drawable.presence_online)
            .build()
    }

    /**
     * The bubble is the control over the game: it exists only while this app is away AND capture is
     * running. Inside the app, or with capture stopped, there is nothing for it to do.
     */
    private fun applyVisibility() {
        // Off means off: the service stops rather than lingering with nothing to show.
        if (!prefs().getBoolean(KEY_BUBBLE_ON, BUBBLE_DEFAULT_ON)) {
            removeBubble()
            stopSelf()
            return
        }
        val wanted = !appForeground && CaptureService.running
        if (!wanted) {
            removeBubble()
            if (!CaptureService.running) stopSelf()
        } else if (bubble == null) {
            addBubble()
        }
    }

    /** Closing the app takes the bubble down with it, so nothing keeps running afterwards. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        removeBubble()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    private fun removeBubble() {
        val view = bubble ?: return
        bubble = null
        bubbleParams = null
        if (expanded) collapsePanel()
        try {
            windowManager?.removeView(view)
        } catch (e: Exception) {
            // The window may already be gone; nothing to do and nothing to crash on.
        }
    }

    // ---------------------------------------------------------------- bubble

    private fun addBubble() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val size = dp(76)
        val view = BubbleView(this).apply {
            contentDescription = getString(R.string.bubble_desc)
            setOnTouchListener { v, event -> onBubbleTouch(v, event) }
        }
        val p = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val defaultX = (resources.displayMetrics.widthPixels - size) / 2
            val defaultY = resources.displayMetrics.heightPixels - size - dp(64)
            x = prefs().getInt(KEY_X, defaultX)
            y = prefs().getInt(KEY_Y, defaultY)
        }
        clamp(p)
        try {
            wm.addView(view, p)
        } catch (e: Exception) {
            stopSelf()
            return
        }
        bubble = view
        bubbleParams = p
        applyState()
    }

    /** Drag follows the finger exactly; a tap that never left the slop opens the panel. */
    private fun onBubbleTouch(view: View, event: MotionEvent): Boolean {
        val p = bubbleParams ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startX = p.x
                startY = p.y
                dragging = false
                view.alpha = 0.82f
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = (event.rawX - downRawX).toInt()
                val dy = (event.rawY - downRawY).toInt()
                if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                    dragging = true
                    if (expanded) collapsePanel()
                }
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
                if (dragging) {
                    dragging = false
                    snapToEdge(view, p)
                    savePosition(p)
                } else {
                    togglePanel()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                view.alpha = 1f
                dragging = false
                return true
            }
        }
        return false
    }

    // ---------------------------------------------------------------- panel

    private fun togglePanel() {
        if (expanded) collapsePanel() else expandPanel()
    }

    private fun expandPanel() {
        if (expanded) return
        val wm = windowManager ?: return
        val bp = bubbleParams ?: return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val panelW = dp(212)

        val p = buildPanel()
        p.measure(
            View.MeasureSpec.makeMeasureSpec(panelW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST)
        )
        val panelH = p.measuredHeight
        val gap = dp(6)

        // Open on the side of the bubble that has room; the screen edge wins over the bubble.
        var px = if (screenW - (bp.x + bp.width) >= panelW + gap) bp.x + bp.width + gap
        else bp.x - panelW - gap
        px = max(dp(4), min(px, screenW - panelW - dp(4)))
        var py = bp.y + bp.height / 2 - panelH / 2
        py = max(dp(8), min(py, screenH - panelH - dp(8)))

        // The scrim catches a tap outside the panel and closes it. It is barely visible, so the
        // game is never hidden, and it only exists while the panel is open.
        val s = View(this).apply { setBackgroundColor(0x24000000) }
        val sp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        s.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) collapsePanel()
            true
        }

        val pp = WindowManager.LayoutParams(
            panelW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = px
            y = py
        }

        try {
            wm.addView(s, sp)
            wm.addView(p, pp)
        } catch (e: Exception) {
            return
        }
        scrim = s
        panel = p
        panelParams = pp
        expanded = true
        prefs().edit().putBoolean(KEY_EXPANDED, true).apply()
        refreshPanel()
    }

    private fun collapsePanel() {
        val wm = windowManager
        panel?.let { v -> runCatching { wm?.removeView(v) } }
        scrim?.let { v -> runCatching { wm?.removeView(v) } }
        panel = null
        scrim = null
        panelParams = null
        expanded = false
        rowResume = null
        rowPause = null
        rowRecord = null
        rowRecordState = null
        rowSnapshot = null
        panelState = null
        prefs().edit().putBoolean(KEY_EXPANDED, false).apply()
    }

    private fun buildPanel(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            // Same glass surface as the app: translucent, rounded, with a hairline light edge.
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xE6202A3D.toInt(), 0xE60E1420.toInt())
            ).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), 0x40FFFFFF)
            }
            setPadding(dp(7), dp(7), dp(7), dp(7))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(2), dp(8), dp(6))
        }
        panelState = TextView(this).apply {
            textSize = 12f
            setTextColor(SECONDARY)
            typeface = Typeface.DEFAULT_BOLD
            text = getString(R.string.state_stopped)
        }
        val collapse = ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_up)
            setColorFilter(SECONDARY)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            contentDescription = getString(R.string.bubble_collapse)
            setOnClickListener { collapsePanel() }
        }
        header.addView(
            panelState,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(collapse, LinearLayout.LayoutParams(dp(26), dp(26)))
        root.addView(header)

        panelCaptureRate = TextView(this).apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(LABEL)
            setPadding(dp(10), dp(2), dp(10), dp(1))
        }
        root.addView(panelCaptureRate)
        panelSavedRate = TextView(this).apply {
            textSize = 12f
            setTextColor(SECONDARY)
            setPadding(dp(10), 0, dp(10), dp(5))
        }
        root.addView(panelSavedRate)

        rowResume = actionRow(root, R.drawable.ic_play, getString(R.string.bubble_resume), GREEN) {
            CaptureService.resume()
            refreshPanel()
        }
        rowPause = actionRow(root, R.drawable.ic_pause, getString(R.string.bubble_pause), AMBER) {
            CaptureService.pause()
            refreshPanel()
        }
        rowRecord = actionRow(root, R.drawable.ic_record, getString(R.string.bubble_record), LABEL) {
            if (!CaptureService.running) {
                toast(getString(R.string.msg_start_first))
            } else {
                if (CaptureService.paused) CaptureService.resume()
                CaptureService.toggleRecording()
                refreshPanel()
            }
        }.also { row ->
            rowRecordState = TextView(this).apply {
                textSize = 13f
                setTextColor(SECONDARY)
            }
            row.addView(
                rowRecordState,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        rowSnapshot = actionRow(root, R.drawable.ic_snapshot, getString(R.string.bubble_snapshot), BLUE) {
            if (CaptureService.snapshot()) toast(getString(R.string.bubble_snapshot_queued))
            else toast(getString(R.string.msg_start_first))
        }
        actionRow(root, R.drawable.ic_app, getString(R.string.bubble_open_app), LABEL) {
            collapsePanel()
            openApp()
        }
        actionRow(root, R.drawable.ic_power, getString(R.string.bubble_stop), RED) {
            collapsePanel()
            stopService(Intent(this, CaptureService::class.java))
            applyState()
        }

        // A hairline separates capture actions from taking the bubble off the screen.
        root.addView(
            View(this).apply { setBackgroundColor(0x24FFFFFF) },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).also { it.setMargins(dp(10), dp(5), dp(10), dp(5)) }
        )
        actionRow(root, R.drawable.ic_remove, getString(R.string.bubble_remove), AMBER) {
            removeBubbleForGood()
        }
        return root
    }

    /**
     * Takes the overlay off the screen for good: the window is removed, not hidden, and the switch
     * on the app's main screen is the way to bring it back. Capture itself keeps running.
     */
    private fun removeBubbleForGood() {
        prefs().edit()
            .putBoolean(KEY_BUBBLE_ON, false)
            .putBoolean(KEY_EXPANDED, false)
            .apply()
        collapsePanel()
        val wm = windowManager
        bubble?.let { view -> runCatching { wm?.removeView(view) } }
        bubble = null
        bubbleParams = null
        toast(getString(R.string.bubble_removed))
        stopSelf()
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
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
            ).also { it.setMargins(0, dp(1), 0, dp(1)) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(13).toFloat()
                setColor(0x12FFFFFF)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val iv = ImageView(this).apply {
            setImageResource(icon)
            setColorFilter(tint)
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).also { it.marginEnd = dp(10) }
        }
        val tv = TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(tint)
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
        rowResume?.apply {
            isEnabled = runningNow && paused
            alpha = if (isEnabled) 1f else 0.35f
        }
        rowPause?.apply {
            isEnabled = runningNow && !paused
            alpha = if (isEnabled) 1f else 0.35f
        }
        rowRecord?.apply {
            isEnabled = runningNow
            alpha = if (runningNow) 1f else 0.35f
        }
        rowSnapshot?.apply {
            isEnabled = runningNow
            alpha = if (runningNow) 1f else 0.35f
        }
        rowRecordState?.text = when {
            !runningNow -> getString(R.string.bubble_off)
            CaptureService.recording -> getString(R.string.bubble_on)
            else -> getString(R.string.bubble_off)
        }
        rowRecordState?.setTextColor(if (runningNow && CaptureService.recording) GREEN else SECONDARY)
        val captureRate = String.format(Locale.US, "%.1f", CaptureService.measuredCaptureRate())
        val saveRate = String.format(Locale.US, "%.1f", CaptureService.measuredSaveRate())
        panelCaptureRate?.text = getString(R.string.bubble_capture_rate, captureRate)
        panelSavedRate?.text = getString(R.string.bubble_saved_rate, saveRate)
        panelState?.text = when {
            !runningNow -> getString(R.string.state_stopped)
            paused -> getString(R.string.state_paused)
            else -> getString(R.string.state_running)
        }
        panelState?.setTextColor(
            when {
                !runningNow -> SECONDARY
                paused -> AMBER
                else -> GREEN
            }
        )
    }

    private fun applyState() {
        bubble?.state = when {
            !CaptureService.running -> BubbleView.IDLE
            CaptureService.paused -> BubbleView.PAUSED
            CaptureService.recording -> BubbleView.RECORDING
            else -> BubbleView.CAPTURING
        }
        if (expanded) refreshPanel()
    }

    // ---------------------------------------------------------------- helpers

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java)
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
    }

    private fun clamp(p: WindowManager.LayoutParams) {
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        p.x = max(0, min(p.x, width - p.width))
        p.y = max(dp(24), min(p.y, height - p.height - dp(24)))
    }

    private fun savePosition(p: WindowManager.LayoutParams) {
        prefs().edit().putInt(KEY_X, p.x).putInt(KEY_Y, p.y).apply()
    }

    private fun prefs() = getSharedPreferences(PREFS, MODE_PRIVATE)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        running = false
        instance = null
        handler.removeCallbacksAndMessages(null)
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
        super.onDestroy()
    }

    companion object {
        const val PREFS = "fishbot"
        const val KEY_BUBBLE_ON = "bubble_on"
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

        @Volatile
        var running: Boolean = false
            private set

        @Volatile
        private var instance: BubbleService? = null

        @Volatile
        private var pendingForeground: Boolean? = null
    }
}
