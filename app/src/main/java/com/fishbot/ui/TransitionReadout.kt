package com.fishbot.ui

import android.app.Activity
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView

/**
 * TEMPORARY. A line on the screen during and just after a page change, so one screenshot from his
 * phone settles what four builds of guessing have not: which component was pushed, whether the
 * window is translucent, what the system animation scale is, and where the motion got to.
 *
 * Remove this file and its two call sites once the transition is right.
 */
object TransitionReadout {

    @JvmField
    var enabled: Boolean = true

    fun attach(activity: Activity, page: String, progress: () -> Float) {
        if (!enabled) return
        val root = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        val label = TextView(activity).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(0xB3000000.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setPadding(12, 6, 12, 6)
            text = line(activity, page, progress())
        }
        root.addView(label, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.START })

        val tick = object : Runnable {
            var frames = 0
            override fun run() {
                label.text = line(activity, page, progress())
                if (++frames < 90) label.postOnAnimation(this)
                else label.animate().alpha(0f).setDuration(400).withEndAction {
                    (label.parent as? FrameLayout)?.removeView(label)
                }.start()
            }
        }
        label.post(tick)
    }

    private fun line(activity: Activity, page: String, progress: Float): String {
        val translucent = try {
            val a = activity.obtainStyledAttributes(intArrayOf(android.R.attr.windowIsTranslucent))
            val v = a.getBoolean(0, false)
            a.recycle()
            v
        } catch (e: Exception) {
            false
        }
        val scale = android.provider.Settings.Global.getFloat(
            activity.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        )
        val target = activity.intent?.component?.className?.substringAfterLast('.')
            ?: activity.javaClass.simpleName
        val from = activity.callingActivity?.javaClass?.simpleName ?: "?"
        return "$from -> $target (${activity.javaClass.simpleName})\n" +
            "translucent=$translucent  animScale=$scale  progress=${"%.2f".format(progress)}"
    }
}
