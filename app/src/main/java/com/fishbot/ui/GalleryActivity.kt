package com.fishbot.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * The gallery, when it is opened as its own window. The page lives in [GalleryPage], so the same
 * page can also live inside the deck. This answers only what a page cannot: activity results, back,
 * and going away.
 */
class GalleryActivity : Activity(), PageHost {

    private var page: GalleryPage? = null

    override val activity: Activity get() = this

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = GalleryPage(this)
        page = p
        setContentView(p)
        p.attach()
        p.resume()
    }

    override fun startForResult(intent: Intent, requestCode: Int) {
        @Suppress("DEPRECATION")
        startActivityForResult(intent, requestCode)
    }

    override fun closePage() {
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        page?.onResult(requestCode, resultCode, data)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        page?.back()
    }

    override fun onDestroy() {
        page?.detach()
        super.onDestroy()
    }
}
