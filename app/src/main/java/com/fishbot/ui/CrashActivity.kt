package com.fishbot.ui

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView

/**
 * The last screen: what the app was doing when it died.
 *
 * Built from code alone - no layout, no theme of ours, no store, no resources - because it runs in a
 * process that has already failed once, and a crash screen that crashes is worse than none. It shows
 * the exception, its message and the first frames, big enough to photograph, and its text is
 * selectable so it can be copied.
 */
class CrashActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = Crash.lastText
        val tv = TextView(this).apply {
            setText(text.ifBlank { "لا يوجد نص كراش" })
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.BLACK)
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
            setPadding(32, 96, 32, 32)
            setTextIsSelectable(true)
        }
        setContentView(ScrollView(this).apply { addView(tv) })
    }
}
