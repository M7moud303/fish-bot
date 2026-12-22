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
    private var noteView: TextView? = null

    fun bind(container: LinearLayout) {
        container.removeAllViews()
        val flow = FlowLoader.load(activity, profile)

        AccountStore.migrate(activity, profile.id)
        container.addView(accountRow(container))
        // One plain line that reports what the recorder is actually seeing, updated by itself, so
        // the app can answer "is anything arriving?" without him running a test.
        val status = TextView(activity).apply {
            textSize = 11.5f
            setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
            setPadding(dp(16), dp(4), dp(16), dp(6))
            text = LiveStatus.lines()
            visibility = if (text.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
        }
        container.addView(status)
        val ticker = object : Runnable {
            override fun run() {
                if (!status.isAttachedToWindow) return
                val now = LiveStatus.lines()
                if (status.text.toString() != now) {
                    status.text = now
                    status.visibility =
                        if (now.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
                }
                status.postDelayed(this, 1000L)
            }
        }
        status.postDelayed(ticker, 1000L)
        // Whether an automatic session is allowed at all, and which app it would watch.
        val game = AutoRecord.gamePackage(activity)
        val autoOn = AutoRecord.autoEnabled(activity)
        container.addView(
            hint(
                when {
                    !autoOn -> "التسجيل التلقائي مقفول — شغّله لما تقرر"
                    game.isBlank() -> "اللعبة: لسه مش معروفة — أول تسجيل يدوي وأنت في اللعبة هيعلّمها"
                    else -> "اللعبة: $game — بتسجل لوحدها لما تفتحها"
                }
            )
        )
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

        val note = TextView(activity)
        note.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
        note.textSize = 12f
        note.visibility = android.view.View.GONE
        note.setPadding(0, dp(8), 0, 0)
        container.addView(note)
        noteView = note
        // If the account on screen could not be read with certainty, the page says so instead of
        // letting events quietly land on whichever account happened to be active.
        if (AccountResolver.lastNote.isNotEmpty()) {
            note.text = AccountResolver.lastNote
            note.visibility = android.view.View.VISIBLE
        }

        container.addView(monitorRow())
        container.addView(runButton())
        container.addView(recordButton())
        container.addView(browseButton())
    }

    /**
     * Which account is active, and the only things he needs: switch, teach it, confirm it, add one.
     * The text gets its own full-width block so Arabic never wraps into a one-letter column.
     */
    private fun accountRow(section: LinearLayout): LinearLayout {
        val card = LinearLayout(activity)
        card.orientation = LinearLayout.VERTICAL
        card.setBackgroundResource(dev.glasskit.R.drawable.bg_row)
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18) }

        val title = TextView(activity)
        title.text = "الحساب النشط"
        title.setTextColor(activity.getColor(dev.glasskit.R.color.label))
        title.textSize = 15f
        title.setTypeface(title.typeface, android.graphics.Typeface.BOLD)
        card.addView(title)

        val hint = TextView(activity)
        hint.text = "كل حساب ليه أحداثه وخطواته وتقدمه"
        hint.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
        hint.textSize = 12f
        hint.setPadding(0, dp(3), 0, 0)
        card.addView(hint)

        val buttons = LinearLayout(activity)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.gravity = Gravity.CENTER_VERTICAL
        buttons.setPadding(0, dp(10), 0, 0)
        card.addView(buttons)

        val name = TextView(activity)
        val confirmed = AccountStore.isConfirmed(activity)
        // The card speaks about his own confirmation, never about what the screen shows, so it can
        // never sit next to a status line that seems to contradict it.
        name.text = AccountStore.activeLabel(activity) +
            if (confirmed) " ✓" else " — لسه متأكدتوش بنفسك"
        name.setTextColor(activity.getColor(
            if (confirmed) dev.glasskit.R.color.accent_light else dev.glasskit.R.color.secondary
        ))
        name.textSize = 13f
        name.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        buttons.addView(name)

        val swap = Button(activity)
        swap.text = "بدّل"
        swap.textSize = 12f
        swap.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
        swap.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
        swap.minWidth = 0
        swap.minHeight = 0
        swap.layoutParams = LinearLayout.LayoutParams(dp(58), dp(34)).apply { marginStart = dp(6) }
        swap.setOnClickListener {
            AccountStore.next(activity)
            bind(section)
        }
        buttons.addView(swap)

        val teach = Button(activity)
        teach.text = if (AccountStore.hasIdentity(activity)) "الحساب متعلّم" else "علّم الحساب"
        teach.textSize = 11f
        teach.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
        teach.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
        teach.minWidth = 0
        teach.minHeight = 0
        teach.layoutParams = LinearLayout.LayoutParams(dp(88), dp(34)).apply { marginStart = dp(6) }
        teach.setOnClickListener {
            val service = FishAccessibilityService.instance
            if (service == null) { toast("فعّل خدمة Accessibility الأول"); return@setOnClickListener }
            if (!CaptureService.running) { toast("شغّل التقاط الشاشة الأول"); return@setOnClickListener }
            if (!service.startTapCapture()) { toast("التسجيل محتاج أندرويد 13 أو أحدث"); return@setOnClickListener }
            EventRecorder.startIdentity(AccountStore.active(activity))
            toast("دوس على اسم الحساب أو الآي دي في اللعبة عشان يتعلّم")
        }
        buttons.addView(teach)

        if (!AccountStore.isConfirmed(activity)) {
            val confirm = Button(activity)
            confirm.text = "أكّد"
            confirm.textSize = 12f
            confirm.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
            confirm.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
            confirm.minWidth = 0
            confirm.minHeight = 0
            confirm.layoutParams = LinearLayout.LayoutParams(dp(52), dp(34)).apply { marginStart = dp(6) }
            confirm.setOnClickListener {
                AccountStore.confirm(activity)
                bind(section)
            }
            buttons.addView(confirm)
        }

        val add = Button(activity)
        add.text = "+"
        add.textSize = 14f
        add.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
        add.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
        add.minWidth = 0
        add.minHeight = 0
        add.layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(6) }
        add.setOnClickListener {
            AccountStore.add(activity)
            bind(section)
        }
        buttons.addView(add)
        return card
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
        val review = EventStore.isUnderReview(activity, event.id)
        name.text = event.name + if (review) "  • محل نظر" else ""
        name.setTextColor(activity.getColor(
            if (review) dev.glasskit.R.color.orange else dev.glasskit.R.color.label
        ))
        name.textSize = 14f
        name.maxLines = 1
        name.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(name)

        row.addView(arrow("▲", event, -1))
        row.addView(arrow("▼", event, 1))

        if (review) {
            val done = Button(activity)
            done.text = "تم"
            done.textSize = 11f
            done.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
            done.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
            done.minWidth = 0
            done.minHeight = 0
            done.layoutParams = LinearLayout.LayoutParams(dp(46), dp(32)).apply { marginStart = dp(6) }
            done.setOnClickListener {
                EventStore.markOk(activity, event.id)
                (it.parent as? ViewGroup)?.let { p -> (p.parent as? LinearLayout)?.let { s -> bind(s) } }
            }
            row.addView(done)
        }

        val toggle = GlassSwitch(activity)
        toggle.isChecked = FlowPrefs.isEnabled(activity, profile.id, event.id)
        toggle.contentDescription = event.name
        toggle.layoutParams = LinearLayout.LayoutParams(dp(62), dp(31)).apply { marginStart = dp(10) }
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
        toggle.layoutParams = LinearLayout.LayoutParams(dp(62), dp(31)).apply { marginStart = dp(12) }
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

    /** Plays once with the bot watching, then shows what it extracted so he can fix it first. */
    private fun recordButton(): Button {
        val button = Button(activity)
        button.text = if (EventRecorder.active) "اقفل التسجيل" else "سجّل حدث"
        button.textSize = 14f
        button.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
        button.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
        button.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48)
        ).apply { topMargin = dp(10) }
        button.setOnClickListener {
            if (EventRecorder.active) stopRecording() else startRecording()
            (it.parent as? LinearLayout)?.let { section -> bind(section) }
        }
        return button
    }

    /** Everything stored, reachable by walking: accounts, then events, then one event. */
    private fun browseButton(): Button {
        val button = Button(activity)
        button.text = "الحسابات والأحداث"
        button.textSize = 13f
        button.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
        button.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
        button.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(44)
        ).apply { topMargin = dp(10) }
        button.setOnClickListener {
            activity.startActivity(android.content.Intent(activity, BrowseActivity::class.java))
        }
        return button
    }

    private fun startRecording() {
        val service = FishAccessibilityService.instance
        if (service == null) {
            toast(
                if (settingsSayEnabled()) "الخدمة مفعّلة بس لسه بتربط — جرب تاني بعد ثانية"
                else "فعّل خدمة Accessibility الأول"
            )
            return
        }
        if (!CaptureService.running) {
            toast("شغّل التقاط الشاشة الأول")
            return
        }
        if (!service.startTapCapture()) {
            toast(
                if (android.os.Build.VERSION.SDK_INT < 33)
                    "التسجيل محتاج أندرويد 13 أو أحدث عشان يشوف الدوسات من غير ما يمنعها"
                else "مش قادر أبدأ التسجيل — راجع صلاحية Accessibility"
            )
            return
        }
        EventRecorder.start()
        toast("سجّل: العب الحدث مرة واحدة، وبعدها ارجع واقفل التسجيل")
    }

    /** The system list can say enabled before the service is actually bound to the app. */
    private fun settingsSayEnabled(): Boolean {
        val expected = "${activity.packageName}/${FishAccessibilityService::class.java.name}"
        val short = "${activity.packageName}/.FishAccessibilityService"
        val enabled = android.provider.Settings.Secure.getString(
            activity.contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, true) || it.equals(short, true) }
    }

    private fun stopRecording() {
        FishAccessibilityService.instance?.stopTapCapture()
        val steps = EventRecorder.stop()
        if (steps.isEmpty()) {
            toast("مفيش خطوات اتسجلت")
            return
        }
        showReview(steps)
    }

    /** The review: a thumbnail per step, delete what is wrong, then save into the profile. */
    private fun showReview(recorded: List<EventRecorder.Step>) {
        val steps = recorded.toMutableList()
        val scroll = android.widget.ScrollView(activity)
        val list = LinearLayout(activity)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(16), dp(12), dp(16), dp(4))
        scroll.addView(list)

        var entryIndex = 0
        fun render() {
            list.removeAllViews()
            val entryLabel = TextView(activity)
            entryLabel.text = "صورة الحدث على شاشة الأحداث: خطوة ${entryIndex + 1}"
            entryLabel.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
            entryLabel.textSize = 12f
            entryLabel.setPadding(0, 0, 0, dp(6))
            list.addView(entryLabel)
            for ((index, step) in steps.withIndex()) {
                val row = LinearLayout(activity)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(0, dp(8), 0, dp(8))

                val crop = step.crop
                val thumb = android.widget.ImageView(activity)
                if (crop != null) {
                    thumb.setImageBitmap(crop)
                    thumb.layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
                    row.addView(thumb)
                }

                val text = TextView(activity)
                text.text = "خطوة ${index + 1}" +
                    (if (crop == null) " — بدون صورة" else "") +
                    if (step.taps > 1) " (×${step.taps})" else ""
                text.setTextColor(activity.getColor(dev.glasskit.R.color.label))
                text.textSize = 13f
                text.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text.setPadding(dp(12), 0, 0, 0)
                row.addView(text)

                val remove = Button(activity)
                remove.text = "حذف"
                remove.textSize = 12f
                remove.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
                remove.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
                remove.minWidth = 0
                remove.minHeight = 0
                remove.layoutParams = LinearLayout.LayoutParams(dp(64), dp(36))
                remove.setOnClickListener {
                    steps.removeAt(index)
                    if (entryIndex >= steps.size) entryIndex = (steps.size - 1).coerceAtLeast(0)
                    render()
                }
                row.addView(remove)

                val pick = Button(activity)
                pick.text = "صورة الحدث"
                pick.textSize = 10f
                pick.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
                pick.setBackgroundResource(dev.glasskit.R.drawable.bg_chip)
                pick.minWidth = 0
                pick.minHeight = 0
                pick.layoutParams = LinearLayout.LayoutParams(dp(74), dp(34)).apply { marginStart = dp(6) }
                pick.setOnClickListener {
                    entryIndex = index
                    render()
                }
                row.addView(pick)
                list.addView(row)
            }
        }
        render()

        android.app.AlertDialog.Builder(activity)
            .setTitle("الخطوات اللي اتسجلت")
            .setView(scroll)
            .setPositiveButton("احفظ") { _, _ ->
                val id = "event-" + System.currentTimeMillis() / 1000
                val number = FlowLoader.load(activity, profile).events.size + 1
                val saved = EventRecorder.save(activity, profile, id, "حدث $number", steps, entryIndex)
                toast(if (saved) "اتحفظ في البروفايل" else "الحفظ فشل")
                bind(activity.findViewById(R.id.eventsSection))
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    /** Messages sit in the page above the buttons instead of floating over them. */
    private fun toast(message: String) {
        val view = noteView ?: return
        view.text = message
        view.visibility = android.view.View.VISIBLE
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
