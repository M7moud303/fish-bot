package com.fishbot.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.store.EventRow
import com.iosfeel.IosTypography
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * One event, opened: what he asked for when he tapped a row and got nothing.
 *
 * His own frame is the brief: the gold band and the title at the top, «الحالة» over a card split
 * into three counts, the last run with its gold line, then «المسار (n)» and «جو الحدث (n)» as rows
 * of steps, and one gold pill pinned at the bottom that runs the event.
 *
 * Nothing on this page is invented. The counts are the row's own steps, a step's row shows the
 * picture he taught and what that step does, «هش» is the flag the recorder sets at teach time, and
 * the last run is the row's own updatedAt and stopNote. Where the row has nothing, the page says so
 * in one line instead of drawing an empty card.
 */
class EventDetailPage(
    private val activity: com.fishbot.ui.HomeActivity,
    private val row: EventRow,
    private val onRun: () -> Unit
) {

    private val d = activity.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    val view: FrameLayout = FrameLayout(activity).apply {
        setBackgroundColor(Color.TRANSPARENT)
        clipToPadding = false
    }

    init {
        val scroll = ScrollView(activity).apply { isFillViewport = true }
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            // Clear of the floating title and the bottom pill.
            setPadding(dp(18), dp(PageHeader.TITLE_TOP_DP + 96), dp(18), dp(150))
        }

        column.addView(PageHeader.section(activity, "الحالة"))
        column.addView(statusCard())
        column.addView(lastRunCard())
        column.addView(sectionTitle("المسار (${row.path.size})"))
        if (row.path.isEmpty()) {
            column.addView(emptyLine("مفيش خطوات مسار متعلمة للحدث ده"))
        } else {
            for ((i, step) in row.path.withIndex()) {
                column.addView(stepRow(step, i, row.pathNotes.firstOrNull { it.id == step.id }))
            }
        }
        column.addView(sectionTitle("جو الحدث (${row.play.size})"))
        if (row.play.isEmpty()) {
            column.addView(emptyLine("مفيش خطوات لعب متعلمة للحدث ده"))
        } else {
            for ((i, step) in row.play.withIndex()) {
                column.addView(stepRow(step, i, row.playNotes.firstOrNull { it.id == step.id }))
            }
        }

        scroll.addView(column)
        view.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        // The header last, so it draws over the rows as they scroll under it - the same rule as
        // every other page. No action of its own: the back button is the shell's, and this page has
        // nothing else it can do that the pill at the bottom does not.
        view.addView(PageHeader.build(
            activity,
            title = row.name,
            subtitle = if (row.pathTaught) "اتعلم من الشاشة · ${row.names.size} اسم" else "لسه ماتعلمش",
            onBack = null,
            action = null
        ), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.TOP })

        // «شغل الحدث»: the one action, pinned, gold, with the same pool of light the events page's
        // control has.
        val wrap = FrameLayout(activity).apply { background = GoldHalo(d); clipChildren = false }
        val pill = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            background = goldPill()
            isClickable = row.pathTaught
            alpha = if (row.pathTaught) 1f else 0.45f
            setOnClickListener { if (row.pathTaught) onRun() }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { marginStart = dp(10); marginEnd = dp(10) }
        }
        pill.addView(TextView(activity).apply {
            text = "شغل الحدث"
            IosTypography.apply(this, IosTypography.Style.BODY)
            setTextColor(0xFF1E1806.toInt())
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
        })
        // The stop-in-a-circle his pill carries: the same mark the run's stop control wears, so the
        // button says what it does before the words are read.
        pill.addView(View(activity).apply {
            background = StopMark()
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(6) }
        })
        wrap.addView(pill)
        view.addView(wrap, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ).apply {
            gravity = Gravity.BOTTOM
            bottomMargin = dp(26)
            marginStart = dp(10)
            marginEnd = dp(10)
        })
    }

    /** The three counts, split by hairlines, exactly as his frame has them. */
    private fun statusCard(): LinearLayout {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            background = Surface.card(activity)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(88)
            ).apply { topMargin = dp(8) }
            setPadding(dp(6), 0, dp(6), 0)
        }
        fun cell(number: Int, label: String) {
            card.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                addView(TextView(activity).apply {
                    text = "$number"
                    setTextColor(Color.WHITE)
                    textSize = 26f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                })
                addView(TextView(activity).apply {
                    text = label
                    IosTypography.apply(this, IosTypography.Style.CAPTION)
                    setTextColor(0xFF9AA0A6.toInt())
                    gravity = Gravity.CENTER
                })
            })
            if (label != "خطوة هشة") {
                card.addView(View(activity).apply {
                    setBackgroundColor(0x1AFFFFFF)
                    layoutParams = LinearLayout.LayoutParams(dp(1), dp(40)).apply {
                        gravity = Gravity.CENTER_VERTICAL
                    }
                })
            }
        }
        cell(row.path.size, "خطوات المسار")
        cell(row.play.size, "خطوات اللعب")
        cell(row.fragileCount, "خطوة هشة")
        return card
    }

    /** The last run: when, and what it ended with - or the truth that it has not run. */
    private fun lastRunCard(): LinearLayout {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Surface.card(activity)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        val ran = row.updatedAt > 0L
        card.addView(TextView(activity).apply {
            text = if (ran) "آخر تشغيل " + stamp(row.updatedAt) else "لسه ماتشغّلش"
            IosTypography.apply(this, IosTypography.Style.BODY)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
        })
        card.addView(TextView(activity).apply {
            text = when {
                !ran -> "أول تشغيل هيكون من الزرار تحت"
                row.stopNote.isNotBlank() -> row.stopNote
                row.benched -> "موقوف — علّمه من جديد"
                else -> "تمام، " + row.path.size + " خطوات من غير وقفة"
            }
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            gravity = Gravity.END
            setPadding(0, dp(4), 0, 0)
        })
        // The gold line at the card's bottom edge: his frame has it on every last-run card, and it
        // is a rule of the card, not a progress reading we would have to invent.
        card.addView(View(activity).apply {
            setBackgroundColor(0xFFC8A94B.toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)
            ).apply { topMargin = dp(12) }
        })
        return card
    }

    private fun sectionTitle(text: String): TextView = PageHeader.section(activity, text)

    private fun emptyLine(text: String): TextView = TextView(activity).apply {
        this.text = text
        IosTypography.apply(this, IosTypography.Style.CAPTION)
        setTextColor(0xFF9AA0A6.toInt())
        setPadding(dp(4), dp(10), dp(4), dp(4))
    }

    /**
     * One step: the picture he taught, its number, and what the step does.
     *
     * The subtitle is the step's own facts - the action it performs and, when the recorder wrote a
     * note for it, that note. A step with a picture that did not decode says so instead of leaving a
     * hole where the picture should be.
     */
    private fun stepRow(step: FlowStep, index: Int, note: com.fishbot.record.StepNote?): LinearLayout {
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            background = Surface.row(activity)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(activity).apply {
            text = "الخطوة ${index + 1}"
            setTextColor(Color.WHITE)
            IosTypography.apply(this, IosTypography.Style.BODY)
            typeface = Typeface.DEFAULT_BOLD
        })
        if (note?.fragile == true) {
            titleRow.addView(TextView(activity).apply {
                text = "هش"
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFFE8D48A.toInt())
                background = Surface.pill(activity)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(2), dp(8), dp(2))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
            })
        }
        body.addView(titleRow)
        body.addView(TextView(activity).apply {
            text = subtitle(step, note)
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            setPadding(0, dp(2), 0, 0)
        })
        line.addView(body)

        // The picture, at his row thumbnail size: 50x39, r12.
        val thumb = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(50), dp(39)).apply { marginEnd = dp(10) }
        }
        val crop = step.image?.let { File(it) }
        val decoded = if (crop != null && crop.isFile) {
            android.graphics.BitmapFactory.decodeFile(crop.absolutePath)
        } else null
        thumb.addView(if (decoded != null) ImageView(activity).apply {
            setImageBitmap(decoded)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = Surface.iconBg(activity)
            layoutParams = FrameLayout.LayoutParams(dp(50), dp(39))
        } else TextView(activity).apply {
            text = "?"
            setTextColor(0xFF6B7075.toInt())
            gravity = Gravity.CENTER
            background = Surface.iconBg(activity)
            layoutParams = FrameLayout.LayoutParams(dp(50), dp(39))
        })
        line.addView(thumb)
        return line
    }

    private fun subtitle(step: FlowStep, note: com.fishbot.record.StepNote?): String {
        val what = when (step.action) {
            StepAction.TAP -> "دوسة"
            StepAction.WAIT -> "استنى"
            StepAction.FINISHED -> "خلص"
        }
        val bits = mutableListOf(what)
        if (step.repeat) bits.add("تتكرر")
        if (!note?.note.isNullOrBlank()) bits.add(note!!.note)
        return bits.joinToString(" · ")
    }


    /** The pill's own body: his gold, lit at the top and falling away at the bottom. */
    private fun goldPill(): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFFEBD07A.toInt(), 0xFFBE9A3F.toInt())
        ).apply {
            cornerRadius = dp(28).toFloat()
        }

    /** A circle with a filled centre: the stop mark, drawn rather than typed. */
    private inner class StopMark : android.graphics.drawable.Drawable() {
        private val stroke = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 1.8f * d
            color = 0xFF1E1806.toInt()
        }
        private val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E1806.toInt()
        }
        override fun draw(canvas: android.graphics.Canvas) {
            val r = bounds
            val rad = minOf(r.width(), r.height()) / 2f - stroke.strokeWidth
            canvas.drawCircle(r.exactCenterX(), r.exactCenterY(), rad, stroke)
            canvas.drawCircle(r.exactCenterX(), r.exactCenterY(), rad * 0.42f, dot)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun stamp(at: Long): String {
        val time = SimpleDateFormat("HH:mm", Locale.US).format(Date(at))
        val today = Calendar.getInstance()
        val when_ = Calendar.getInstance().apply { timeInMillis = at }
        val sameDay = today.get(Calendar.YEAR) == when_.get(Calendar.YEAR) &&
            today.get(Calendar.DAY_OF_YEAR) == when_.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) "$time، النهاردة" else time
    }
}
