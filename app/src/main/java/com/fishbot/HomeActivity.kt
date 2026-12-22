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
    private val handler = Handler(Looper.getMainLooper())
    private var pendingRow: String? = null

    private val ticker = object : Runnable {
        override fun run() {
            renderStatus()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(getColor(dev.glasskit.R.color.bg))
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(28), dp(16), dp(140))
        }
        scroll.addView(root)
        setContentView(scroll)
        GameProfiles.load(this)
        build()
    }

    override fun onResume() {
        super.onResume()
        build()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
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
        }
        val title = TextView(this).apply {
            text = "303"
            setTextColor(getColor(dev.glasskit.R.color.accent_light))
            textSize = 34f
            setTypeface(typeface, Typeface.BOLD)
        }
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val gear = Button(this).apply {
            text = "⚙"
            textSize = 18f
            minWidth = 0
            minHeight = 0
            setTextColor(getColor(dev.glasskit.R.color.accent_light))
            setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(40))
            setOnClickListener {
                startActivity(Intent(this@HomeActivity, MainActivity::class.java))
            }
        }
        header.addView(gear)
        root.addView(header)

        // The one live line, and the reason a teach run failed when it did.
        status = TextView(this).apply {
            setTextColor(getColor(dev.glasskit.R.color.secondary))
            textSize = 12f
            setPadding(0, dp(6), 0, 0)
        }
        root.addView(status)
        teachLine = TextView(this).apply {
            setTextColor(getColor(dev.glasskit.R.color.orange))
            textSize = 12f
            setPadding(0, dp(4), 0, 0)
        }
        root.addView(teachLine)
        renderStatus()

        val rows = EventRows.list(this)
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
        status.text = if (lines.isBlank()) {
            if (CaptureService.running) "الالتقاط شغال" else "الالتقاط واقف"
        } else lines
        teachLine.text = TeachDiag.line
        teachLine.visibility = if (TeachDiag.line.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
    }

    /** One row, one action: run it if it has a path, teach it if it does not. */
    private fun rowCard(row: EventRow): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(dev.glasskit.R.drawable.bg_row)
            setPadding(dp(14), dp(12), dp(14), dp(12))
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
                !row.pathTaught -> "مفيش مسار لسه"
                row.playTaught && row.autoPlay -> "مسار متعلم (${stepsLabel(row.path.size)}) • جوه الحدث شغال"
                else -> "مسار متعلم (${stepsLabel(row.path.size)})"
            }
            setTextColor(
                getColor(
                    if (row.pathTaught) dev.glasskit.R.color.accent_light
                    else dev.glasskit.R.color.secondary
                )
            )
            textSize = 11f
            setPadding(0, dp(2), 0, 0)
        }
        card.addView(state)

        val action = Button(this).apply {
            text = if (row.pathTaught) "شغّل" else "علّم المسار"
            textSize = 14f
            setTextColor(getColor(dev.glasskit.R.color.accent_light))
            setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
            minWidth = 0
            minHeight = 0
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
            ).apply { topMargin = dp(10) }
            setOnClickListener {
                if (row.pathTaught) runRow(row) else teachRow(row)
            }
        }
        card.addView(action)
        return card
    }

    /** Same thing the settings entry does, from the screen he is already on. */
    private fun askRowName() {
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
                val id = "row-" + System.currentTimeMillis() / 1000
                EventRows.rename(this, id, name)
                build()
                teachRow(EventRows.get(this, id) ?: return@setPositiveButton)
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
