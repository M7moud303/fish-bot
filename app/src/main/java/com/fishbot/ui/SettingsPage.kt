package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.R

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
import com.iosfeel.IosTypography
import com.iosfeel.IosTypography.Style
import android.widget.Toast
import dev.glasskit.GlassSwitch
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

class SettingsPage(
    private val activity: Activity,
    /** What leaving this page means to whoever hosts it: a window closes, or a deck slides back. */
    private val onClose: () -> Unit = { activity.finish() },
    /**
     * What opening the tree page means to whoever hosts it. In the deck the page above this one is
     * a deck page and moves with the same finger; alone, it is a window of its own.
     */
    private val onOpenTree: (() -> Unit)? = null,
    /** The same, for the gallery. */
    private val onOpenGallery: (() -> Unit)? = null
) : android.content.ContextWrapper(activity) {

    // The page is a view, not a window: it asks its host for everything a window used to give it.
    private fun <T : View> findViewById(id: Int): T = pageRoot.findViewById(id)
    private val window get() = activity.window
    private val intent get() = activity.intent
    private val isFinishing get() = activity.isFinishing
    private fun finish() = activity.finish()
    private fun overridePendingTransition(a: Int, b: Int) = activity.overridePendingTransition(a, b)
    private fun runOnUiThread(r: Runnable) = activity.runOnUiThread(r)

    // A page that is built again runs start() again; each run used to add another copy of these
    // listeners to the same views. One set, once.
    private var pinWired = false
    private var scrollWired = false
    private fun startActivityForResult(i: Intent, c: Int) = activity.startActivityForResult(i, c)
    private fun requestPermissions(p: Array<String>, code: Int) = activity.requestPermissions(p, code)

    private lateinit var btnPrimary: Button
    private lateinit var pageHeader: View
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
    private lateinit var iconA11y: View
    private lateinit var iconOverlay: View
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

    private lateinit var pageRoot: android.widget.FrameLayout

    /**
     * The settings 303 card stays where it is while the page moves under it: the card is still in
     * the page's own column, held in place against the scroll, and the rows pass beneath it.
     */
    /** True while this page lives inside the deck, where the deck handles the drag itself. */
    var hostedInDeck: Boolean = false

    private var cardOverlay: android.widget.FrameLayout? = null
    private var underCardFog: EdgeFogView? = null

    private fun pinBanner() {
        val banner = (pageHeader as? android.widget.LinearLayout)
            ?.getChildAt(0) as? android.view.View ?: return
        val density = activity.resources.displayMetrics.density
        val overlay = cardOverlay ?: android.widget.FrameLayout(activity).also {
            cardOverlay = it
            pageRoot.addView(it, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            ))
            underCardFog = EdgeFogView(activity, topEdge = true).also { fog ->
                fog.cornerRadiusPx = Surface.ROW_RADIUS_DP * density
                fog.contentSource = mainScrollView
                // The haze is the card's whole region, edge to edge: the card sits inside it
                // instead of above a strip of it, so the corners of the card are in haze too.
                it.addView(fog, android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    EdgeFogView.regionHeightPx(density, 0, 0)
                ))
            }
        }
        // Lifted out of the column, with a spacer left where it was: the rows pass underneath.
        val parent = banner.parent as? android.view.ViewGroup ?: return
        val index = parent.indexOfChild(banner)
        val lp = banner.layoutParams
        parent.removeView(banner)
        parent.addView(android.view.View(activity).apply { layoutParams = lp }, index, lp)
        val height = lp.height.takeIf { it > 0 } ?: (84 * density).toInt()
        // The card sits where it sat before it was hoisted: at the top of the page's content, below
        // the status bar. A flat 14dp put its rim against the window edge and cut it.
        // The gap above the card is part of the approved page: the card's top edge lands 42dp
        // below the window's top edge whether or not the page carries an inset, so the edge-to-edge
        // setup cannot move it.
        val top = maxOf(mainScrollView.paddingTop, (14 * density).toInt()) + (28 * density).toInt()
        banner.layoutParams = android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT, height
        ).apply {
            topMargin = top
            // The same side margins as every card on this page: the pinned card is inset like the
            // rows under it, not stretched to the glass.
            marginStart = (16 * density).toInt()
            marginEnd = (16 * density).toInt()
        }
        overlay.addView(banner)
        underCardFog?.layoutParams = (underCardFog?.layoutParams as? android.widget.FrameLayout.LayoutParams)
            ?.apply {
                topMargin = 0
                this.height = EdgeFogView.regionHeightPx(density, top, height)
            }
        underCardFog?.cardBottomPx = (top + height).toFloat()
        // The list is clipped to the card's bottom edge: nothing can draw above the card.
        (mainScrollView.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
            lp.topMargin = top + height
            mainScrollView.layoutParams = lp
        }
        if (!pinWired) {
            pinWired = true
            mainScrollView.viewTreeObserver.addOnScrollChangedListener { underCardFog?.refresh(activity) }
        // The first capture, once the page has a size: without it the band has nothing to draw and
        // the row under the card shows through sharp.
        underCardFog?.post { underCardFog?.refresh(activity) }
        // Insets arrive after the page is built: re-place the card when the page's padding settles.
        mainScrollView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            // Same rule as the first placement: the page's top padding plus the gap above the
            // card. Reading the padding alone put the card straight against the screen edge.
            val settled = maxOf(mainScrollView.paddingTop, (14 * density).toInt()) +
                (28 * density).toInt()
            (banner.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let {
                if (it.topMargin != settled) { it.topMargin = settled; banner.layoutParams = it }
            }
            (underCardFog?.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let {
                val wanted = EdgeFogView.regionHeightPx(density, settled, height)
                if (it.topMargin != 0 || it.height != wanted) {
                    it.topMargin = 0
                    it.height = wanted
                    underCardFog?.layoutParams = it
                }
                underCardFog?.cardBottomPx = (settled + height).toFloat()
            }
            underCardFog?.refresh(activity)
        }
        }
    }

    fun start(host: android.view.ViewGroup) {
        pageRoot = android.widget.FrameLayout(activity)
        activity.layoutInflater.inflate(R.layout.activity_main, pageRoot, true)
        host.addView(pageRoot, android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        ))
        // The page's own edge-to-edge setup: the bands at the top and the bottom of the screen are
        // built here, and this call was missing - which is why the bottom band never appeared on
        // this page while home had it.
        setupEdgeToEdge()
        // The trace reports where this page's time goes, slice by slice.
        NavTrace.pageMark("بدأ")
        // A sub-screen goes back to home; an open dialog closes itself first. The registration is
        // kept so it can be removed again when the page goes away.
        backUnregister = Back.install(activity) { backToHome() }
        NavTrace.pageMark("الملف")
        BotConfigLoader.ensureCurrentConfig(this)
        CaptureService.applySaveIntervalFromConfig(this)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }

        btnPrimary = findViewById(R.id.btnPrimary)
        tvLargeTitle = findViewById(R.id.tvLargeTitle)
        tvTagline = findViewById(R.id.tvTagline)
        pageHeader = findViewById(R.id.pageHeader)
        mainScrollView = findViewById(R.id.mainScrollView)
        // The list starts at the card's bottom edge: cut that edge with the card's own curve, so the
        // first row's corners are not squared off by a rectangular boundary - and so the same holds
        // for every row that scrolls up under it.
        (mainScrollView as? com.fishbot.ui.RoundedTopScrollView)?.let { list ->
            list.topRadiusPx = Surface.ROW_RADIUS_DP * resources.displayMetrics.density
            list.topInsetPx = 16 * resources.displayMetrics.density
        }
        AppBackdrop.install(activity)
        // The way back is on the page, not behind a gesture: the same row material as everything
        // else, first in the column, so a swipe is never the only way off this screen.
        (mainScrollView.parent as? android.widget.FrameLayout)?.let { frame ->
            if (Chrome.backControl && frame.findViewById<android.view.View>(R.id.backRow) == null) {
                frame.addView(
                    backRow(),
                    android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        android.view.Gravity.TOP or android.view.Gravity.START
                    ).apply {
                        setMargins(dp(12), dp(12), 0, 0)
                    }
                )
            }
        }
        // The page is built by restructurePage(); once it has run, every surface on it is moved to
        // the one material. Called here so it happens after the rows have been laid out.
        mainScrollView.post {
            kitMaterials(mainScrollView)
            // The preview box belongs to the page: the same material, and a rounded outline so the
            // picture inside is clipped to the same corners as the cards above it.
            findViewById<android.view.View>(R.id.previewPanel)?.let { panel ->
                panel.background = Surface.row(this)
                panel.clipToOutline = true
                panel.outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(v: android.view.View, outline: android.graphics.Outline) {
                        outline.setRoundRect(
                            0, 0, v.width, v.height, 14f * resources.displayMetrics.density
                        )
                    }
                }
                panel.invalidateOutline()
            }
        }
        configRows = findViewById(R.id.configRows)
        tvCatchLimitTitle = findViewById(R.id.tvCatchLimitTitle)
        tvSaveRateTitle = findViewById(R.id.tvSaveRateTitle)
        // Toggles take the water-glass track and thumb from his pack.
        for (sw in listOf(R.id.swRecord, R.id.swBubble, R.id.swAuto)) {
            // The layout uses the app's own GlassSwitch, not a platform Switch; only the platform
            // one takes these resources, and anything else is left exactly as it is.
            (findViewById<android.view.View>(sw) as? android.widget.Switch)?.apply {
                setThumbResource(com.fishbot.R.drawable.water_switch_thumb)
                setTrackResource(com.fishbot.R.drawable.water_switch_track)
            }
        }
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
        iconA11y = findViewById(R.id.iconA11y)
        iconOverlay = findViewById(R.id.iconOverlay)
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
        // Capture now lives on the 303 rectangle on the home page, so the button that only started
        // it is gone from this page. The rest of this page - the permission rows, the account and
        // the advanced section - stays exactly as it was.
        btnPrimary.visibility = android.view.View.GONE
        NavTrace.pageMark("الحقول")
        restructurePage()
        NavTrace.pageMark("البناء")
        // Swiping either way goes back to the home page, whether a panel is open or not.
        interactiveBack = InteractiveBack(activity, mainScrollView) { moved ->
            backToHome(moved, if (moved) NavTrace.Source.BACK_GESTURE else NavTrace.Source.TAP)
        }
        swipe = SwipeBetween.detector(
            this,
            // Inside the deck the deck owns the horizontal gesture: the page has to follow the same
            // finger that is dragging it, and a second detector firing its own back at 48dp would
            // jump the page while the finger is still moving. Standalone, the swipe still works.
            canGo = { !hostedInDeck },
            onForward = { },
            onBack = { backToHome(source = NavTrace.Source.SWIPE) }
        )
        // Pure black, no bar and no strip: scrolling only shrinks 303 and tightens the pill under
        // it, the way Settings collapses its title. The page keeps clear of the header by padding
        // its content by the header's own height.
        if (!scrollWired) {
            scrollWired = true
            mainScrollView.setOnScrollChangeListener { _, _, _, _, _ -> onPageScroll() }
            mainScrollView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> onPageScroll() }
        }
        pageHeader.post { onPageScroll() }

        tvStopFinal.setOnClickListener {
            stopService(Intent(this, CaptureService::class.java))
            showNote(getString(R.string.msg_stopped_final))
            refresh()
        }

        swRecord.onCheckedChange { toggleRecording() }
        findViewById<LinearLayout>(R.id.eventsSection).let { section ->
            EventsSection(activity).bind(section)
        }

        swBubble.onCheckedChange { wanted ->
            com.iosfeel.IosHaptics.tick(swBubble)
            toggleBubble(wanted)
        }
        applyBubbleGate()
        rowBubble.setOnClickListener {
            com.iosfeel.IosHaptics.tick(rowBubble)
            toggleBubble(!swBubble.isChecked)
        }
        swAuto.setCheckedQuietly(AutoRecord.autoEnabled(this))
        renderAutoRow()
        swAuto.onCheckedChange { wanted -> setAuto(wanted) }
        rowAuto.setOnClickListener {
            com.iosfeel.IosHaptics.tick(rowAuto)
            setAuto(!AutoRecord.autoEnabled(this))
        }
        rowRecord.setOnClickListener {
            com.iosfeel.IosHaptics.tick(rowRecord)
            toggleRecording()
        }
        rowGallery.setOnClickListener {
            NavTrace.begin("المعرض", NavTrace.Source.TAP, PageTransition.ENTER_MS, "theme nav_enter", slide = false)
            val open = onOpenGallery
            if (open != null) open() else startActivity(Intent(this, GalleryActivity::class.java))
        }
        findViewById<View>(R.id.rowTree).setOnClickListener {
            NavTrace.begin(
                "تصفح/${BrowseActivity.LEVEL_TREE}", NavTrace.Source.TAP,
                PageTransition.ENTER_MS, "theme nav_enter", slide = false
            )
            val open = onOpenTree
            if (open != null) open() else startActivity(
                Intent(this, BrowseActivity::class.java)
                    .putExtra(BrowseActivity.EXTRA_LEVEL, BrowseActivity.LEVEL_TREE)
            )
        }
        rowA11y.setOnClickListener { openAccessibilitySettings() }
        rowOverlay.setOnClickListener { openOverlaySettings() }
        rowNotif.setOnClickListener { openNotificationSettings() }

        // §6: every control answers a press the same way - scale 0.97 and alpha 0.90 over 90ms,
        // spring back over 230ms with the light key tap under the finger. A row that flips
        // something answers with the tick instead, so a toggle is felt as a toggle.
        listOf(
            btnPrimary, btnRate5s, btnRate3s, btnRate2s, btnRate1s, btnRateHalf,
            btnCatchMinus, btnCatchPlus, tvBubbleRemove, tvStopFinal,
            rowGallery, findViewById<View>(R.id.rowTree), rowA11y, rowOverlay, rowNotif
        ).forEach { com.iosfeel.IosMotion.applyPressEffect(it) }
        listOf(rowBubble, rowAuto, rowRecord).forEach {
            com.iosfeel.IosMotion.applyPressEffect(it, enableHaptic = false)
        }

        if (!SafetyCheck.passed(this, SafetyCheck.buildTag(this))) {
            SafetyCheck.run(this, SafetyCheck.buildTag(this))
        }
        if (SafetyGuard.safeMode(this)) showNote("الوضع الآمن: " + SafetyGuard.safeReason(this))

        if (intent?.getBooleanExtra(EXTRA_AUTO_CONSENT, false) == true) autoConsent = true
        if (intent?.getBooleanExtra(EXTRA_START_CAPTURE, false) == true) startCaptureIfIdle()

        pinBanner()
        refresh()
        NavTrace.pageMark("التوصيل")

        // The last slice: from here to the frame that actually reaches the glass.
        mainScrollView.viewTreeObserver.addOnPreDrawListener(
            object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    mainScrollView.viewTreeObserver.removeOnPreDrawListener(this)
                    NavTrace.pageMark("أول إطار")
                    return true
                }
            }
        )
    }

    /**
     * The same field the other pages use, from the top edge to the bottom edge. The status bar is
     * left visible and transparent, so the page is painted behind it instead of showing a band.
     */
    private fun setupEdgeToEdge() {
        // The top band is on here too. The 303 card is pinned in an overlay above this frame, so
        // the band sits behind the card exactly as it does on home: fog at the top edge on every
        // page, edge to edge, with the card on top of it.
        // Only the bottom band: the top of this page is the card, and a top strip would dim the
        // area above it that he approved.
        // No button system on this page: settings and home run on the deck's swipe alone, so
        // nothing floats over this layout. The circle lives on browse and gallery only.
        EdgeToEdge.setup(activity, findViewById(R.id.mainScrollView), topBand = false)
        UiFrames.attach()
        // The screen's bottom edge, on the page's own root and brought to the front: the shared
        // setup puts its band inside the frame around the scroll, and this page rebuilds its tree
        // afterwards, which is why home kept its band and settings lost it.
        val density = activity.resources.displayMetrics.density
        val bottom = EdgeFogView(activity, topEdge = false).apply {
            contentSource = findViewById(R.id.mainScrollView)
        }
        pageRoot.addView(
            bottom,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, (44 * density).toInt()
            ).apply { gravity = android.view.Gravity.BOTTOM }
        )
        bottom.post { bottom.bringToFront() }
        // The two edges fade, so cards slide under the bars instead of being cut at them.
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
                com.iosfeel.IosHaptics.confirm(btnPrimary)
                showNote("الوضع الآمن اتشال — الفحص عدّى. جرّب تبدأ تاني")
            } else {
                com.iosfeel.IosHaptics.reject(btnPrimary)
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
        val actionColor = when {
            !running -> dev.glasskit.R.color.gold_light
            paused -> dev.glasskit.R.color.cyan
            else -> dev.glasskit.R.color.rose
        }
        btnPrimary.setText(actionText)
        // The primary is the same quiet metal as the run bar on home; once it is running, the press
        // means pause or stop, so it steps back to the flat surface with a state colour.
        btnPrimary.background = when {
            !running -> SoftCard.glass(resources.displayMetrics.density, radiusDp = 24f)
            paused -> getDrawable(dev.glasskit.R.drawable.bg_pill_resume)
            else -> getDrawable(dev.glasskit.R.drawable.bg_pill_stop)
        }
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
                        // The page can close while the decode runs; the post must not touch a
                        // view that is no longer on screen.
                        if (!ivPreview.isAttachedToWindow) return@runOnUiThread
                        if (bitmap != null) {
                            ivPreview.setImageBitmap(bitmap)
                            tvPreviewHint.visibility = View.GONE
                            setPreviewHeight(true)
                        }
                    }
                }
            }
        } else {
            lastPreviewStamp = 0L
            ivPreview.setImageDrawable(null)
            tvPreviewHint.visibility = View.VISIBLE
            setPreviewHeight(false)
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
        // One family with every other button: same shape, same rim, same body. The chosen segment
        // is marked by a fuller fill, not by being a different kind of object.
        chip.background = com.fishbot.ui.Surface.button(activity, selected)
        chip.setTextColor(
            getColor(if (selected) dev.glasskit.R.color.label else dev.glasskit.R.color.secondary)
        )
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
        tvStatSessionsLast.text = SessionStats.sessions(this).toString()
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
            runOnUiThread {
                if (tvGalleryValue.isAttachedToWindow) tvGalleryValue.text = n.toString()
            }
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
                background = Surface.control(activity)
                setOnClickListener { editCatchLimitRow(row) }
            }
            val upgrades = TextView(this).apply {
                text = getString(R.string.setting_preliminary, row.upgrades.toString())
                IosTypography.apply(this, Style.CAPTION)
                setTextColor(getColor(if (current) dev.glasskit.R.color.label else dev.glasskit.R.color.secondary))
                layoutParams =
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val limit = TextView(this).apply {
                text = if (row.edited) row.limit.toString()
                else getString(R.string.setting_preliminary, row.limit.toString())
                IosTypography.apply(this, Style.CAPTION)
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
            addView(TextView(activity).apply {
                text = getString(R.string.setting_upgrade_count)
                setTextColor(getColor(dev.glasskit.R.color.secondary))
            })
            addView(levelInput)
            addView(TextView(activity).apply {
                text = getString(R.string.setting_catch_limit_value)
                setTextColor(getColor(dev.glasskit.R.color.secondary))
            })
            addView(limitInput)
        }
        val dialogTitle = getString(R.string.setting_catch_limit_dialog)
        val labeledTitle = if (row.edited) dialogTitle
        else getString(R.string.setting_preliminary, dialogTitle)
        // The app's own card, with the same validation and the same save call as before.
        GlassDialog.custom(
            this,
            labeledTitle,
            content = content,
            positiveLabel = getString(R.string.setting_dialog_save)
        ) {
            val upgrades = levelInput.text.toString().trim().toIntOrNull()
            val limit = limitInput.text.toString().trim().toIntOrNull()
            if (upgrades == null || limit == null ||
                !BotConfigLoader.setCatchLimitRow(this, row.upgrades, upgrades, limit)
            ) {
                Toast.makeText(this, R.string.settings_invalid, Toast.LENGTH_LONG).show()
                false
            } else {
                renderCatchTable()
                showNote(getString(R.string.settings_saved))
                true
            }
        }
    }

    private fun renderConfigSettings() {
        if (!::configRows.isInitialized) return
        configRows.removeAllViews()
        val config = BotConfigLoader.load(this)
        // One plain line so the numbers are not a mystery: the bot tunes them itself.
        val note = TextView(this).apply {
            text = getString(R.string.settings_auto_note)
            IosTypography.apply(this, Style.CAPTION)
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
                background = Surface.row(activity)
                contentDescription = getString(entry.titleRes)
                setOnClickListener { editConfigSetting(entry) }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(54)
                ).apply { topMargin = dp(8) }
            }
            val title = TextView(this).apply {
                text = if (isDefault) getString(R.string.setting_preliminary, getString(entry.titleRes))
                else getString(entry.titleRes)
                IosTypography.apply(this, Style.BODY)
                setTextColor(getColor(if (isDefault) dev.glasskit.R.color.secondary else dev.glasskit.R.color.label))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val valueText = TextView(this).apply {
                text = formatSettingValue(entry)
                IosTypography.apply(this, Style.BODY)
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
        GlassDialog.custom(
            this,
            dialogTitle,
            content = input,
            positiveLabel = getString(R.string.setting_dialog_save)
        ) {
            val raw = input.text.toString().trim().replace(',', '.')
            val value = raw.toDoubleOrNull()
            if (value == null || !BotConfigLoader.setNumericSetting(this, entry.key, value)) {
                Toast.makeText(this, R.string.settings_invalid, Toast.LENGTH_LONG).show()
                false
            } else {
                renderConfigSettings()
                showNote(getString(R.string.settings_saved))
                true
            }
        }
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
        // The header scrolls with the page now, so there is nothing to shrink or lift.
        if (true) return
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

    /**
     * Two levels, one flow. The surface is the four things that make the app work - the
     * accessibility service, the overlay permission, screen capture and the active account - each
     * showing its own state with one tap to fix it. Everything else sits behind متقدم, closed by
     * default, and remembers being open.
     *
     * The header joins the scroll here too: it used to float over the list, which is how the capture
     * button ended up drawn across a row.
     */
    private fun restructurePage() {
        val content = mainScrollView.getChildAt(0) as? android.widget.LinearLayout ?: return
        (pageHeader.parent as? android.view.ViewGroup)?.removeView(pageHeader)
        content.addView(pageHeader, 0)
        findViewById<android.view.View>(R.id.bottomFog)?.visibility = android.view.View.GONE

        // The header is the mark itself, the one home wears: the same small rounded rectangle, the
        // same glass, the same digits, in the same place at the top. The big gold wordmark and its
        // subtitle are gone - they were what made this page look like another app.
        val header = pageHeader as android.widget.LinearLayout
        header.gravity = Gravity.CENTER_HORIZONTAL
        header.removeView(tvLargeTitle)
        header.removeView(tvTagline)
        header.setPadding(header.paddingLeft, dp(14), header.paddingRight, dp(4))
        // The mark wears the same glass as a row on this page: no flat dark rectangle.
        header.addView(Mark303.banner(activity, mainScrollView), 0)

        // One edge for every surface on this page, the same one the home screen wears.
        val density = resources.displayMetrics.density
        // The same soft language as home: readouts on the flatter tone, controls one step lighter.
        // The same drawable the state rows use, not a second implementation of it: one material per
        // page, and the block at the top can never come out darker than the block below it.
        // Every surface on this page asks the one material for its background, so nothing on it is
        // left wearing the old drawable. The old XML rows are recognised by the drawable they were
        // given in the layout and swapped in place, which keeps their layout and their behaviour.
        for (v in listOf(iconA11y, iconOverlay)) {
            v.background = null
        }
        // What the page shows without opening متقدم, top to bottom: every permission together as
        // one group - so the screen no longer opens on the two that used to sit alone at the top -
        // then the tools, then the status block. متقدم keeps what is genuinely advanced and moves
        // to the end.
        val advanced = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            visibility = if (prefs().getBoolean(KEY_ADVANCED, false)) android.view.View.VISIBLE
                else android.view.View.GONE
        }
        val perms = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val tools = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val stateBlock = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        // A block is placed by the section heading that introduces it, not by an index: the two
        // permission rows moved down into their own section without any row being rebuilt.
        val groups = mapOf(
            getString(R.string.section_perms) to perms,
            getString(R.string.section_actions) to tools,
            getString(R.string.section_state) to stateBlock
        )
        // Anything the app does on its own lives in متقدم, including the navigation trace: a plain
        // row that writes the file, instead of a floating control over the page.
        val traceRow = Rows.action(this, "تصدير سجل التنقل", "ملف في Download تنزله وتتبعتله", topMarginDp = Rows.GAP_DP) {
            val where = runCatching { NavTrace.export(activity) }.getOrElse { "مقدرتش أكتب الملف" }
            android.widget.Toast.makeText(activity, "السجل اتحفظ في $where", android.widget.Toast.LENGTH_LONG).show()
        }
        advanced.addView(traceRow)
        val eventsBlock = findViewById<android.view.View>(R.id.eventsSection)
        val order = ArrayList<android.view.View>()
        for (i in 0 until content.childCount) order.add(content.getChildAt(i))
        content.removeAllViews()
        var current: android.widget.LinearLayout = advanced
        for (v in order) {
            if (v === pageHeader) continue
            if (v === eventsBlock) {
                advanced.addView(v)
                continue
            }
            val heading = (v as? TextView)?.text?.toString()
            if (heading != null && groups.containsKey(heading)) current = groups.getValue(heading)
            current.addView(v)
        }
        // متقدم last: the heading opens and closes the block, and remembers being open.
        val toggle = TextView(this).apply {
            text = if (advanced.visibility == android.view.View.VISIBLE) "متقدم ▲" else "متقدم ▼"
            setTextColor(getColor(dev.glasskit.R.color.muted))
            IosTypography.apply(this, Style.CAPTION)
            setPadding(dp(6), dp(22), dp(6), dp(10))
            isClickable = true
            setOnClickListener {
                val open = advanced.visibility != android.view.View.VISIBLE
                advanced.visibility = if (open) android.view.View.VISIBLE else android.view.View.GONE
                prefs().edit().putBoolean(KEY_ADVANCED, open).apply()
                text = if (open) "متقدم ▲" else "متقدم ▼"
            }
        }
        content.addView(pageHeader, 0)
        content.addView(perms)
        content.addView(tools)
        content.addView(stateBlock)
        content.addView(toggle)
        content.addView(advanced)
    }

    private fun prefs() = getSharedPreferences("settings_page", MODE_PRIVATE)

    /** What the last swipes did: path, transform at start and end, and whether a window ran. */
    private fun showPageTrace() {
        val view = android.widget.TextView(this).apply {
            text = PageTrace.dump()
            setTextIsSelectable(true)
            IosTypography.apply(this, Style.CAPTION)
            setTextColor(getColor(dev.glasskit.R.color.secondary))
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        GlassDialog.custom(
            this,
            "سجل الحركة",
            content = android.widget.ScrollView(this).apply { addView(view) },
            positiveLabel = "تمام"
        ) { true }
    }

    /** One step back to the page this one was opened from. */
    private var swipe: android.view.GestureDetector? = null
    private var interactiveBack: InteractiveBack? = null

    /** Removes this page's back callback when the page goes away. */
    private var backUnregister: (() -> Unit)? = null

    /** Set while the page is on its way out, so one back press is one page move. */
    private var closing = false

    /** The deck brought this page back into view: it is no longer on its way out. */
    fun reopened() {
        closing = false
    }

    fun touch(ev: android.view.MotionEvent): Boolean {
        // One gesture, one system. The interactive back claims a gesture that starts inside the
        // page; while it is tracking, the swipe detector is not fed at all, so the two can never
        // both act on the same finger.
        val back = interactiveBack
        if (back?.onTouch(ev) == true) return true
        if (back?.isTracking != true) swipe?.onTouchEvent(ev)
        return false
    }

    /** Back to the page he came from: it slides away, and the page below is exactly as it was. */
    private fun backToHome(
        alreadyMoved: Boolean = false,
        source: NavTrace.Source = NavTrace.Source.SYSTEM_BACK
    ) {
        if (closing || isFinishing) return
        closing = true
        NavTrace.begin("الرئيسية", source, 280, "deck back")
        // The host owns the move: a window finishes, a deck slides its pages back.
        onClose()
    }

    /** The hardware back is the same move as the swipe, so a page never leaves without it. */
    @Suppress("DEPRECATION")
    fun back() {
        backToHome()
    }

    /** Nothing glows over the page any more; the bottom fog is the only gradient on it. */
    /**
     * Swaps every old row drawable on this page for the one material. The old rows keep their
     * layout, their text and their behaviour; only the thing they are painted with changes.
     */
    /** Style 3 on the whole page, from the one shared pass. */
    private fun kitMaterials(root: android.view.View) {
        Surface.applyTo(this, root)
    }

    /** A visible way back, in the app's own row material. */
    private fun backRow(): android.view.View =
        android.widget.LinearLayout(this).apply {
            id = R.id.backRow
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            background = com.fishbot.ui.Surface.row(activity)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            isFocusable = true
            setOnClickListener { backToHome() }
            addView(
                android.widget.TextView(activity).apply {
                    text = getString(R.string.back_home)
                    setTextColor(getColor(dev.glasskit.R.color.label))
                    IosTypography.apply(this, Style.BODY)
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = dp(8) }
                }
            )
            addView(
                android.widget.ImageView(activity).apply {
                    setImageResource(dev.glasskit.R.drawable.ic_chevron)
                    // Back, in a right-to-left page: the arrow points the way the page leaves.
                    rotation = 0f
                    setColorFilter(getColor(dev.glasskit.R.color.muted))
                    layoutParams = android.widget.LinearLayout.LayoutParams(dp(16), dp(16))
                }
            )
        }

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

    /**
     * One rule for "is the service on": it is connected now, or the system's list names it - in
     * either the flat or the short form, because Android writes both.
     */
    private fun isAccessibilityEnabled(): Boolean {
        if (FishAccessibilityService.isConnected || FishAccessibilityService.instance != null) return true
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val flat = "$packageName/${FishAccessibilityService::class.java.name}"
        val short = "$packageName/.${FishAccessibilityService::class.java.simpleName}"
        return enabled.split(':').any { it.equals(flat, true) || it.equals(short, true) }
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
        val a11y = isAccessibilityEnabled()
        tvA11yValue.text = getString(if (a11y) R.string.perm_on else R.string.perm_off)
        tvA11yValue.setTextColor(getColor(if (a11y) dev.glasskit.R.color.green else dev.glasskit.R.color.secondary))

        val overlay = Settings.canDrawOverlays(this)
        tvOverlayValue.text = getString(if (overlay) R.string.perm_on else R.string.perm_off)
        tvOverlayValue.setTextColor(getColor(if (overlay) dev.glasskit.R.color.green else dev.glasskit.R.color.secondary))

        // No halo behind an icon: it sits on the row's own surface with nothing painted under it.
        // State is carried by the words on the row, not by a white spot in the corner.
        iconA11y.background = null
        iconOverlay.background = null

        val notif = notificationsEnabled()
        tvNotifValue.text = getString(if (notif) R.string.perm_on else R.string.perm_off)
        tvNotifValue.setTextColor(getColor(if (notif) dev.glasskit.R.color.green else dev.glasskit.R.color.secondary))
    }

    /**
     * The preview card holds a picture, so it is a card only when there is one. With nothing to
     * show it is a short placeholder row instead of a large empty block of glass.
     */
    private fun setPreviewHeight(hasPicture: Boolean) {
        val panel = findViewById<View>(R.id.previewPanel) ?: return
        val wanted = dp(if (hasPicture) 190 else 56)
        if (panel.layoutParams?.height == wanted) return
        panel.layoutParams = panel.layoutParams?.apply { height = wanted }
        panel.requestLayout()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** True when the accessibility service is actually enabled in the system settings. */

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

    fun resume() {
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
        // The service writes last.jpg every second for this preview alone. It only needs to do
        // that while the page is actually on screen; a one-off snapshot still works with it off.
        CaptureService.setPreviewWanted(true)
        handler.post(ticker)
    }

    fun pause() {
        // Nothing is looking at the preview now: stop the service writing it.
        CaptureService.setPreviewWanted(false)
        // The frame sampler only means anything while the page is up.
        UiFrames.detach()
        BubbleService.setAppForeground(false)
        handler.removeCallbacks(ticker)
    }

    fun destroy() {
        backUnregister?.invoke()
        backUnregister = null
        handler.removeCallbacksAndMessages(null)
        counter.shutdownNow()
    }

    /** Starting a service can be refused by the system; a refusal is a sentence, never a crash. */
    private fun startServiceSafely(intent: Intent) {
        val ok = runCatching { startForegroundService(intent) }.isSuccess
        if (!ok) showNote("النظام رفض تشغيل الخدمة — جرّب تاني")
    }

    fun result(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_PROJECTION && resultCode == Activity.RESULT_OK && data != null) {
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
        }
    }

    /** The app opened itself only to ask for capture, so it closes again after the answer. */
    private fun finishIfAutoConsent() {
        if (!autoConsent) return
        autoConsent = false
        finish()
    }

    fun newIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_AUTO_CONSENT, false) == true) autoConsent = true
        if (intent?.getBooleanExtra(EXTRA_START_CAPTURE, false) == true) startCaptureIfIdle()
    }

    companion object {
        const val EXTRA_START_CAPTURE = "start_capture"
        const val EXTRA_AUTO_CONSENT = "auto_consent"

        private const val KEY_ADVANCED = "advanced_open"
        private const val REQ_PROJECTION = 100
        private const val REQ_NOTIFICATIONS = 1
    }

}
