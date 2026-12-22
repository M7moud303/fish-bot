package com.fishbot.ui

import com.fishbot.R
import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The one screen: what the app is doing right now, three figures, one action worth pressing, and the
 * events he teaches and runs. Everything else lives behind the gear.
 *
 * The shape is fixed: a header card that holds the wordmark, the state and every warning line; a row
 * of three figures; one primary action; then the events. Row actions are secondary by design, so
 * nothing on this screen shouts as loudly as the thing he should press.
 */
class HomeActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var dot: ImageView
    private lateinit var statusTitle: TextView
    private lateinit var statusSub: TextView
    private lateinit var warnLine: TextView
    private lateinit var metricCapture: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var pendingRow: String? = null

    // Reading the rows is a file read per row; it never runs on the thread that draws the screen.
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var rows: List<EventRow> = emptyList()
    private var rowsLoaded = false

    private val ticker = object : Runnable {
        override fun run() {
            renderStatus()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Crash.install(this)
        val scroll = ScrollView(this)
        // The field the glass sits on: static, cached, no blur and no per-frame work.
        scroll.background = ObsidianBackdrop()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(96))
        }
        scroll.addView(root)
        setContentView(scroll)
        build()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        build()
        refresh()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        io.shutdownNow()
    }

    /**
     * Loads the profiles and the rows off the main thread, then redraws once they are in. On a phone
     * with a dozen taught rows the old way read every one of them before the first frame.
     */
    private fun refresh() {
        io.execute {
            val loaded = try {
                GameProfiles.load(this)
                EventRows.list(this)
            } catch (e: Exception) {
                null
            } ?: return@execute
            handler.post {
                if (isFinishing || isDestroyed) return@post
                rows = loaded
                rowsLoaded = true
                build()
            }
        }
    }

    private var backPressedAt = 0L

    /** On the main screen back never leaves by accident: it says so once, then closes. */
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val now = System.currentTimeMillis()
        if (now - backPressedAt < 2000L) {
            super.onBackPressed()
            return
        }
        backPressedAt = now
        Say.show(this, getString(R.string.home_back_again))
    }

    // ---------------------------------------------------------------- the screen

    private fun build() {
        root.removeAllViews()
        root.addView(headerCard())
        root.addView(metricsRow())
        root.addView(primaryAction())
        if (!rowsLoaded) {
            renderStatus()
            return
        }
        // Nothing taught yet: the primary button and its caption are the whole story, so the list
        // does not repeat them with an empty heading.
        if (rows.isEmpty()) {
            renderStatus()
            return
        }
        root.addView(sectionLabel(getString(R.string.home_section_events, rows.size)))
        val primaryRow = rows.firstOrNull { it.pathTaught && !it.benched }
        for (row in rows) root.addView(rowCard(row, isPrimary = row.id == primaryRow?.id))
        // The state belongs on the first frame, not one tick later.
        renderStatus()
    }

    /** Wordmark, state, and every line that tells him something is wrong - all inside one card. */
    private fun headerCard(): LinearLayout {
        // With no sub-lines and no warning there is nothing under the state, so the card hugs the
        // wordmark instead of holding an empty band.
        val hasDetail = LiveStatus.lines().isNotBlank() || TeachDiag.line.isNotBlank() ||
            Crash.last(this).isNotBlank()
        val padV = if (hasDetail) dp(14) else dp(8)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(dev.glasskit.R.drawable.bg_panel)
            setPadding(dp(16), padV, dp(16), padV)
        }
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        }
        val wordmark = TextView(this).apply {
            text = "303"
            setTextColor(getColor(dev.glasskit.R.color.label))
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.02f
        }
        top.addView(wordmark, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val gear = android.widget.ImageButton(this).apply {
            setImageResource(com.fishbot.R.drawable.ic_settings)
            setBackgroundResource(dev.glasskit.R.drawable.bg_circle)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            contentDescription = "الإعدادات"
            setOnClickListener { startActivity(Intent(this@HomeActivity, MainActivity::class.java)) }
        }
        top.addView(gear)
        card.addView(top)

        val state = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            setPadding(0, if (hasDetail) dp(12) else dp(6), 0, 0)
        }
        dot = ImageView(this).apply {
            setImageResource(com.fishbot.R.drawable.ic_status_dot_off)
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) }
        }
        state.addView(dot)
        statusTitle = TextView(this).apply {
            setTextColor(getColor(dev.glasskit.R.color.label))
            textSize = 15f
        }
        state.addView(statusTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(state)

        statusSub = TextView(this).apply {
            setTextColor(getColor(dev.glasskit.R.color.muted))
            textSize = 12f
            setPadding(0, dp(6), 0, 0)
        }
        card.addView(statusSub)

        warnLine = TextView(this).apply {
            setTextColor(getColor(dev.glasskit.R.color.amber))
            textSize = 12f
            setPadding(0, dp(6), 0, 0)
            visibility = android.view.View.GONE
        }
        card.addView(warnLine)

        val lastCrash = Crash.last(this)
        if (lastCrash.isNotBlank()) {
            card.addView(
                TextView(this).apply {
                    text = getString(R.string.home_crash_line, lastCrash)
                    setTextColor(getColor(dev.glasskit.R.color.rose))
                    textSize = 12f
                    setPadding(0, dp(6), 0, 0)
                    isClickable = true
                    setOnClickListener {
                        Crash.clear(this@HomeActivity)
                        build()
                    }
                }
            )
        }
        return card
    }

    /** Three figures, all of them counted: taught rows, taught steps, and whether capture is live. */
    private fun metricsRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
        }
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }

        val steps = rows.sumOf { it.path.size }
        row.addView(metric("${rows.size}", "الأحداث"), weight())
        row.addView(metric("$steps", getString(R.string.home_metrics_steps)), weight())
        metricCapture = metric("${LiveStatus.framesThisSession()}", getString(R.string.home_metrics_frames))
        row.addView(metricCapture, weight())
        return row
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        .apply { marginStart = dp(6); marginEnd = dp(6) }

    private fun metric(value: String, caption: String): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(dev.glasskit.R.drawable.bg_row)
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }
        box.addView(
            TextView(this).apply {
                text = value
                setTextColor(getColor(dev.glasskit.R.color.label))
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )
        box.addView(
            TextView(this).apply {
                text = caption
                setTextColor(getColor(dev.glasskit.R.color.muted))
                textSize = 11f
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(2), 0, 0)
            }
        )
        return box
    }

    /**
     * One action, and only one. It is the teach when nothing is taught, and the run of the row that
     * has a path when there is one; its caption says which row, so its meaning is never a guess.
     */
    private fun primaryAction(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }

        val runnable = rows.firstOrNull { it.pathTaught && !it.benched }
        val button = Button(this).apply {
            text = when {
                runnable != null -> getString(R.string.home_run_row, runnable.name)
                else -> getString(R.string.home_action_teach)
            }
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(dev.glasskit.R.color.bg))
            setBackgroundResource(com.fishbot.R.drawable.bg_primary)
            minWidth = 0
            minHeight = 0
            stateListAnimator = null
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
            )
            setOnClickListener {
                if (runnable != null) runRow(runnable) else askRowName()
            }
        }
        box.addView(button)
        // A caption appears only when it says something the button does not: a button that already
        // names the row does not need the name said again underneath it.
        val caption = when {
            runnable != null -> ""
            rows.isEmpty() -> "مفيش صفوف لسه — ابدأ بتعليم أول صف"
            else -> "الصفوف دي محتاجة مسار — علّم واحد منهم"
        }
        if (caption.isNotEmpty()) {
            box.addView(
                TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    gravity = Gravity.START
                    text = caption
                    setTextColor(getColor(dev.glasskit.R.color.muted))
                    textSize = 11f
                    setPadding(dp(4), dp(6), dp(4), 0)
                }
            )
        }
        return box
    }

    /** One row, one secondary action. It never takes the weight of the primary button. */
    private fun rowCard(row: EventRow, isPrimary: Boolean): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(dev.glasskit.R.drawable.bg_row)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }

        card.addView(
            TextView(this).apply {
                text = row.name
                setTextColor(getColor(dev.glasskit.R.color.label))
                textSize = 16f
            }
        )
        card.addView(
            TextView(this).apply {
                text = when {
                    row.benched -> getString(R.string.home_row_benched, EventStore.FAILS_TO_BENCH)
                    !row.pathTaught -> getString(R.string.home_row_no_path)
                    row.playTaught && row.autoPlay ->
                        getString(R.string.home_row_playing, stepsLabel(row.path.size))
                    else -> getString(R.string.home_row_learned, stepsLabel(row.path.size))
                }
                setTextColor(
                    getColor(
                        when {
                            row.benched -> dev.glasskit.R.color.amber
                            row.pathTaught -> dev.glasskit.R.color.cyan
                            else -> dev.glasskit.R.color.muted
                        }
                    )
                )
                textSize = 12f
                setPadding(0, dp(4), 0, 0)
            }
        )
        if (row.stopNote.isNotBlank()) {
            card.addView(
                TextView(this).apply {
                    text = row.stopNote
                    setTextColor(getColor(dev.glasskit.R.color.amber))
                    textSize = 11f
                    setPadding(0, dp(4), 0, 0)
                }
            )
        }
        // A row that is the primary action carries no chip: the big button already does it.
        if (isPrimary) return card
        card.addView(
            Button(this).apply {
                text = when {
                    row.benched -> getString(R.string.home_teach_again)
                    row.pathTaught -> getString(R.string.home_run)
                    else -> getString(R.string.home_teach_path)
                }
                textSize = 13f
                setTextColor(getColor(dev.glasskit.R.color.cyan))
                setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
                minWidth = 0
                minHeight = 0
                stateListAnimator = null
                layoutParams = LinearLayout.LayoutParams(dp(132), dp(40)).apply {
                    topMargin = dp(12)
                    gravity = Gravity.END
                }
                setOnClickListener {
                    if (row.benched) teachRow(row) else if (row.pathTaught) runRow(row) else teachRow(row)
                }
            }
        )
        return card
    }

    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(getColor(dev.glasskit.R.color.muted))
        textSize = 12f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(4), dp(20), dp(4), 0)
    }

    private fun body(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(getColor(dev.glasskit.R.color.muted))
        textSize = 12f
        setPadding(dp(4), dp(8), dp(4), 0)
    }

    /** The one place the state is written, called on every tick and after every change. */
    private fun renderStatus() {
        if (!::statusTitle.isInitialized) return
        val lines = LiveStatus.lines()
        val flow = CaptureService.flowStatus
        val running = CaptureService.running || flow.isNotBlank()
        dot.setImageResource(
            if (running) com.fishbot.R.drawable.ic_status_dot
            else com.fishbot.R.drawable.ic_status_dot_off
        )
        statusTitle.text = when {
            flow.isNotBlank() -> flow
            running -> getString(R.string.home_state_running)
            else -> getString(R.string.home_state_stopped)
        }
        statusSub.text = lines
        statusSub.visibility = if (lines.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
        val warning = TeachDiag.line
        warnLine.text = warning
        warnLine.visibility = if (warning.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
        if (::metricCapture.isInitialized) {
            (metricCapture.getChildAt(0) as? TextView)?.text = "${LiveStatus.framesThisSession()}"
        }
    }

    // ---------------------------------------------------------------- actions

    /**
     * The name of the new row. The app has just read the events window, so it offers those names to
     * tap; typing stays as the fallback for when the read was empty. Retyping a name by hand is how
     * a row ends up taught for a window it will never match.
     */
    private fun askRowName() {
        val names = WindowNames.recent(this)
        if (names.isNotEmpty()) {
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val dialog = android.app.AlertDialog.Builder(this)
                .setTitle("اسم الصف")
                .setMessage(getString(R.string.home_names_read, WindowNames.age(this)))
                .setView(ScrollView(this).apply { addView(list) })
                .setNeutralButton("اكتب الاسم بنفسي") { _, _ -> askRowNameTyped() }
                .setNegativeButton("إلغاء", null)
                .create()
            for (name in names) {
                list.addView(
                    TextView(this).apply {
                        text = name
                        textSize = 15f
                        setTextColor(getColor(dev.glasskit.R.color.label))
                        setPadding(dp(20), dp(14), dp(20), dp(14))
                        isClickable = true
                        setOnClickListener {
                            dialog.dismiss()
                            startRow(name)
                        }
                    }
                )
            }
            dialog.show()
            return
        }
        askRowNameTyped()
    }

    /** Creates the row with the name he chose and takes him straight into teaching it. */
    private fun startRow(name: String) {
        val id = "row-" + System.currentTimeMillis() / 1000
        EventRows.rename(this, id, name)
        build()
        refresh()
        teachRow(EventRows.get(this, id) ?: return)
    }

    private fun askRowNameTyped() {
        val input = android.widget.EditText(this).apply {
            hint = "اسم الصف زي ما هو مكتوب على الشاشة"
            setTextColor(getColor(dev.glasskit.R.color.label))
            setHintTextColor(getColor(dev.glasskit.R.color.muted))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("اسم الصف")
            .setMessage("اكتب الاسم اللي شايفه في نافذة الأحداث بالحرف. مفيش ترجمة ومفيش تخمين.")
            .setView(input)
            .setPositiveButton("تمام") { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                if (name.isBlank()) {
                    Say.show(this, "الاسم فاضي — مش هعمل صف من غير اسم")
                    return@setPositiveButton
                }
                startRow(name)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun teachRow(row: EventRow) {
        AutoRecord.startRowRecord(this, row.id, row.name, EventRows.KIND_PATH)
        Say.show(this, getString(R.string.home_teach_hint))
    }

    private fun runRow(row: EventRow) {
        if (CaptureService.running) {
            ModeRun.requestRow(row.id)
            Say.show(this, "رايح ${row.name}")
            return
        }
        pendingRow = row.id
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), REQUEST_PROJECTION)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PROJECTION) return
        val row = pendingRow
        pendingRow = null
        if (resultCode != RESULT_OK || data == null || row == null) {
            TeachDiag.report(this, TeachDiag.Cause.CAPTURE_REFUSED)
            return
        }
        val i = Intent(this, CaptureService::class.java)
        i.putExtra("code", resultCode)
        i.putExtra("data", data)
        i.putExtra("forMode", true)
        if (runCatching { startForegroundService(i) }.isFailure) {
            Say.show(this, "النظام رفض تشغيل التقاط الشاشة")
            return
        }
        ModeRun.requestRow(row)
        finish()
    }

    /** Arabic counts, said properly. */
    private fun stepsLabel(n: Int): String = when {
        n == 1 -> "خطوة واحدة"
        n == 2 -> "خطوتين"
        n in 3..10 -> "$n خطوات"
        else -> "$n خطوة"
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_PROJECTION = 51
    }
}
