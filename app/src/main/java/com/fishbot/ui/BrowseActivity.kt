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

    override val activity: Activity get() = this

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = BrowsePage(this, intent)
        page = p
        // The page is built inside the window, the same container the settings page wears: one
        // owner for the insets, the corner, the emboss, the two fog bands and the day scrim, so the
        // two sub-pages cannot drift apart.
        val frame = WindowFrame(this).apply {
            day = Theme.isDay(this@BrowseActivity)
            // Edge to edge, like the other four pages: the window's own inset frame made this the
            // one screen that stood inside a rounded card instead of filling the display.
            background = null
        }
        frame.content.addView(
            p,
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
            LEVEL_TREE -> "الأحداث والأوضاع"
            else -> "التصفح"
        }
        // No band: this page wears the same system as the pages over home - the title floating
        // centred on the back button's line, two fogs at the edges, and nothing across the top.
        // It is its own screen, so there is no home behind it to frost; the field is the page's own.
        fun dpf(v: Int) = (v * d).toInt()
        // The same fog home wears, the same numbers: one opaque gradient, the field's colour at the
        // screen's edge and black where it ends, 96dp, no second layer. Measured on home at x=10,
        // 30, 540 and 1050: 13 at y=0 falling to 0 by y=270, only ever decreasing. Browse is its own
        // Activity, so nothing draws this for it; it is the same construction, not a lookalike.
        frame.content.addView(android.view.View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(com.fishbot.ui.HomeActivity.TopScrim.EDGE, 0xFF000000.toInt())
            )
            isClickable = false
        }, 0, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, dpf(com.fishbot.ui.HomeActivity.TopScrim.HEIGHT_DP)
        ).apply { gravity = android.view.Gravity.TOP })
        // The mirror of the top, exactly as home's bottom band mirrors its top.
        frame.content.addView(android.view.View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(com.fishbot.ui.HomeActivity.TopScrim.EDGE, 0xFF000000.toInt())
            )
            isClickable = false
        }, 0, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, dpf(com.fishbot.ui.HomeActivity.TopScrim.HEIGHT_DP)
        ).apply { gravity = android.view.Gravity.BOTTOM })
        // The title and the back button are the page's own: it draws one per level (الحسابات,
        // الأحداث والأوضاع, the event's name), and drawing a second here put two titles and two
        // chevrons on the same line. The Activity owns the two fogs above and nothing else.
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
        PageTransition.rise(this)
        drag = SheetDrag(this, p) { finish() }
    }

    /** A pull on the window's own chrome is the window's; everything else belongs to the page. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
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
        const val LEVEL_ACCOUNTS = BrowsePage.LEVEL_ACCOUNTS
        const val LEVEL_ACCOUNT = BrowsePage.LEVEL_ACCOUNT
        const val LEVEL_ROW = BrowsePage.LEVEL_ROW
        const val LEVEL_MODES = BrowsePage.LEVEL_MODES
        const val LEVEL_MODE = BrowsePage.LEVEL_MODE
        const val LEVEL_EVENT = BrowsePage.LEVEL_EVENT
    }
}
