package com.fishbot.ui

import android.app.Activity
import android.os.Bundle

/**
 * «اللي البوت شايفه» as its own window.
 *
 * Text only: «استغني عنها خالص» - no live view and no pictures on this page. What it shows is the
 * runner's own record of what it read, step by step, newest first.
 */
class BotViewActivity : Activity() {

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(Theme.wrap(newBase))
    }

    private var page: BotViewPage? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = BotViewPage(this) { finish() }
        page = p
        setContentView(p)
        p.refresh()
        PageTransition.rise(this)
    }

    override fun onResume() {
        super.onResume()
        page?.refresh()
    }

    override fun onDestroy() {
        page = null
        super.onDestroy()
    }
}
