package com.fishbot

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The one screen: what the app is doing right now, and the events list he teaches and runs.
 * Everything else lives behind the gear in the corner.
 */
class HomeActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var teachLine: TextView
    private lateinit var dot: android.widget.ImageView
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
        scroll.setBackgroundColor(getColor(dev.glasskit.R.color.bg))
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(28), dp(16), dp(140))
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
     * Loads the profiles and the rows off the main thread, then redraws the list once they are in.
     * On a phone with a dozen taught rows the old way read every one of them before the first frame.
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

    /**
     * On the main screen, back never leaves by accident: it says so once, and only a second press
     * within a couple of seconds closes the app.
     */
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val now = System.currentTimeMillis()
        if (now - backPressedAt < 2000L) {
            super.onBackPressed()
            return
        }
        backPressedAt = now
        Say.show(this, "دوس رجوع تاني لو عايز تقفل التطبيق")
    }

    private fun build() {
        root.removeAllViews()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        val title = TextView(this).apply {
            text = "303"
            setTextColor(getColor(dev.glasskit.R.color.accent_light))
            textSize = 34f
            setTypeface(typeface, Typeface.BOLD)
        }
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val gear = android.widget.ImageButton(this).apply {
            setImageResource(com.fishbot.R.drawable.ic_settings)
            setBackgroundResource(dev.glasskit.R.drawable.bg_circle)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            contentDescription = "الإعدادات"
            setOnClickListener {
                startActivity(Intent(this@HomeActivity, MainActivity::class.java))
            }
        }
        header.addView(gear)
        root.addView(header)

        // The one live line, and the reason a teach run failed when it did.
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setBackgroundResource(dev.glasskit.R.drawable.bg_panel)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        // The page reads right to left, so the dot belongs on the right of its line.
        panel.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        panel.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) }
        dot = android.widget.ImageView(this).apply {
            setImageResource(com.fishbot.R.drawable.ic_status_dot_off)
            layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply {
                topMargin = dp(4)
                marginEnd = dp(10)
            }
        }
        panel.addView(dot)
        val lines = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lines.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        status = TextView(this).apply {
            setTextColor(getColor(dev.glasskit.R.color.label))
            textSize = 12.5f
        }
        lines.addView(status)
        teachLine = TextView(this).apply {
            setTextColor(getColor(dev.glasskit.R.color.orange))
            textSize = 12f
            setPadding(0, dp(4), 0, 0)
        }
        lines.addView(teachLine)
        panel.addView(lines)
        root.addView(panel)
        renderStatus()
        val lastCrash = Crash.last(this)
        if (lastCrash.isNotBlank()) {
            val crash = TextView(this).apply {
                text = "قفل آخر مرة: $lastCrash — دوس عشان تمشي"
                setTextColor(getColor(dev.glasskit.R.color.orange))
                textSize = 11.5f
                setPadding(0, dp(8), 0, 0)
                isClickable = true
                setOnClickListener {
                    Crash.clear(this@HomeActivity)
                    build()
                }
            }
            root.addView(crash)
        }

        // Until the list has been read once, the area stays empty: a flash of "no rows yet" on a
        // phone that has rows would read as lost work.
        if (!rowsLoaded) return
        root.addView(
            section(
                if (rows.isEmpty()) "الأحداث" else "الأحداث (${rows.size})"
            )
        )
        if (rows.isEmpty()) {
            // He is looking at this screen: the way to start is here, not behind the gear.
            root.addView(hint("مفيش صفوف لسه — علّم صف جديد وهتلاقيه هنا"))
            root.addView(
                Button(this).apply {
                    text = "علّم صف جديد"
                    textSize = 15f
                    setTextColor(getColor(dev.glasskit.R.color.accent_light))
                    setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
                    minWidth = 0
                    minHeight = 0
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
                    ).apply { topMargin = dp(10) }
                    setOnClickListener { askRowName() }
                }
            )
        }
        for (row in rows) root.addView(rowCard(row))
    }

    private fun renderStatus() {
        if (!::status.isInitialized) return
        val lines = LiveStatus.lines()
        dot.setImageResource(
            if (CaptureService.running || lines.isNotBlank()) com.fishbot.R.drawable.ic_status_dot
            else com.fishbot.R.drawable.ic_status_dot_off
        )
        // The runner's own line comes first while it is running: which event, which step, and why
        // it stopped. Without it a run is a black box he can only guess about afterwards.
        val running = CaptureService.flowStatus
        status.text = when {
            running.isNotBlank() -> if (lines.isBlank()) running else "$running\n$lines"
            lines.isBlank() -> if (CaptureService.running) "الالتقاط شغال" else "الالتقاط واقف"
            else -> lines
        }
        teachLine.text = TeachDiag.line
        teachLine.visibility = if (TeachDiag.line.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
    }

    /** One row, one action: run it if it has a path, teach it if it does not. */
    private fun rowCard(row: EventRow): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(dev.glasskit.R.drawable.bg_row)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
        }
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }

        val name = TextView(this).apply {
            text = row.name
            setTextColor(getColor(dev.glasskit.R.color.label))
            textSize = 16f
        }
        card.addView(name)
        val state = TextView(this).apply {
            text = when {
                // Saying why it will not run is the whole point: a row that quietly does nothing
                // reads as the app being broken.
                row.benched -> "موقوف — فشل ${EventStore.FAILS_TO_BENCH} مرات ورا بعض، علّمه من جديد"
                !row.pathTaught -> "مفيش مسار لسه"
                row.playTaught && row.autoPlay -> "مسار متعلم (${stepsLabel(row.path.size)}) • جوه الحدث شغال"
                else -> "مسار متعلم (${stepsLabel(row.path.size)})"
            }
            setTextColor(
                getColor(
                    when {
                        row.benched -> dev.glasskit.R.color.orange
                        row.pathTaught -> dev.glasskit.R.color.accent_light
                        else -> dev.glasskit.R.color.secondary
                    }
                )
            )
            textSize = 11f
            setPadding(0, dp(2), 0, 0)
        }
        card.addView(state)
        // Capture and taps are two permissions, but he should not have to know that: the card says
        // capture is off, and شغّل asks for it itself.
        if (row.stopNote.isNotBlank()) {
            val stopped = TextView(this).apply {
                text = row.stopNote
                setTextColor(getColor(dev.glasskit.R.color.orange))
                textSize = 11f
                setPadding(0, dp(2), 0, 0)
            }
            card.addView(stopped)
        }
        if (row.pathTaught && !CaptureService.running) {
            val captureOff = TextView(this).apply {
                text = "التقاط الشاشة واقف — هطلبه أول ما تدوس شغّل"
                setTextColor(getColor(dev.glasskit.R.color.orange))
                textSize = 11f
                setPadding(0, dp(2), 0, 0)
            }
            card.addView(captureOff)
        }

        val action = Button(this).apply {
            text = when {
                row.benched -> "علّم من جديد"
                row.pathTaught -> "شغّل"
                else -> "علّم المسار"
            }
            textSize = 14f
            setTextColor(getColor(dev.glasskit.R.color.accent_light))
            setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
            minWidth = 0
            minHeight = 0
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { topMargin = dp(12) }
            setOnClickListener {
                if (row.benched) teachRow(row) else if (row.pathTaught) runRow(row) else teachRow(row)
            }
        }
        card.addView(action)
        return card
    }

    /**
     * The name of the new row. The app has just read the events window, so it offers those names
     * to tap; typing stays as the fallback for when the read was empty. Retyping a name by hand is
     * how a row ends up taught for a window it will never match.
     */
    private fun askRowName() {
        val names = WindowNames.recent(this)
        if (names.isNotEmpty()) {
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val dialog = android.app.AlertDialog.Builder(this)
                .setTitle("اسم الصف")
                .setMessage("الأسماء اللي اتقرت من الشاشة ${WindowNames.age(this)} — دوس على الاسم زي ما هو")
                .setView(ScrollView(this).apply { addView(list) })
                .setNeutralButton("اكتب الاسم بنفسي") { _, _ -> askRowNameTyped() }
                .setNegativeButton("إلغاء", null)
                .create()
            for (name in names) {
                list.addView(
                    TextView(this).apply {
                        text = name
                        textSize = 15f
                        setTextColor(getColor(dev.glasskit.R.color.accent_light))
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
            setHintTextColor(getColor(dev.glasskit.R.color.secondary))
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
        Say.show(this, "افتح اللعبة: الصندوق، بعدين الصف، بعدين متابعة، وبعدين اقف من الفقاعة")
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

    private fun section(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(getColor(dev.glasskit.R.color.accent_light))
        textSize = 12f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(20), 0, dp(2))
    }

    private fun hint(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(getColor(dev.glasskit.R.color.secondary))
        textSize = 12f
        setPadding(0, dp(6), 0, dp(6))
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
