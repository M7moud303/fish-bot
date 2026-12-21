package com.fishbot

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dev.glasskit.GlassSwitch

/**
 * The events list: the known event types, ticked and reordered the way he wants them, plus a run
 * button and a monitor switch. It only arranges what the profile already knows; the images still
 * come from the profile.
 */
class EventsSection(private val activity: Activity) {

    private val profile = GameProfiles.current()

    fun bind(container: LinearLayout) {
        container.removeAllViews()
        val flow = FlowLoader.load(activity, profile)

        container.addView(label("الأحداث"))
        container.addView(hint("علّم على اللي تحبه، وارتّبه بالسهمين. البوت بيلاقي اللي موجود النهارده لوحده."))

        if (flow.isEmpty) {
            container.addView(hint("مفيش أحداث معروفة لسه — ضيف صورها في البروفايل."))
        } else {
            for (id in FlowPrefs.orderedIds(activity, profile.id, flow.events)) {
                val event = flow.events.firstOrNull { it.id == id } ?: continue
                container.addView(row(event))
            }
        }

        container.addView(monitorRow())
        container.addView(runButton())
    }

    private fun row(event: FlowEvent): LinearLayout {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setBackgroundResource(dev.glasskit.R.drawable.bg_row)
        row.setPadding(dp(14), dp(10), dp(10), dp(10))
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }

        val name = TextView(activity)
        name.text = event.name
        name.setTextColor(activity.getColor(dev.glasskit.R.color.label))
        name.textSize = 14f
        name.maxLines = 1
        name.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(name)

        row.addView(arrow("▲", event, -1))
        row.addView(arrow("▼", event, 1))

        val toggle = GlassSwitch(activity)
        toggle.isChecked = FlowPrefs.isEnabled(activity, profile.id, event.id)
        toggle.contentDescription = event.name
        toggle.layoutParams = LinearLayout.LayoutParams(dp(51), dp(31)).apply { marginStart = dp(10) }
        toggle.onCheckedChange { on ->
            FlowPrefs.setEnabled(activity, profile.id, event.id, on)
        }
        row.addView(toggle)
        return row
    }

    private fun arrow(glyph: String, event: FlowEvent, delta: Int): Button {
        val button = Button(activity)
        button.text = glyph
        button.textSize = 12f
        button.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
        button.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
        button.minWidth = 0
        button.minHeight = 0
        button.setPadding(0, 0, 0, 0)
        button.layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(6) }
        button.setOnClickListener {
            FlowPrefs.move(activity, profile.id, FlowLoader.load(activity, profile).events, event.id, delta)
            (it.parent as? ViewGroup)?.let { parent ->
                (parent.parent as? LinearLayout)?.let { section -> bind(section) }
            }
        }
        return button
    }

    private fun monitorRow(): LinearLayout {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setBackgroundResource(dev.glasskit.R.drawable.bg_row)
        row.setPadding(dp(14), dp(12), dp(14), dp(12))
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }

        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL
        column.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val title = TextView(activity)
        title.text = "مراقبة فقط"
        title.setTextColor(activity.getColor(dev.glasskit.R.color.label))
        title.textSize = 14f
        column.addView(title)
        column.addView(hint("بيسجل اللي كان هيعمله من غير ما يدوس"))
        row.addView(column)

        val toggle = GlassSwitch(activity)
        toggle.isChecked = FlowPrefs.monitorOnly(activity, profile.id, true)
        toggle.layoutParams = LinearLayout.LayoutParams(dp(51), dp(31)).apply { marginStart = dp(12) }
        toggle.onCheckedChange { on -> FlowPrefs.setMonitorOnly(activity, profile.id, on) }
        row.addView(toggle)
        return row
    }

    private fun runButton(): Button {
        val button = Button(activity)
        button.text = "شغّل الأوتوبايلوت"
        button.textSize = 14f
        button.setTextColor(activity.getColor(dev.glasskit.R.color.label))
        button.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
        button.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48)
        ).apply { topMargin = dp(10) }
        button.setOnClickListener {
            CaptureService.setAutopilot(true)
            val monitor = FlowPrefs.monitorOnly(activity, profile.id, true)
            android.widget.Toast.makeText(
                activity,
                if (monitor) "الأوتوبايلوت اشتغل — مراقبة فقط" else "الأوتوبايلوت اشتغل",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
        return button
    }

    private fun label(text: String): TextView {
        val view = TextView(activity)
        view.text = text
        view.setTextColor(activity.getColor(dev.glasskit.R.color.label))
        view.textSize = 15f
        view.setTypeface(view.typeface, android.graphics.Typeface.BOLD)
        view.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18) }
        return view
    }

    private fun hint(text: String): TextView {
        val view = TextView(activity)
        view.text = text
        view.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
        view.textSize = 12f
        view.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3) }
        return view
    }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
