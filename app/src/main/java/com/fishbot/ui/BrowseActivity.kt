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
        val frame = WindowFrame(this).apply { day = Theme.isDay(this@BrowseActivity) }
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
        frame.content.addView(com.fishbot.ui.PageBands.top(this).apply {
            source = p
            elevation = 24f * d
        }, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            (com.fishbot.ui.PageBands.TOP_DP * d).toInt()
        ).apply { gravity = android.view.Gravity.TOP })
        frame.content.addView(com.fishbot.ui.PageBands.title(this, title).apply {
            elevation = 26f * d
        })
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
