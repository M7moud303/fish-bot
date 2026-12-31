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
    /** One ask per page: a refused permission is not a prompt on every open. */
    private var migrationAsked = false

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
        // «مفيش لون خالص»: a destructive action says so in words, not in colour.
        findViewById<TextView>(R.id.btnDeleteSelected).setTextColor(context.getColor(dev.glasskit.R.color.label))
        findViewById<TextView>(R.id.btnClearAll).setTextColor(context.getColor(dev.glasskit.R.color.label))
        tvCount.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        tvSelectionCount.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
        tvEmpty.setTextColor(context.getColor(dev.glasskit.R.color.secondary))
    }

    /**
     * The bar's body: full round on the short side, lifted off the page, and no rim.
     *
     * Every other surface in the app carries a rim; this one may not, by his word for this page. The
     * fill is one shade above the black page so the bar reads as something floating rather than a
     * hole, and nothing is drawn around it.
     */
    private fun floatingSurface(): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            // One card radius for the app, read from the rows rather than chosen again here.
            cornerRadius = com.fishbot.ui.Surface.ROW_RADIUS_DP * resources.displayMetrics.density
            setColor(0xFF141416.toInt())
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
        } else if (host.closesWindow) {
            // Only a close that finishes a window has a landing to measure. On the door the view
            // goes and home is already the page on screen, so a step opened here is closed by
            // nothing and the log calls the exit a page that did not appear.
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
    /**
     * The page's own header block leaves; the band carries the title.
     *
     * He rejected the stack under it - title, count, then the long explanation - so the page keeps
     * no header of its own at all. The count still exists in the XML for the selection bar to read.
     */
    private fun hideXmlHeader() {
        val block = (findViewById<TextView>(R.id.tvCount).parent as? android.view.ViewGroup)
        val header = block?.parent as? android.view.ViewGroup
        header?.visibility = View.GONE
        tvCount = findViewById(R.id.tvCount)
        // The grid starts under the band's name and nothing else.
        val d = resources.displayMetrics.density
        // EdgeToEdge has already padded this page's root by the status strip plus its own 12dp, so
        // the inset is NOT added again here: it was, and the strip, that 12dp and the band were all
        // measured into the same space, which is the empty band above «النهاردة» in the render. The
        // page adds only what is left of the band's bar and the room for the resting name.
        val topSpace = ((com.fishbot.ui.PageBands.CONTENT_TOP_DP -
            com.fishbot.ui.EdgeToEdge.CONTENT_TOP_DP) * d).toInt().coerceAtLeast(0)
        // The grid runs down to the bottom fog and the pill, with the pill's own height kept clear.
        val bottomSpace = ((56 + 14) * d).toInt()
        gridScroll?.setPadding(0, topSpace, 0, bottomSpace)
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
    // The empty state is the page's own one line, as it was: no card, no icon block, no button.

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
            // The door's fog owns both edges of a page opened from home - this class's own comment
            // says so - and this window was still drawing a second one at 96dp over the band. That
            // is the tall band in the render, and why the gallery read as a different app.
            showFog = false
        }
        windowFrame = frame
        val moved = (0 until childCount).map { getChildAt(it) }
        moved.forEach { removeView(it) }
        val dm = resources.displayMetrics.density
        // Edge to edge: the page fills the screen now, so the window's own inset frame is off. It
        // drew a rounded panel standing on the page, which read as a card holding the gallery rather
        // than as the gallery itself.
        frame.background = null
        addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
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
        // No fog of its own at the top: the door's band is the top edge, and two darknesses over
        // the same pixels read as a black bar.
        EdgeToEdge.setup(host.activity, findViewById(R.id.galleryRoot), topBand = false)
        // The deck owns the horizontal gesture on this page.
        kitMaterials()
        // The one back control every sub-page wears: a chevron in a floating circle that blurs the
        // page under it. The old labelled chip is gone rather than left beside it.
        // No back control of its own: the door's shell welds one into every page, and the page drew
        // a second one in the opposite corner. One place, one button - the shell's.
        btnBack.visibility = android.view.View.GONE
        val systemChip = findViewById<TextView>(R.id.btnSystemGallery)
        // No jump to the phone's gallery any more: the frames are the app's own files and are not
        // in it. The chip stays in the layout, invisible, so the title does not move.
        // It floats now, as he asked: out of the header's flow and over the page, in the same
        // corner it sat in. The chip stays in the layout, invisible, so the title does not move.
        // «ما فيها اي خط واحد غير العايم و الصور و التاريح و العنوان»: the square mark that sat
        // beside the title is gone from this page, not hidden behind a pill. The chip stays in the
        // layout, invisible, so the title does not move - and nothing is drawn in its place.
        systemChip.visibility = android.view.View.INVISIBLE
        hideXmlHeader()
        // One drawn frame means no second loop: the tiles decode on the spot, or every one of them
        // comes out empty in a still.
        if (!PageTransition.enabled) inlineDecode = true
        btnClearAll.setOnClickListener { confirmClearAll() }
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
                // A floating surface with no edge line: the material's rim is a drawn line, and on
                // this page the only lines are the bar, the pictures, the date and the title. Same
                // shape and same lift, drawn as a body without an outline.
                background = floatingSurface()
                setPadding((16 * resources.displayMetrics.density).toInt(), 0,
                    (16 * resources.displayMetrics.density).toInt(), 0)
                addView(tvSelectionCount)
                addView(btnCancelSelection)
                addView(btnDeleteSelected)
                addView(btnClearAll)
            }
            selectionBar = bar
            // «خليه تحت بعرض الشاشه و يكون عائم»: one floating bar across the page, inside the
            // frosted bottom zone, and the single action it carries fills it.
            // The bar carries the material; the action inside it does not wear a second one.
            btnClearAll.background = null
            btnClearAll.layoutParams = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, (44 * resources.displayMetrics.density).toInt()
            )
            btnClearAll.gravity = android.view.Gravity.CENTER
            // The fog the bar stands in, the page's own - the door's band is off this page, so it
            // cannot cover the bar. 88dp, the same construction as the events page's control fog.
            (windowFrame?.content ?: this).addView(
                com.fishbot.ui.PageBands.footBand(context),
                LayoutParams(
                    LayoutParams.MATCH_PARENT,
                    (com.fishbot.ui.PageBands.RAMP_DP * resources.displayMetrics.density).toInt()
                ).apply { gravity = android.view.Gravity.BOTTOM }
            )
            (windowFrame?.content ?: this).addView(bar, LayoutParams(
                LayoutParams.MATCH_PARENT, (56 * resources.displayMetrics.density).toInt()
            ).apply {
                gravity = android.view.Gravity.BOTTOM
                marginStart = (16 * resources.displayMetrics.density).toInt()
                marginEnd = (16 * resources.displayMetrics.density).toInt()
                // On the fog, not in the grid: its own 12dp of air from the screen's edge.
                bottomMargin = (12 * resources.displayMetrics.density).toInt()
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
            tvCount.text = context.getString(R.string.gallery_count, Counts.pictures(frames.size))
            // One empty state, the card - never the XML text line as well.
            tvEmpty.visibility = if (frames.isEmpty()) View.VISIBLE else View.GONE
            renderSections()
            updateSelectionUi()
            return
        }
        submit {
            migrateOldFrames()
            // Clear-all must include every saved image, not only the display-page limit.
            val found = previewFrames ?: FrameStore.list(context, Int.MAX_VALUE)
            post {
                frames.clear()
                frames.addAll(found)
                selected.retainAll(frames.map { it.uri }.toSet())
                tvCount.text = context.getString(R.string.gallery_count, Counts.pictures(frames.size))
                tvEmpty.visibility = if (frames.isEmpty()) View.VISIBLE else View.GONE
                        renderSections()
                updateSelectionUi()
            }
        }
    }

    /**
     * Brings the frames the old version wrote into the phone's gallery over here, once.
     *
     * Called on the loader before the list is read, so the page shows them the first time it opens
     * after the update. The originals are copied, never moved: they are his pictures. On API 29+
     * reading them needs one permission, which is asked once per session - a refusal leaves them
     * where they are and the flag unset, so a later open can try again.
     */
    private fun migrateOldFrames() {
        if (!FrameStore.migrationNeeded(context)) return
        if (!FrameStore.canReadOldGallery(context)) {
            post {
                if (migrationAsked) return@post
                migrationAsked = true
                val permission = FrameStore.migrationPermission() ?: return@post
                try {
                    host.activity.requestPermissions(arrayOf(permission), REQUEST_MIGRATE)
                } catch (e: Exception) {
                    // An activity that is already gone cannot ask; the next open will.
                }
            }
            return
        }
        val copied = FrameStore.migrateOldGallery(context)
        if (copied > 0) post { load() }
    }

    /**
     * The answer to the migration's permission ask.
     *
     * The ask went out and the answer went nowhere: no activity routed REQUEST_MIGRATE, so the copy only ran on
     * the next open and tapping Allow looked like it did nothing. Granted, this runs the migration now; refused,
     * [migrateOldFrames] asks again on a later open, because the flag is only written after a copy.
     */
    internal fun onMigrationAnswered() {
        if (closing) return
        migrateOldFrames()
    }

    /** The day a frame belongs to, in the words the page uses: today, yesterday, or the date. */
    private fun dayLabel(at: Long): String {
        // The app's day, not the calendar date: with the day starting at 06:00 the frames of the night belong to
        // yesterday's day, and «النهاردة» over them said today about work every other page counts as yesterday's.
        // Both sides are read from this page's own clock, so the render harness's fixed now still decides the label.
        val now = clock()
        val key = com.fishbot.record.TodaySource.keyAt(context, at)
        if (key == com.fishbot.record.TodaySource.keyAt(context, now)) return "النهاردة"
        if (key == com.fishbot.record.TodaySource.keyAt(context, now - 24L * 60 * 60 * 1000)) return "امبارح"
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
                com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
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
                if (bmp != null) {
                    // In the harness the page is drawn once, so a post would never run and every
                    // tile came out empty black. On the phone this stays off the drawing thread.
                    if (inlineDecode) {
                        if (thumb.tag == key) thumb.setImageBitmap(bmp)
                    } else {
                        post { if (thumb.tag == key) thumb.setImageBitmap(bmp) }
                    }
                }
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
        tvSelectionCount.text = context.getString(R.string.gallery_selected_count, Counts.pictures(selected.size))
        // The bar stays while there are pictures in the gallery: «مسح الكل» is the only way to
        // clear it, and making that require a selection first is a step he should not have to take.
        selectionBar?.visibility = if (frames.isNotEmpty()) View.VISIBLE else View.GONE
        // One material, not two nested ones: while nothing is selected the bar is only the chip it
        // holds, so it wears no background of its own; with a selection it becomes the bar.
        //
        // No rim, by his word for this page: this line set the button material back on every
        // update, so the bar kept the one bright edge he circled even after the bar was built
        // without it.
        // The floating pill, like every other control in the app: its own opaque slab body, hugging
        // its chips, centred - not a bar spanning the page.
        selectionBar?.background = Surface.floating(context)
        selectionBar?.elevation = 10f * dm()
        selectionBar?.layoutParams = (selectionBar?.layoutParams as? android.widget.FrameLayout.LayoutParams)?.apply {
            width = android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
            gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
        } ?: selectionBar?.layoutParams
        tvSelectionCount.visibility = if (selecting) View.VISIBLE else View.GONE
        btnDeleteSelected.visibility = if (selecting) View.VISIBLE else View.GONE
        btnCancelSelection.visibility = if (selecting) View.VISIBLE else View.GONE
        // «مسح الكل» is destructive of everything, so it sits in the same bar and only while he is
        // already handling pictures: a chip on the page that wipes the whole gallery in one press is
        // the kind of control he asked not to have floating over the content.
        btnClearAll.visibility = if (frames.isNotEmpty() && !selecting) View.VISIBLE else View.GONE
    }

    private fun dm(): Float = resources.displayMetrics.density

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
            context.getString(R.string.gallery_clear_confirm, Counts.pictures(frames.size)),
            context.getString(R.string.gallery_clear_all)
        ) { deleteFrames(frames.toList()) }
    }

    private fun deleteSelected() {
        val chosen = frames.filter { it.uri in selected }
        if (chosen.isEmpty()) return
        GlassDialog.confirm(
            context,
            context.getString(R.string.gallery_delete_title),
            context.getString(R.string.gallery_delete_confirm, Counts.pictures(chosen.size)),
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
                            Toast.makeText(context, context.getString(R.string.gallery_delete_partial, Counts.pictures(result.deleted), Counts.pictures(result.failed)), Toast.LENGTH_LONG).show()
                        } else {
                            val removed = (countBeforeDelete - FrameStore.count(context)).coerceAtLeast(0)
                            Toast.makeText(context, context.getString(R.string.gallery_delete_done, Counts.pictures(removed)), Toast.LENGTH_SHORT).show()
                        }
                        load()
                    }
                }
            }
        }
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
        internal const val REQUEST_MIGRATE = 4303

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
