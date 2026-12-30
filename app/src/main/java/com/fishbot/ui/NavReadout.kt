package com.fishbot.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.lang.ref.WeakReference

/**
 * The last page move, shown only when there is one to show.
 *
 * It appears when a transition finishes, holds for a few seconds, then fades away, so it is never
 * sitting over a control he wants to press. What stays is a small "السجل" handle in the corner: it
 * brings the readout back, and it is the way to the file when the readout is gone.
 */
object NavReadout {

    private const val TAG_PANEL = "nav-readout-panel"
    private const val TAG_HANDLE = "nav-readout-handle"

    /** How long the readout stays after a move before it fades out. */
    private const val HOLD_MS = 4_000L

    private val panels = ArrayList<WeakReference<LinearLayout>>()

    fun attach(activity: Activity) {
        // Nothing is added to the page any more. The readout used to dock a small panel in the
        // top corner, and in a right-to-left page that corner is exactly where the 303 card sits,
        // so it landed on the card every time a move finished. The trace is exported from a plain
        // row in متقدم instead; the record itself is unchanged.
        return
        @Suppress("UNREACHABLE_CODE")
        if (!NavTrace.enabled) return
        val root = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        if (root.findViewWithTag<android.widget.LinearLayout>(TAG_PANEL) != null) {
            refresh()
            return
        }
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val label = TextView(activity).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            letterSpacing = 0.01f
            setLineSpacing(0f, 1.12f)
            text = text()
        }
        val panel = LinearLayout(activity).apply {
            tag = TAG_PANEL
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(11).toFloat()
                setColor(0xCC000000.toInt())
            }
            addView(label)
            // Hidden until a move happens: the readout is never parked over the page.
            visibility = android.view.View.GONE
            alpha = 0f
        }
        val holder = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(panel, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        root.addView(holder, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            marginStart = dp(12)
            topMargin = dp(10)
        })
        panels.add(WeakReference(panel))
        panels.removeAll { it.get() == null }
    }

    /** A page settled, or a new page came up: show the last move, then let it fade. */
    fun refresh() {
        panels.removeAll { it.get() == null }
        for (ref in panels) {
            val panel = ref.get() ?: continue
            val label = panel.getChildAt(0) as? TextView ?: continue
            label.text = text()
            val activity = panel.context as? Activity ?: continue
            show(activity, panel, label)
        }
    }

    private fun show(activity: Activity, panel: LinearLayout, label: TextView) {
        label.text = text()
        if (panel.visibility != android.view.View.VISIBLE) {
            panel.visibility = android.view.View.VISIBLE
            panel.alpha = 0f
        }
        panel.animate().cancel()
        panel.animate().alpha(1f).setDuration(160L).start()
        val handler = Handler(Looper.getMainLooper())
        handler.removeCallbacksAndMessages(panel)
        handler.postAtTime({
            panel.animate().alpha(0f).setDuration(320L).withEndAction {
                panel.visibility = android.view.View.GONE
            }.start()
        }, panel, android.os.SystemClock.uptimeMillis() + HOLD_MS)
    }

    private fun onSave(activity: Activity, label: TextView) {
        // A file he can send, not a path he has to find: the fallback folder is app-private on Android
        // 11+, so the sentence named a place no file manager on his phone can open.
        val file = runCatching { NavTrace.exportFile(activity) }.getOrNull()
        val shared = file != null && com.fishbot.record.LedgerShare.shareFile(activity, file)
        label.text = when {
            file == null -> "مقدرتش أكتب الملف"
            shared -> "الملف جاهز — اختر مكان تبعته"
            else -> "الملف اتحفظ، والمشاركة مافتحتش — جرّب تاني"
        }
        Toast.makeText(activity, label.text, Toast.LENGTH_LONG).show()
        activity.window?.decorView?.postDelayed({ label.text = text() }, 6000L)
    }

    private fun text(): String {
        val s = NavTrace.last() ?: return "مفيش حركة اتسجلت لسه"
        val to = s.entered.ifEmpty { s.target }
        val line1 = "${s.from} → $to · ${s.source.label}"
        val line2 = "${s.totalMs} مللي · ${s.frames} فريم · ${s.drops} ضايعة"
        val line3 = "نافذة ${s.windowAnim} · ${s.activities} نوافذ · حركة ${s.animatorScale}"
        return "$line1\n$line2\n$line3"
    }
}
