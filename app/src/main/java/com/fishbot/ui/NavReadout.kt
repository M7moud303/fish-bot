package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.lang.ref.WeakReference

/**
 * The last page move, on the screen, small enough to ignore and plain enough to screenshot.
 *
 * Three short lines: where it went and what started it, how long it took and how many frames it
 * cost, and what the window and the system were doing at the time. A save control under it writes
 * the whole trace to a file, which is the thing that can be sent back.
 */
object NavReadout {

    private const val TAG = "nav-readout"

    private val labels = ArrayList<WeakReference<TextView>>()

    /** Adds the readout to this page, once. Called for every page that comes to the front. */
    fun attach(activity: Activity) {
        if (!NavTrace.enabled) return
        val root = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        val existing = root.findViewWithTag<TextView>(TAG)
        if (existing != null) {
            existing.text = text(activity)
            return
        }
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val label = TextView(activity).apply {
            tag = TAG
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            letterSpacing = 0.01f
            setLineSpacing(0f, 1.12f)
            text = text(activity)
        }
        val save = TextView(activity).apply {
            text = "احفظ السجل"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(7).toFloat()
                setColor(0x40FFFFFF)
            }
            isClickable = true
            setOnClickListener { onSave(activity, label) }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(11).toFloat()
                setColor(0xCC000000.toInt())
            }
            addView(label)
            addView(save, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) })
        }
        root.addView(box, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            marginStart = dp(12)
            bottomMargin = dp(14)
        })
        labels.add(WeakReference(label))
        labels.removeAll { it.get() == null }
    }

    /** A page settled, or a new page came up: every live readout shows the same last move. */
    fun refresh() {
        labels.removeAll { it.get() == null }
        for (ref in labels) {
            val tv = ref.get() ?: continue
            tv.text = text(tv.context)
        }
    }

    private fun onSave(activity: Activity, label: TextView) {
        val where = runCatching { NavTrace.export(activity) }.getOrElse { "مقدرتش أكتب الملف" }
        label.text = "اتحفظ في:\n$where"
        Toast.makeText(activity, "السجل اتحفظ في $where", Toast.LENGTH_LONG).show()
        activity.window?.decorView?.postDelayed({
            label.text = text(activity)
        }, 6000L)
    }

    private fun text(context: Context): String {
        val s = NavTrace.last() ?: return "مفيش حركة اتسجلت لسه"
        val to = s.entered.ifEmpty { s.target }
        val line1 = "${s.from} → $to · ${s.source.label}"
        val line2 = "${s.totalMs} مللي · ${s.frames} فريم · ${s.drops} ضايعة"
        val line3 = "نافذة ${s.windowAnim} · ${s.activities} نوافذ · حركة ${s.animatorScale}"
        return "$line1\n$line2\n$line3"
    }
}
