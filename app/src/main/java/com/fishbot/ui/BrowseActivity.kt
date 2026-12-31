package com.fishbot.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Browse, when it is opened as its own window. The page itself lives in [BrowsePage], and this window is the only
 * way to it. This only answers what a
 * page cannot answer for itself: activity results and going away. Back is the page's own - it
 * registers with the platform's dispatcher.
 */
class BrowseActivity : Activity(), PageHost {

    /**
     * Every screen is built on the context the theme asks for: one night flag, set before anything
     * is inflated, so the first frame is already the right theme.
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(Theme.wrap(newBase))
    }

    private var page: BrowsePage? = null
    private var drag: SheetDrag? = null
    private var swipe: WindowSwipeBack? = null

    override val activity: Activity get() = this

    /** Closing a page finishes this window, and the page under it resumes: that is the landing. */
    override val closesWindow: Boolean get() = true

    /** The same gates home asks, from the one place that owns them. */
    override fun startAllowed(): Boolean = startGates()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = BrowsePage(this, intent)
        page = p
        // The page is built inside the window, the same container the settings page wears: one
        // owner for the insets, the corner, the emboss, the two fog bands and the day scrim, so the
        // two sub-pages cannot drift apart.
        val frame = WindowFrame(this).apply {
            day = Theme.isDay(this@BrowseActivity)
            // «طول قصير»: the sub-pages carry the fog at half home's depth.
            // No window fog at all: the page wears the same two bands as the pages over home now,
            // and a third darkness under them only washed the top instead of dissolving the rows.
            fogDp = 0f
            // «لونه اسود»: black at the edge, opening to the field.
            fogBlack = true
            // Edge to edge, like the other four pages: the window's own inset frame made this the
            // one screen that stood inside a rounded card instead of filling the display.
            background = null
            // The two bands below are the fog at this window too: the frame's own would be a second
            // darkness over the same pixels.
            showFog = false
        }
        // The page's content lives in a BackdropHost: one RenderNode of the page, blurred by the GPU
        // on API 31 and up, which every surface on it samples. This is the first page on the live
        // path; the rest follow one commit at a time.
        val backdrop = BackdropHost(this)
        backdrop.addView(
            p,
            android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        frame.content.addView(
            backdrop,
            android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        // The one band every page wears: the same FrostBand, the same 96dp, the same gradient scrim
        // and the same soft edge as the pages over home. This window had its own two fog strips and
        // its own title, which is how two pages end up looking like two apps.
        val d = resources.displayMetrics.density
        val title = when (intent?.getStringExtra(EXTRA_LEVEL)) {
            LEVEL_TREE -> "اللي البوت شايفه على الشاشة"
            else -> "التصفح"
        }
        // The band every page wears, on the window's own chrome: the page's own live blur with the
        // level's name on it. This window drew the name inside the page, where it scrolled away with
        // the list; the page hands the words over now, and the bar keeps them.
        val band = com.fishbot.ui.PageBands.top(this).apply {
            live = backdrop
            elevation = 0f
        }
        frame.content.addView(band, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            // The same fade the foot wears, measured from the screen's own top edge - the status
            // strip is inside it, not added to it. Adding the strip here made the top ramp longer
            // than the foot's, which is why the two ends never matched.
            (com.fishbot.ui.PageBands.RAMP_DP * d).toInt()
        ).apply { gravity = android.view.Gravity.TOP })
        // «ضغبر بقا العنوان و خليه زي الباقي»: the shared size, after all. He asked for the larger one
        // and took it back himself, so this page asks for the default and the parameter stays for
        // whatever page needs it next.
        val bandTitle = com.fishbot.ui.PageBands.title(this, title).apply { elevation = 0f }
        frame.content.addView(bandTitle)
        // And the same band at the bottom, at the same 56dp: this window has a navigation bar inset
        // like every other page, so there is no reason for a second number.
        val footBand = com.fishbot.ui.PageBands.footBand(this).apply {
            live = backdrop
            elevation = 0f
        }
        // An edge, not a slab: the navigation inset plus 24dp of fade, so a row can always be
        // scrolled out from under it.
        frame.content.addView(footBand, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            (com.fishbot.ui.PageBands.RAMP_DP * d).toInt()
        ).apply { gravity = android.view.Gravity.BOTTOM })
        // Set before the page renders, so the first name on the bar is the level's own.
        p.bandTitle = { words -> bandTitle.text = words }
        // It is its own screen, so there is no home behind it to frost: the band blurs this page's
        // own list, which is the node handed to it above. The page hands it the name for each level.
        fun dpf(v: Int) = (v * d).toInt()
        // The fog is not drawn here any more. Two strips added to the content sat at the bottom of
        // the stack, under the page, which is why this page never showed a fog at all; the window
        // frame owns it now, in the one place every window page gets it from.
        // The name is the band's now, and the page hands it over per level (الحسابات, الأحداث
        // والأوضاع, the event's name) instead of drawing a second one under it. The back button is
        // still the page's, moved into the window's chrome below.
        // The field: the picture home handed over, drawn behind everything. Browse is its own
        // Activity, so this is the only way it can stand on the screen he left rather than on a flat
        // colour. When the handoff is stale the page falls back to its own dark field.
        com.fishbot.ui.PageHandoff.fresh()?.let { bmp ->
            val field = android.widget.ImageView(this).apply {
                setImageBitmap(bmp)
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                alpha = 0.85f
                isClickable = false
            }
            frame.content.addView(field, 0, android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        setContentView(frame)
        p.attach()
        // The list exists now: the band photographs it, and the name follows its scroll - the same
        // pair the pages over home use.
        // The page was added to the content after these bands, so it painted over them: the fog was
        // in the tree and under the list, which is why the rows never dissolved at the top edge. The
        // bands are lifted once the page exists, which is the order the pages over home get by
        // construction - the door adds its bands after the page.
        band.bringToFront()
        footBand.bringToFront()
        bandTitle.bringToFront()
        band.source = p.scrollView()
        footBand.source = p.scrollView()
        com.fishbot.ui.PageBands.pinTitle(bandTitle, p.scrollView(), band, footBand)
        // The way back goes over the fog: a control under a band is a control he reads as disabled.
        // The page adds it to itself, and the page is under the window's fog, so it is moved into the
        // window's own chrome layer once it exists.
        p.backControl()?.let { b ->
            (b.parent as? android.view.ViewGroup)?.removeView(b)
            // 2dp under the strip: a 44dp circle in a 48dp bar, the same line the name ends on.
            (b.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
                lp.topMargin = com.fishbot.ui.FloatingBack.statusBarInset(this) + (2 * d).toInt()
                b.layoutParams = lp
            }
            frame.above.addView(b)
        }
        PageTransition.rise(this)
        drag = SheetDrag(this, p) { finish() }
        // «السحب شغال ف كله»: the sideways drag back, from anywhere on the page, on top of the
        // pull-down the window already had. This is the rule the pages opened from home have had
        // since he asked for it; this window never did, so a horizontal swipe on it did nothing.
        swipe = WindowSwipeBack(this, p) { finish() }
    }

    /**
     * The window was away - a teach or a one-step repair runs out in the game with this page behind it -
     * so the page is asked whether what it shows has moved. It redraws itself only when the row it is
     * on has, so coming back to a page nothing changed leaves it where he left it.
     */
    override fun onResume() {
        super.onResume()
        page?.refreshOnReturn()
    }

    /** A pull on the window's own chrome is the window's; everything else belongs to the page. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        // The sideways drag first: a horizontal move is the way back wherever it starts, including on
        // a list that scrolls vertically. A vertical move is left to the page.
        if (swipe?.onTouch(ev) == true) return true
        if (drag?.onTouch(ev) == true) return true
        return super.dispatchTouchEvent(ev)
    }

    override fun startForResult(intent: Intent, requestCode: Int) {
        @Suppress("DEPRECATION")
        startActivityForResult(intent, requestCode)
    }

    override fun closePage() {
        if (isFinishing) return
        // The window has no animation of its own, so the page goes back down and the window
        // finishes when it lands.
        PageTransition.drop(this) { finish() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        page?.onResult(requestCode, resultCode, data)
    }

    override fun onDestroy() {
        page?.detach()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_LEVEL = BrowsePage.EXTRA_LEVEL
        const val EXTRA_ACCOUNT = BrowsePage.EXTRA_ACCOUNT
        const val EXTRA_MODE = BrowsePage.EXTRA_MODE
        const val EXTRA_EVENT = BrowsePage.EXTRA_EVENT
        const val LEVEL_TREE = BrowsePage.LEVEL_TREE
        const val LEVEL_ACCOUNT = BrowsePage.LEVEL_ACCOUNT
        const val LEVEL_ROW = BrowsePage.LEVEL_ROW
        const val LEVEL_MODES = BrowsePage.LEVEL_MODES
        const val LEVEL_MODE = BrowsePage.LEVEL_MODE
        const val LEVEL_EVENT = BrowsePage.LEVEL_EVENT
    }
}
