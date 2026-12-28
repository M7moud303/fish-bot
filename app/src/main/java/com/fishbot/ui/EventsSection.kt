package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.R

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.iosfeel.IosTypography
import com.iosfeel.IosTypography.Style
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
        // One plain line that reports what the recorder is actually seeing, updated by itself, so
        // the app can answer "is anything arriving?" without him running a test.
        val status = TextView(activity).apply {
            IosTypography.apply(this, Style.CAPTION)
            setTextColor(activity.getColor(dev.glasskit.R.color.label))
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
        // The rotation, said as it is. The old line promised the bot would find «اللي موجود النهارده»
        // by itself - a claim about his game the app never reads - and it also made his arrow order
        // sound like the queue's order, which it is not: the queue takes the least recently played
        // first, and the arrows only decide between two rows the rotation cannot separate.
        container.addView(hint("علّم على اللي تحبه، وارتّبه بالسهمين. البوت بيلف عليهم بالتناوب، اللي ما اتلعبش من زمان الأول، والسهمين بيفرّقوا لو الاتنين زي بعض."))

        // The event rows and the row that adds one share one list, and the adding row is appended to
        // it after the loop: its place is the last child of the list the event rows are built into,
        // so it is last whatever the count, instead of last because of the order these lines run in.
        val eventList = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        if (flow.isEmpty) {
            eventList.addView(hint("مفيش أحداث معروفة لسه — ضيف صورها في البروفايل."))
        } else {
            for (id in FlowPrefs.orderedIds(activity, profile.id, flow.events)) {
                val event = flow.events.firstOrNull { it.id == id } ?: continue
                eventList.addView(row(event))
            }
        }
        container.addView(eventList)

        val note = TextView(activity)
        note.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
        IosTypography.apply(note, Style.CAPTION)
        note.visibility = android.view.View.GONE
        note.setPadding(0, dp(8), 0, 0)
        // The last row of the events list, and the only way an event is created: "إضافة حدث". Same
        // surface, colours, type and padding as every row above it - only the string is his.
        eventList.addView(android.widget.TextView(activity).apply {
            text = "إضافة حدث"
            setTextColor(activity.getColor(dev.glasskit.R.color.label))
            IosTypography.apply(this, Style.BODY)
            gravity = Gravity.CENTER
            background = Surface.row(activity)
            setPadding(dp(18), dp(15), dp(18), dp(15))
            isClickable = true
            setOnClickListener { (activity as? HomeActivity)?.askRowName() }
            layoutParams = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        })
        container.addView(note)
        noteView = note
        // If the account on screen could not be read with certainty, the page says so instead of
        // letting events quietly land on whichever account happened to be active.
        if (AccountResolver.lastNote.isNotEmpty()) {
            note.text = AccountResolver.lastNote
            note.visibility = android.view.View.VISIBLE
        }

        container.addView(monitorRow())
        // Start and teach live on home, and only there. This page is the list of events, not a
        // second control panel: two copies of one action is how they drift apart.
        // The accounts-and-events row is gone: accounts are going away, and the events list is
        // the page itself. The other three rows stay for now.
    }

    private fun row(event: FlowEvent): LinearLayout {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = SoftCard.inset(activity.resources.displayMetrics.density)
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
        IosTypography.apply(name, Style.BODY)
        // His names are typed off the game's screen and are long, in Arabic: two lines, then an
        // ellipsis. One hard-clipped line lost most of the name.
        name.maxLines = 2
        name.ellipsize = android.text.TextUtils.TruncateAt.END
        name.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(name)

        row.addView(arrow("▲", event, -1))
        row.addView(arrow("▼", event, 1))

        if (review) {
            val done = Button(activity)
            done.text = "تم"
            IosTypography.apply(done, Style.CAPTION)
            done.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
            done.background = com.fishbot.ui.Surface.button(activity)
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
        IosTypography.apply(button, Style.CAPTION)
        button.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
        button.background = com.fishbot.ui.Surface.button(activity)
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
        row.background = SoftCard.inset(activity.resources.displayMetrics.density)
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
        IosTypography.apply(title, Style.BODY)
        column.addView(title)
        column.addView(hint("بيسجل اللي كان هيعمله من غير ما يدوس"))
        row.addView(column)

        // A read-out, not a second writer: «مراقبة فقط» has one control and one source - the cell on
        // the home screen. This was a GlassSwitch with isClickable, isFocusable and isEnabled all
        // false and alpha 0.85: it looked pressable and refused the finger, which is the one thing a
        // control must never do. A word cannot be pressed, so the state is a word.
        val state = TextView(activity)
        state.text = if (FlowPrefs.monitorOnly(activity)) "شغال" else "مقفول"
        state.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
        IosTypography.apply(state, Style.CAPTION)
        state.gravity = Gravity.CENTER
        state.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(12) }
        row.addView(state)
        return row
    }

    private fun runButton(): Button {
        val button = Button(activity)
        // The name says what the press does. It used to say «شغّل الأوتوبايلوت», and it runs nothing:
        // it reads the switch and says what it found. A label that promises a run and answers with a
        // state is the same defect as a control that refuses the finger.
        button.text = "الأوتوبايلوت شغال؟"
        IosTypography.apply(button, Style.BODY)
        button.setTextColor(activity.getColor(dev.glasskit.R.color.label))
        button.background = com.fishbot.ui.Surface.button(activity)
        button.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48)
        ).apply { topMargin = dp(10) }
        button.setOnClickListener {
            // The switch is the only writer of the autopilot: this button reads it and says what it
            // finds, instead of turning it on behind his back as a side effect of pressing play.
            val pilot = com.fishbot.store.BotConfigLoader.load(activity).autopilot
            val monitor = FlowPrefs.monitorOnly(activity)
            android.widget.Toast.makeText(
                activity,
                when {
                    !pilot -> "الأوتوبايلوت مقفول — شغّله من المفتاح"
                    monitor -> "الأوتوبايلوت شغال — مراقبة فقط"
                    else -> "الأوتوبايلوت شغال"
                },
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
        return button
    }

    /** Plays once with the bot watching, then shows what it extracted so he can fix it first. */
    private fun recordButton(): Button {
        val button = Button(activity)
        button.text = if (EventRecorder.active) "اقفل التسجيل" else "سجّل حدث"
        IosTypography.apply(button, Style.BODY)
        button.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
        button.background = com.fishbot.ui.Surface.button(activity)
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
        button.text = "الأحداث"
        IosTypography.apply(button, Style.CAPTION)
        button.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
        button.background = com.fishbot.ui.Surface.button(activity)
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
        // The manual teach used to start without ever telling the status area, so the recording
        // indicator and the last-touch line - which answer "is anything arriving at all" - stayed
        // dark for the whole session while the touches were being written. He taught, saw nothing,
        // and had no way to tell a dead session from a quiet one.
        com.fishbot.record.LiveStatus.onRecordingStarted(withImages = true, automatic = false)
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
        com.fishbot.record.LiveStatus.onRecordingStopped()
        // The taps are on disk before the crops start, for the same reason the row path does it: a
        // kill between the press and the save must not take the session with it. This path saves
        // into the profile, so the draft is dropped when the save lands.
        com.fishbot.record.AutoRecord.writeProfileDraft(
            activity.applicationContext, EventRecorder.tapsSnapshot()
        )
        // The crops and the matching are seconds of work on a long teach, and they ran on this
        // thread - the page froze at the moment he pressed stop. Same worker path the bubble uses.
        EventRecorder.stopAsync { steps ->
            if (steps.isEmpty()) {
                toast("مفيش خطوات اتسجلت")
                return@stopAsync
            }
            showReview(steps)
        }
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
            IosTypography.apply(entryLabel, Style.CAPTION)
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

                // The step's own evidence, under its name: the recorder measured all of it a moment
                // ago and this page threw it away, so twenty thumbnails read alike and «حذف» sat one tap
                // from a picture he had no reason to keep. The line is the note the row page already
                // shows after the fact - same words, same orange for a fragile step - so the decision
                // here is made with the numbers it was made without.
                val column = LinearLayout(activity)
                column.orientation = LinearLayout.VERTICAL
                column.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                column.setPadding(dp(12), 0, 0, 0)

                val text = TextView(activity)
                text.text = "خطوة ${index + 1}" +
                    (if (crop == null) " — بدون صورة" else "") +
                    if (step.taps > 1) " (×${step.taps})" else ""
                text.setTextColor(activity.getColor(dev.glasskit.R.color.label))
                IosTypography.apply(text, Style.CAPTION)
                text.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
                column.addView(text)

                // One line, never more: a caption that wraps to three lines on a twenty-step review
                // makes the page unreadable, and a page he stops reading is worse than a silent one.
                if (step.anchorNote.isNotBlank()) {
                    val note = TextView(activity)
                    note.text = step.anchorNote
                    note.maxLines = 1
                    note.ellipsize = android.text.TextUtils.TruncateAt.END
                    note.setTextColor(
                        if (step.fragile) 0xFFE8D48A.toInt()
                        else activity.getColor(dev.glasskit.R.color.secondary)
                    )
                    IosTypography.apply(note, Style.CAPTION)
                    note.layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    column.addView(note)
                }
                row.addView(column)

                val remove = Button(activity)
                remove.text = "حذف"
                IosTypography.apply(remove, Style.CAPTION)
                remove.setTextColor(activity.getColor(dev.glasskit.R.color.secondary))
                remove.background = com.fishbot.ui.Surface.button(activity)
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
                IosTypography.apply(pick, Style.CAPTION)
                pick.setTextColor(activity.getColor(dev.glasskit.R.color.accent_light))
                pick.background = com.fishbot.ui.Surface.button(activity)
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

        GlassDialog.custom(
            activity,
            "الخطوات اللي اتسجلت",
            content = scroll,
            positiveLabel = "احفظ"
        ) {
            // Milliseconds, not seconds: an id built from a coarse clock is unique until two saves
            // land in the same second, and then the second one overwrites the first. The row dialogs
            // had the same line and the same hole.
            val id = "event-" + System.currentTimeMillis()
            // The smallest number nobody wears, not the count plus one: the count reuses a live name
            // after a delete, and the store keys an event's shared copy by its name.
            val number = com.fishbot.record.EventNames.nextNumber(
                FlowLoader.load(activity, profile).events.map { it.name }
            )
            // The save encodes a PNG per step on disk; on this thread it froze the dialog he was
            // looking at. It goes to a worker and the word comes back here.
            toast("بستنى الحفظ…")
            val app = activity.applicationContext
            val live = activity
            Thread {
                val saved = EventRecorder.save(app, profile, id, "حدث $number", steps, entryIndex)
                live.runOnUiThread {
                    if (saved) {
                        com.fishbot.record.AutoRecord.discardDraft(app)
                        toast("اتحفظ في البروفايل")
                    } else {
                        toast("الحفظ فشل")
                        com.fishbot.ui.Say.refuse(
                            live, "الحفظ ما تمّش — الخطوات لسه على الشاشة، جرّب احفظ تاني"
                        )
                    }
                }
            }.start()
            bind(activity.findViewById(R.id.eventsSection))
            true
        }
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
        IosTypography.apply(view, Style.BODY)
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
        IosTypography.apply(view, Style.CAPTION)
        view.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(3) }
        return view
    }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
