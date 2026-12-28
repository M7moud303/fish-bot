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
 * Nothing is stored and nothing is recorded: image recording was removed from the app, so there is
 * no saved-frames gallery and no save rate to point at. The ledger line is the whole record.
 *
 * Material: cards, buttons and the page background are glass with body and depth and ZERO
 * darkening tint - only the blur and the emboss - and nothing is drawn over the text.
 */
class BotViewPage(context: Context, private val onBack: (() -> Unit)? = null) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).toInt()

    private lateinit var reads: LinearLayout
    private lateinit var diagLine: TextView
    private lateinit var readsEmpty: TextView

    /** One tick a second while the page is on screen: both logs are live, and neither is a file read. */
    private val tick = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            runCatching { refresh() }
            postDelayed(this, 1000L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runCatching { refresh() }
        postDelayed(tick, 1000L)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    init {
        // Fully transparent, not black: the page stands on home and only the glass over it may
        // tint. An opaque background here drew over the very content the blur is supposed to
        // show, so the glass read as black on the phone no matter what the surface did.
        setBackgroundColor(0x00000000)
        // The frosted layer: 45% transparent, so 55% of the page colour sits over what is behind.
        // The harness has no real backdrop to blur, so the frost is approximated with a soft
        // vertical wash; on the phone this is the blurred page underneath.
        // «المفروض هيا واقفه علي شاشه الرئيسية»: this page is an overlay standing on home, so its
        // background is the glass blur of the page underneath - zero darkening tint, nothing
        // opaque. Until a source is attached it is the plain field.
        // The glass and the back button belong to the door that holds this page, not to the page:
        // one shell for every page over home.
        // The title is added last: it floats over the rows, and a view added after it would cover
        // the words he asked to have «عايمه عالكل».
        buildLive()
        buildReads()
        // No title of its own: the shell draws it in the frosted band, above the list.
    }

    /** The floating pair: the back button on one side, the title centred at the same level. */
    private fun buildChrome() {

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
            // «حط العنوان من غير اي حاجه»: no card, no pill, no band behind the words - only the
            // black glow that hugs the letters. Nothing else is drawn behind a page title.
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(44)).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                // The title's top edge sits level with the floating button's bottom edge.
                topMargin = dp(FloatingBack.MARGIN_TOP_DP + FloatingBack.SIZE_DP) +
                    FloatingBack.statusBarInset(context)
            }
        }
        addView(title)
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
            // Clear of the page's edge: the heading ran into it and its last word was clipped.
            setPadding(dp(6), 0, dp(6), dp(10))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(10)
                marginEnd = dp(10)
            }
        }
        column.addView(heading)
        // What the recorder counted this session, in the numbers it already keeps - the same counters
        // its log line is built from, so the page and the file cannot disagree. He asked to see the
        // recording log in the app, not in a file.
        diagLine = TextView(context).apply {
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 13f
            setPadding(dp(6), 0, dp(6), dp(10))
        }
        column.addView(diagLine)
        // What is wrong, in the words the rest of the app uses, at the top of the page he opens to ask
        // what the bot can see. A teach that records nothing is almost always one of these two, and
        // this page used to list reads without ever saying that there were none to have.
        Diagnosis.both(context).takeIf { it.isNotBlank() }?.let { line ->
            column.addView(TextView(context).apply {
                text = line
                setTextColor(0xFFE8D48A.toInt())
                textSize = 13f
                setPadding(dp(6), 0, dp(6), dp(12))
            })
        }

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

    /** The last ledger lines drawn, so a tick that finds the same lines does not rebuild 40 rows. */
    private var shownLines: List<String> = emptyList()

    private fun buildReads() {
        val lines = runCatching {
            com.fishbot.record.RunLedger.read(context, 40)
        }.getOrElse { emptyList() }
        if (lines == shownLines && reads.childCount > 0) return
        shownLines = lines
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
        // The headline: what happened, in one line. Everything the line carries - the score, the
        // runner-up, the size that found it, where on the screen it was, how long it waited - is a
        // tap away in the detail, which is the shape he asked for: «بكم فريم و امتي و ازاي و ف اي
        // مكان و ايه الي كان موجود».
        val what = buildString {
            fields["event"]?.let { append(it) }
            fields["step"]?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            fields["outcome"]?.let { append(" · ").append(it) }
        }.ifBlank { line }
        val detail = buildString {
            fun row(label: String, value: String?) {
                if (value.isNullOrBlank() || value == "-") return
                append(label).append(": ").append(value).append("\n")
            }
            row("الوقت", when_)
            row("الحدث", fields["event"])
            row("الخطوة", fields["step"])
            row("المحاولة", fields["attempt"])
            row("النتيجة", fields["outcome"])
            row("الفريمات", fields["frames"])
            row("الطريقة", fields["how"])
            row("المكان", fields["at"])
            row("التطابق", fields["score"])
            row("أقرب منافس", fields["second"])
            row("النسبة", fields["ratio"])
            row("حجم القالب", fields["size"])
            row("الحد", fields["threshold"])
            row("الانتظار", fields["waited"]?.let { "$it مللي ثانية" })
        }.ifBlank { line }
        return TextView(context).apply {
            text = "$when_  $what"
            isClickable = true
            setOnClickListener {
                android.app.AlertDialog.Builder(context)
                    .setTitle("تفاصيل القراءة")
                    .setMessage(detail)
                    .setPositiveButton("تمام", null)
                    .show()
            }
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
            // It hugs its content now. A fixed 96dp was a workaround for a row that measured to
            // nothing inside a scroll, and the scroll is gone - so the height only made a one-line
            // entry float in the middle of a tall slab. The floor stays as a minimum, not a height.
            minimumHeight = dp(44)
            layoutParams = LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
    }

    /** The home content this page stands on: the glass blurs it. */
    /** Kept for the host: the door owns the glass, so the page has nothing to point at it. */
    @Suppress("UNUSED_PARAMETER")
    fun standOn(source: View) { }

    /** Publish the newest frame, or the empty state when the capture has not produced one. */
    fun refresh() {
        buildReads()
        showDiag()
    }

    /**
     * The recording counters, and why the last press was refused - the same facts RecordDiag writes
     * into its log line, read here instead of copied.
     */
    private fun showDiag() {
        if (!::diagLine.isInitialized) return
        val d = com.fishbot.capture.RecordDiag
        val line = buildString {
            append("التسجيل: لمسات ").append(d.touchStarts)
            append(" · ضغطات ").append(d.clicks)
            append(" · فريمات ").append(d.frames)
            append(" · خطوات مسجّلة ").append(d.diffsAccepted)
            if (d.lastRefusal.isNotBlank()) append("\nآخر رفض: ").append(d.lastRefusal)
        }
        if (diagLine.text?.toString() != line) diagLine.text = line
    }


}
