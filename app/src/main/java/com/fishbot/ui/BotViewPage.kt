package com.fishbot.ui

import android.content.Context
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
 * «اللي البوت شايفه»: what the bot read and when, as a log.
 *
 * «استغني عنها خالص»: no live view and no pictures. One row per read the runner recorded, newest
 * first, each carrying the time, the event and step, the score it got, where on the screen it was,
 * and how it ended - enough to follow a run by reading it.
 *
 * Nothing is stored: «خليه يعرض لايف و خلاص و مبيحفظش حاجة». The pictures he keeps are the ones
 * «تسجيل الصور» writes, at the speed «سرعة الحفظ» sets, and that path is untouched.
 *
 * Material: cards, buttons and the page background are glass with body and depth and ZERO
 * darkening tint - only the blur and the emboss - and nothing is drawn over the text.
 */
class BotViewPage(context: Context, private val onBack: (() -> Unit)? = null) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).toInt()

    private lateinit var blur: BlurPageSurface
    private lateinit var reads: LinearLayout
    private lateinit var readsEmpty: TextView

    init {
        setBackgroundColor(0xFF000000.toInt())
        // The frosted layer: 45% transparent, so 55% of the page colour sits over what is behind.
        // The harness has no real backdrop to blur, so the frost is approximated with a soft
        // vertical wash; on the phone this is the blurred page underneath.
        // «المفروض هيا واقفه علي شاشه الرئيسية»: this page is an overlay standing on home, so its
        // background is the glass blur of the page underneath - zero darkening tint, nothing
        // opaque. Until a source is attached it is the plain field.
        blur = BlurPageSurface(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        addView(blur)
        buildChrome()
        buildLive()
        buildReads()
    }

    /** The floating pair: the back button on one side, the title centred at the same level. */
    private fun buildChrome() {
        // The app's one floating back button: same place, same size, same material everywhere.
        addView(FloatingBack.button(context) { onBack?.invoke() })

        // «اعمل العنوان عادي من غير اي كارت و خليه عائم و خلي وراه ضباب و كبره شويه و خليه ف نص
        // الصفحه قريب من مستوي الزرار»: no card behind it. The fog is a soft pool of light drawn
        // behind the text, and the text itself carries a glow so it floats over it.
        val title = TextView(context).apply {
            text = "اللي البوت شايفه"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            // «ضباب»: a dark soft glow that hugs the letters and fades out around them - a blurred
            // shadow on the text, never a band behind the whole title.
            setShadowLayer(22f, 0f, 0f, 0xE6000000.toInt())
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(44)).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                // The title's top edge sits level with the floating button's bottom edge.
                topMargin = dp(FloatingBack.MARGIN_TOP_DP + FloatingBack.SIZE_DP)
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

    /** The log, newest first: time, what it read, which step, and how it ended. */
    private fun buildLive() {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // Below the whole header, not beside it: the title's top edge is the button's bottom
            // edge, so the heading starts under the title with clear air between them.
            setPadding(
                dp(16),
                dp(FloatingBack.MARGIN_TOP_DP + FloatingBack.SIZE_DP + 44 + 16),
                dp(16),
                dp(16)
            )
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        val heading = TextView(context).apply {
            text = "اللي قراه و امتى"
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 13f
            setPadding(dp(6), 0, dp(6), dp(10))
        }
        column.addView(heading)

        // No ScrollView between the page and the rows: inside one, every row measured to zero
        // height and the page showed nothing while the ledger had lines. The rows go straight into
        // the column; the column is the page's own height, so nothing has to be measured twice.
        reads = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
            )
        }
        // The rows go straight onto the page, under the header, with their own margin: inside the
        // padded column they were added but never painted.
        addView(reads, LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(FloatingBack.MARGIN_TOP_DP + FloatingBack.SIZE_DP + 44 + 16 + 30)
            marginStart = dp(16)
            marginEnd = dp(16)
        })
        readsEmpty = TextView(context).apply {
            text = "مفيش قراءات لسه — البوت لسه ما قريش حاجة في الجلسة دي"
            setTextColor(0x99FFFFFF.toInt())
            textSize = 13f
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = FloatingBack.panel(context, 18f)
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
        // A value can hold spaces (the event name does), so the line is cut at key= boundaries
        // rather than on every space - splitting on spaces turned the name into its first word.
        val fields = Regex("(\\w+)=([^=]*?)(?= \\w+=|$)").findAll(line)
            .associate { it.groupValues[1] to it.groupValues[2].trim() }
        val when_ = fields["t"]?.toLongOrNull()?.let { ms ->
            java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(ms))
        } ?: "--:--:--"
        val what = buildString {
            fields["event"]?.let { append(it) }
            fields["step"]?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            fields["attempt"]?.takeIf { it.isNotBlank() }?.let { append(" · محاولة ").append(it) }
            fields["score"]?.takeIf { it != "-" }?.let { append(" · تطابق ").append(it) }
            fields["at"]?.takeIf { it != "-" }?.let { append(" · عند ").append(it) }
            fields["outcome"]?.let { append(" · ").append(it) }
        }.ifBlank { line }
        return TextView(context).apply {
            text = "$when_  $what"
            setTextColor(0xE6FFFFFF.toInt())
            gravity = Gravity.CENTER_VERTICAL
            textSize = 13f
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = FloatingBack.panel(context, 18f)
            // A row that measured to nothing inside the scroll is a row nobody can read: the
            // height is a floor now, not a wrap the parent can collapse.
            // An explicit height: with WRAP_CONTENT (and with minHeight) the row measured zero and
            // painted nothing, whatever the reason the parent was not offering it a size.
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, dp(96)
            ).apply { bottomMargin = dp(8) }
        }
    }

    /** The home content this page stands on: the glass blurs it. */
    fun standOn(source: View) {
        blur.source = source
        (context as? android.app.Activity)?.let { a -> blur.post { blur.refresh(a) } }
    }

    /** Publish the newest frame, or the empty state when the capture has not produced one. */
    fun refresh() {
        buildReads()
    }

    /** Where the back button lives, so the page host can wire it. */
    val backButton: View get() = getChildAt(2)
}
