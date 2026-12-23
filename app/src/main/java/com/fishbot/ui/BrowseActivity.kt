package com.fishbot.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Browse, when it is opened as its own window. The page itself lives in [BrowsePage], so the same
 * page can also live inside the deck with no second copy of the rendering. This only answers what a
 * page cannot answer for itself: activity results, back, and going away.
 */
class BrowseActivity : Activity(), PageHost {

    private var page: BrowsePage? = null

    override val activity: Activity get() = this

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = BrowsePage(this, intent)
        page = p
        setContentView(p)
        p.attach()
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
