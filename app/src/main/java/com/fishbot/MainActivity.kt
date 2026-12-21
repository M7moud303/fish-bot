package com.fishbot

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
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
    private lateinit var tvSavedFpsValue: TextView
    private lateinit var btnRate1: TextView
    private lateinit var btnRate2: TextView
    private lateinit var btnRate5: TextView
    private var selectedSaveRate = 1
    private lateinit var tvNote: TextView
    private lateinit var tvPreviewHint: TextView
    private lateinit var ivPreview: ImageView
    private lateinit var tvStopFinal: TextView
    private lateinit var tvStatFishLast: TextView
    private lateinit var tvStatFishBest: TextView
    private lateinit var tvStatStarsLast: TextView
    private lateinit var tvStatStarsBest: TextView
    private lateinit var tvStatDepthLast: TextView
    private lateinit var tvStatDepthBest: TextView
    private lateinit var tvStatSessionsLast: TextView
    private lateinit var tvStatSessionsBest: TextView

    private lateinit var tvBubbleRemove: TextView
    private lateinit var tvCatchLimit: TextView
    private lateinit var btnCatchMinus: TextView
    private lateinit var btnCatchPlus: TextView
    private lateinit var tvCatchProgress: TextView
    private lateinit var catchTableRows: LinearLayout
    private lateinit var tvLiveFps: TextView
    private lateinit var tvLiveSize: TextView
    private lateinit var tvLiveCost: TextView
    private lateinit var tvLiveSaved: TextView
    private lateinit var tvLiveSaveRate: TextView
    private lateinit var backdrop: BackdropView

    /** Fish the bot may catch this session; 10 at the start, 20 fully upgraded. */
    private var catchLimit = BotConfig.MIN_CATCH_LIMIT
    private var limitNoted = false

    private var seenErrorAt = 0L
    private var seenFrameAt = 0L
    private var pendingRecord = false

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
        tvSavedFpsValue = findViewById(R.id.tvSavedFpsValue)
        btnRate1 = findViewById(R.id.btnRate1)
        btnRate2 = findViewById(R.id.btnRate2)
        btnRate5 = findViewById(R.id.btnRate5)
        selectedSaveRate = when (BotConfigLoader.load(this).frameSaveEveryMs) {
            in 0L..300L -> 5
            in 301L..750L -> 2
            else -> 1
        }
        updateSaveRateButtons()
        btnRate1.setOnClickListener { setSaveRate(1) }
        btnRate2.setOnClickListener { setSaveRate(2) }
        btnRate5.setOnClickListener { setSaveRate(5) }
        tvNote = findViewById(R.id.tvNote)
        tvPreviewHint = findViewById(R.id.tvPreviewHint)
        ivPreview = findViewById(R.id.ivPreview)
        tvStopFinal = findViewById(R.id.tvStopFinal)
        tvStatFishLast = findViewById(R.id.tvStatFishLast)
        tvStatFishBest = findViewById(R.id.tvStatFishBest)
        tvStatStarsLast = findViewById(R.id.tvStatStarsLast)
        tvStatStarsBest = findViewById(R.id.tvStatStarsBest)
        tvStatDepthLast = findViewById(R.id.tvStatDepthLast)
        tvStatDepthBest = findViewById(R.id.tvStatDepthBest)
        tvStatSessionsLast = findViewById(R.id.tvStatSessionsLast)
        tvStatSessionsBest = findViewById(R.id.tvStatSessionsBest)

        tvBubbleRemove = findViewById(R.id.tvBubbleRemove)
        tvCatchLimit = findViewById(R.id.tvCatchLimit)
        btnCatchMinus = findViewById(R.id.btnCatchMinus)
        btnCatchPlus = findViewById(R.id.btnCatchPlus)
        tvCatchProgress = findViewById(R.id.tvCatchProgress)
        catchTableRows = findViewById(R.id.catchTableRows)
        tvLiveFps = findViewById(R.id.tvLiveFps)
        tvLiveSize = findViewById(R.id.tvLiveSize)
        tvLiveCost = findViewById(R.id.tvLiveCost)
        tvLiveSaved = findViewById(R.id.tvLiveSaved)
        tvLiveSaveRate = findViewById(R.id.tvLiveSaveRate)
        backdrop = findViewById(R.id.bgGlow)

        catchLimit = BotConfigLoader.load(this).catchLimit
            .coerceIn(BotConfig.MIN_CATCH_LIMIT, BotConfig.MAX_CATCH_LIMIT)
        CaptureService.loadCatchLimit(this)
        renderCatchLimit()
        renderCatchTable()
        btnCatchMinus.setOnClickListener { changeCatchLimit(-1) }
        btnCatchPlus.setOnClickListener { changeCatchLimit(1) }
        tvBubbleRemove.setOnClickListener { removeBubbleFromScreen() }

        // One button, three states: start, pause, resume. It never frees the projection;
        // that is the separate red line below it.
        btnPrimary.setOnClickListener {
            when {
                !CaptureService.running -> requestProjection()
                CaptureService.paused -> {
                    CaptureService.resume()
                    showNote(getString(R.string.msg_resumed))
                }
                else -> {
                    CaptureService.pause()
                    showNote(getString(R.string.msg_paused))
                }
            }
            refresh()
        }

        tvStopFinal.setOnClickListener {
            stopService(Intent(this, CaptureService::class.java))
            showNote(getString(R.string.msg_stopped_final))
            refresh()
        }

        applyGlass()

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
        val paused = CaptureService.paused

        tvStateValue.text = getString(
            when {
                !running -> R.string.state_stopped
                paused -> R.string.state_paused
                else -> R.string.state_running
            }
        )
        tvStateValue.setTextColor(
            getColor(
                when {
                    !running -> R.color.secondary
                    paused -> R.color.orange
                    else -> R.color.green
                }
            )
        )

        val fpsText =
            if (running) String.format(Locale.US, "%.1f", CaptureService.measuredCaptureRate())
            else "0.0"
        val saveRateText = String.format(Locale.US, "%.1f", CaptureService.measuredSaveRate())
        val sizeText =
            if (CaptureService.frameWidth > 0 && CaptureService.frameHeight > 0)
                "${CaptureService.frameWidth}×${CaptureService.frameHeight}"
            else getString(R.string.value_none)
        val costText =
            if (running && CaptureService.costMs > 0) "${CaptureService.costMs} ms"
            else getString(R.string.value_none)
        val savedText = CaptureService.savedFrames.toString()

        // The same live numbers appear twice on purpose: once in the state card, once in the
        // statistics card beside the last-session and best values.
        tvFpsValue.text = fpsText
        tvSavedFpsValue.text = saveRateText
        tvSizeValue.text = sizeText
        tvCostValue.text = costText
        tvSavedValue.text = savedText

        tvLiveFps.text = fpsText
        tvLiveSaveRate.text = saveRateText
        tvLiveSize.text = sizeText
        tvLiveCost.text = costText
        tvLiveSaved.text = savedText

        updateSaveRateButtons()
        refreshCatchLimit(running)

        btnPrimary.setText(
            when {
                !running -> R.string.start_capture
                paused -> R.string.resume_capture
                else -> R.string.pause_capture
            }
        )
        btnPrimary.setBackgroundResource(
            when {
                !running -> R.drawable.bg_pill
                paused -> R.drawable.bg_pill_resume
                else -> R.drawable.bg_pill_stop
            }
        )
        tvStopFinal.visibility = if (running) View.VISIBLE else View.GONE
        swRecord.setCheckedQuietly(recording)
        refreshStats()
        reportRecordingEvents(recording)

        refreshFrameCount()
        // The backdrop follows the state: neutral idle, warm red capturing, amber paused.
        backdrop.state = when {
            !running -> BackdropView.IDLE
            paused -> BackdropView.PAUSED
            else -> BackdropView.CAPTURING
        }

        tvBubbleRemove.visibility =
            if (getSharedPreferences(BubbleService.PREFS, MODE_PRIVATE)
                    .getBoolean(BubbleService.KEY_BUBBLE_ON, false)
            ) View.VISIBLE else View.GONE

        // Permission state changes rarely; reading it every fifth tick keeps the
        // one-second refresh off the content provider.
        if (permTick++ % 5 == 0) {
            refreshPermissions()
            syncBubble()
        }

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

    /**
     * The record button always does something: with capture off it starts capture and turns
     * recording on as soon as consent lands, with capture paused it resumes, otherwise it
     * flips the flag. Every path ends with a note, so it is never silently dead.
     */
    private fun toggleRecording() {
        if (!CaptureService.running) {
            pendingRecord = true
            showNote(getString(R.string.msg_rec_starting))
            requestProjection()
            refresh()
            return
        }
        if (CaptureService.paused) CaptureService.resume()
        val on = CaptureService.toggleRecording()
        showNote(
            if (on) getString(R.string.msg_rec_on)
            else getString(R.string.msg_rec_off, CaptureService.savedFrames)
        )
        refresh()
    }

    private fun setSaveRate(rate: Int) {
        if (!CaptureService.setImageSaveRate(this, rate)) {
            Toast.makeText(this, R.string.save_rate_failed, Toast.LENGTH_LONG).show()
            return
        }
        selectedSaveRate = rate
        updateSaveRateButtons()
        Toast.makeText(this, R.string.save_rate_saved, Toast.LENGTH_SHORT).show()
    }

    private fun updateSaveRateButtons() {
        if (!::btnRate1.isInitialized) return
        btnRate1.setBackgroundResource(if (selectedSaveRate == 1) R.drawable.bg_rate_selected else R.drawable.bg_rate_unselected)
        btnRate2.setBackgroundResource(if (selectedSaveRate == 2) R.drawable.bg_rate_selected else R.drawable.bg_rate_unselected)
        btnRate5.setBackgroundResource(if (selectedSaveRate == 5) R.drawable.bg_rate_selected else R.drawable.bg_rate_unselected)
    }

    /** Surfaces what the recording path did: a saved frame, or the exact reason it failed. */
    private fun reportRecordingEvents(recording: Boolean) {
        val errAt = CaptureService.lastErrorAt
        if (errAt != 0L && errAt != seenErrorAt && CaptureService.lastError.isNotEmpty()) {
            seenErrorAt = errAt
            showNote(CaptureService.lastError)
        }
        val frameAt = CaptureService.lastFrameAt
        if (frameAt != 0L && frameAt != seenFrameAt) {
            seenFrameAt = frameAt
            // One confirmation per recording run, not a note flickering every second.
            if (recording && CaptureService.savedFrames <= 1) {
                showNote(getString(R.string.msg_frame_saved, CaptureService.lastFrameName))
            }
        }
    }

    /** Last-session and best-ever numbers, read from disk so they survive a restart. */
    private fun refreshStats() {
        val last = SessionStats.last(this)
        val best = SessionStats.best(this)
        tvStatFishLast.text = last.fish.toString()
        tvStatFishBest.text = best.fish.toString()
        tvStatStarsLast.text = last.stars.toString()
        tvStatStarsBest.text = best.stars.toString()
        tvStatDepthLast.text = getString(R.string.value_meters, last.depth)
        tvStatDepthBest.text = getString(R.string.value_meters, best.depth)
        tvStatSessionsLast.text = "1"
        tvStatSessionsBest.text = SessionStats.sessions(this).toString()
    }

    /** Frosted glass: a deep real blur of the soft backdrop on API 31+, a plain gradient below. */
    private fun applyGlass() {
        val view = findViewById<View>(R.id.bgGlow)
        if (Build.VERSION.SDK_INT >= 31) {
            val r = 56f * resources.displayMetrics.density
            view.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
            // Slightly larger than the screen so the blurred edge never shows.
            view.scaleX = 1.12f
            view.scaleY = 1.12f
        }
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

    /**
     * Removes the overlay window from the screen for good: the service stops and its saved choice
     * is cleared, so nothing brings it back on its own. The switch above is the way to return it.
     */
    private fun removeBubbleFromScreen() {
        getSharedPreferences(BubbleService.PREFS, MODE_PRIVATE)
            .edit()
            .putBoolean(BubbleService.KEY_BUBBLE_ON, false)
            .putBoolean(BubbleService.KEY_EXPANDED, false)
            .apply()
        stopService(Intent(this, BubbleService::class.java))
        swBubble.setCheckedQuietly(false)
        tvBubbleRemove.visibility = View.GONE
        showNote(getString(R.string.msg_bubble_removed))
    }

    /** Steps the catch limit by [delta], saves it, and applies it to the running capture at once. */
    private fun changeCatchLimit(delta: Int) {
        val next = (catchLimit + delta).coerceIn(BotConfig.MIN_CATCH_LIMIT, BotConfig.MAX_CATCH_LIMIT)
        if (next == catchLimit) return
        if (!CaptureService.setCatchLimit(this, next)) {
            Toast.makeText(this, R.string.catch_limit_failed, Toast.LENGTH_LONG).show()
            return
        }
        catchLimit = next
        limitNoted = false
        renderCatchLimit()
        renderCatchTable()
        showNote(getString(R.string.catch_limit_saved, next))
        refresh()
    }

    private fun renderCatchLimit() {
        if (!::tvCatchLimit.isInitialized) return
        tvCatchLimit.text = catchLimit.toString()
        btnCatchMinus.alpha = if (catchLimit > BotConfig.MIN_CATCH_LIMIT) 1f else 0.3f
        btnCatchPlus.alpha = if (catchLimit < BotConfig.MAX_CATCH_LIMIT) 1f else 0.3f
    }

    /** The upgrade table, read from assets/catch_limits.json so the numbers stay editable. */
    private fun renderCatchTable() {
        if (!::catchTableRows.isInitialized) return
        catchTableRows.removeAllViews()
        for (row in BotConfigLoader.loadCatchLimits(this)) {
            val current = row.limit == catchLimit
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(16), 0, dp(16), 0)
                minimumHeight = dp(30)
            }
            val upgrades = TextView(this).apply {
                text = row.upgrades.toString()
                textSize = 13f
                setTextColor(getColor(if (current) R.color.orange else R.color.label))
                layoutParams =
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val limit = TextView(this).apply {
                text = row.limit.toString()
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(getColor(if (current) R.color.orange else R.color.secondary))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    dp(90), LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            line.addView(upgrades)
            line.addView(limit)
            catchTableRows.addView(line)
        }
    }

    /** Session progress against the limit, and one note the first time the limit is reached. */
    private fun refreshCatchLimit(running: Boolean) {
        if (!::tvCatchProgress.isInitialized) return
        val caught = CaptureService.catchesThisSession()
        tvCatchProgress.text = getString(R.string.catch_limit_progress, caught, catchLimit)
        val full = running && CaptureService.limitReached()
        tvCatchProgress.setTextColor(getColor(if (full) R.color.orange else R.color.secondary))
        if (full && !limitNoted) {
            limitNoted = true
            showNote(getString(R.string.catch_limit_reached, catchLimit))
        } else if (!full) {
            limitNoted = false
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
            if (pendingRecord) {
                pendingRecord = false
                CaptureService.startRecording()
                showNote(getString(R.string.msg_rec_on))
            }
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
