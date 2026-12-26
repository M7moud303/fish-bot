package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.R

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.os.Bundle
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import java.util.LinkedHashSet
import java.util.concurrent.Executors

/** In-app grid of recorded frames, with multi-select and safe system-mediated deletion. */
class GalleryPage(private val host: PageHost) :
    android.widget.FrameLayout(host.activity), DeckPage {

    /**
     * The page this one covers: the surface blurs it. It is set after the page is built, when the
     * deck knows which page sits underneath, so the surface is told about it here.
     */
    var blurSource: android.view.View? = null
        set(value) {
            field = value
            surface?.source = value
            surface?.post { surface?.refresh(host.activity) }
        }
    /** Null on purpose: the door's surface is the page's blur, and there is only ever one. */
    private var surface: com.fishbot.ui.BlurPageSurface? = null

    private lateinit var tvCount: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var tvSelectionCount: TextView
    private lateinit var btnClearAll: TextView
    private lateinit var btnDeleteSelected: TextView
    private lateinit var btnCancelSelection: TextView
    private lateinit var grid: GridView

    /** The frames, in day sections: «النهاردة», «امبارح», then the day itself. */
    private var sections: LinearLayout? = null

    /**
     * The grid scrolls up and down only: a sideways drag is the deck's, at any scroll position.
     */
    override fun ownsHorizontalGesture(): Boolean = false
    private lateinit var btnBack: TextView

    private val loader = Executors.newFixedThreadPool(2)

    /** Thumbnails already decoded, so scrolling back up never waits for the disk again. */
    private val thumbCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val frames = ArrayList<Frame>()
    private val selected = LinkedHashSet<android.net.Uri>()
    private var pendingDeleteFrames: List<Frame> = emptyList()
    private var retryDeleteAfterApproval = false

    /** Set while the page is on its way out, so one back press is one page move. */
    private var closing = false

    /**
     * Every surface on this page asks the one material for its background, so nothing here is a
     * leftover chip from the old look. Same rim, same corner, same depth as settings and home.
     */
    private fun kitMaterials() {
        val controls = listOf<TextView>(
            findViewById(R.id.btnBackGallery),
            findViewById(R.id.btnSystemGallery),
            findViewById(R.id.btnCancelSelection),
            findViewById(R.id.btnDeleteSelected),
            findViewById(R.id.btnClearAll)
        )
        for (c in controls) {
            // A chip is a pill (spec section 4: 999dp on the short side), not a card.
            c.background = Surface.pill(context)
            com.iosfeel.IosMotion.applyPressEffect(c, pressedScale = 0.97f)
        }
        // The destructive pair keeps its words, but wears the same material as everything else.
        findViewById<TextView>(R.id.btnDeleteSelected).setTextColor(context.getColor(dev.glasskit.R.color.red))
        findViewById<TextView>(R.id.btnClearAll).setTextColor(context.getColor(dev.glasskit.R.color.red))
        tvCount.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        tvSelectionCount.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        tvEmpty.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
    }

    /** A tile is the same rounded rectangle as every other surface, with its picture inside it. */
    private fun roundTile(view: View) {
        // The same corner as every other card: 28dp, circular.
        val radius = 28f * resources.displayMetrics.density
        view.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radius)
            }
        }
        view.clipToOutline = true
    }

    /** One step back: the gallery slides out over the field, and the page below is untouched. */
    private fun closePage(
        source: NavTrace.Source = NavTrace.Source.SYSTEM_BACK
    ) {
        if (closing || host.activity.isFinishing) return
        closing = true
        if (host.inDeck) {
            // In the deck the move is the deck's settle, so the budget is the deck's own back move.
            NavTrace.begin("رجوع", source, PageDeck.backMs(), "deck back")
        } else {
            NavTrace.begin("رجوع", source, PageTransition.DROP_MS, "page drop")
        }
        // Nothing to override: the window has no animation of its own (Theme.FishBot.Pushed), so
        // the gallery is gone when the window finishes instead of sliding out over a black frame.
        host.closePage()
    }

    @Suppress("DEPRECATION")
    fun back() {
        closePage()
    }

    private var countBeforeDelete = 0

    /** Removes this page's back callback when the page goes away. */
    private var backUnregister: (() -> Unit)? = null

    /** The window this page is drawn in: its chrome belongs inside it, not on the screen. */
    private var windowFrame: WindowFrame? = null

    /**
     * The count and the caption, under the shell's title.
     *
     * The title itself is the shell's, in the frosted band - the page stopped drawing one, because a
     * title a page draws scrolls with the page and this one used to sit over the empty card as well.
     * What is left here is the page's own two lines.
     */
    private fun installHeaderLine() {
        val d = resources.displayMetrics.density
        val block = (findViewById<TextView>(R.id.tvCount).parent as? android.view.ViewGroup)
        val header = block?.parent as? android.view.ViewGroup
        header?.visibility = View.GONE
        val line = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding((24 * d).toInt(), 0, (24 * d).toInt(), 0)
        }
        line.addView(TextView(context).apply {
            text = context.getString(R.string.gallery_count, 0)
            id = R.id.tvCount
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            gravity = android.view.Gravity.CENTER
        })
        line.addView(TextView(context).apply {
            text = context.getString(R.string.gallery_lead)
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            gravity = android.view.Gravity.CENTER
            setPadding(0, (6 * d).toInt(), 0, 0)
        })
        tvCount = line.getChildAt(0) as TextView
        (windowFrame?.content ?: this).addView(line, LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = android.view.Gravity.TOP
            topMargin = ((com.fishbot.ui.PageBands.TOP_DP + 10) * d).toInt()
        })
        headerLine = line
    }

    /**
     * The empty gallery: a card on the page, not a grey line in the middle of a blurred field.
     *
     * It is a page he sees on the first run, so it has to hold up like the pages with pictures in
     * them: the same material as every card, a mark, one line, and one control that takes him
     * somewhere. The control goes home, because a gallery with nothing in it has nothing to start.
     */
    private fun installEmptyState() {
        val d = resources.displayMetrics.density
        val card = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            background = Surface.card(context)
            setPadding((24 * d).toInt(), (28 * d).toInt(), (24 * d).toInt(), (24 * d).toInt())
            visibility = View.GONE
        }
        card.addView(android.widget.ImageView(context).apply {
            setImageDrawable(PictureMark(context))
            layoutParams = android.widget.LinearLayout.LayoutParams((46 * d).toInt(), (46 * d).toInt())
        })
        card.addView(TextView(context).apply {
            text = "مفيش صور محفوظة لسه"
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.BODY)
            setTextColor(android.graphics.Color.WHITE)
            gravity = android.view.Gravity.CENTER
            setPadding(0, (12 * d).toInt(), 0, (4 * d).toInt())
        })
        card.addView(TextView(context).apply {
            text = "أي صورة البوت يسجلها هتظهر هنا مع وقتها"
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            gravity = android.view.Gravity.CENTER
        })
        card.addView(TextView(context).apply {
            text = "ارجع للرئيسية"
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.BODY)
            setTextColor(android.graphics.Color.WHITE)
            gravity = android.view.Gravity.CENTER
            background = Surface.button(context)
            isClickable = true
            setOnClickListener { closePage() }
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, (48 * d).toInt()
            ).apply { topMargin = (20 * d).toInt() }
        })
        emptyCard = card
        val host = (windowFrame?.content ?: this)
        host.addView(card, LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = android.view.Gravity.CENTER
            marginStart = (24 * d).toInt()
            marginEnd = (24 * d).toInt()
        })
    }

    /** A picture mark for the empty state: drawn, so it needs no asset and no colour. */
    private class PictureMark(context: android.content.Context) : android.graphics.drawable.Drawable() {
        private val d = context.resources.displayMetrics.density
        private val stroke = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 2.2f * d
            color = 0xCCFFFFFF.toInt()
        }
        override fun draw(canvas: android.graphics.Canvas) {
            val b = bounds
            val inset = 4f * d
            val r = android.graphics.RectF(
                b.left + inset, b.top + inset, b.right - inset, b.bottom - inset
            )
            canvas.drawRoundRect(r, 8f * d, 8f * d, stroke)
            canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), 4f * d, stroke)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    /** The selection bar: bottom of the page, over the grid, only while something is selected. */
    private var selectionBar: android.view.ViewGroup? = null

    /** The card the empty gallery wears, shown only when there is nothing to show. */
    private var emptyCard: android.view.ViewGroup? = null

    /** The scroll the day sections live in, so the title block's measured height can clear it. */
    private var gridScroll: android.widget.ScrollView? = null

    /** The count and caption line under the shell's title. */
    private var headerLine: android.view.ViewGroup? = null

    fun attach() {
        // The content first: the back gesture needs the page's own root, and a view looked up
        // before the layout is set is null. This page crashed on open because of that order.
        android.view.LayoutInflater.from(context).inflate(R.layout.activity_gallery, this, true)
        // The window every other sub-page is drawn in: the 12dp inset, the 34dp corner, the fog at
        // both edges and the day scrim live in WindowFrame and nowhere else. The gallery was the
        // one page laid out edge to edge, so its tiles met the screen while every other page sat
        // inside the glass. Its content moves into the window's own frame.
        val frame = WindowFrame(context).apply {
            day = runCatching {
                com.fishbot.store.BotConfigLoader.load(context).theme == com.fishbot.store.BotConfig.THEME_DAY
            }.getOrDefault(false)
        }
        windowFrame = frame
        val moved = (0 until childCount).map { getChildAt(it) }
        moved.forEach { removeView(it) }
        val dm = resources.displayMetrics.density
        addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            setMargins((12 * dm).toInt(), (24 * dm).toInt(), (12 * dm).toInt(), (34 * dm).toInt())
        })
        moved.forEach { frame.content.addView(it) }
        // The shell's back button is added before this page builds its window, so the shell could
        // not know the page stands inside one: the circle ended up half outside the glass. The page
        // knows, so it seats the button itself, by the same inset the shell uses elsewhere.
        backUnregister = Back.install(host.activity) { closePage() }
        // The deck is the transition.

        tvCount = findViewById(R.id.tvCount)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvSelectionCount = findViewById(R.id.tvSelectionCount)
        btnClearAll = findViewById(R.id.btnClearAll)
        btnDeleteSelected = findViewById(R.id.btnDeleteSelected)
        btnCancelSelection = findViewById(R.id.btnCancelSelection)
        grid = findViewById(R.id.gridFrames)
        // The tiles are laid out here rather than by the GridView: his page groups them by day, and
        // a grid cannot carry a heading between its rows. The GridView stays in the layout, hidden,
        // so nothing that still looks for it has to change.
        // The grid draws. It was set GONE when the day sections were built over it, and when those
        // were reverted the grid stayed hidden - so the page counted nine pictures and drew none.
        // The sections below draw the tiles; the grid is what they replaced. Leaving it visible put
        // a second, unlabelled grid over the sections, and the day label sat behind it - which is
        // exactly the empty band he saw above the first row.
        grid.visibility = View.GONE
        val parent = grid.parent as? android.view.ViewGroup
        if (parent != null) {
            val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val scroll = android.widget.ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                isFillViewport = true
                addView(column, android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }
            // The grid's parent is a FrameLayout, not the page's LinearLayout: a LinearLayout
            // params with weight 1 asked for a height of zero there, so the day sections were laid
            // out at no height at all - the tiles he saw came from the grid underneath, and the day
            // label had nowhere to be. The params have to match the parent that receives them.
            val scrollParams = if (parent is android.widget.FrameLayout) {
                android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
            } else {
                LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            parent.addView(scroll, parent.indexOfChild(grid) + 1, scrollParams)
            // The title floats over the page, so nothing in the layout reserves its height. The
            // space is taken from the title block's measured height in installFloatingTitle, which
            // is the only place that has it.
            gridScroll = scroll
            scroll.clipToPadding = false
            sections = column
        }
        Surface.applyTo(context, findViewById(R.id.galleryRoot))
        // The two edges fade here too, over the grid, so tiles slide under the bars instead of
        // being cut off at them.
        btnBack = findViewById(R.id.btnBackGallery)
        // The one floating button, not a chip: same place, same size, same material as the button
        // on every other page. FloatingBack.style() is the layout-sourced path for exactly this.
        FloatingBack.style(context, btnBack)

        // The way back is a control on the page first, and the pull on the window's chrome as well -
        // a gesture is never the only route out of a page. The page wears the same field and the same material as the rest.
        // No surface of its own. The door already builds one behind every page over home, and this
        // page added a second: two captures of the same page, twice the cost, for one picture.
        AppBackdrop.install(host.activity)
        EdgeToEdge.setup(host.activity, findViewById(R.id.galleryRoot))
        // The deck owns the horizontal gesture on this page.
        kitMaterials()
        // The one back control every sub-page wears: a chevron in a floating circle that blurs the
        // page under it. The old labelled chip is gone rather than left beside it.
        // No back control of its own: the door's shell welds one into every page, and the page drew
        // a second one in the opposite corner. One place, one button - the shell's.
        btnBack.visibility = android.view.View.GONE
        val systemChip = findViewById<TextView>(R.id.btnSystemGallery)
        systemChip.setOnClickListener { FrameStore.openInSystemGallery(host.activity) }
        // It floats now, as he asked: out of the header's flow and over the page, in the same
        // corner it sat in. The chip stays in the layout, invisible, so the title does not move.
        systemChip.visibility = android.view.View.INVISIBLE
        installFloatingPill(systemChip.text.toString()) { FrameStore.openInSystemGallery(host.activity) }
        installHeaderLine()
        btnClearAll.setOnClickListener { confirmClearAll() }
        installEmptyState()
        // His frame has no chip over the content: the destructive controls live in one bar at the
        // bottom, over the grid, and only while something is selected. The row was in the page's
        // flow under the header - and with the header collapsed to a floating title, that row rode
        // up to the top of the page and read as a chip floating over the band.
        (tvSelectionCount.parent as? android.view.ViewGroup)?.let { row ->
            row.removeAllViews()
            val bar = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
                gravity = android.view.Gravity.CENTER_VERTICAL
                background = Surface.button(context)
                setPadding((16 * resources.displayMetrics.density).toInt(), 0,
                    (16 * resources.displayMetrics.density).toInt(), 0)
                addView(tvSelectionCount)
                addView(btnCancelSelection)
                addView(btnDeleteSelected)
                addView(btnClearAll)
            }
            selectionBar = bar
            (windowFrame?.content ?: this).addView(bar, LayoutParams(
                LayoutParams.WRAP_CONTENT, (56 * resources.displayMetrics.density).toInt()
            ).apply {
                gravity = android.view.Gravity.BOTTOM
                marginStart = (16 * resources.displayMetrics.density).toInt()
                marginEnd = (16 * resources.displayMetrics.density).toInt()
                bottomMargin = (18 * resources.displayMetrics.density).toInt()
            })
        }
        btnDeleteSelected.setOnClickListener { deleteSelected() }
        btnCancelSelection.setOnClickListener { leaveSelectionMode() }

        // The grid and its adapter are gone with it: the day sections draw every tile, and a tile
        // whose only action was "select" was a photo that could not be opened.
        updateSelectionUi()
    }

    /** True once this page has asked the store for its frames. */
    private var loaded = false

    /**
     * The page is on top: list the store and draw it.
     *
     * Not before. The page is built and laid out while the deck is still on settings, so the frame
     * the move starts on does not build it - but listing every recorded frame there is I/O and
     * memory for a page he may never open, so the list waits for this.
     */
    fun resume() {
        loaded = true
        load()
    }

    /** Whether this page has listed the store yet. For the test that it does not before it lands. */
    fun loadedForTest(): Boolean = loaded

    /**
     * A control that floats over the page: the same button material as everything else, lifted off
     * the surface with a real cast shadow, in the corner the header chip used to occupy.
     */
    /**
     * The page's own control: «زرار المعرض ف نفس مستوي الزرار فوق عالشمال».
     *
     * His rule, and it is not the floating pill it used to be: the page's action belongs on the back
     * button's row, at the other edge, at the same size and in the same material - one header row,
     * nothing hanging over the content. It is a circle with a drawn mark, because a word here would
     * be a chip and a chip is what he moved off the page.
     */
    private fun installFloatingPill(label: String, action: () -> Unit) {
        val d = resources.displayMetrics.density
        val control = TextView(context).apply {
            text = ""
            contentDescription = label
            background = FloatingBack.background(context)
            gravity = android.view.Gravity.CENTER
            foreground = GalleryMark(context)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            com.iosfeel.IosMotion.applyPressEffect(this, pressedScale = 0.96f)
        }
        (windowFrame?.content ?: this).addView(control, LayoutParams(
            (FloatingBack.SIZE_DP * d).toInt(), (FloatingBack.SIZE_DP * d).toInt()
        ).apply {
            // The physical left edge, on the back button's row. END was the wrong word for it: the
            // window's content is laid out left to right, so END put this on the right and it landed
            // under the back button - the opposite of «عالشمال». The row itself already starts below
            // the window's top inset, so only the button's own margin is added here.
            gravity = android.view.Gravity.TOP or android.view.Gravity.LEFT
            topMargin = (FloatingBack.MARGIN_TOP_DP * d).toInt() + FloatingBack.statusBarInset(context)
            leftMargin = ((FloatingBack.MARGIN_START_DP + WindowFrame.Metrics.INSET_START) * d).toInt()
        })
    }

    /** A picture mark, drawn: a rounded frame with a disc in it, centred in the circle. */
    private class GalleryMark(context: android.content.Context) : android.graphics.drawable.Drawable() {
        private val d = context.resources.displayMetrics.density
        private val frame = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 1.8f * d
            color = 0xFFFFFFFF.toInt()
        }
        private val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
        }
        override fun draw(canvas: android.graphics.Canvas) {
            val b = bounds
            val cx = b.exactCenterX()
            val cy = b.exactCenterY()
            val half = 7f * d
            val r = android.graphics.RectF(cx - half, cy - half, cx + half, cy + half)
            canvas.drawRoundRect(r, 2.2f * d, 2.2f * d, frame)
            canvas.drawCircle(cx, cy, 2.2f * d, dot)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    /**
     * The title and its count, floating as one unit over a light haze. They leave the header's
     * column but the column keeps its height, so the grid below does not move.
     */
    private fun installFloatingTitle() {
        val d = resources.displayMetrics.density
        val count = findViewById<TextView>(R.id.tvCount)
        val block = count.parent as? android.view.ViewGroup ?: return
        val header = block.parent as? android.view.ViewGroup ?: return
        // The header collapses: a floating pill must not leave a hole where it used to sit.
        header.visibility = android.view.View.GONE
        header.removeView(block)
        // The title sits between the floating pill and the circle, so it is inset past both.
        block.setPadding((100 * d).toInt(), 0, (100 * d).toInt(), 0)
        val haze = com.fishbot.ui.HazePatch(context).apply { source = findViewById(R.id.galleryRoot) }
        // The title block keeps the page rhythm: the event page's title size, the count under it and
        // the caption with room to wrap. It used to be a fixed 108dp box with a 20sp title, so the
        // caption was clipped mid-sentence and the title sat smaller and higher than every other
        // page - his screenshot of the empty gallery showed exactly that.
        (block.getChildAt(0) as? TextView)?.apply {
            textSize = 26f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(android.graphics.Color.WHITE)
            setShadowLayer(22f, 0f, 0f, 0xE6000000.toInt())
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        }
        val unit = android.widget.FrameLayout(context)
        unit.addView(haze, LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        ))
        unit.addView(block, LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = android.view.Gravity.CENTER })
        addView(unit, LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            // The buttons own the top row; the title starts under them with a small gap.
            gravity = android.view.Gravity.TOP
            topMargin = (58 * d).toInt()
        })
        unit.post { haze.refresh(host.activity) }
        // The tiles start under the floating header instead of behind it: the header left the
        // column, so nothing in the layout was reserving its height any more and the caption ran
        // under the first row of tiles.
        val headerTop = (58 * d).toInt()
        grid.clipToPadding = false
        // The list starts under the title block's real height, measured: a fixed number either
        // clipped the caption or left a dead band above the first row.
        unit.post {
            val topSpace = headerTop + unit.height + (12 * d).toInt()
            gridScroll?.setPadding(0, topSpace, 0, 0)
            grid.setPadding(grid.paddingLeft, topSpace, grid.paddingRight, grid.paddingBottom)
        }
    }

    /**
     * Runs [work] on the loader, unless the page has already been shut down.
     *
     * detach() calls shutdownNow() when the page goes away, and a shut-down pool rejects new work:
     * execute throws RejectedExecutionException on the caller's thread, which here is the main
     * thread. So a delete or a decode that was still finishing when the page was dropped would
     * crash the app on the next load instead of only leaking the page. Every submission goes
     * through here; the check is repeated in the catch because isShutdown can flip between the two.
     */
    private fun submit(work: () -> Unit) {
        if (loader.isShutdown) return
        try {
            loader.execute { work() }
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            // The page went away between the check and the submit. There is nothing left to fill.
        }
    }

    private fun load() {
        // The page is gone: detach() has shut the loader down, and a load that arrives afterwards
        // - a delete finishing, a result coming back, a resume - has no page left to fill in.
        if (loader.isShutdown) return
        // The harness has the frames already and no thread to drain, so it gets them straight
        // through: a render that has to wait for an executor draws an empty page.
        val harnessFrames = previewFrames
        if (harnessFrames != null) {
            frames.clear()
            frames.addAll(harnessFrames)
            tvCount.text = context.getString(R.string.gallery_count, frames.size)
            // One empty state, the card - never the XML text line as well.
            tvEmpty.visibility = View.GONE
            emptyCard?.visibility = if (frames.isEmpty()) View.VISIBLE else View.GONE
            renderSections()
            updateSelectionUi()
            return
        }
        submit {
            // Clear-all must include every saved image, not only the display-page limit.
            // Harness hook: a render run can show the grid without a real MediaStore behind it.
            val found = previewFrames ?: FrameStore.list(context, Int.MAX_VALUE)
            post {
                frames.clear()
                frames.addAll(found)
                selected.retainAll(frames.map { it.uri }.toSet())
                tvCount.text = context.getString(R.string.gallery_count, frames.size)
                tvEmpty.visibility = View.GONE
                emptyCard?.visibility = if (frames.isEmpty()) View.VISIBLE else View.GONE
                        renderSections()
                updateSelectionUi()
            }
        }
    }

    /** The day a frame belongs to, in the words the page uses: today, yesterday, or the date. */
    private fun dayLabel(at: Long): String {
        val then = java.util.Calendar.getInstance().apply { timeInMillis = at }
        val today = java.util.Calendar.getInstance().apply { timeInMillis = clock() }
        fun sameDay(a: java.util.Calendar, b: java.util.Calendar) =
            a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR) &&
                a.get(java.util.Calendar.DAY_OF_YEAR) == b.get(java.util.Calendar.DAY_OF_YEAR)
        if (sameDay(then, today)) return "النهاردة"
        today.add(java.util.Calendar.DAY_OF_YEAR, -1)
        if (sameDay(then, today)) return "امبارح"
        return java.text.SimpleDateFormat("d MMMM", java.util.Locale("ar")).format(java.util.Date(at))
    }

    /** Rebuilds the day sections from the list the page is holding. */
    private fun renderSections() {
        val column = sections ?: return
        column.removeAllViews()
        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        // 15dp of side padding, 8.8dp between tiles, three to a row: his own numbers.
        val side = px(15)
        val gap = (8.8f * d).toInt()
        val grouped = frames.groupBy { dayLabel(it.addedAt) }
        for ((label, list) in grouped) {
            val head = TextView(context).apply {
                text = label
                setTextColor(com.fishbot.ui.PageHeader.LABEL_TEXT)
                textSize = 13f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                // The label says its own direction: the column under it is laid out left to right,
                // and Gravity.END there put the words on the left edge, against his frame.
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                textDirection = View.TEXT_DIRECTION_RTL
                gravity = android.view.Gravity.START
                setPadding(side, px(12), side, px(6))
            }
            column.addView(head, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            var i = 0
            while (i < list.size) {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(side, 0, side, 0)
                }
                for (k in 0 until 3) {
                    val frame = list.getOrNull(i + k)
                    if (frame == null) {
                        row.addView(View(context), LinearLayout.LayoutParams(0, px(73), 1f).apply {
                            if (k > 0) marginStart = gap
                        })
                    } else {
                        val tile = android.view.LayoutInflater.from(context)
                            .inflate(R.layout.item_frame, row, false)
                        bindTile(tile, frame)
                        row.addView(tile, LinearLayout.LayoutParams(0, px(73), 1f).apply {
                            if (k > 0) marginStart = gap
                        })
                    }
                }
                column.addView(row, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = if (i == 0) 0 else gap })
                i += 3
            }
        }
    }

    /** One tile: its picture, its time, and its tick when it is selected. */
    private fun bindTile(view: View, frame: Frame) {
        val thumb = view.findViewById<ImageView>(R.id.ivThumb)
        val check = view.findViewById<TextView>(R.id.tvSelected)
        view.findViewById<TextView>(R.id.tvTime)?.text =
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(frame.addedAt))
        val isSelected = frame.uri in selected
        check.visibility = if (isSelected) View.VISIBLE else View.GONE
        thumb.background = null
        roundTile(thumb)
        roundTile(view)
        // A tap opens the picture, which is what a photo tile says it does; selecting is the long
        // press, and while a selection is running a tap adds to it.
        view.setOnClickListener {
            if (selected.isNotEmpty()) toggleSelected(frame) else showFullSize(frame)
        }
        view.setOnLongClickListener {
            if (selected.add(frame.uri)) updateSelectionUi()
            true
        }
        val key = frame.uri.toString()
        thumb.tag = key
        val cached = thumbCache.get(key)
        if (cached != null) {
            thumb.setImageBitmap(cached)
        } else {
            thumb.setImageDrawable(null)
            val decode = {
                val bmp: Bitmap? = thumbCache.get(key) ?: FrameStore.decode(context, frame, 320)?.also {
                    thumbCache.put(key, it)
                }
                if (bmp != null) post { if (thumb.tag == key) thumb.setImageBitmap(bmp) }
            }
            if (inlineDecode) decode() else submit(decode)
        }
    }

    private fun toggleSelected(frame: Frame) {
        if (!selected.add(frame.uri)) selected.remove(frame.uri)
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        val selecting = selected.isNotEmpty()
        tvSelectionCount.text = context.getString(R.string.gallery_selected_count, selected.size)
        // The bar stays while there are pictures in the gallery: «مسح الكل» is the only way to
        // clear it, and making that require a selection first is a step he should not have to take.
        selectionBar?.visibility = if (frames.isNotEmpty()) View.VISIBLE else View.GONE
        // One material, not two nested ones: while nothing is selected the bar is only the chip it
        // holds, so it wears no background of its own; with a selection it becomes the bar.
        selectionBar?.background = if (selecting) Surface.button(context) else null
        tvSelectionCount.visibility = if (selecting) View.VISIBLE else View.GONE
        btnDeleteSelected.visibility = if (selecting) View.VISIBLE else View.GONE
        btnCancelSelection.visibility = if (selecting) View.VISIBLE else View.GONE
        // «مسح الكل» is destructive of everything, so it sits in the same bar and only while he is
        // already handling pictures: a chip on the page that wipes the whole gallery in one press is
        // the kind of control he asked not to have floating over the content.
        btnClearAll.visibility = if (frames.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun leaveSelectionMode() {
        selected.clear()
        updateSelectionUi()
    }

    private fun confirmClearAll() {
        if (frames.isEmpty()) return
        // The app's own dialog, not the system one: a white system panel on a black field is the
        // one thing on this page that would not belong to the app.
        GlassDialog.confirm(
            context,
            context.getString(R.string.gallery_clear_title),
            context.getString(R.string.gallery_clear_confirm, frames.size),
            context.getString(R.string.gallery_clear_all)
        ) { deleteFrames(frames.toList()) }
    }

    private fun deleteSelected() {
        val chosen = frames.filter { it.uri in selected }
        if (chosen.isEmpty()) return
        GlassDialog.confirm(
            context,
            context.getString(R.string.gallery_delete_title),
            context.getString(R.string.gallery_delete_confirm, chosen.size),
            context.getString(R.string.gallery_delete)
        ) { deleteFrames(chosen) }
    }

    private fun deleteFrames(chosen: List<Frame>, preserveCount: Boolean = false) {
        if (chosen.isEmpty()) return
        if (!preserveCount) countBeforeDelete = FrameStore.count(context)
        pendingDeleteFrames = chosen
        submit {
            val result = FrameStore.delete(context, chosen)
            post {
                when (result) {
                    is FrameDeleteResult.Completed -> {
                        pendingDeleteFrames = emptyList()
                        leaveSelectionMode()
                        if (result.failed > 0) {
                            Toast.makeText(context, context.getString(R.string.gallery_delete_partial, result.deleted, result.failed), Toast.LENGTH_LONG).show()
                        } else {
                            val removed = (countBeforeDelete - FrameStore.count(context)).coerceAtLeast(0)
                            Toast.makeText(context, context.getString(R.string.gallery_delete_done, removed), Toast.LENGTH_SHORT).show()
                        }
                        load()
                    }
                    is FrameDeleteResult.NeedsApproval -> {
                        retryDeleteAfterApproval = result.retryAfterApproval
                        try {
                            host.activity.startIntentSenderForResult(
                                result.intentSender, REQUEST_DELETE, null, 0, 0, 0
                            )
                        } catch (e: IntentSender.SendIntentException) {
                            pendingDeleteFrames = emptyList()
                            Toast.makeText(context, R.string.gallery_delete_failed, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    @Deprecated("Used for MediaStore deletion confirmation on Android 10 and 11+")
    fun onResult(requestCode: Int, resultCode: Int, data: Intent?) {
        // The host calls this method; nothing to chain to here.
        if (requestCode != REQUEST_DELETE) return
        if (resultCode == android.app.Activity.RESULT_OK && retryDeleteAfterApproval && pendingDeleteFrames.isNotEmpty()) {
            deleteFrames(pendingDeleteFrames, preserveCount = true)
            return
        }
        val after = FrameStore.count(context)
        val removed = (countBeforeDelete - after).coerceAtLeast(0)
        pendingDeleteFrames = emptyList()
        retryDeleteAfterApproval = false
        leaveSelectionMode()
        if (resultCode == android.app.Activity.RESULT_OK) {
            Toast.makeText(context, context.getString(R.string.gallery_delete_done, removed), Toast.LENGTH_SHORT).show()
        }
        load()
    }

    /** Opens one frame full size over black; tap anywhere to close. */
    private fun showFullSize(frame: Frame) {
        val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val view = ImageView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setOnClickListener { dialog.dismiss() }
        }
        dialog.setContentView(view)
        dialog.show()
        submit {
            val bmp = FrameStore.decode(context, frame, 1600)
            post { if (bmp != null && dialog.isShowing) view.setImageBitmap(bmp) }
        }
    }

    fun detach() {
        
        backUnregister?.invoke()
        backUnregister = null
        loader.shutdownNow()
    }


    companion object {
        private const val REQUEST_DELETE = 4302

        /** Set only by the render harness, so the page can be drawn with frames in it. */
        internal var previewFrames: List<Frame>? = null

        /**
         * The clock the day sections are read against.
         *
         * «النهاردة» and «امبارح» only mean something against a known now, and a render that reads
         * the wall clock is a picture that changes at midnight and at every month boundary. The
         * harness fixes it; the app never sets it.
         */
        @Volatile
        internal var clock: () -> Long = { System.currentTimeMillis() }

        /**
         * Decode thumbnails on the caller's thread instead of the pool.
         *
         * Set only by the render harness: a golden has to be complete when it is drawn, and the
         * pool's completion time is exactly the thing a picture must not depend on.
         */
        @Volatile
        internal var inlineDecode: Boolean = false
    }
}
