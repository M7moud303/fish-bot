package com.fishbot.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * The gallery, when it is opened as its own window. The page lives in [GalleryPage], and this window is the only
 * way to it. This answers only what a page cannot: activity results and
 * going away. Back is the page's own - it registers with the platform's dispatcher.
 */
class GalleryActivity : Activity(), PageHost {

    /**
     * Every screen is built on the context the theme asks for: one night flag, set before anything
     * is inflated, so the first frame is already the right theme.
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(Theme.wrap(newBase))
    }

    private var page: GalleryPage? = null
    private var drag: SheetDrag? = null
    private var swipe: WindowSwipeBack? = null

    override val activity: Activity get() = this

    /** Closing a page finishes this window, and the page under it resumes: that is the landing. */
    override val closesWindow: Boolean get() = true

    /** The same gates home asks, from the one place that owns them. */
    override fun startAllowed(): Boolean = startGates()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = GalleryPage(this)
        page = p
        setContentView(p)
        p.attach()
        p.resume()
        PageTransition.rise(this)
        drag = SheetDrag(this, p) { finish() }
        // «السحب شغال ف كله»: the sideways drag back, from anywhere on the page, on top of the
        // pull-down the window already had. This is the rule the pages opened from home have had
        // since he asked for it; this window never did, so a horizontal swipe on it did nothing.
        swipe = WindowSwipeBack(this, p) { finish() }
    }

    /** A pull on the window's own chrome is the window's; everything else belongs to the page. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        // The sideways drag first: a horizontal move is the way back wherever it starts, including on
        // a list that scrolls vertically. A vertical move is left to the page.
        if (swipe?.onTouch(ev) == true) return true
        if (drag?.onTouch(ev) == true) return true
        return super.dispatchTouchEvent(ev)
    }

    /**
     * The migration's permission answer, sent to the page that asked.
     *
     * Without this the answer was dropped on the floor and the copy waited for the next open, so a permission
     * he granted changed nothing he could see.
     */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == GalleryPage.REQUEST_MIGRATE) page?.onMigrationAnswered()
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

    // No onActivityResult: deleting a frame is a plain file delete now, so there is no system
    // confirmation result to route back into the page.

    override fun onDestroy() {
        page?.detach()
        super.onDestroy()
    }
}
