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
import com.fishbot.record.StepFallback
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
    private val onRun: () -> Unit,
    /** Called after a step was dropped, so the page is rebuilt from the row as it is now. */
    private val onChanged: () -> Unit = {}
) {

    private val d = activity.resources.displayMetrics.density

    private companion object {
        /** The pinned control's height, and the air between it and the list. */
        const val PILL_DP = 56
        const val PILL_GAP_DP = 16
    }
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
            // The bottom space is the frosted zone plus the pinned pill plus a gap: the last row
            // used to run under both, and the pill sat on top of it.
            setPadding(
                dp(18),
                dp(PageBands.TOP_DP + 16),
                dp(18),
                dp(PageBands.BOTTOM_DP + PILL_DP + PILL_GAP_DP + 20)
            )
        }

        column.addView(PageHeader.section(activity, "الحالة"))
        column.addView(statusCard())
        column.addView(lastRunCard())
        column.addView(sectionTitle("المسار (${row.path.size})"))
        if (row.path.isEmpty()) {
            column.addView(emptyLine("مفيش خطوات مسار متعلمة للحدث ده"))
        } else {
            for ((i, step) in row.path.withIndex()) {
                column.addView(
                    stepRow(step, i, row.pathNotes.firstOrNull { it.id == step.id }, "path", row.path.size)
                )
            }
        }
        column.addView(sectionTitle("جو الحدث (${row.play.size})"))
        // Two kinds of row live in one list. A row taught before the last step was allowed to be
        // pressed still ends on an end screen: the bot sees that screen and does not press it.
        // Anything taught from now on presses its last step. Saying which one this row is here
        // keeps him from finding out by watching one stop where another taps.
        if (row.play.lastOrNull()?.action == StepAction.FINISHED) {
            column.addView(emptyLine("آخر خطوة: شاشة النهاية — البوت بيشوفها ومش بيدوسها"))
        }
        if (row.play.isEmpty()) {
            column.addView(emptyLine("مفيش خطوات لعب متعلمة للحدث ده"))
        } else {
            for ((i, step) in row.play.withIndex()) {
                column.addView(
                    stepRow(step, i, row.playNotes.firstOrNull { it.id == step.id }, "play", row.play.size)
                )
            }
        }

        scroll.addView(column)
        // The list ends above the pill instead of running under it: the scroll's own bottom edge is
        // the pill's height plus its margin and a gap, so no row is ever hidden under the control.
        view.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ).apply { bottomMargin = dp(PILL_DP + PILL_GAP_DP + 26) })

        // The title is the shell's, in the frosted band. The line under it belongs to the page.
        // «شغل الحدث»: the one action, pinned, gold, with the same pool of light the events page's
        // control has.
        val wrap = FrameLayout(activity).apply { clipChildren = false }
        val pill = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            // Its own body, like the record control on the events page: the locked slab, opaque, so
            // a row passing under it cannot read through the words.
            background = SlabFace(d, 28f, opaque = true)
            isClickable = row.pathTaught
            alpha = if (row.pathTaught) 1f else 0.45f
            setOnClickListener { if (row.pathTaught) onRun() }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(PILL_DP)
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        pill.addView(TextView(activity).apply {
            text = "شغل الحدث"
            IosTypography.apply(this, IosTypography.Style.BODY)
            setTextColor(Color.WHITE)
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
            // The card material every card in the app wears: a dark body that falls away from the
            // light, a lit top rim and a dark bottom one. The hero's milky glass body was tried here
            // first and read as a light grey block on a dark page, which is not his card at all.
            background = Surface.card(activity)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(100)
            ).apply { topMargin = dp(10) }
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
                    textSize = 34f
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
            ).apply { topMargin = dp(12) }
            setPadding(dp(18), dp(16), dp(18), dp(18))
        }
        // A row with no steps cannot have run, whatever its modified time says: updatedAt is written
        // when the row is taught or edited, and his screenshot showed «آخر تشغيل 01:20» and «تمام،
        // 0 خطوات» on a row that had never played. A card that claims a run he never had is worse
        // than a card that says nothing.
        val ran = row.updatedAt > 0L && (row.path.isNotEmpty() || row.play.isNotEmpty())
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
        // The bar under the run. It is drawn only when there is a run to describe, and it is full
        // only when that run finished clean: a row that never ran drew a full bar before this, and a
        // run that stopped on step five drew the same bar as one that ran through - both read to him
        // as "it worked", which is the one thing this card must never say wrongly.
        if (!ran) return card
        val clean = row.stopNote.isBlank() && !row.benched
        // A complete run carries no line at all. Full-width white under a row that is done reads as
        // an underline and says nothing; the line is only there to show how far a run got.
        if (clean) return card
        val track = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4)
            ).apply { topMargin = dp(14) }
            background = capsule(0x26FFFFFF)
        }
        if (clean) {
            track.addView(View(activity).apply {
                background = capsule(0xB3FFFFFF.toInt())
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            })
        }
        card.addView(track)
        return card
    }

    private fun capsule(color: Int): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(2).toFloat()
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
    private fun stepRow(
        step: FlowStep,
        index: Int,
        note: com.fishbot.record.StepNote?,
        kind: String,
        total: Int
    ): LinearLayout {
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            background = Surface.row(activity)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minimumHeight = dp(64)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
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
        body.addView(titleRow)
        if (note?.fragile == true) {
            // On its own line, under the name: in the row it sat on top of «الخطوة 2» instead of
            // beside it, and a chip over the words it belongs to is worse than no chip.
            body.addView(TextView(activity).apply {
                text = "هش"
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFFE8D48A.toInt())
                background = Surface.pill(activity)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(2), dp(8), dp(2))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            })
        }
        body.addView(TextView(activity).apply {
            text = subtitle(step, note)
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            setPadding(0, dp(2), 0, 0)
        })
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
        line.addView(body)
        // The one edit a taught row has: dropping a step he got wrong, instead of re-teaching the
        // whole path for it. Not on the first step (its picture is how the bot recognises the
        // event) and not when it is the only one left - the store refuses those two as well, and
        // this is only the reason he never sees a control that cannot work.
        if (index > 0 && total > 1) {
            line.addView(TextView(activity).apply {
                text = "امسح"
                setTextColor(0xFF9AA0A6.toInt())
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener { confirmDrop(step, kind) }
            })
        }

        return line
    }

    /** «امسح» on one step: he is asked once, then the row is rebuilt without it. */
    private fun confirmDrop(step: FlowStep, kind: String) {
        android.app.AlertDialog.Builder(activity)
            .setTitle("تمسح الخطوة دي؟")
            .setMessage("الخطوة ${row.path.indexOfFirst { it.id == step.id }.let { if (it >= 0) it + 1 else 0 }} هتتشال من الحدث. صورتها تفضل محفوظة.")
            .setNegativeButton("لا", null)
            .setPositiveButton("امسح") { _, _ ->
                Thread {
                    val result = com.fishbot.store.EventRows.dropStep(activity, row.id, kind, step.id)
                    activity.runOnUiThread { afterDrop(result) }
                }.start()
            }
            .show()
    }

    private fun afterDrop(result: com.fishbot.store.EventRows.StepDrop) {
        when (result) {
            com.fishbot.store.EventRows.StepDrop.DROPPED -> onChanged()
            com.fishbot.store.EventRows.StepDrop.ENTRY ->
                say("الخطوة الأولى مش بتتشال — صورتها اللي البوت بيعرف بيها الحدث")
            com.fishbot.store.EventRows.StepDrop.LAST ->
                say("لو شلت آخر خطوة الحدث مش هيدوس حاجة")
            com.fishbot.store.EventRows.StepDrop.MISSING -> say("الخطوة مش موجودة في الحدث")
            com.fishbot.store.EventRows.StepDrop.FAILED -> say("مش قادر أحفظ التغيير")
        }
    }

    private fun say(line: String) {
        android.widget.Toast.makeText(activity, line, android.widget.Toast.LENGTH_LONG).show()
    }

    private fun subtitle(step: FlowStep, note: com.fishbot.record.StepNote?): String {
        val what = when (step.action) {
            StepAction.TAP -> "دوسة"
            StepAction.WAIT -> "استنى"
            StepAction.FINISHED -> "خلص"
        }
        val bits = mutableListOf(what)
        // What the run does when this step's picture is not on the screen. Every taught step is
        // written with «تحاول تاني», which is the wrong answer for a dialog that only shows up on
        // some days: there the step is either taught (and the run stops on the days it is absent) or
        // deleted (and the run misses it on the days it is there). The row says which of the three
        // it is, in his words, so the switch that changes it has something to sit next to.
        bits.add(
            when (step.fallback) {
                StepFallback.STOP -> "لازم"
                StepFallback.SKIP -> "لو مش لقتها تعدّي"
                StepFallback.RETRY -> "تحاول تاني"
            }
        )
        if (step.repeat) bits.add("تتكرر")
        if (!note?.note.isNullOrBlank()) bits.add(note!!.note)
        return bits.joinToString(" · ")
    }


    /**
     * The pill is clear glass: the same body every button wears - the page's own capture under it,
     * a lit top rim and a dark bottom one - with no fill of its own. «مفيهوش اي لون».
     */
    private fun clearPill(): android.graphics.drawable.Drawable = Surface.button(activity)

    /** A circle with a filled centre: the stop mark, drawn rather than typed. */
    private inner class StopMark : android.graphics.drawable.Drawable() {
        private val stroke = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 1.8f * d
            color = Color.WHITE
        }
        private val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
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
