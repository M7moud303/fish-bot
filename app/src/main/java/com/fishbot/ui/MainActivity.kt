package com.fishbot.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * The window the settings page used to be.
 *
 * The page itself is a view now (see [SettingsPage]), because the move to it is interactive: one
 * activity owns both pages and the finger carries the page across. This activity stays as the way
 * in until that deck is proven on his phone, so nothing about the app depends on the refactor
 * landing in one step.
 */
class MainActivity : Activity() {

    /**
     * Every screen is built on the context the theme asks for: one night flag, set before anything
     * is inflated, so the first frame is already the right theme.
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(Theme.wrap(newBase))
    }

    private lateinit var page: SettingsPage

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val host = FrameLayout(this)
        setContentView(host)
        page = SettingsPage(this)
        page.start(host)
    }

    override fun onResume() {
        super.onResume()
        if (::page.isInitialized) page.resume()
    }

    override fun onPause() {
        super.onPause()
        if (::page.isInitialized) page.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::page.isInitialized) page.destroy()
    }

    // No onBackPressed override: the page registers the platform's own back callback
    // (SettingsPage.start), and with enableOnBackInvokedCallback set the framework does not call
    // the deprecated override on 13 and up at all. Below 13 the platform finishes the window, and
    // the page's back ends in exactly that - onClose is activity.finish(). Two routes to one
    // behaviour is what made the back story unreadable in the first place.

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (::page.isInitialized && page.touch(ev)) return true
        return super.dispatchTouchEvent(ev)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (::page.isInitialized) page.result(requestCode, resultCode, data)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (::page.isInitialized) page.newIntent(intent)
    }

    companion object {
        const val EXTRA_START_CAPTURE = "start_capture"
        const val EXTRA_AUTO_CONSENT = "auto_consent"
    }
}
