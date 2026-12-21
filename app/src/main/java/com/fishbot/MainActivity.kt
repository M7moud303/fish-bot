package com.fishbot

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var preview: ImageView
    private val handler = Handler(Looper.getMainLooper())

    private var gestureMessage: String? = null
    private var gestureMessageUntil = 0L

    private val ticker = object : Runnable {
        override fun run() {
            val msg = gestureMessage
            val base =
                if (msg != null && System.currentTimeMillis() < gestureMessageUntil) msg
                else CaptureService.status
            status.text =
                if (CaptureService.recording) "$base\nتسجيل: ${CaptureService.savedFrames} صورة"
                else base
            val f = File(filesDir, "last.jpg")
            if (CaptureService.running && f.exists()) {
                val bmp = BitmapFactory.decodeFile(f.absolutePath)
                if (bmp != null) preview.setImageBitmap(bmp)
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(32, 64, 32, 32)

        val start = Button(this)
        start.text = "ابدأ التقاط الشاشة"
        start.setOnClickListener {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(mpm.createScreenCaptureIntent(), 100)
        }

        val stop = Button(this)
        stop.text = "وقف"
        stop.setOnClickListener {
            stopService(Intent(this, CaptureService::class.java))
        }

        val record = Button(this)
        record.text = "تسجيل الصور"
        record.setOnClickListener {
            if (!CaptureService.recording && !CaptureService.running) {
                showGesture("شغّل التقاط الشاشة الأول")
                return@setOnClickListener
            }
            val on = CaptureService.toggleRecording()
            showGesture(
                if (on) "بدأ التسجيل — الصور بتتحفظ في Pictures/FishBot"
                else "وقف التسجيل — ${CaptureService.savedFrames} صورة"
            )
        }

        val test = Button(this)
        test.text = "تجربة سحب"
        test.setOnClickListener {
            val svc = FishAccessibilityService.instance
            if (svc == null) {
                showGesture("الخدمة مش مفعّلة — فعّلها من Settings ← Accessibility")
                return@setOnClickListener
            }
            val size = screenSize()
            val x = size.first / 2f
            val y1 = size.second * 0.30f
            val y2 = size.second * 0.70f
            showGesture("بجرّب السحب…")
            val sent = svc.swipe(x, y1, x, y2, 300L) { ok ->
                handler.post {
                    showGesture(if (ok) "السحب اشتغل ✅" else "السحب اتلغى ❌")
                }
            }
            if (!sent) showGesture("الخدمة مش عارفة تبدأ السحب ❌")
        }

        status = TextView(this)
        status.textSize = 16f
        status.text = CaptureService.status

        preview = ImageView(this)
        preview.adjustViewBounds = true
        preview.scaleType = ImageView.ScaleType.FIT_CENTER

        root.addView(start)
        // جزء 2 من 2
        root.addView(stop)
        root.addView(record)
        root.addView(test)
        root.addView(status)
        root.addView(
            preview,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        setContentView(root)
    }

    private fun showGesture(msg: String) {
        gestureMessage = msg
        gestureMessageUntil = System.currentTimeMillis() + 5000
        status.text = msg
    }

    /** Real current screen size, used to place the test swipe in the middle of the screen. */
    @Suppress("DEPRECATION")
    private fun screenSize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= 30) {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val b = wm.currentWindowMetrics.bounds
            if (b.width() > 0 && b.height() > 0) return b.width() to b.height()
        }
        val m = DisplayMetrics()
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(m)
        return m.widthPixels to m.heightPixels
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, CaptureService::class.java)
            i.putExtra("code", resultCode)
            i.putExtra("data", data)
            startForegroundService(i)
        }
    }
}
