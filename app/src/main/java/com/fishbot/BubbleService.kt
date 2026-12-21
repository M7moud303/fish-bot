package com.fishbot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Keeps one small floating bubble over whatever is on screen, so capture can be stopped from
 * inside the game. Tap starts or stops capture, drag moves it (it snaps to the nearest edge and
 * remembers where it was), long press opens the app.
 */
class BubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var bubble: BubbleView? = null
    private var params: WindowManager.LayoutParams? = null
    private val handler = Handler(Looper.getMainLooper())

    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false
    private var longPressed = false
    private var longPressTask: Runnable? = null

    private val stateTicker = object : Runnable {
        override fun run() {
            bubble?.state = when {
                CaptureService.recording -> BubbleView.RECORDING
                CaptureService.running -> BubbleView.CAPTURING
                else -> BubbleView.IDLE
            }
            handler.postDelayed(this, 600)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        startForeground(NOTIFICATION_ID, buildNotification())
        addBubble()
        handler.post(stateTicker)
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

    private fun addBubble() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val size = dp(56)
        val view = BubbleView(this).apply {
            contentDescription = getString(R.string.bubble_desc)
            setOnTouchListener { v, event -> onBubbleTouch(v, event) }
        }
        val p = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs().getInt(KEY_X, dp(8))
            y = prefs().getInt(KEY_Y, dp(160))
        }
        clamp(p)
        wm.addView(view, p)
        bubble = view
        params = p
    }

    private fun onBubbleTouch(view: View, event: MotionEvent): Boolean {
        val p = params ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                startX = p.x
                startY = p.y
                moved = false
                longPressed = false
                cancelLongPress()
                val task = Runnable {
                    longPressed = true
                    openApp(false)
                }
                longPressTask = task
                handler.postDelayed(task, 500)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = (event.rawX - downX).toInt()
                val dy = (event.rawY - downY).toInt()
                if (!moved && (abs(dx) > dp(6) || abs(dy) > dp(6))) {
                    moved = true
                    cancelLongPress()
                }
                if (moved) {
                    p.x = startX + dx
                    p.y = startY + dy
                    clamp(p)
                    windowManager?.updateViewLayout(view, p)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                cancelLongPress()
                if (moved) {
                    snapToEdge(view, p)
                    savePosition(p)
                } else if (!longPressed) {
                    onTap()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelLongPress()
                return true
            }
        }
        return false
    }

    private fun cancelLongPress() {
        longPressTask?.let { handler.removeCallbacks(it) }
        longPressTask = null
    }

    private fun onTap() {
        if (CaptureService.running) {
            stopService(Intent(this, CaptureService::class.java))
        } else {
            // Starting capture needs the system consent dialog, so hand over to the app.
            openApp(true)
        }
    }

    private fun openApp(startCapture: Boolean) {
        val i = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (startCapture) i.putExtra(MainActivity.EXTRA_START_CAPTURE, true)
        try {
            startActivity(i)
        } catch (e: Exception) {
            // nothing else to do; the bubble stays put
        }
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
        handler.removeCallbacksAndMessages(null)
        bubble?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (e: Exception) {
                // already detached
            }
        }
        bubble = null
        params = null
        super.onDestroy()
    }

    companion object {
        const val PREFS = "fishbot"
        const val KEY_BUBBLE_ON = "bubble_on"
        const val KEY_X = "bubble_x"
        const val KEY_Y = "bubble_y"

        private const val CHANNEL = "bubble"
        private const val NOTIFICATION_ID = 2

        @Volatile
        var running: Boolean = false
            private set
    }
}
