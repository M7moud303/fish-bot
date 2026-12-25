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

    override val activity: Activity get() = this

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = GalleryPage(this)
        page = p
        setContentView(p)
        p.attach()
        p.resume()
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
}
