package com.fishbot.ui

import android.content.Context
import com.fishbot.R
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
import java.util.Date
import java.util.Locale

/**
 * One event, opened: what he asked for when he tapped a row and got nothing.
 *
 * His own frame is the brief: the gold band and the title at the top, «الحالة» over a card split
 * into three counts, the last run with its gold line, then «المسار (n)» and «جوه الحدث (n)» as rows
 * of steps, and one gold pill pinned at the bottom that runs the event.
 *
 * Nothing on this page is invented. The counts are the row's own steps, a step's row shows the
 * picture he taught and what that step does, «هش» is the flag the recorder sets at teach time, and
 * the last run is the run the runner wrote down - its own time, how far it got, how long it took and
 * how many steps worked on the first try. Where the row has nothing, the page says so in one line
 * instead of drawing an empty card.
 */
/** One processed frame gap during a run: above this, a crop's frame is older than the screen he pressed. */
private const val CROP_AGE_SAID_MS = 200

/**
 * The spacing past which a stillness reading means nothing - the same bound the mask uses.
 *
 * One constant, in [com.fishbot.record.AnchorReading.WIDE_GAP_MS], because both things cut from one pair of
 * frames have to agree about it: the sentence on this page and the mask the matcher leaves pixels out with.
 */
private val STILLNESS_GAP_WIDE_MS = com.fishbot.record.AnchorReading.WIDE_GAP_MS

class EventDetailPage(
    private val activity: com.fishbot.ui.HomeActivity,
    private val row: EventRow,
    /** Called after a step was dropped, so the page is rebuilt from the row as it is now. */
    private val onChanged: () -> Unit = {}
) {

    /**
     * The stop control his phone actually has: the bubble when it is on the screen, the notification's action
     * when it is not.
     *
     * Five sentences on this page built the phrase by hand and every one of them said «من الفقاعة» - on a fresh
     * install, where the bubble's switch is off and the notification is the only control there is, he went looking
     * for a row that was not on the screen. The same expression BrowsePage uses, from the same two answers.
     */
    private val stopPhrase: String
        get() = com.fishbot.record.TeachWords.stopPhrase(
            com.fishbot.capture.BubbleControl.onScreen(activity),
            activity.getString(R.string.bubble_stop),
            activity.getString(R.string.notice_stop_action)
        )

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
                dp(PageInset.DP),
                // The same 8dp under the strip the events page uses: the rows run up under the
                // fog, so the ramp has the page to darken and the name sits on them, inside it.
                FloatingBack.statusBarInset(activity) + dp(PageBands.CONTENT_TOP_DP),
                dp(PageInset.DP),
                // The room the pill needs: its own height, its gap, and the band it stands in.
                // This was BOTTOM_DP + pill + gap + 20 and was then overwritten two lines after
                // the rows were built by a second setPadding that also wiped the 18dp sides and the
                // status-bar top - the first card started at y=0 behind the strip, inside the fog.
                dp(PILL_DP + PILL_GAP_DP + PageBands.RAMP_DP)
            )
        }

        // The names this row was taught under before, under the one it wears now. EventRow.names has been kept
        // since rename existed and nothing read it: a row he renamed still matches the window under an older name,
        // and without this line that reads as a bug rather than as the record it is. Only when there is more than
        // one name - a row that was never renamed has nothing to say here.
        if (row.names.size > 1) column.addView(olderNamesLine())
        column.addView(PageHeader.section(activity, "الحالة"))
        column.addView(statusCard())
        column.addView(lastRunCard())
        // The bench, and the one press off it. A benched row is out of every automatic run until its
        // failure streak is cleared, and this page - the one he reaches by tapping the row - said
        // nothing about it while its own pill offered to run the row. The press that clears the
        // streak was written in HomeActivity.eventDetail, which nothing calls any more.
        if (row.benched) column.addView(benchBlock())
        // Where this row sits in the game's own window, when the row knows: a row taught before the
        // block existed has none, and the page it already has stays exactly as it was.
        // The hub section is gone with its reader: EventRow.hub is written only by setHub and clearHub, and
        // neither has a caller, so the section could never have content. A section that can never appear is
        // a promise the page makes and never keeps - the same shape as «تتكرر» on a step that cannot repeat.
        // The field stays: removing it is a change to the row's file format, and it is silent rather than
        // promised, so it can wait for the cleanup pass.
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
        column.addView(sectionTitle("جوه الحدث (${row.play.size})"))
        // The branch that drew «آخر خطوة: شاشة النهاية — البوت بيشوفها ومش بيدوسها» is gone: no row
        // reaches this page with a FINISHED last step any more. The writer stopped writing it, and the
        // reader maps an old one to a press (EventRows, where the mapping and its reason live) - so the
        // line could not draw, and the comment above it told the next reader that both kinds of row
        // were still supported, which is how a removed behaviour gets put back.
        if (row.play.isEmpty()) {
            column.addView(emptyLine("مفيش خطوات لعب متعلمة للحدث ده"))
        } else {
            for ((i, step) in row.play.withIndex()) {
                column.addView(
                    stepRow(step, i, row.playNotes.firstOrNull { it.id == step.id }, "play", row.play.size)
                )
            }
        }

        // What stops a purchase on this game, said once where he already is when he teaches. The bundled guard is a
        // single image, the text layer in PopupGate reads node.text and this game draws its screens with no nodes and
        // no words, and the "did the screen change after the press" check runs only after a press - so a purchase
        // sheet drawn inside the game is stopped by a picture he taught, or by nothing. It is one sentence and it sits
        // under the steps, not over them: a banner he learns to skip is worse than no line. Only when something is
        // taught - a row with nothing taught reads this page exactly as it did.
        val buyGuard = com.fishbot.record.TeachWords.buyGuardLine(row.path.isNotEmpty() || row.play.isNotEmpty())
        if (buyGuard.isNotEmpty()) column.addView(guidance(buyGuard))

        // The door to this row's run steps.
        //
        // The only other caller of a KIND_PLAY teach is the row page, and the row page opens when he
        // names a new row or from the bar's «الحدث» for the last row he happened to have open - so an
        // old row with nothing taught inside the event had no way to learn it at all: a run over it
        // walks the path and then has nothing to play. The selection he ticks events into makes that
        // immediate, so the press that teaches a ticked event lives on the page of the event.
        column.addView(teachPlayBlock())
        // «زرار ممنوع»: the guard's own setting, on the page of the event it protects. It was drawn in
        // the events list under the tapped row, which put a safety switch inside a list of events.
        activity.ticketGuardSection(row)?.let { column.addView(it) }
        scroll.addView(column)
        // The list ends above the pill instead of running under it: the scroll's own bottom edge is
        // the pill's height plus its margin and a gap, so no row is ever hidden under the control.
        // «البار اللي تحت الكارت ده لازم يمشي»: the list used to stop at the top of the fog, so the
        // third row was cut by a hard line. The scroll now runs to the screen's edge and the rows
        // dissolve into the fog, the way they do on the events page; the column carries the room
        // the pill needs, so the last step can still be scrolled clear of it.
        view.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        // The title is the shell's, in the frosted band. The line under it belongs to the page.
        // «شغل الحدث»: the one action, pinned, gold, with the same pool of light the events page's
        // control has.
        val wrap = FrameLayout(activity).apply { clipChildren = false }
        // One decision, two consumers: the same line decides whether the pill looks available and
        // whether it runs. Two copies of the rule would let a dim pill run or a bright one refuse.
        val runRefusal = RunRefusal.of(
            row.path.size, row.pathTaught, row.play.size, row.playTaught, row.benched
        )
        // The tick's two faces, held out here so a press can turn them over where they are. The page
        // used to answer a tick by closing and reopening itself (`onChanged`, which exists for a dropped
        // step), while the list's box answers the same press in place - so one control had two
        // behaviours, and this one blinked the whole page and lost the scroll he had just made to
        // reach the pill, on every tick.
        val tickLabel = TextView(activity).apply {
            // It says what the press does to the selection, because that is what it does: this event
            // joins or leaves the set the one run button plays. The old label was «شغل الحدث ده بس»,
            // which read as a third way to start the bot.
            text = com.fishbot.ui.PickBox.label(activity, row.id)
            IosTypography.apply(this, IosTypography.Style.BODY)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
        }
        // The mark says what the words say: a tick when this event is in the run's selection, and
        // nothing when it is not. The stop-in-a-circle belonged to the press that ran this row on its
        // own, and a stop mark on a tick is the app drawing one thing and saying another.
        val tickMark = TextView(activity).apply {
            text = "✓"
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            IosTypography.apply(this, IosTypography.Style.BODY)
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(6) }
        }
        val pill = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            // Its own body, like the record control on the events page: the locked slab, opaque, so
            // a row passing under it cannot read through the words.
            // Floating: heavier side, a step more light, and 10dp of drop so it stands on the page.
            background = Surface.floating(activity)
            elevation = 10f * d
            // Always pressable, even when it cannot run: the dim says "not yet", and the press has
            // to say why. An inert control that answers nothing left him unable to tell a row that
            // is not ready from a press that did not land.
            isClickable = true
            alpha = if (runRefusal == null) 1f else 0.45f
            // The tick, not a second run: the app has one run button now, and what it plays is the
            // selection he makes in the list. A pill here that started this row on its own was the
            // second kind of run - the one he read as the same action as «ابدأ» and could not tell
            // apart. A row that cannot run says why instead of ticking, because a tick over an event
            // with nothing to play is a promise the run then skips.
            setOnClickListener { pressed ->
                // Taking a tick off is always allowed: a row that got benched or lost a picture keeps
                // the tick it already has, and a tick he can see but cannot clear is worse than none.
                // Adding one on a row that cannot play says why instead, and the run keeps its own
                // refusal - that is where the row's state actually matters.
                val on = com.fishbot.store.RunPick.isOn(activity, row.id)
                if (!on && runRefusal != null) {
                    com.fishbot.ui.Say.refuse(activity, runRefusal)
                } else {
                    val nowOn = com.fishbot.ui.PickBox.toggle(activity, row.id)
                    // In place, the way the list's box answers: the words and the mark, no rebuild.
                    // Nothing else on this page is built from the tick, so the page itself is unchanged.
                    val bar = pressed as LinearLayout
                    tickLabel.text = com.fishbot.ui.PickBox.label(activity, row.id)
                    if (nowOn) {
                        if (tickMark.parent == null) bar.addView(tickMark)
                    } else {
                        bar.removeView(tickMark)
                    }
                }
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(PILL_DP)
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        pill.addView(tickLabel)
        if (com.fishbot.store.RunPick.isOn(activity, row.id)) pill.addView(tickMark)
        wrap.addView(pill)
        // The fog the control stands in, the page's own: the door's band is off this page (foot =
        // false), because a band on the door draws over the page subtree and would cover the pill
        // rather than stand behind it. This is the events page's construction - 88dp, the top fog's
        // mirror, added before the control so the pill stands in it crisp.
        view.addView(com.fishbot.ui.PageBands.footBand(activity), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, dp(com.fishbot.ui.PageBands.RAMP_DP)
        ).apply { gravity = Gravity.BOTTOM })
        view.addView(wrap, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ).apply {
            gravity = Gravity.BOTTOM
            // The same 12dp of air the events page's control has, so its foot sits in the fog.
            bottomMargin = dp(12)
            // The page's inset, so the bar's own edges land on the cards' edges.
            marginStart = dp(PageInset.DP)
            marginEnd = dp(PageInset.DP)
        })
    }

    /** The press that teaches how this row plays, on the page he already reaches by tapping it. */
    private fun teachPlayBlock(): LinearLayout {
        // One object, not a card holding a pill: the card was already the action, and the pill inside it was a
        // second press shape for the same press. The whole row is the press now, in the material every other row on
        // this page wears, and the bold gold words are what says it is one.
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Surface.row(activity)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            minimumHeight = dp(Rows.HEIGHT_DP)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            isClickable = true
            isFocusable = true
            setOnClickListener { startPlayTeach() }
        }
        box.addView(TextView(activity).apply {
            text = if (row.play.isEmpty())
                "خطوات اللعب جوه الحدث مش متعلَّمة — البوت بيوصّل بالمسار وبعد كده مش عنده حاجة يعملها."
            else
                "متعلَّم " + Counts.steps(row.play.size) + " جوه الحدث — تقدر تعلّمهم من جديد."
            setTextColor(0xFFE8D48A.toInt())
            IosTypography.apply(this, IosTypography.Style.CAPTION)
        })
        box.addView(TextView(activity).apply {
            text = if (row.play.isEmpty()) "علّم خطوات جوه الحدث" else "علّم من جديد"
            setTextColor(0xFFE8D48A.toInt())
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        })
        return box
    }

    /**
     * The one-step repair: the gates first, then the same five answers the two teach presses read.
     *
     * This press said «روح للعبة ودوس على الزرار» whatever had happened - over a recording that was
     * already running, over a service that was off, and over a recorder that refused because the phone
     * cannot take pictures. All three read to him as a repair that started, and the step kept the
     * picture it was failing on, which is the state the repair exists to end.
     */
    private fun startStepRepair(step: FlowStep, kind: String) {
        if (!activity.startAllowed()) return
        val wasRunning = com.fishbot.record.EventRecorder.active
        // No page, for the same reason as the teach: the repair runs with this page closed, and its
        // tag would match the next event page he opens.
        com.fishbot.record.AutoRecord.startStepRecord(
            activity, row.id, row.name, kind, step.id
        )
        when (
            com.fishbot.record.TeachStartVerdict.of(
                wasRunning = wasRunning,
                active = com.fishbot.record.EventRecorder.active,
                awaitingConsent = com.fishbot.record.AutoRecord.awaitingConsent,
                serviceUp = com.fishbot.capture.FishAccessibilityService.instance != null,
                startRefused = com.fishbot.record.AutoRecord.startRefused,
                runLive = com.fishbot.record.AutoRecord.startRefusedLive
            )
        ) {
            // Said the way the teach is said, and it ignores the app's chatter switch: the press did
            // nothing visible on this page, so a line he silenced would leave it looking dead.
            com.fishbot.record.TeachStartVerdict.Verdict.STARTED ->
                say("روح للعبة ودوس على الزرار مرة واحدة — أول مرة ممكن النظام يسأل عن إذن التصوير")
            com.fishbot.record.TeachStartVerdict.Verdict.RUNNING ->
                Say.refuse(activity, "فيه تعليم شغال بالفعل — $stopPhrase الأول")
            // A run is playing: nothing started, and the remedy is the run, not the phone. The press also
            // costs him that run - a live run pauses when the game leaves the front and stops three
            // minutes later - so the line says what to stop and where.
            com.fishbot.record.TeachStartVerdict.Verdict.RUN_LIVE ->
                Say.refuse(
                    activity,
                    "فيه تشغيل شغال دلوقتي — $stopPhrase الأول وبعدين بدّل الصورة"
                )
            com.fishbot.record.TeachStartVerdict.Verdict.WAITING_FOR_CONSENT ->
                Say.show(activity, "وافق على إذن الالتقاط والتسجيل يبدأ")
            com.fishbot.record.TeachStartVerdict.Verdict.NO_SERVICE -> {
                Say.refuse(activity, "التعليم مبدأش — خدمة Accessibility مقفولة. شغّلها وارجع")
                activity.askForAccessibility()
            }
            com.fishbot.record.TeachStartVerdict.Verdict.REFUSED ->
                Say.refuse(activity, "مش هيتسجل — الصور محتاجة أندرويد ١١ أو أحدث")
        }
    }

    /**
     * Starts the teach for this row's run steps.
     *
     * The gates first, the same ones a run asks: a teach that starts with the accessibility service off
     * records nothing, and the refusal belongs at the press rather than a screen later. Then the page
     * closes, because the steps are taken in the game and the next thing he should see is the game.
     */
    private fun startPlayTeach() {
        if (!activity.startAllowed()) return
        // The four ways a teach press can end, read from the facts rather than assumed: the row page
        // has asked this question since it was written, and this door skipped it - so a press during a
        // running teach, before the consent was answered, or with the service off said nothing at all,
        // and the page closed anyway, over a teach that never started.
        val wasRunning = com.fishbot.record.EventRecorder.active
        // No page: this page closes itself on STARTED (the branch below), so the teach runs with no
        // page at all. Naming this tag made any later event page he opened and closed look like the
        // owner - the tag is the same for every event page - and closing it ended a live teach with a
        // half path. A teach with no page is nobody's to stop, which is what the rule says.
        com.fishbot.record.AutoRecord.startRowRecord(
            activity, row.id, row.name, com.fishbot.store.EventRows.KIND_PLAY
        )
        when (
            com.fishbot.record.TeachStartVerdict.of(
                wasRunning = wasRunning,
                active = com.fishbot.record.EventRecorder.active,
                awaitingConsent = com.fishbot.record.AutoRecord.awaitingConsent,
                serviceUp = com.fishbot.capture.FishAccessibilityService.instance != null,
                startRefused = com.fishbot.record.AutoRecord.startRefused,
                runLive = com.fishbot.record.AutoRecord.startRefusedLive
            )
        ) {
            com.fishbot.record.TeachStartVerdict.Verdict.STARTED -> {
                // And how it ends, in the words the row page uses: a teach with no way out is a
                // session he sits in until it times out.
                say("افتح الحدث ودوس اللي بتحبه، وبعدين اقفل التسجيل بـ$stopPhrase")
                activity.closePageOverHome(com.fishbot.ui.HomeActivity.EVENT_DETAIL_TAG)
            }
            com.fishbot.record.TeachStartVerdict.Verdict.RUNNING ->
                Say.refuse(activity, "فيه تعليم شغال بالفعل — $stopPhrase الأول")
            com.fishbot.record.TeachStartVerdict.Verdict.RUN_LIVE ->
                Say.refuse(
                    activity,
                    "فيه تشغيل شغال دلوقتي — $stopPhrase الأول وبعدين علّم"
                )
            // The bounce already carries the consent request, and opening anything here is what put
            // the settings screen over that dialog.
            com.fishbot.record.TeachStartVerdict.Verdict.WAITING_FOR_CONSENT ->
                Say.show(activity, "وافق على إذن الالتقاط والتسجيل يبدأ")
            com.fishbot.record.TeachStartVerdict.Verdict.NO_SERVICE -> {
                Say.refuse(activity, "التعليم مبدأش — خدمة Accessibility مقفولة. شغّلها وارجع")
                activity.askForAccessibility()
            }
            com.fishbot.record.TeachStartVerdict.Verdict.REFUSED ->
                Say.refuse(activity, "مش هيتسجل — الصور محتاجة أندرويد ١١ أو أحدث")
        }
    }

    /**
     * The bench: why the row is out, and the one press off it.
     *
     * The same call the browse tree's «تم — اعتمده» makes: [com.fishbot.store.EventStore.clearBench]
     * clears the flag, the reason and the streak together, so the row can be tried again without a
     * re-teach - which is the whole of what accepting a row means, and what the run path reads.
     */
    private fun benchBlock(): LinearLayout {
        // The same shape as the teach block: the row is the press, and there is no pill inside it. One press shape
        // per object, and the object that already carried the action is the one that keeps it.
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Surface.row(activity)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            minimumHeight = dp(Rows.HEIGHT_DP)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                com.fishbot.store.EventStore.clearBench(activity, row.id)
                say("شيلت الوقفة — جرّبه تاني")
                // Rebuilt from the row as it is now, so this block and the pill below it both stop
                // saying «موقوف» instead of leaving a press he cannot tell landed.
                onChanged()
            }
        }
        box.addView(TextView(activity).apply {
            text = "موقوف — فشل " + Counts.times(com.fishbot.store.EventStore.FAILS_TO_BENCH) +
                " ورا بعض، ومش هيتشغل لوحده لحد ما تعتمده."
            setTextColor(0xFFE8D48A.toInt())
            IosTypography.apply(this, IosTypography.Style.CAPTION)
        })
        box.addView(TextView(activity).apply {
            text = "اعتمده"
            setTextColor(0xFFE8D48A.toInt())
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        })
        return box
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
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64)
            ).apply { topMargin = dp(Rows.GAP_DP) }
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        fun cell(number: String, label: String) {
            card.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                addView(TextView(activity).apply {
                    text = number
                    setTextColor(Color.WHITE)
                    // One of the three figures across the top of the status card: a KPI number, not a hand-set 34.
                    IosTypography.apply(this, IosTypography.Style.KPI_NUMBER)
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
        // A step with no picture is a step the bot cannot find on screen, and this card is where he
        // decides whether the row is ready. The count it printed was every stored step, so a teach
        // that kept its taps and no frames read as five working steps.
        cell(StepCount.of(row.path.size, seen(row.path)), "خطوات المسار")
        cell(StepCount.of(row.play.size, seen(row.play)), "خطوات اللعب")
        cell("${row.fragileCount}", "خطوات هشة")
        return card
    }

    /** How many of these steps the bot can actually see: the ones that carry a picture. */
    private fun seen(steps: List<com.fishbot.record.FlowStep>): Int =
        steps.count { com.fishbot.store.EventRow.hasPicture(it) }

    /** The last run: when, and what it ended with - or the truth that it has not run. */
    private fun lastRunCard(): LinearLayout {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = Surface.card(activity)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        // «آخر تشغيل» is the run's own time, never the row's modified time. updatedAt moves when he
        // teaches or edits a row, so a row he fixed and never played read as a run at 01:20 with
        // «تمام، 0 خطوات» under it - a card claiming a run he never had. The card reads the run the
        // runner actually recorded: when it ended, how far it got, how long it took, and how many
        // steps worked on the first try. With no run at all it says «لسه ماتشغّلش» and nothing else.
        // The verdict, not a second opinion. This card wrote its own version of the same sentence and
        // the two disagreed on the case that matters: a run that finished having skipped a step read
        // «خلص — عدّى N خطوة» here with the verdict dropped, and «الحدث مش كامل» on the row. The card
        // is where he decides whether to re-teach, so that is the worst place to drop it.
        val verdict = RowVerdict.of(
            lastRun = if (row.lastRunAt > 0L) {
                com.fishbot.store.EventStore.LastRun(
                    at = row.lastRunAt,
                    ms = row.lastRunMs,
                    away = row.lastRunAway,
                    teach = row.lastRunTeach,
                    done = row.lastRunDone,
                    of = row.lastRunOf,
                    tries = row.lastRunTries,
                    first = row.lastRunFirst,
                    why = row.lastRunWhy,
                    skipped = row.lastRunSkipped,
                    unconfirmed = row.lastRunUnconfirmed
                )
            } else null,
            // The live ledger read is the row list's: it happens off the main thread there, and this
            // card is built synchronously. What the card does carry is the row's own interrupted
            // marker, which is what a killed run leaves behind.
            unfinished = null,
            runs = if (row.lastRunAt > 0L) 1 else 0,
            lastRunAt = row.lastRunAt,
            stopNote = row.stopNote,
            interruptedAt = row.interruptedAt,
            interruptedStep = row.interruptedStep,
            stamp = ::stamp
        )
        card.addView(TextView(activity).apply {
            text = verdict.line
            IosTypography.apply(this, IosTypography.Style.BODY)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
        })
        card.addView(TextView(activity).apply {
            // The date the row stores, beside the words it dates. reviewedAt means "when the stop note
            // was written" and nothing on the page read it, so the note he reads was undated however old
            // it was - and the note stays until a run succeeds, so a stop from three days ago read as
            // the last thing that happened. A row written before the key existed carries NOT_KNOWN and
            // prints exactly what it printed before.
            // Only when there is a note to date. A row file written before the store stopped leaving the
            // key behind still carries it, and a date under «تمام» dates nothing.
            val when_ = if (row.reviewedAt > 0L && verdict.note.isNotBlank()) {
                " · " + stamp(row.reviewedAt)
            } else ""
            text = verdict.note + when_
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            gravity = Gravity.END
            setPadding(0, dp(4), 0, 0)
        })
        // A flag, never a decision. Three presses in a row that the app watched and did not see change
        // anything is worth saying on the row; it changes nothing about what runs, adds no failure and stops
        // nothing. The ledger is read off the main thread, and the line simply never appears when the file is
        // not there or says nothing.
        val flag = TextView(activity).apply {
            visibility = View.GONE
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFFE8D48A.toInt())
            gravity = Gravity.END
            setPadding(0, dp(4), 0, 0)
        }
        card.addView(flag)
        Thread {
            val sentence = runCatching {
                val file = com.fishbot.record.RunLedger.file(activity)
                if (!file.isFile) {
                    null
                } else {
                    com.fishbot.record.EffectWatch.flagFor(
                        listOf("rowpath:" + row.id, "rowplay:" + row.id),
                        file.readLines()
                    )
                }
            }.getOrNull()
            if (sentence != null) {
                activity.runOnUiThread {
                    flag.text = sentence
                    flag.visibility = View.VISIBLE
                }
            }
        }.start()
        // The bar under the run. It is drawn only when there is a run to describe, and it is full
        // only when that run finished clean: a row that never ran drew a full bar before this, and a
        // run that stopped on step five drew the same bar as one that ran through - both read to him
        // as "it worked", which is the one thing this card must never say wrongly.
        if (row.lastRunAt <= 0L) return card
        // A run that skipped a step is not a clean run, on the runner's own count: the bar is the one
        // thing on this card that must never read as "it worked" when a step was walked past.
        val clean = row.stopNote.isBlank() && !row.benched && row.lastRunSkipped == 0
        // A complete run carries no line at all. Full-width white under a row that is done reads as
        // an underline and says nothing; the line is only there to show how far a run got.
        if (clean) return card
        val track = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            // The bar grows from the right, the way the page reads, whether or not the container
            // above it happens to carry the direction.
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4)
            ).apply { topMargin = dp(14) }
            background = capsule(0x26FFFFFF)
        }
        // How far the run got, filled from the row's own count - done out of of, the same proportion
        // and the same rounding the list row's verdict uses, so the two surfaces cannot disagree.
        // The fill used to be added under `if (clean)` after an early return that already fired on
        // clean, so it was dead: every stopped run drew an empty grey capsule, which says nothing
        // about how far it got and is indistinguishable from a run that did nothing at all.
        val of = runTotal()
        val done = runDone()
        val share = if (of > 0) (done.toFloat() / of.toFloat()).coerceIn(0f, 1f) else 0f
        if (share > 0f) {
            track.addView(View(activity).apply {
                background = capsule(0xB3FFFFFF.toInt())
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, share)
            })
            track.addView(View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f - share)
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

    /**
     * The other names this row has been taught under, newest first, in one line.
     *
     * The name it wears now is left out: it is already the title of the page. The rest are the names the window
     * still recognises the row by, which is why a renamed row keeps matching - said so it reads as the record it
     * is instead of as the app matching the wrong thing.
     */
    private fun olderNamesLine(): TextView {
        val older = row.names.filter { it.isNotBlank() && it != row.name }
        return TextView(activity).apply {
            text = "اتسمى قبل كده: " + older.joinToString("، ")
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            setPadding(dp(4), dp(2), dp(4), dp(6))
        }
    }

    private fun sectionTitle(text: String): TextView = PageHeader.section(activity, text)

    /**
     * One sentence of guidance under a section, in the quiet caption the empty states use.
     *
     * Its own function rather than [emptyLine], because that name says the section has nothing in it and this line
     * sits under steps that exist.
     */
    private fun guidance(text: String): TextView = TextView(activity).apply {
        this.text = text
        IosTypography.apply(this, IosTypography.Style.CAPTION)
        setTextColor(0xFF9AA0A6.toInt())
        setPadding(dp(4), dp(10), dp(4), dp(4))
    }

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
            setPadding(dp(16), dp(8), dp(16), dp(8))
            minimumHeight = dp(Rows.HEIGHT_DP)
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
                setPadding(dp(Surface.ChipSpec.SIDE_DP), dp(Surface.ChipSpec.VERTICAL_DP),
                    dp(Surface.ChipSpec.SIDE_DP), dp(Surface.ChipSpec.VERTICAL_DP))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            })
        }
        body.addView(TextView(activity).apply {
            text = subtitle(step, note, index, total, kind)
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            setPadding(0, dp(2), 0, 0)
        })
        // A step with a ref is the library's, not this row's: the same picture serves every row that
        // carries it, and nothing on the row said so. The count is the library's own, kept by the store
        // when it writes, so there is no second count here.
        SharedStepLine.uses(step.ref, libraryUses(step.ref))?.let { line ->
            body.addView(TextView(activity).apply {
                text = line
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFF9AA0A6.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        proofLine(note)?.let { proof ->
            body.addView(TextView(activity).apply {
                text = proof
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFFE8D48A.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        // A wait the app learned for this step, when it has one: a budget the app grew must never be
        // invisible to him, and this is the only place the number can be read.
        com.fishbot.learn.WaitBudget.note(step)?.let { wait ->
            body.addView(TextView(activity).apply {
                text = wait
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFFE8D48A.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        // The pause he left before this step at teach time, when it is long enough to be a pause rather
        // than the pace he plays at. Display only: the number is the recorder's, and nothing here
        // changes it.
        com.fishbot.learn.TeachPause.line(step.waitedMs.toLong())?.let { pause ->
            body.addView(TextView(activity).apply {
                text = pause
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFF9AA0A6.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        // A picture cut from a frame that was already old. Below one processed gap the crop is the screen
        // he pressed on; above it the screen may have moved between the frame and the press, and that is
        // the cause behind a step that never matches at run time - nothing else on this page can name it.
        // Display only: the crop is kept, because a teach he cannot complete is worse than a picture he
        // can re-take, and the gate waits for the distribution real teaches produce.
        // The stillness's own spacing. The step's fragile flag comes from a comparison of two pictures, and
        // two pictures a second apart on a phone capturing a frame a second are the reading a moving button
        // fools: the same phase twice reads as perfectly still, the step takes the one-frame path, and the
        // press lands where he never taught. Saying the spacing is what lets him see, from his own rows, how
        // often that happened - it decides nothing on its own yet.
        if (step.stableGapMs >= STILLNESS_GAP_WIDE_MS) {
            // The reading and the mask are cut from the same pair now, so this number and the mask's are
            // the same number, and it is the wide one: about two seconds on a phone that captures a frame
            // a second. Said as the measurement it is.
            val gapSeconds = String.format(java.util.Locale.US, "%.1f", step.stableGapMs / 1000f)
            body.addView(TextView(activity).apply {
                text = "الجزء الثابت اتقاس على فريمين بينهم " + gapSeconds + " ثانية"
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFFD9A441.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        // And when the mask on this step was cut across a pair wide enough that its "stayed still" is not
        // worth much. The mask is still kept - taking it away costs recall on a slow phone, which is the
        // bot not pressing - so the number is said out loud instead of the decision being taken quietly.
        //
        // Only when there is a mask. maskFor refuses to build one in four places - a picture under 8px, a
        // box outside the crop, no earlier frame big enough, and fewer than a fifth of the pixels having
        // stayed still - and the gap is recorded whether or not a mask came out of it, because the anchor
        // carries gapMs either way. Without this guard the page told him the app was ignoring pixels it
        // was not, on the screen he opens to find out why a step misses.
        if (!step.mask.isNullOrBlank() && step.stableGapMs >= com.fishbot.record.AnchorReading.MASK_WIDE_GAP_MS) {
            body.addView(TextView(activity).apply {
                text = "الماسك اتحسب على فريمين بينهم " + step.stableGapMs +
                    " ms — بيتجاهل بكسلات مش مضمونة"
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFFD9A441.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        if (step.cropAgeMs > CROP_AGE_SAID_MS) {
            body.addView(TextView(activity).apply {
                text = "الصورة دي اتقطعت من فريم قديم بـ " + step.cropAgeMs +
                    " ms — علّمها تاني وإنت واقف على الشاشة"
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFFD9A441.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        // What this step has actually done across runs, when the recorder has kept a record for it.
        // Two different problems wear the same low number: a step that is found late is a timing
        // problem, a step that is missed is a picture problem, and telling him «بتفشل» for the first
        // one sends him to re-teach a step that works.
        recordLine(note)?.let { line ->
            body.addView(TextView(activity).apply {
                text = line
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFF9AA0A6.toInt())
                setPadding(0, dp(2), 0, 0)
            })
        }
        // «الحماية»: the two marks he can put on this step's own picture, here, beside the picture
        // he just cut, before any run exists.
        //
        // Both marks used to live only on the log page's card, and that card is on the page he opens
        // after something was refused. On a screen where the draw button is the only thing to press,
        // that is one run too late: the crystals are gone before he can mark anything. This is a
        // second door to the same room - same stored kinds, same refusal, and the log page's card
        // stays exactly as it was.
        body.addView(guardLine(step))
        // «بدّل السلوك»: what the run does when this step's picture is not on the screen. The subtitle
        // above already says which of the three is in force; this is the press that changes it. The
        // value travels with the step's id and slot, so the dialog promises only that much - a
        // re-teach that presses the same controls in the same order keeps it, a different path does not.
        body.addView(TextView(activity).apply {
            text = "بدّل السلوك"
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            setPadding(0, dp(4), 0, 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { askFallback(step, kind, skippable(kind, index, total)) }
        })
        // «وقت الخطوة»: how long the step is given to appear, and which of the two numbers is in force -
        // his own or the one the teach wrote. The runner honours a hand-set number already
        // (EventRows.timeoutInForce, read where the step is built); what was missing was the press that
        // writes one, so a step that needed a longer wait could only be fixed by teaching the whole event
        // again and pausing for the right number of seconds. The line is the same sentence the dialog
        // uses, so the row and the dialog cannot say different things.
        body.addView(TextView(activity).apply {
            text = StepTime.line(step.timeoutOverrideMs, step.timeoutMs, step.waitMs, step.waitedMs)
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            setPadding(0, dp(4), 0, 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { askTimeout(step, kind) }
        })
        // «دوسة مكررة»: whether this step presses once or twice. The recorder writes `repeat` from what
        // it saw - two presses on the same control, or one press that two signals both reported - and the
        // runner plays a step twice only when he has said so as well (FlowRunner.repeats). Nothing wrote
        // that second half: the store's setter was written for this card and had no caller, so a step he
        // really double-tapped played once, the stage never advanced, and the row failed its way towards
        // the bench with nothing on the page saying why. The line is the state, the dialog is the choice.
        body.addView(TextView(activity).apply {
            text = repeatLine(step)
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFF9AA0A6.toInt())
            setPadding(0, dp(4), 0, 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { askRepeat(step, kind) }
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
        // «بدّلها»: one step repaired from the step itself, instead of teaching the whole event
        // again because one picture aged out. It is on every row, first and last included - the
        // first step is the one a run starts from, so a stale picture there costs every run.
        //
        // The press arms a record; the game is in front when he makes it, so this is a session like
        // the teach, not a capture of this page. If capture is not up he gets the system consent
        // first, which is the one press more a repair costs than a plain teach, and the line says so.
        line.addView(TextView(activity).apply {
            text = "بدّلها"
            setTextColor(0xFFE8D48A.toInt())
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            typeface = Typeface.DEFAULT_BOLD
            // The chip's own surface and numbers, not bare text with a hand-set padding: it read as a word beside
            // the row, and the one thing it is is a press. Same chip «هش» wears on the same page.
            background = Surface.pill(activity)
            gravity = Gravity.CENTER
            setPadding(dp(Surface.ChipSpec.SIDE_DP), dp(Surface.ChipSpec.VERTICAL_DP),
                dp(Surface.ChipSpec.SIDE_DP), dp(Surface.ChipSpec.VERTICAL_DP))
            isClickable = true
            isFocusable = true
            setOnClickListener { startStepRepair(step, kind) }
        })
        // «امسح»: dropping a step he got wrong. Secondary to the repair, and offered on exactly the steps
        // the store will drop - the one rule, [skippable], which is the same rule the fallback word reads.
        //
        // It used to be `index > 0 && total > 1`, which is not that rule: the entry is the first step with
        // a picture, and a row whose first press came before the first frame carries a draft at index 0 and
        // its entry at index 1. On that row the page offered «امسح» on step 2, asked him to confirm, and the
        // store then refused with «الخطوة ٢ هي اللي البوت بيعرف بيها الحدث» - a control that asks a
        // confirmation and cannot work, which is the one thing this control exists not to be.
        if (skippable(kind, index, total)) {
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

    /**
     * The policy in his words, one place, so the row and the dialog cannot drift apart.
     *
     * The first and the last step cannot be skipped whatever the row says: the run refuses to pass
     * over the step it recognises the event by, or the press that ends the stage, and stops instead.
     * A row that still says «يعدّيها ويكمّل» there is a promise the run does not keep, so the word
     * is the one that is true.
     */
    private fun fallbackWord(fallback: StepFallback, canSkip: Boolean): String = when (fallback) {
        StepFallback.STOP -> STOP_WORD
        StepFallback.SKIP -> if (canSkip) SKIP_WORD else STOP_WORD
        StepFallback.RETRY -> RETRY_WORD
    }

    /**
     * The three answers, one word each, used by the row and by the dialog.
     *
     * Only the third was one constant, and the other two were two sets of words: the dialog offered
     * «البوت يحاول تاني» and «يعدّيها ويكمّل» while the row it set said «تحاول تاني» and «لو مش لقتها
     * تعدّي». He picked one word and read another, which is the fault the third answer was already
     * fixed for - and the row's two carried the wrong doer as well: they are written as if the step
     * were the one that tries and the one that passes, and a step finds nothing and passes nothing.
     * The row takes the dialog's two words, so one answer is one answer wherever he reads it.
     */
    private val RETRY_WORD = "البوت يحاول تاني"
    private val SKIP_WORD = "يعدّيها ويكمّل"
    private val STOP_WORD = "يوقف"

    /**
     * True when the run will pass over this step: never the entry, never the last.
     *
     * Not "index above zero": the entry is the first step with a picture, and a row whose first press had
     * no frame carries a draft at index 0 and its entry at index 1 - so the old rule offered «يعدّيها
     * ويكمّل» on the very step the runner refuses to skip, and hid it on a draft that never plays.
     */
    private fun skippable(kind: String, index: Int, total: Int): Boolean {
        val steps = if (kind == "play") row.play else row.path
        return com.fishbot.store.EventRows.skippableAt(steps.map { it.image.orEmpty() }, index)
    }

    /**
     * The three answers, as a choice.
     *
     * It writes through EventRows.setStepFallback, which is the row's file and nothing else, and it
     * re-reads nothing here: onChanged rebuilds the page from the row as it is now, which is also
     * how the subtitle picks up the new word.
     */
    private fun askFallback(step: FlowStep, kind: String, canSkip: Boolean) {
        // «يعدّيها ويكمّل» is not offered on the first or the last step. The run refuses to skip
        // those two and stops instead, so offering it would be a control that cannot work - the
        // same reason «امسح» is not on the first step.
        val options = if (canSkip) arrayOf(RETRY_WORD, SKIP_WORD, STOP_WORD)
        else arrayOf(RETRY_WORD, STOP_WORD)
        val current = when (step.fallback) {
            StepFallback.RETRY -> 0
            // A row that already carries «تعدّي» on a step that cannot be skipped shows nothing
            // ticked: the stored answer is not one of the two on offer, and ticking «يحاول تاني»
            // would say it was.
            StepFallback.SKIP -> if (canSkip) 1 else -1
            StepFallback.STOP -> if (canSkip) 2 else 1
        }
        android.app.AlertDialog.Builder(activity)
            .setTitle("لو الخطوة دي مش موجودة على الشاشة؟")
            .setSingleChoiceItems(options, current) { dialog, which ->
                val chosen = if (canSkip) when (which) {
                    1 -> StepFallback.SKIP
                    2 -> StepFallback.STOP
                    else -> StepFallback.RETRY
                } else when (which) {
                    1 -> StepFallback.STOP
                    else -> StepFallback.RETRY
                }
                dialog.dismiss()
                if (chosen == step.fallback) return@setSingleChoiceItems
                Thread {
                    val saved = com.fishbot.store.EventRows.setStepFallback(
                        activity, row.id, kind, step.id, chosen
                    )
                    activity.runOnUiThread { afterFallback(saved) }
                }.start()
            }
            .setMessage(
                (if (canSkip) "" else "الخطوة دي مش بتتعدّى: البوت بيوقف عندها لو مش لاقيها.\n") +
                    "الإعداد بيمشي مع الخطوة دي في مكانها: لو علّمت الحدث من جديد بنفس الترتيب هيفضل، " +
                    "ولو الترتيب اتغيّر ممكن يروح لخطوة تانية."
            )
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun afterFallback(saved: Boolean) {
        if (saved) onChanged() else say("مش قدرت أحفظ السلوك — جرّب تاني")
    }

    /**
     * «وقت الخطوة»: the number the run waits by, written by hand.
     *
     * Two numbers live on the row and only one of them is in force: the taught one, which a re-teach
     * rewrites, and his own, which is a key of its own and survives a re-teach (EventRows.setStepTimeout
     * says why it is not written over the taught value). So the dialog says which of the two it is
     * showing, and the reset is the key's removal rather than a second notion of time.
     *
     * An out-of-range number is refused here, with the bounds in the field's own error, because the
     * store refuses it too - clamping silently would write a number he did not ask for and show it as if
     * he had.
     */
    private fun askTimeout(step: FlowStep, kind: String) {
        val field = android.widget.EditText(activity).apply {
            // The number in force, not always the taught one. With his own number set, a field holding the
            // taught value wrote that back over his on a plain save, while the title above it said «ده
            // وقتك» about the other number - the one press that is meant to keep his number would lose it.
            setText(
                StepTime.seconds(
                    if (step.timeoutOverrideMs > 0) step.timeoutOverrideMs else step.timeoutMs
                )
            )
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSelection(text.length)
        }
        val builder = android.app.AlertDialog.Builder(activity)
            .setTitle(StepTime.line(step.timeoutOverrideMs, step.timeoutMs, step.waitMs, step.waitedMs))
            .setMessage(
                "الوقت اللي البوت بيستنى بيه الخطوة دي تظهر، " + StepTime.boundsWords() + ".\n" +
                    // The same question the title asks: a stored number outside the window is not in force, so the
                    // message must not call it his while the line above names the taught one.
                    StepTime.message(step.timeoutOverrideMs)
            )
            .setView(field)
            .setPositiveButton("احفظ", null)
            .setNegativeButton("إلغاء", null)
        // Only when there is something to reset: a button that changes nothing is a control that lies
        // about what it did, and a row with no override has nothing to remove.
        if (step.timeoutOverrideMs > 0) builder.setNeutralButton("رجّعه للمتعلم", null)
        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val ms = StepTime.parseSeconds(field.text.toString())
                if (ms == null || !StepTime.inBounds(ms)) {
                    field.error = "الوقت " + StepTime.boundsWords()
                    return@setOnClickListener
                }
                dialog.dismiss()
                Thread {
                    val saved = com.fishbot.store.EventRows.setStepTimeout(
                        activity, row.id, kind, step.id, ms
                    )
                    activity.runOnUiThread { afterTimeout(saved) }
                }.start()
            }
            // Null when there is no override, which is the case the builder already decided above.
            dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                dialog.dismiss()
                Thread {
                    val saved = com.fishbot.store.EventRows.clearStepTimeout(
                        activity, row.id, kind, step.id
                    )
                    activity.runOnUiThread { afterTimeout(saved) }
                }.start()
            }
        }
        dialog.show()
    }

    private fun afterTimeout(saved: Boolean) {
        if (saved) onChanged() else say("مش قدرت أحفظ وقت الخطوة — جرّب تاني")
    }

    /**
     * «دوسة مكررة»: whether the run presses this step's control once or twice.
     *
     * The recorder's `repeat` is what it saw, and it is not his decision: one press two signals both
     * reported carries the same count as two presses he meant. So the choice is written as its own key
     * (EventRows.setStepRepeat, which also sets the behaviour when it is turned on), and the runner
     * plays twice only when both are true. The dialog opens on the state the step is in, and the line
     * under it already says which of the three that is.
     */
    private fun askRepeat(step: FlowStep, kind: String) {
        val items = arrayOf("مرة واحدة", "مرتين")
        android.app.AlertDialog.Builder(activity)
            .setTitle(repeatLine(step))
            .setMessage(
                if (step.repeat) {
                    "التسجيل سجّل دوسة مكررة على الزرار ده. البوت بيدوس مرة واحدة لحد ما تأكد إنك عايزه يدوس مرتين."
                } else {
                    "التسجيل سجّل دوسة واحدة. لو الخطوة محتاجة دوسة مكررة، اختار مرتين."
                }
            )
            .setSingleChoiceItems(items, if (step.repeatChosen) 1 else 0) { dialog, which ->
                dialog.dismiss()
                Thread {
                    val saved = com.fishbot.store.EventRows.setStepRepeat(
                        activity, row.id, kind, step.id, which == 1
                    )
                    activity.runOnUiThread { afterRepeat(saved) }
                }.start()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun afterRepeat(saved: Boolean) {
        if (saved) onChanged() else say("مش قدرت أحفظ الدوسة — جرّب تاني")
    }

    /**
     * The step's own record, in his words: how often it was found, and which kind of trouble it is.
     *
     * A step that has never been attempted says nothing at all. A step found late (a low first-try
     * rate beside a healthy hit rate) is «بتلاقيها متأخر»; a step missed half the time over at least
     * three tries is «بتفشل كتير». The rates are what he can act on - no percentage is derived from
     * bestScore here, because a high score on a wrong placement is exactly the number that lies.
     */
    private fun recordLine(note: com.fishbot.record.StepNote?): String? {
        val record = note?.record ?: return null
        if (record.attempts == 0) return null
        val base = "نجحت " + record.hits + " من " + record.attempts
        return when {
            record.hitRate < 0.5 && record.attempts >= 3 -> base + " · بتفشل كتير"
            record.firstTryRate < 0.5 && record.hitRate >= 0.5 -> base + " · بتلاقيها متأخر"
            else -> base
        }
    }

    /**
     * What the step's own picture scored, and whether something else on that screen looked like it.
     *
     * A step taught before the recorder wrote these numbers has none (-1), and the row says nothing
     * rather than «0%» - a number that is not a measurement is worse than no number. A picture under
     * MatchThreshold.STEP is the one a run will stop on; a runner-up level with it means the same
     * control appears twice on that screen, which is the failure a score alone never shows him.
     */
    private fun proofLine(note: com.fishbot.record.StepNote?): String? {
        if (note == null || note.proof < 0.0) return null
        val pct = Math.round(note.proof * 100).toInt()
        val twin = com.fishbot.record.MatchThreshold.saysTwin(note.proof, note.runnerUp)
        return when {
            note.proof < com.fishbot.record.MatchThreshold.STEP ->
                "الصورة واخدة $pct% · ضعيفة — بدّلها"
            twin -> "الصورة واخدة $pct% · وفيه زرار تاني شبهها على الشاشة"
            else -> "الصورة واخدة $pct%"
        }
    }

    /** «امسح» on one step: he is asked once, then the row is rebuilt without it. */
    private fun confirmDrop(step: FlowStep, kind: String) {
        // The step's own number, so the refusal can name it. The entry is the first step that carries a
        // picture, not index 0 - a press before the first frame is kept with no picture - so a refusal
        // that said «الخطوة الأولى» was pointing at the wrong row on exactly the rows that need it.
        // From the list this step is actually in: a step inside the event read «الخطوة 0» because the
        // number was always taken from the path, whatever the press was about.
        val steps = if (kind == "play") row.play else row.path
        val stepNumber = steps.indexOfFirst { it.id == step.id }.let { if (it >= 0) it + 1 else 0 }
        // The app's own dialog, not the platform's. Every other destructive press in the app asks this
        // way - the gallery's two, the row's, the account's - and this one was the last on a system
        // panel: the platform's grey card and its own type, over a black page, with «لا» where every
        // other confirm says «إلغاء». One action, one dialog, one word for calling it off.
        GlassDialog.confirm(
            activity,
            "تمسح الخطوة دي؟",
            "الخطوة $stepNumber هتتشال من الحدث. صورتها تفضل محفوظة.",
            "امسح"
        ) {
            Thread {
                val result = com.fishbot.store.EventRows.dropStep(activity, row.id, kind, step.id)
                activity.runOnUiThread { afterDrop(result, stepNumber) }
            }.start()
        }
    }

    private fun afterDrop(result: com.fishbot.store.EventRows.StepDrop, stepNumber: Int) {
        when (result) {
            com.fishbot.store.EventRows.StepDrop.DROPPED -> onChanged()
            com.fishbot.store.EventRows.StepDrop.ENTRY ->
                say("الخطوة $stepNumber هي اللي البوت بيعرف بيها الحدث — مش بتتشال")
            com.fishbot.store.EventRows.StepDrop.LAST ->
                say("لو شلت آخر خطوة الحدث مش هيدوس حاجة")
            com.fishbot.store.EventRows.StepDrop.MISSING -> say("الخطوة مش موجودة في الحدث")
            com.fishbot.store.EventRows.StepDrop.FAILED -> say("مش قادر أحفظ التغيير")
        }
    }

    private fun say(line: String) {
        android.widget.Toast.makeText(activity, line, android.widget.Toast.LENGTH_LONG).show()
    }

    /**
     * What the guard does with this step's picture, and the marks he can set on it.
     *
     * The state line is always there, unset included: a control that only appears once a picture is
     * marked leaves him no way to tell a protected step from an unprotected one, and the whole point
     * of this line is the step he has not marked yet.
     */
    private fun guardLine(step: FlowStep): LinearLayout {
        val picture = step.image?.let { File(it) }
        val held = if (picture != null && picture.isFile) {
            com.fishbot.safety.TicketGuard.heldKind(activity, picture)
        } else null
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        line.addView(TextView(activity).apply {
            text = when (held) {
                null -> "الحماية: الخطوة دي مش معلّمة — لو الزرار ده بيصرف، علّمه هنا"
                com.fishbot.safety.TapGate.PURCHASE ->
                    "الحماية: معلّمة زرار شراء — الضغط عليها بيوقف التشغيل"
                com.fishbot.safety.TapGate.TICKET ->
                    "الحماية: معلّمة زرار ممنوع — الضغط عليها بيوقف التشغيل"
                else -> "الحماية: معلّمة — الضغط عليها بيوقف التشغيل"
            }
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(if (held == null) 0xFF9AA0A6.toInt() else 0xFFE8D48A.toInt())
        })
        if (picture == null || !picture.isFile) {
            // Nothing to mark with: the guard is taught a picture, and this step has none.
            line.addView(TextView(activity).apply {
                text = "مفيش صورة للخطوة دي — مفيش حاجة أعلّمها"
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFF9AA0A6.toInt())
                setPadding(0, dp(2), 0, 0)
            })
            return line
        }
        val presses = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = LinearLayout.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(4), 0, 0)
        }
        presses.addView(guardMark(picture, com.fishbot.safety.TapGate.TICKET, "زرار ممنوع"))
        presses.addView(guardMark(picture, com.fishbot.safety.TapGate.PURCHASE, "زرار شراء"))
        if (held != null) {
            presses.addView(TextView(activity).apply {
                text = "شيل العلامة"
                IosTypography.apply(this, IosTypography.Style.CAPTION)
                setTextColor(0xFF9AA0A6.toInt())
                setPadding(dp(10), dp(6), dp(10), dp(6))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    // The guard's own copy, not the step's crop: the entry it holds is keyed by the
                    // picture's print, and handing it the step file removed nothing.
                    val entry = com.fishbot.safety.TicketGuard.held(activity, picture)
                    val gone = entry != null && com.fishbot.safety.TicketGuard.remove(activity, entry)
                    say(if (gone) "شيلتها — الزرار ده مش ممنوع" else "مش قدرت أشيلها")
                    if (gone) onChanged()
                }
            })
        }
        line.addView(presses)
        return line
    }

    /**
     * One mark on this step's picture, with the words the log page's card already uses.
     *
     * The stored kind and the refusal behind it are the log page's own: a second vocabulary here
     * would be a second thing the runner has to know, and the two would drift.
     */
    private fun guardMark(picture: File, kind: String, label: String): View =
        TextView(activity).apply {
            text = label
            IosTypography.apply(this, IosTypography.Style.CAPTION)
            setTextColor(0xFFE8D48A.toInt())
            background = Surface.pill(activity)
            gravity = Gravity.CENTER
            setPadding(dp(Surface.ChipSpec.SIDE_DP), dp(Surface.ChipSpec.VERTICAL_DP),
                dp(Surface.ChipSpec.SIDE_DP), dp(Surface.ChipSpec.VERTICAL_DP))
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
            setOnClickListener {
                val added = com.fishbot.safety.TicketGuard.addOrRekind(
                    activity, "${row.name} · ${picture.name}", picture, kind
                )
                say(
                    when (added) {
                        // The kind he pressed, not a constant: pressing «زرار شراء» and being
                        // told «ممنوع» is the sentence naming the wrong thing about his money.
                        com.fishbot.safety.TicketGuard.Add.ADDED ->
                            if (kind == com.fishbot.safety.TapGate.PURCHASE) "اتضافت — الزرار ده بيصرف"
                            else "اتضافت — الزرار ده ممنوع"
                        com.fishbot.safety.TicketGuard.Add.REKINDED ->
                            if (kind == com.fishbot.safety.TapGate.PURCHASE) "اتغيرت لزرار شراء"
                            else "اتغيرت لزرار التذاكر"
                        com.fishbot.safety.TicketGuard.Add.FAILED -> "مش قدرت أضيفها — الصورة مش موجودة"
                    }
                )
                // The line above the presses is the state, so it has to be read again after the
                // press: rebuilt from the row, the same way a dropped step and a changed behaviour
                // already redraw this page.
                onChanged()
            }
        }

    /** How many rows use this step's library entry, or 0 for a step that is this row's own. */
    private fun libraryUses(ref: String?): Int {
        if (ref.isNullOrBlank()) return 0
        return runCatching {
            com.fishbot.store.StepLibrary.get(activity, ref)?.uses ?: 0
        }.getOrDefault(0)
    }

    private fun subtitle(
        step: FlowStep,
        note: com.fishbot.record.StepNote?,
        index: Int,
        total: Int,
        /** Which list this step belongs to, so the entry rule is asked about the right one. */
        kind: String = "path"
    ): String {
        val what = when (step.action) {
            StepAction.TAP -> "دوسة"
            StepAction.WAIT -> "استنى"
            StepAction.FINISHED -> "خلص"
        }
        val bits = mutableListOf(what)
        // A press with no picture is a step the bot cannot find on screen, and the runner stops on it
        // rather than skipping it. The row said nothing: it showed «دوسة · تحاول تاني» beside a «?»
        // where the picture goes, which reads as a step that is only missing its thumbnail. The
        // fallback word is about what to do when a picture is not on the screen, and there is no
        // picture at all - so it is replaced rather than added to. A WAIT step carries no picture by
        // nature and is not this case.
        val noPicture = step.image.isNullOrBlank() && step.action != StepAction.WAIT
        if (noPicture) {
            bits.add("من غير صورة — مش هتتلاقى")
        } else {
            // What the run does when this step's picture is not on the screen. Every taught step is
            // written with [RETRY_WORD], which is the wrong answer for a dialog that only shows up on
            // some days: there the step is either taught (and the run stops on the days it is absent)
            // or deleted (and the run misses it on the days it is there). The row says which of the
            // three it is, in his words, so the switch that changes it has something to sit next to.
            bits.add(fallbackWord(step.fallback, skippable(kind, index, total)))
        }
        // The choice, not the note. `repeat` only says he pressed the control twice, which the recorder writes
        // for every such step; repeating the press twelve times because a finger bounced is the bug Flow.kt
        // records, and the runner requires repeatChosen for exactly that reason. It is written by the «بتتكرر»
        // switch on this card (askRepeat), and it survives a re-teach through StepCarry.KEYS - the recording
        // cannot state a choice he made on the page.
        if (step.repeatChosen) bits.add("تتكرر")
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

    /**
     * How many steps the last run was working through: the run's own total, or the row's steps when
     * the run did not record one. One copy, because the line and the bar must agree.
     */
    private fun runTotal(): Int =
        if (row.lastRunOf > 0) row.lastRunOf else row.path.size + row.play.size

    /** How many of them it completed, never more than the total it was working through. */
    private fun runDone(): Int {
        val of = runTotal()
        return row.lastRunDone.coerceIn(0, if (of > 0) of else row.lastRunDone)
    }

    /**
     * The run's own numbers in one line: how far it got, how long it took, and how much of it worked
     * the first time. Read from the row's lastRun fields, which only a finished run writes.
     */
    private fun runLine(): String {
        val of = runTotal()
        val done = runDone()
        val first = row.lastRunFirst.coerceIn(0, done)
        val seconds = (row.lastRunMs / 1000L).coerceAtLeast(0L)
        val took = String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
        // The pause, when there was one. A run stopped by time after a three-minute call and a run that
        // spent ten minutes pressing read identically without this, and the bar drew the call as work.
        // A record with no measurement says nothing rather than «0:00».
        // Two facts, side by side and neither inside the other: since the play time stopped counting
        // the pause, «منهم 10:00 بره اللعبة» said the away time was part of the play time, which it is
        // not. And the clamp went with it - it printed a number that was never measured (a ten-minute
        // pause in a five-minute run read as five), which is the one thing this line must not do.
        val away = if (row.lastRunAway > 0L) {
            val awaySeconds = row.lastRunAway / 1000L
            " · والموبايل كان بعيد " +
                String.format(Locale.US, "%d:%02d", awaySeconds / 60, awaySeconds % 60)
        } else ""
        // The teach, in its own words and with its own number. It used to be added to the away time,
        // so a teach with the game in front read as «والموبايل كان بعيد» - a sentence about a phone
        // that never left his hand. Two facts, two counters, and each one prints only when measured.
        val taught = if (row.lastRunTeach > 0L) {
            val teachSeconds = row.lastRunTeach / 1000L
            " · والتعليم قعد " +
                String.format(Locale.US, "%d:%02d", teachSeconds / 60, teachSeconds % 60)
        } else ""
        // The shared rule, not a copy: a run that never got that far has no first-try count, and a zero
        // printed there would say every step needed a second attempt about a run that attempted one.
        return "$done/$of خطوة · اتلعب $took$away$taught · ${RowVerdict.firstOf(first, done)} منهم من أول محاولة"
    }

    private fun stamp(at: Long): String {
        val time = SimpleDateFormat("HH:mm", Locale.US).format(Date(at))
        // The app's day, not the calendar date: with the day starting at 06:00 a run that finished at 01:00 belongs
        // to yesterday's marks, and this page was the one calling it «النهاردة» - the same run, two answers, on the
        // two screens he reads it from.
        val sameDay = com.fishbot.record.TodaySource.keyAt(activity, at) ==
            com.fishbot.record.TodaySource.dayKey(activity)
        return if (sameDay) "$time، النهاردة" else time
    }
}

/**
 * What the step card says about pressing this step once or twice.
 *
 * Pure on the two flags, so the three states can be read without a screen: the choice he made, the
 * double press the recorder saw and he has not confirmed, and a single press. The middle one is the
 * state that was unreachable before this card had a press: the run plays once and the page said nothing.
 */
internal fun repeatLine(step: FlowStep): String = when {
    step.repeatChosen -> "البوت بيدوس مرتين — اختيارك"
    step.repeat -> "البوت بيدوس مرة واحدة — التسجيل شاف دوسة مكررة"
    else -> "البوت بيدوس مرة واحدة"
}
