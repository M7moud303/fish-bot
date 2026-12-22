package com.fishbot

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import dev.glasskit.GlassSwitch
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var btnPrimary: Button
    private lateinit var pageHeader: View
    private lateinit var topFade: TopFade
    private lateinit var mainScrollView: android.widget.ScrollView
    private lateinit var tvLargeTitle: TextView
    private lateinit var tvTagline: TextView
    private lateinit var configRows: LinearLayout
    private lateinit var tvCatchLimitTitle: TextView
    private lateinit var tvSaveRateTitle: TextView
    private lateinit var swRecord: GlassSwitch
    private lateinit var swBubble: GlassSwitch
    private lateinit var rowBubble: View
    private lateinit var tvBubbleSub: TextView
    private lateinit var swAuto: GlassSwitch
    private lateinit var rowAuto: View
    private lateinit var tvAutoSub: TextView
    private lateinit var rowRecord: View
    private lateinit var rowGallery: View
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
    private lateinit var btnRate5s: TextView
    private lateinit var btnRate3s: TextView
    private lateinit var btnRate2s: TextView
    private lateinit var btnRate1s: TextView
    private lateinit var btnRateHalf: TextView
    private var selectedSaveIntervalMs = 3000L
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
    private var backdrop: BackdropView? = null

    /** Fish the bot may catch this session; 10 at the start, 20 fully upgraded. */
    private var catchLimit = BotConfig.MIN_CATCH_LIMIT
    private var catchLimitIsDefault = true
    private var limitNoted = false

    private var seenErrorAt = 0L
    private var seenFrameAt = 0L
    private var pendingRecord = false
    private var autoConsent = false

    private val handler = Handler(Looper.getMainLooper())
    private val counter = Executors.newSingleThreadExecutor()
    private var noteUntil = 0L
    private var permTick = 0
    private var countedFor = -1
    private var lastPreviewStamp = 0L
    private var previewLoading = false
    private var renderedSaveInterval = -1L
    private val buttonLocation = IntArray(2)
    private val scrollLocation = IntArray(2)
    private val glowTargetLocation = IntArray(2)
    private val glowBackdropLocation = IntArray(2)

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    private data class EditableSetting(
        val key: String,
        val titleRes: Int,
        val value: Double,
        val decimal: Boolean = false,
        val unit: String = ""
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        BotConfigLoader.ensureCurrentConfig(this)
        CaptureService.applySaveIntervalFromConfig(this)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }

        btnPrimary = findViewById(R.id.btnPrimary)
        tvLargeTitle = findViewById(R.id.tvLargeTitle)
        tvTagline = findViewById(R.id.tvTagline)
        pageHeader = findViewById(R.id.pageHeader)
        topFade = findViewById(R.id.topFade)
        mainScrollView = findViewById(R.id.mainScrollView)
        mainScrollView.background = ObsidianBackdrop()
        configRows = findViewById(R.id.configRows)
        tvCatchLimitTitle = findViewById(R.id.tvCatchLimitTitle)
        tvSaveRateTitle = findViewById(R.id.tvSaveRateTitle)
        swRecord = findViewById(R.id.swRecord)
        swBubble = findViewById(R.id.swBubble)
        rowBubble = findViewById(R.id.rowBubble)
        tvBubbleSub = findViewById(R.id.tvBubbleSub)
        swAuto = findViewById(R.id.swAuto)
        rowAuto = findViewById(R.id.rowAuto)
        tvAutoSub = findViewById(R.id.tvAutoSub)
        rowRecord = findViewById(R.id.rowRecord)
        rowGallery = findViewById(R.id.rowGallery)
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
        btnRate5s = findViewById(R.id.btnRate5s)
        btnRate3s = findViewById(R.id.btnRate3s)
        btnRate2s = findViewById(R.id.btnRate2s)
        btnRate1s = findViewById(R.id.btnRate1s)
        btnRateHalf = findViewById(R.id.btnRateHalf)
        selectedSaveIntervalMs = BotConfigLoader.load(this).frameSaveEveryMs
            .coerceIn(500L, 5000L)
        updateSaveRateButtons()
        btnRate5s.setOnClickListener { setSaveInterval(5000L) }
        btnRate3s.setOnClickListener { setSaveInterval(3000L) }
        btnRate2s.setOnClickListener { setSaveInterval(2000L) }
        btnRate1s.setOnClickListener { setSaveInterval(1000L) }
        btnRateHalf.setOnClickListener { setSaveInterval(500L) }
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
        backdrop = null // the page-wide halo is gone: the only wash left is the bottom fog

        catchLimit = BotConfigLoader.load(this).catchLimit
            .coerceIn(BotConfig.MIN_CATCH_LIMIT, BotConfig.MAX_CATCH_LIMIT)
        catchLimitIsDefault = BotConfigLoader.isSettingDefault(this, "catchLimit")
        // The active game profile is what every other part of the page reads.
        GameProfiles.load(this)
        CaptureService.loadCatchLimit(this)
        renderCatchLimit()
        renderCatchTable()
        renderConfigSettings()
        btnCatchMinus.setOnClickListener { changeCatchLimit(-1) }
        btnCatchPlus.setOnClickListener { changeCatchLimit(1) }
        tvBubbleRemove.setOnClickListener { removeBubbleFromScreen() }

        btnPrimary.setOnClickListener { performPrimaryAction() }
        // The settings page always has one way back, in the header, whatever else is on it.
        run {
            val backToHome = Button(this).apply {
                text = "‹ الرئيسية"
                textSize = 13f
                setTextColor(getColor(dev.glasskit.R.color.accent_light))
                setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
                minWidth = 0
                minHeight = 0
                layoutParams = android.widget.LinearLayout.LayoutParams(dp(120), dp(38))
                setOnClickListener { finish() }
            }
            (pageHeader as? android.widget.LinearLayout)?.addView(backToHome, 0)
        }
        // Pure black, no bar and no strip: scrolling only shrinks 303 and tightens the pill under
        // it, the way Settings collapses its title. The page keeps clear of the header by padding
        // its content by the header's own height.
        mainScrollView.setOnScrollChangeListener { _, _, _, _, _ -> onPageScroll() }
        mainScrollView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> onPageScroll() }
        pageHeader.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            // The fade runs from the top edge to a little past the pill, so the pill sits on
            // solid black and the fade finishes below it, never across a row it is resting on.
            // Solid from the top edge to the pill's bottom, then a short dissolve: the band hugs
            // 303 and the pill instead of eating the page. The tail is smooth rather than a stop,
            // so a card edge landing inside it still emerges softly.
            val pillBottom = btnPrimary.bottom + dp(4)
            // A short tail, not a long one: a heading is either clear of the band or behind it,
            // never half dissolved the way he saw it.
            val band = pillBottom + dp(6)
            if (topFade.layoutParams?.height != band) {
                topFade.layoutParams = topFade.layoutParams.apply { height = band }
            }
            topFade.opaqueUntil = (pillBottom.toFloat() / band.toFloat()).coerceIn(0.05f, 0.95f)
            // The page clears the whole band, not just the header: the first card must start
            // below the fade's tail, so no heading is ever half dissolved at rest.
            val clear = band + dp(6)
            val content = mainScrollView.getChildAt(0)
            if (content != null && content.paddingTop != clear) {
                content.setPadding(
                    content.paddingLeft, clear,
                    content.paddingRight, content.paddingBottom
                )
            }
            onPageScroll()
        }
        btnPrimary.post { updateGlowCenter() }
        pageHeader.post { onPageScroll() }

        tvStopFinal.setOnClickListener {
            stopService(Intent(this, CaptureService::class.java))
            showNote(getString(R.string.msg_stopped_final))
            refresh()
        }

        swRecord.onCheckedChange { toggleRecording() }
        findViewById<LinearLayout>(R.id.eventsSection).let { section ->
            EventsSection(this).bind(section)
        }

        swBubble.onCheckedChange { wanted -> toggleBubble(wanted) }
        applyBubbleGate()
        rowBubble.setOnClickListener { toggleBubble(!swBubble.isChecked) }
        swAuto.setCheckedQuietly(AutoRecord.autoEnabled(this))
        renderAutoRow()
        swAuto.onCheckedChange { wanted -> setAuto(wanted) }
        rowAuto.setOnClickListener { setAuto(!AutoRecord.autoEnabled(this)) }
        rowRecord.setOnClickListener { toggleRecording() }
        rowGallery.setOnClickListener { startActivity(Intent(this, GalleryActivity::class.java)) }
        findViewById<View>(R.id.rowTree).setOnClickListener {
            startActivity(
                Intent(this, BrowseActivity::class.java)
                    .putExtra(BrowseActivity.EXTRA_LEVEL, BrowseActivity.LEVEL_TREE)
            )
        }
        rowA11y.setOnClickListener { openAccessibilitySettings() }
        rowOverlay.setOnClickListener { openOverlaySettings() }
        rowNotif.setOnClickListener { openNotificationSettings() }

        if (!SafetyCheck.passed(this, SafetyCheck.buildTag(this))) {
            SafetyCheck.run(this, SafetyCheck.buildTag(this))
        }
        if (SafetyGuard.safeMode(this)) showNote("الوضع الآمن: " + SafetyGuard.safeReason(this))

        if (intent?.getBooleanExtra(EXTRA_AUTO_CONSENT, false) == true) autoConsent = true
        if (intent?.getBooleanExtra(EXTRA_START_CAPTURE, false) == true) startCaptureIfIdle()

        refresh()
    }

    /**
     * Draws behind the status bar and around the camera cutout, so that strip is the page colour
     * itself instead of a separate band, and pads the header and the page by the real insets.
     */
    private fun setupEdgeToEdge() {
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                // Immersive: no status bar, and a swipe brings it back for a moment without
                // leaving the page permanently shifted.
                hide(android.view.WindowInsets.Type.statusBars())
                systemBarsBehavior =
                    android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
        val content = findViewById<View>(android.R.id.content)
        val scroll = findViewById<View>(R.id.mainScrollView)
        val header = findViewById<View>(R.id.pageHeader)
        content.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                top = insets.getInsets(
                    android.view.WindowInsets.Type.statusBars() or
                        android.view.WindowInsets.Type.displayCutout()
                ).top
                bottom = insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            header.setPadding(
                header.paddingLeft, dp(12) + top, header.paddingRight, header.paddingBottom
            )
            scroll.setPadding(scroll.paddingLeft, top, scroll.paddingRight, bottom)
            insets
        }
        content.requestApplyInsets()
    }

    private fun requestProjection() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION)
    }

    private fun performPrimaryAction() {
        if (SafetyGuard.safeMode(this)) {
            // Safe mode is cleared only by a check that actually passes, never by a tap alone.
            val result = SafetyCheck.run(this, SafetyCheck.buildTag(this))
            if (result.passed) {
                SafetyGuard.exitSafeMode(this)
                showNote("الوضع الآمن اتشال — الفحص عدّى. جرّب تبدأ تاني")
            } else {
                showNote("مش هبدأ: " + (result.failures.firstOrNull() ?: "فحص الأمان مش عدّى"))
            }
            refresh()
            return
        }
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
                    !running -> dev.glasskit.R.color.secondary
                    paused -> dev.glasskit.R.color.orange
                    else -> dev.glasskit.R.color.green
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
        // A row with nothing to say does not appear: a dash is not information.
        showRow(tvSizeValue, sizeText != getString(R.string.value_none))
        showRow(tvCostValue, costText != getString(R.string.value_none))
        tvSavedValue.text = savedText

        tvLiveFps.text = fpsText
        tvLiveSaveRate.text = saveRateText
        tvLiveSize.text = sizeText
        tvLiveCost.text = costText
        tvLiveSaved.text = savedText

        updateSaveRateButtons()
        refreshCatchLimit(running)

        val actionText = when {
            !running -> R.string.start_capture
            paused -> R.string.resume_capture
            else -> R.string.pause_capture
        }
        // The capture control is this page's primary action: filled when it is the thing to press,
        // quieter once it is running and the press means pause.
        val actionBackground = when {
            !running -> com.fishbot.R.drawable.bg_primary
            paused -> dev.glasskit.R.drawable.bg_pill_resume
            else -> dev.glasskit.R.drawable.bg_pill_stop
        }
        val actionColor = when {
            !running -> dev.glasskit.R.color.bg
            paused -> dev.glasskit.R.color.cyan
            else -> dev.glasskit.R.color.rose
        }
        btnPrimary.setText(actionText)
        btnPrimary.setBackgroundResource(actionBackground)
        btnPrimary.setTextColor(getColor(actionColor))
        tvStopFinal.visibility = if (running) View.VISIBLE else View.GONE
        swRecord.setCheckedQuietly(recording)
        refreshStats()
        reportRecordingEvents(recording)

        refreshFrameCount()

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

        // Live preview: decoding happens on the worker thread, never on the frame the UI draws.
        if (running) {
            val file = File(filesDir, "last.jpg")
            val stamp = file.lastModified()
            if (stamp != 0L && stamp != lastPreviewStamp && !previewLoading) {
                lastPreviewStamp = stamp
                previewLoading = true
                counter.execute {
                    val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                    runOnUiThread {
                        previewLoading = false
                        if (bitmap != null) {
                            ivPreview.setImageBitmap(bitmap)
                            tvPreviewHint.visibility = View.GONE
                        }
                    }
                }
            }
        } else {
            lastPreviewStamp = 0L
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

    private fun setSaveInterval(intervalMs: Long) {
        if (!CaptureService.setImageSaveInterval(this, intervalMs)) {
            Toast.makeText(this, R.string.save_rate_failed, Toast.LENGTH_LONG).show()
            return
        }
        selectedSaveIntervalMs = intervalMs
        updateSaveRateButtons()
        Toast.makeText(this, R.string.save_rate_saved, Toast.LENGTH_SHORT).show()
    }

    private fun updateSaveRateButtons() {
        if (!::btnRate5s.isInitialized) return
        if (selectedSaveIntervalMs == renderedSaveInterval) return
        renderedSaveInterval = selectedSaveIntervalMs
        styleRateChip(btnRate5s, selectedSaveIntervalMs == 5000L)
        styleRateChip(btnRate3s, selectedSaveIntervalMs == 3000L)
        styleRateChip(btnRate2s, selectedSaveIntervalMs == 2000L)
        styleRateChip(btnRate1s, selectedSaveIntervalMs == 1000L)
        styleRateChip(btnRateHalf, selectedSaveIntervalMs == 500L)
        val optionRes = when (selectedSaveIntervalMs) {
            5000L -> R.string.save_rate_5s
            3000L -> R.string.save_rate_3s
            2000L -> R.string.save_rate_2s
            1000L -> R.string.save_rate_1s
            else -> R.string.save_rate_2fps
        }
        tvSaveRateTitle.text = "${getString(R.string.save_rate_title)}: ${getString(optionRes)}"
    }

    /** One chip style: the selected one gets the low-alpha blue fill and the light-blue label. */
    private fun styleRateChip(chip: TextView, selected: Boolean) {
        chip.setBackgroundResource(
            if (selected) dev.glasskit.R.drawable.bg_rate_selected else dev.glasskit.R.drawable.bg_rate_unselected
        )
        chip.setTextColor(getColor(if (selected) dev.glasskit.R.color.accent_light else dev.glasskit.R.color.secondary))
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

    /** Keeps the saved-photo count on the gallery row in step with what recording has written. */
    /** Shows or hides a whole row with its value, so an empty figure never holds a slot. */
    private fun showRow(value: TextView, visible: Boolean) {
        val row = value.parent as? View ?: return
        row.visibility = if (visible) View.VISIBLE else View.GONE
    }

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
        catchLimitIsDefault = false
        limitNoted = false
        renderCatchLimit()
        renderCatchTable()
        showNote(getString(R.string.catch_limit_saved, next))
        refresh()
    }

    private fun renderCatchLimit() {
        if (!::tvCatchLimit.isInitialized) return
        val isDefault = catchLimitIsDefault
        tvCatchLimitTitle.text = if (isDefault) {
            getString(R.string.setting_preliminary, getString(R.string.catch_limit_title))
        } else {
            getString(R.string.catch_limit_title)
        }
        tvCatchLimit.text = catchLimit.toString()
        btnCatchMinus.alpha = if (catchLimit > BotConfig.MIN_CATCH_LIMIT) 1f else 0.3f
        btnCatchPlus.alpha = if (catchLimit < BotConfig.MAX_CATCH_LIMIT) 1f else 0.3f
    }

    /** The default upgrade map is a visible estimate; each row can be edited in-app. */
    private fun renderCatchTable() {
        if (!::catchTableRows.isInitialized) return
        catchTableRows.removeAllViews()
        for (row in BotConfigLoader.loadCatchLimits(this)) {
            val current = row.limit == catchLimit
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(18), 0, dp(18), 0)
                minimumHeight = dp(40)
                isClickable = true
                isFocusable = true
                setBackgroundResource(dev.glasskit.R.drawable.bg_row_flat)
                setOnClickListener { editCatchLimitRow(row) }
            }
            val upgrades = TextView(this).apply {
                text = getString(R.string.setting_preliminary, row.upgrades.toString())
                textSize = 12f
                setTextColor(getColor(if (current) dev.glasskit.R.color.label else dev.glasskit.R.color.secondary))
                layoutParams =
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val limit = TextView(this).apply {
                text = if (row.edited) row.limit.toString()
                else getString(R.string.setting_preliminary, row.limit.toString())
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(getColor(if (current) dev.glasskit.R.color.label else dev.glasskit.R.color.secondary))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    dp(110), LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            line.addView(upgrades)
            line.addView(limit)
            catchTableRows.addView(line)
        }
    }

    private fun editCatchLimitRow(row: CatchLimitRow) {
        val levelInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(row.upgrades.toString())
            setSingleLine(true)
        }
        val limitInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(row.limit.toString())
            setSingleLine(true)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.setting_upgrade_count)
                setTextColor(getColor(dev.glasskit.R.color.secondary))
            })
            addView(levelInput)
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.setting_catch_limit_value)
                setTextColor(getColor(dev.glasskit.R.color.secondary))
            })
            addView(limitInput)
        }
        val dialogTitle = getString(R.string.setting_catch_limit_dialog)
        val labeledTitle = if (row.edited) dialogTitle
        else getString(R.string.setting_preliminary, dialogTitle)
        val dialog = AlertDialog.Builder(this)
            .setTitle(labeledTitle)
            .setView(content)
            .setPositiveButton(R.string.setting_dialog_save, null)
            .setNegativeButton(R.string.setting_dialog_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val upgrades = levelInput.text.toString().trim().toIntOrNull()
                val limit = limitInput.text.toString().trim().toIntOrNull()
                if (upgrades == null || limit == null ||
                    !BotConfigLoader.setCatchLimitRow(this, row.upgrades, upgrades, limit)
                ) {
                    Toast.makeText(this, R.string.settings_invalid, Toast.LENGTH_LONG).show()
                } else {
                    renderCatchTable()
                    showNote(getString(R.string.settings_saved))
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun renderConfigSettings() {
        if (!::configRows.isInitialized) return
        configRows.removeAllViews()
        val config = BotConfigLoader.load(this)
        // One plain line so the numbers are not a mystery: the bot tunes them itself.
        val note = TextView(this).apply {
            text = getString(R.string.settings_auto_note)
            textSize = 12f
            setTextColor(getColor(dev.glasskit.R.color.secondary))
            setPadding(0, 0, 0, dp(6))
        }
        configRows.addView(note)
        // Only engine tuning lives here. Event numbers are read from the screen at run time, so
        // nothing about an event is typed in by hand.
        val entries = listOf(
            EditableSetting("tapDurationMs", R.string.setting_tap_duration, config.tapDurationMs.toDouble()),
            EditableSetting("swipeDurationMs", R.string.setting_swipe_duration, config.swipeDurationMs.toDouble()),
            EditableSetting("matchThreshold", R.string.setting_match_threshold, config.matchThreshold, decimal = true)
        )
        entries.forEach { entry ->
            val isDefault = BotConfigLoader.isSettingDefault(this, entry.key)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(18), dp(10), dp(18), dp(10))
                minimumHeight = dp(54)
                isClickable = true
                isFocusable = true
                setBackgroundResource(dev.glasskit.R.drawable.bg_row)
                contentDescription = getString(entry.titleRes)
                setOnClickListener { editConfigSetting(entry) }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(54)
                ).apply { topMargin = dp(8) }
            }
            val title = TextView(this).apply {
                text = if (isDefault) getString(R.string.setting_preliminary, getString(entry.titleRes))
                else getString(entry.titleRes)
                textSize = 14f
                setTextColor(getColor(if (isDefault) dev.glasskit.R.color.secondary else dev.glasskit.R.color.label))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val valueText = TextView(this).apply {
                text = formatSettingValue(entry)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(getColor(if (isDefault) dev.glasskit.R.color.secondary else dev.glasskit.R.color.label))
            }
            row.addView(title)
            row.addView(valueText)
            configRows.addView(row)
        }
    }

    private fun formatSettingValue(entry: EditableSetting): String {
        val value = if (entry.decimal) String.format(Locale.US, "%.2f", entry.value)
        else entry.value.toLong().toString()
        return value + entry.unit
    }

    private fun editConfigSetting(entry: EditableSetting) {
        val input = EditText(this).apply {
            inputType = if (entry.decimal) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            else InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setText(if (entry.decimal) String.format(Locale.US, "%.2f", entry.value) else entry.value.toLong().toString())
            setSelection(text.length)
        }
        val dialogTitle = if (BotConfigLoader.isSettingDefault(this, entry.key)) {
            getString(R.string.setting_preliminary, getString(entry.titleRes))
        } else {
            getString(entry.titleRes)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(dialogTitle)
            .setView(input)
            .setPositiveButton(R.string.setting_dialog_save, null)
            .setNegativeButton(R.string.setting_dialog_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val raw = input.text.toString().trim().replace(',', '.')
                val value = raw.toDoubleOrNull()
                if (value == null || !BotConfigLoader.setNumericSetting(this, entry.key, value)) {
                    Toast.makeText(this, R.string.settings_invalid, Toast.LENGTH_LONG).show()
                } else {
                    renderConfigSettings()
                    showNote(getString(R.string.settings_saved))
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    /** Session progress against the limit, and one note the first time the limit is reached. */
    private fun refreshCatchLimit(running: Boolean) {
        if (!::tvCatchProgress.isInitialized) return
        val caught = CaptureService.catchesThisSession()
        val limitLabel = if (catchLimitIsDefault) {
            getString(R.string.setting_preliminary, catchLimit.toString())
        } else {
            catchLimit.toString()
        }
        tvCatchProgress.text = getString(R.string.catch_limit_progress, caught, limitLabel)
        val full = running && CaptureService.limitReached()
        tvCatchProgress.setTextColor(getColor(if (full) dev.glasskit.R.color.orange else dev.glasskit.R.color.secondary))
        if (full && !limitNoted) {
            limitNoted = true
            showNote(getString(R.string.catch_limit_reached, limitLabel))
        } else if (!full) {
            limitNoted = false
        }
    }

    /**
     * Exactly one capture pill is on screen: the in-page one at the top of the page, and the
     * floating one only once the in-page button has scrolled away. The change fades in and out.
     */
    /**
     * The collapsing title. There is no bar behind it: 303 simply shrinks in place and the pill
     * rises to sit under it as the page moves, and everything comes back the moment the page is
     * at the top again. Nothing is drawn behind them, so no surface can ever stack up.
     */
    private fun onPageScroll() {
        if (!::tvLargeTitle.isInitialized || !::btnPrimary.isInitialized) return
        val distance = dp(96).toFloat().coerceAtLeast(1f)
        val progress = (mainScrollView.scrollY / distance).coerceIn(0f, 1f)
        val scale = 1f - 0.45f * progress
        tvLargeTitle.pivotX = tvLargeTitle.width / 2f
        tvLargeTitle.pivotY = 0f
        tvLargeTitle.scaleX = scale
        tvLargeTitle.scaleY = scale
        if (::tvTagline.isInitialized) tvTagline.alpha = 1f - progress
        val lift = tvLargeTitle.height * (1f - scale)
        btnPrimary.translationY = -lift
        tvStopFinal.translationY = -lift
        tvNote.translationY = -lift
    }

    /** Nothing glows over the page any more; the bottom fog is the only gradient on it. */
    private fun updateGlowCenter() {
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** Turns the floating bubble on or off, asking for the overlay permission the first time. */
    /** Automatic recording is his decision, so the row states which way it is set, in words. */
    private fun renderAutoRow() {
        val on = AutoRecord.autoEnabled(this)
        swAuto.setCheckedQuietly(on)
        tvAutoSub.text = getString(if (on) R.string.row_auto_on else R.string.row_auto_off)
    }

    private fun setAuto(want: Boolean) {
        AutoRecord.setAutoEnabled(this, want)
        renderAutoRow()
        if (want) {
            val game = AutoRecord.gamePackage(this)
            showNote(
                if (game.isBlank()) "التسجيل التلقائي اتفعّل — بس اللعبة لسه مش معروفة"
                else "التسجيل التلقائي اتفعّل على $game"
            )
        } else {
            showNote("التسجيل التلقائي اتقفل")
        }
        refresh()
    }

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
        startServiceSafely(Intent(this, BubbleService::class.java))
    }

    /**
     * The bubble needs accessibility and the overlay permission to be of any use, so it is held off
     * and disabled until both are granted, with the reason on the row.
     */
    private fun applyBubbleGate() {
        val a11y = isAccessibilityEnabled()
        val overlay = Settings.canDrawOverlays(this)
        val blocked = !a11y || !overlay
        swBubble.isEnabled = !blocked
        rowBubble.alpha = if (blocked) 0.55f else 1f
        if (!blocked) {
            tvBubbleSub.text = getString(R.string.row_bubble_sub)
            return
        }
        swBubble.setCheckedQuietly(false)
        getSharedPreferences(BubbleService.PREFS, MODE_PRIVATE)
            .edit().putBoolean(BubbleService.KEY_BUBBLE_ON, false).apply()
        stopService(Intent(this, BubbleService::class.java))
        tvBubbleSub.text = when {
            !a11y && !overlay -> "محتاج خدمة Accessibility والظهور فوق التطبيقات"
            !a11y -> "محتاج خدمة Accessibility الأول"
            else -> "محتاج صلاحية الظهور فوق التطبيقات"
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        if (FishAccessibilityService.isConnected) return true
        val expected = "$packageName/${FishAccessibilityService::class.java.name}"
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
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
            startServiceSafely(Intent(this, BubbleService::class.java))
        }
        swBubble.setCheckedQuietly(true)
    }

    /** Short line under the primary button that clears itself after a few seconds. */
    private fun showNote(msg: String) {
        tvNote.text = msg
        tvNote.visibility = View.VISIBLE
        noteUntil = System.currentTimeMillis() + 5000
    }


    /** One row per permission, showing whether it is granted right now. */
    private fun refreshPermissions() {
        val a11y = accessibilityEnabled()
        tvA11yValue.text = getString(if (a11y) R.string.perm_on else R.string.perm_off)
        tvA11yValue.setTextColor(getColor(if (a11y) dev.glasskit.R.color.green else dev.glasskit.R.color.orange))

        val overlay = Settings.canDrawOverlays(this)
        tvOverlayValue.text = getString(if (overlay) R.string.perm_on else R.string.perm_off)
        tvOverlayValue.setTextColor(getColor(if (overlay) dev.glasskit.R.color.green else dev.glasskit.R.color.orange))

        val notif = notificationsEnabled()
        tvNotifValue.text = getString(if (notif) R.string.perm_on else R.string.perm_off)
        tvNotifValue.setTextColor(getColor(if (notif) dev.glasskit.R.color.green else dev.glasskit.R.color.orange))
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
        BubbleService.setAppForeground(true)
        if (CaptureService.running && !Settings.canDrawOverlays(this)) {
            // The bubble cannot appear over the game without this; say so instead of failing silently.
            showNote(getString(R.string.msg_overlay_needed))
        }
        countedFor = -1
        permTick = 0
        syncBubble()
        // Read the permissions again the moment we come back from the system settings, so the row
        // never shows a state from before he granted it.
        refreshPermissions()
        applyBubbleGate()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        BubbleService.setAppForeground(false)
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        counter.shutdownNow()
    }

    /** Starting a service can be refused by the system; a refusal is a sentence, never a crash. */
    private fun startServiceSafely(intent: Intent) {
        val ok = runCatching { startForegroundService(intent) }.isSuccess
        if (!ok) showNote("النظام رفض تشغيل الخدمة — جرّب تاني")
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PROJECTION && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, CaptureService::class.java)
            i.putExtra("code", resultCode)
            i.putExtra("data", data)
            startServiceSafely(i)
            if (pendingRecord) {
                pendingRecord = false
                CaptureService.startRecording()
                showNote(getString(R.string.msg_rec_on))
            }
            if (AutoRecord.awaitingConsent) AutoRecord.onConsentGranted(this)
            finishIfAutoConsent()
        } else if (requestCode == REQ_PROJECTION && AutoRecord.awaitingConsent) {
            // Capture refused: the session still records its taps, and says what it cannot see.
            AutoRecord.onConsentDenied(this)
            finishIfAutoConsent()
        } else if (requestCode == REQ_OVERLAY) {
            if (Settings.canDrawOverlays(this)) {
                startServiceSafely(Intent(this, BubbleService::class.java))
            } else {
                getSharedPreferences(BubbleService.PREFS, MODE_PRIVATE)
                    .edit().putBoolean(BubbleService.KEY_BUBBLE_ON, false).apply()
                swBubble.setCheckedQuietly(false)
                showNote(getString(R.string.msg_overlay_denied))
            }
        }
    }

    /** The app opened itself only to ask for capture, so it closes again after the answer. */
    private fun finishIfAutoConsent() {
        if (!autoConsent) return
        autoConsent = false
        finish()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra(EXTRA_AUTO_CONSENT, false) == true) autoConsent = true
        if (intent?.getBooleanExtra(EXTRA_START_CAPTURE, false) == true) startCaptureIfIdle()
    }

    companion object {
        const val EXTRA_START_CAPTURE = "start_capture"
        const val EXTRA_AUTO_CONSENT = "auto_consent"

        private const val REQ_PROJECTION = 100
        private const val REQ_NOTIFICATIONS = 1
        private const val REQ_OVERLAY = 200
    }
}
