package com.fishbot.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * «اللي البوت شايفه»: the live frame, and what the bot read and when.
 *
 * Two halves. The top is the newest frame the capture produced, in a glass card. Under it, one row
 * per read the runner recorded, newest first, with its time - so "what did it see, and when" is
 * answered by the app's own record rather than by a guess.
 *
 * Nothing is stored: «خليه يعرض لايف و خلاص و مبيحفظش حاجة». The pictures he keeps are the ones
 * «تسجيل الصور» writes, at the speed «سرعة الحفظ» sets, and that path is untouched.
 *
 * Material: cards and buttons are glass with body and depth (Surface.card / Surface.button); the
 * page's own background is the frosted layer at 45% transparency; nothing is drawn over the text.
 */
class BotViewPage(context: Context) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).toInt()

    private lateinit var live: ImageView
    private lateinit var liveEmpty: TextView
    private var shown: Bitmap? = null
    private lateinit var reads: LinearLayout
    private lateinit var readsEmpty: TextView

    init {
        setBackgroundColor(0xFF000000.toInt())
        // The frosted layer: 45% transparent, so 55% of the page colour sits over what is behind.
        // The harness has no real backdrop to blur, so the frost is approximated with a soft
        // vertical wash; on the phone this is the blurred page underneath.
        addView(View(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x8C2A2E36.toInt(), 0x8C1A1D23.toInt())
            )
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        })
        buildChrome()
        buildLive()
        buildReads()
    }

    /** The floating pair: the back button on one side, the title centred at the same level. */
    private fun buildChrome() {
        val back = TextView(context).apply {
            text = "‹"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 22f
            gravity = Gravity.CENTER
            background = Surface.button(context)
            isClickable = true
            contentDescription = "رجوع"
            layoutParams = LayoutParams(dp(44), dp(44)).apply {
                marginStart = dp(18); topMargin = dp(24)
                gravity = Gravity.TOP or Gravity.START
            }
        }
        addView(back)

        val title = TextView(context).apply {
            text = "اللي البوت شايفه"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = Surface.pill(context)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = dp(24)
            }
        }
        addView(title)
    }

    /** A soft pool of light behind a floating control, the way the 303 card floats. */
    private fun fog(size: Int): View = View(context).apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x33FFFFFF, 0x0FFFFFFF, 0x00FFFFFF)
        )
        layoutParams = LayoutParams(dp(44), dp(44)).apply {
            marginStart = dp(18); topMargin = dp(24)
            gravity = Gravity.TOP or Gravity.START
        }
        alpha = 0.5f
    }

    private fun fogTitle(): View = View(context).apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x2EFFFFFF, 0x0AFFFFFF, 0x00FFFFFF)
        )
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(44)).apply {
            topMargin = dp(18); marginStart = dp(60); marginEnd = dp(60)
            gravity = Gravity.TOP
        }
    }

    private fun buildLive() {
        val card = FrameLayout(context).apply {
            background = Surface.card(context)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(320)).apply {
                topMargin = dp(86)
            }
        }
        live = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        liveEmpty = TextView(context).apply {
            text = "مفيش صورة لسه — أول ما البوت يشوف الشاشة هتظهر هنا"
            setTextColor(0x99FFFFFF.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        card.addView(live)
        card.addView(liveEmpty)

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        column.addView(card)

        val heading = TextView(context).apply {
            text = "اللي قراه و امتى"
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 13f
            setPadding(dp(6), dp(18), dp(6), dp(8))
        }
        column.addView(heading)

        reads = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        scroll.addView(reads)
        column.addView(scroll)
        readsEmpty = TextView(context).apply {
            text = "مفيش قراءات لسه — البوت لسه ما قريش حاجة في الجلسة دي"
            setTextColor(0x99FFFFFF.toInt())
            textSize = 13f
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        addView(column)
    }

    private fun buildReads() {
        val lines = runCatching {
            com.fishbot.record.RunLedger.read(context, 40)
        }.getOrElse { emptyList() }
        reads.removeAllViews()
        for (line in lines.asReversed()) {
            reads.addView(readRow(line))
        }
        if (lines.isEmpty()) reads.addView(readsEmpty)
    }

    /** One read: the sentence the runner wrote, in a glass row, with its time. */
    private fun readRow(line: String): View {
        val fields = line.split(" ").filter { it.contains("=") }
            .associate { it.substringBefore("=") to it.substringAfter("=") }
        val when_ = fields["t"]?.toLongOrNull()?.let { ms ->
            java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(ms))
        } ?: "--:--:--"
        val what = buildString {
            fields["event"]?.let { append(it) }
            fields["step"]?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            fields["outcome"]?.let { append(" · ").append(it) }
        }.ifBlank { line }
        return TextView(context).apply {
            text = "$when_  $what"
            setTextColor(0xE6FFFFFF.toInt())
            textSize = 12f
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = Surface.card(context)
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
    }

    /** Draw one frame in the live card. */
    fun showFrame(bmp: Bitmap) {
        shown = bmp
        live.setImageBitmap(bmp)
        live.visibility = View.VISIBLE
        liveEmpty.visibility = View.GONE
    }

    /** Publish the newest frame, or the empty state when the capture has not produced one. */
    fun refresh() {
        val bmp: Bitmap? = LatestFrame.bitmap ?: shown
        if (bmp != null) {
            live.setImageBitmap(bmp)
            live.visibility = View.VISIBLE
            liveEmpty.visibility = View.GONE
        } else {
            live.visibility = View.GONE
            liveEmpty.visibility = View.VISIBLE
        }
        buildReads()
    }

    /** Where the back button lives, so the page host can wire it. */
    val backButton: View get() = getChildAt(2)
}
