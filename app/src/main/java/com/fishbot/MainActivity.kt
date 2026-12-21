package com.fishbot

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var btnPrimary: Button
    private lateinit var swRecord: IosSwitch
    private lateinit var swBubble: IosSwitch
    private lateinit var rowBubble: View
    private lateinit var rowRecord: View
    private lateinit var rowGallery: View
    private lateinit var rowSwipe: View
    private lateinit var rowA11y: View
    private lateinit var rowOverlay: View
    private lateinit var rowNotif: View
    private lateinit var tvA11yValue: TextView
    private lateinit var tvOverlayValue: TextView
    private lateinit var tvNotifValue: TextView
    private lateinit var tvStateValue: TextView
    private lateinit var tvFpsValue: TextView
    private lateinit var tvSizeValue: TextView
    private lateinit var tvCostValue: TextView
    private lateinit var tvGalleryValue: TextView
    private lateinit var tvSavedValue: TextView
    private lateinit var tvNote: TextView
    private lateinit var tvPreviewHint: TextView
    private lateinit var ivPreview: ImageView

    private val handler = Handler(Looper.getMainLooper())
    private val counter = Executors.newSingleThreadExecutor()
    private var noteUntil = 0L
    private var permTick = 0
    private var countedFor = -1

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }

        btnPrimary = findViewById(R.id.btnPrimary)
        swRecord = findViewById(R.id.swRecord)
        swBubble = findViewById(R.id.swBubble)
        rowBubble = findViewById(R.id.rowBubble)
        rowRecord = findViewById(R.id.rowRecord)
        rowGallery = findViewById(R.id.rowGallery)
        rowSwipe = findViewById(R.id.rowSwipe)
        rowA11y = findViewById(R.id.rowA11y)
        rowOverlay = findViewById(R.id.rowOverlay)
        rowNotif = findViewById(R.id.rowNotif)
        tvA11yValue = findViewById(R.id.tvA11yValue)
        tvOverlayValue = findViewById(R.id.tvOverlayValue)
        tvNotifValue = findViewById(R.id.tvNotifValue)
        tvStateValue = findViewById(R.id.tvStateValue)
        tvFpsValue = findViewById(R.id.tvFpsValue)
        tvSizeValue = findViewById(R.id.tvSizeValue)
        tvCostValue = findViewById(R.id.tvCostValue)
        tvGalleryValue = findViewById(R.id.tvGalleryValue)
        tvSavedValue = findViewById(R.id.tvSavedValue)
        tvNote = findViewById(R.id.tvNote)
        tvPreviewHint = findViewById(R.id.tvPreviewHint)
        ivPreview = findViewById(R.id.ivPreview)

        btnPrimary.setOnClickListener {
            if (CaptureService.running) {
                showNote(getString(R.string.msg_stopping))
                stopService(Intent(this, CaptureService::class.java))
            } else {
                requestProjection()
            }
        }

        swRecord.onCheckedChange { toggleRecording() }
        swBubble.onCheckedChange { wanted -> toggleBubble(wanted) }
        rowBubble.setOnClickListener { toggleBubble(!swBubble.isChecked) }
        rowRecord.setOnClickListener { toggleRecording() }
        rowGallery.setOnClickListener { startActivity(Intent(this, GalleryActivity::class.java)) }
        rowSwipe.setOnClickListener { runTestSwipe() }
        rowA11y.setOnClickListener { openAccessibilitySettings() }
        rowOverlay.setOnClickListener { openOverlaySettings() }
        rowNotif.setOnClickListener { openNotificationSettings() }

        if (intent?.getBooleanExtra(EXTRA_START_CAPTURE, false) == true) startCaptureIfIdle()

        refresh()
    }

    private fun requestProjection() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION)
    }

    /** The bubble asked for capture; open the system consent dialog straight away. */
    private fun startCaptureIfIdle() {
        if (CaptureService.running) return
        handler.post { if (!CaptureService.running) requestProjection() }
    }

    /** Redraws the screen from the capture service's live state. */
    private fun refresh() {
        val running = CaptureService.running
        val recording = CaptureService.recording

        tvStateValue.text = getString(if (running) R.string.state_running else R.string.state_stopped)
        tvStateValue.setTextColor(getColor(if (running) R.color.green else R.color.secondary))

        tvFpsValue.text =
            if (running) String.format(Locale.US, "%.1f", CaptureService.fps)
            else getString(R.string.value_none)
        tvSizeValue.text =
            if (CaptureService.frameWidth > 0 && CaptureService.frameHeight > 0)
                "${CaptureService.frameWidth}×${CaptureService.frameHeight}"
            else getString(R.string.value_none)
        tvCostValue.text =
            if (running && CaptureService.costMs > 0) "${CaptureService.costMs} ms"
            else getString(R.string.value_none)

        tvSavedValue.text = CaptureService.savedFrames.toString()

        btnPrimary.setText(if (running) R.string.stop_capture else R.string.start_capture)
        btnPrimary.setBackgroundResource(
            if (running) R.drawable.bg_pill_stop else R.drawable.bg_pill
        )
        swRecord.setCheckedQuietly(recording)

        refreshFrameCount()
        // Permission state changes rarely; reading it every fifth tick keeps the
        // one-second refresh off the content provider.
        if (permTick++ % 5 == 0) refreshPermissions()

        if (noteUntil != 0L && System.currentTimeMillis() > noteUntil) {
            noteUntil = 0L
            tvNote.visibility = View.GONE
        }

        // Live preview, refreshed once per second from last.jpg.
        val f = File(filesDir, "last.jpg")
        if (running && f.exists()) {
            val bmp = BitmapFactory.decodeFile(f.absolutePath)
            if (bmp != null) {
                ivPreview.setImageBitmap(bmp)
                tvPreviewHint.visibility = View.GONE
            }
        } else if (!running) {
            ivPreview.setImageDrawable(null)
            tvPreviewHint.visibility = View.VISIBLE
        }
    }

    private fun toggleRecording() {
        if (!CaptureService.running) {
            showNote(getString(R.string.msg_start_first))
            refresh()
            return
        }
        val on = CaptureService.toggleRecording()
        showNote(
            if (on) getString(R.string.msg_rec_on)
            else getString(R.string.msg_rec_off, CaptureService.savedFrames)
        )
        refresh()
    }

    /** Keeps the saved-photo count on the gallery row in step with what recording has written. */
    private fun refreshFrameCount() {
        if (countedFor == CaptureService.savedFrames) return
        countedFor = CaptureService.savedFrames
        counter.execute {
            val n = FrameStore.count(this)
            runOnUiThread { tvGalleryValue.text = n.toString() }
        }
    }

    /** Turns the floating bubble on or off, asking for the overlay permission the first time. */
    private fun toggleBubble(want: Boolean) {
        val prefs = getSharedPreferences(BubbleService.PREFS, MODE_PRIVATE)
        if (!want) {
            prefs.edit().putBoolean(BubbleService.KEY_BUBBLE_ON, false).apply()
            stopService(Intent(this, BubbleService::class.java))
            swBubble.setCheckedQuietly(false)
            return
        }
        prefs.edit().putBoolean(BubbleService.KEY_BUBBLE_ON, true).apply()
        if (!Settings.canDrawOverlays(this)) {
            showNote(getString(R.string.msg_overlay_needed))
            val i = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            if (!tryStart(i)) Toast.makeText(this, R.string.msg_overlay_needed, Toast.LENGTH_LONG).show()
            return
        }
        startForegroundService(Intent(this, BubbleService::class.java))
    }

    /** Keeps the bubble switch and the running bubble in step with the saved choice. */
    private fun syncBubble() {
        val prefs = getSharedPreferences(BubbleService.PREFS, MODE_PRIVATE)
        val want = prefs.getBoolean(BubbleService.KEY_BUBBLE_ON, false)
        if (!want) {
            swBubble.setCheckedQuietly(false)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            prefs.edit().putBoolean(BubbleService.KEY_BUBBLE_ON, false).apply()
            swBubble.setCheckedQuietly(false)
            return
        }
        if (!BubbleService.running) {
            startForegroundService(Intent(this, BubbleService::class.java))
        }
        swBubble.setCheckedQuietly(true)
    }

    /** Short line under the primary button that clears itself after a few seconds. */
    private fun showNote(msg: String) {
        tvNote.text = msg
        tvNote.visibility = View.VISIBLE
        noteUntil = System.currentTimeMillis() + 5000
    }

    private fun runTestSwipe() {
        val svc = FishAccessibilityService.instance
        if (svc == null) {
            showNote(getString(R.string.msg_a11y_off))
            return
        }
        val size = screenSize()
        val x = size.first / 2f
        val y1 = size.second * 0.30f
        val y2 = size.second * 0.70f
        showNote(getString(R.string.msg_swiping))
        val sent = svc.swipe(x, y1, x, y2, 300L) { ok ->
            handler.post {
                showNote(getString(if (ok) R.string.msg_swipe_ok else R.string.msg_swipe_cancelled))
            }
        }
        if (!sent) showNote(getString(R.string.msg_swipe_failed))
    }

    /** One row per permission, showing whether it is granted right now. */
    private fun refreshPermissions() {
        val a11y = accessibilityEnabled()
        tvA11yValue.text = getString(if (a11y) R.string.perm_on else R.string.perm_off)
        tvA11yValue.setTextColor(getColor(if (a11y) R.color.green else R.color.orange))

        val overlay = Settings.canDrawOverlays(this)
        tvOverlayValue.text = getString(if (overlay) R.string.perm_on else R.string.perm_off)
        tvOverlayValue.setTextColor(getColor(if (overlay) R.color.green else R.color.orange))

        val notif = notificationsEnabled()
        tvNotifValue.text = getString(if (notif) R.string.perm_on else R.string.perm_off)
        tvNotifValue.setTextColor(getColor(if (notif) R.color.green else R.color.orange))
    }

    /** True when the accessibility service is actually enabled in the system settings. */
    private fun accessibilityEnabled(): Boolean {
        if (FishAccessibilityService.instance != null) return true
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val flat = "$packageName/${FishAccessibilityService::class.java.name}"
        val short = "$packageName/.FishAccessibilityService"
        return enabled.split(':').any { it.equals(flat, true) || it.equals(short, true) }
    }

    private fun notificationsEnabled(): Boolean {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        return nm.areNotificationsEnabled()
    }

    private fun openOverlaySettings() {
        val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        if (!tryStart(i)) {
            if (!tryStart(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))) {
                Toast.makeText(this, R.string.msg_overlay_needed, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openNotificationSettings() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
            return
        }
        val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        if (!tryStart(i)) {
            Toast.makeText(this, R.string.msg_notif_settings, Toast.LENGTH_LONG).show()
        }
    }

    private fun openAccessibilitySettings() {
        val i = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        if (!tryStart(i)) Toast.makeText(this, R.string.msg_a11y_off, Toast.LENGTH_LONG).show()
    }

    private fun tryStart(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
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
        countedFor = -1
        permTick = 0
        syncBubble()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        super.onDestroy()
        counter.shutdownNow()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PROJECTION && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, CaptureService::class.java)
            i.putExtra("code", resultCode)
            i.putExtra("data", data)
            startForegroundService(i)
        } else if (requestCode == REQ_OVERLAY) {
            if (Settings.canDrawOverlays(this)) {
                startForegroundService(Intent(this, BubbleService::class.java))
            } else {
                getSharedPreferences(BubbleService.PREFS, MODE_PRIVATE)
                    .edit().putBoolean(BubbleService.KEY_BUBBLE_ON, false).apply()
                swBubble.setCheckedQuietly(false)
                showNote(getString(R.string.msg_overlay_denied))
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra(EXTRA_START_CAPTURE, false) == true) startCaptureIfIdle()
    }

    companion object {
        const val EXTRA_START_CAPTURE = "start_capture"

        private const val REQ_PROJECTION = 100
        private const val REQ_NOTIFICATIONS = 1
        private const val REQ_OVERLAY = 200
    }
}
