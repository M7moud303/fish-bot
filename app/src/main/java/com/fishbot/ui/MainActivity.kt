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

    override fun onBackPressed() {
        if (::page.isInitialized) page.back() else super.onBackPressed()
    }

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
