package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.os.SystemClock

/**
 * The one line the page shows about what the recorder is actually seeing. It exists so the app can
 * report its own state while he simply plays: whether touches arrive at all, whether a step came
 * out of the last one, why not when it did not, and which account it believes it is on.
 */
object LiveStatus {

    @Volatile private var lastTouchAt = 0L
    @Volatile private var lastTouchSignal = ""
    @Volatile private var lastStepAt = 0L
    @Volatile private var lastRefusal = ""
    @Volatile private var recordingSince = 0L
    @Volatile private var withImages = true
    @Volatile private var automatic = false

    @Volatile var accountLine = ""
        private set

    /**
     * What the capture actually did: consent, and how many frames arrived. Never a guess.
     *
     * Built when it is read, not when a frame arrives. It used to be a field written by onFrameSeen,
     * and onFrameSeen runs for every ImageReader callback - sixty times a second, for a line the page
     * reads once - so a session spent the whole run building a string and throwing fifty-nine of every
     * sixty away, on the thread that feeds the bot its pictures. The two numbers it is made of are
     * still written per callback, because they are the measurement; the sentence is not.
     */
    val captureLine: String
        get() {
            val refused = captureRefused
            if (refused.isNotEmpty()) return refused
            // The same rule: this is a line on the page, not a rate or a log, so a count that passes
            // through 2..10 in the first second of a run still has to be said properly.
            // «لقطة», not «خطوة»: this counts screens the capture took, and the card above counts the
            // steps he taught. One word for both is the app saying two different numbers with the same
            // name, which is exactly what he circled.
            return "التصوير: " + if (consent)
                "اتوافق عليه، ووصل " + com.fishbot.ui.Counts.shots(framesSeen) else "موافقة مش موجودة"
        }

    /** The refusal line, until the next frame or consent replaces it, exactly as the field did. */
    @Volatile private var captureRefused = ""
    @Volatile private var consent = false
    @Volatile private var framesSeen = 0

    @Volatile private var gameLine = ""

    /** What day the bot believes it is, in his words. Empty until it has been read once. */
    @Volatile private var dayLine = ""

    fun onDay(line: String) {
        dayLine = line
    }

    /** Which game the session is watching, so the line answers that too while it records. */
    fun onGame(packageName: String) {
        gameLine = if (packageName.isBlank()) "" else "اللعبة: $packageName"
    }

    fun onCaptureConsent(granted: Boolean) {
        consent = granted
        framesSeen = 0
        captureRefused = ""
        // A refusal belongs to the session that produced it. Without this the sentence a new session
        // meets first - the game not in front, the account unknown - would open the next one under the
        // last one's words.
        lastRefusal = ""
    }

    /** The system refused a screenshot: its code and what it means, on the screen, not only a log. */
    fun onCaptureRefused(code: Int, meaning: String) {
        captureRefused = "التصوير: اترفض (كود $code) — $meaning"
    }

    /** Frames that arrived in this session, for the figures row. */
    fun framesThisSession(): Int = framesSeen

    fun onFrameSeen() {
        framesSeen++
        // A refusal is a sentence about this session, and the next frame is what replaces it - which
        // is what the old field did by being rewritten. Nothing is built here any more.
        if (captureRefused.isNotEmpty()) captureRefused = ""
    }

    /** How long a session waits for its first touch before the line says nothing is arriving. */
    private const val FIRST_TOUCH_GRACE_MS = 20_000L

    fun onRecordingStarted(withImages: Boolean = true, automatic: Boolean = false) {
        recordingSince = SystemClock.elapsedRealtime()
        this.withImages = withImages
        this.automatic = automatic
        lastTouchAt = 0L
        lastStepAt = 0L
        lastRefusal = ""
    }

    fun onRecordingStopped() {
        recordingSince = 0L
    }

    fun onTouch(signal: String) {
        lastTouchAt = SystemClock.elapsedRealtime()
        lastTouchSignal = signal
    }

    fun onStepSaved() {
        lastStepAt = SystemClock.elapsedRealtime()
        lastRefusal = ""
    }

    fun onRefusal(reason: String) {
        lastRefusal = reason
        // The line he reads on the page, in the file he can copy and send: the experience lens. It is
        // what he saw, which is the one thing no other log can answer.
        AppLog.write(AppLog.Lens.EXPERIENCE, reason)
    }

    /**
     * Takes back one refusal, and only if it is still the one showing.
     *
     * A refusal is the last thing that went wrong, so clearing it blindly would wipe a different one that
     * arrived in between. The paused line needed this: the system pausing the mirror is a state, not a
     * fault, and when the pause lifted the page kept saying «بستنى ترجع» until the next step was saved -
     * over a run that was already running again.
     */
    fun clearRefusal(reason: String) {
        if (lastRefusal == reason) lastRefusal = ""
    }

    /**
     * What the last run was, for the home block when nothing is recording.
     *
     * Set from the run record rather than worked out here: the sentence is the store's, and two versions
     * of it would drift apart the first time either changed.
     */
    @Volatile
    private var lastRunLine: String = ""

    fun onLastRun(line: String) {
        lastRunLine = line
    }

    /** Which account the resolver believes, and whether that is certain. */
    fun onAccount(context: Context, certain: Boolean, note: String) {
        val label = AccountStore.activeLabel(context)
        accountLine = if (certain) {
            "من الشاشة: $label — متأكد"
        } else {
            "من الشاشة: $label — مش متأكد" + if (note.isBlank()) "" else " ($note)"
        }
    }

    /**
     * The bubble's header: what is being recorded, and how.
     *
     * A session started from a row is that row, and a bubble that says only «بسجّل» leaves him to
     * guess which of eleven rows he pressed. A mode carries no name, and its three lines stay exactly
     * what they were. Split out from [lines] so the wording is testable without a device clock.
     */
    fun header(withImages: Boolean, automatic: Boolean, name: String): String {
        val what = if (name.isBlank()) "" else " " + name
        return when {
            !withImages -> "● بسجّل$what من غير صور — لمسات ووقت بس"
            automatic -> "● بسجّل$what لوحدي — ببدأ وأقف مع اللعبة"
            else -> "● بسجّل$what" + if (name.isBlank()) " دلوقتي" else ""
        }
    }

    /**
     * What the card says while a run is live and the recording switch is off.
     *
     * The switch is his and the page does not argue with it - but a run that counts frames and saves
     * none is the «٨٣٨ لقطة / ٠ صور» card, and without this line it read as a run that saved nothing by
     * accident. Said in its own words, once, while the run is live.
     */
    const val RUN_NO_PICTURES = "● تشغيل من غير تصوير — الصور مش بتتسجل"

    /**
     * The same state when nobody has chosen it: an invitation, not a report on a decision he made.
     *
     * «off because nobody asked» and «off because he said so» are two different facts - the app says so
     * for a mode's play switch, and the card said the first one's sentence for both.
     */
    const val RUN_NO_PICTURES_UNCHOSEN = "● الصور مش بتتسجّل — دوس المفتاح لو عايزها"

    /**
     * The switch's own sentence while a run is live: empty when it is on, or when nothing is running.
     *
     * One writer, because the page shows it in two different slots. [lines] is what the page shows at
     * rest, but while a run is live the slot under the counts carries the run's own sentence instead -
     * so a mode run with the switch off showed «٠ صور» with the reason hidden for the whole run, which
     * is the number he circled. The page now asks this same function and appends it there.
     */
    fun runSwitchLine(): String =
        if (TapGate.runActive && !CaptureService.recording) {
            if (CaptureService.recordingChosenByUser) RUN_NO_PICTURES else RUN_NO_PICTURES_UNCHOSEN
        } else ""

    /**
     * The capture he paused himself, in the words of the page he opens to look at it.
     *
     * A paused capture had no surface on this page at all: the session is still running, so the badge
     * stayed green and the card's word stayed the press that stops it, and the only thing the pause
     * changed was that the numbers stopped moving. Home read as a live capture that had quietly
     * stopped saving. The bubble says it in orange; this is the page he opens to look.
     *
     * It names the row that undoes it, because a sentence that leaves him in a state with no way out
     * of it is half a sentence: «استئناف» in the bubble's panel resumes the same session instead of
     * stopping it and asking the system for a new projection.
     *
     * Two names, because the bubble is a switch he can have off - a fresh install has none on the
     * screen - and the page he is reading this on has its own way out: the «تسجيل الصور» tile resumes
     * the same paused capture before it flips the recording. A sentence that named only the bubble
     * pointed at a control that was not on his phone, which is the one thing these sentences exist
     * not to do.
     */
    const val PAUSED_BY_HAND_LINE =
        "● الالتقاط موقوف مؤقتًا — الصور مش بتتحفظ. رجّعه من «استئناف» في الفقاعة، " +
            "أو من مفتاح «تسجيل الصور» هنا"

    /**
     * Whether his taps arrive, in one sentence - the half of [lines] that answers "is it stuck".
     *
     * Split out because the notification needs it too: the shade is the only surface he sees with the game in front
     * and the bubble off, and «آخر لمسة: مش بتوصل» was built for the page and never reached it.
     */
    private fun touchLine(): String = when {
        // Nothing has arrived yet - which for the first seconds of a session is the normal
        // state, not a fault: a teach begins with his tap on the app's own control. Saying
        // "not arriving" before anything was expected is how a line teaches him to ignore it.
        lastTouchAt == 0L && android.os.SystemClock.elapsedRealtime() - recordingSince < FIRST_TOUCH_GRACE_MS ->
            "آخر لمسة: بستنى أول لمسة"
        lastTouchAt == 0L -> "آخر لمسة: مش بتوصل"
        lastStepAt >= lastTouchAt -> "آخر لمسة: اتشافت — اتسجل منها خطوة"
        lastRefusal.isNotEmpty() -> "آخر لمسة: اتشافت — مفيش خطوة: $lastRefusal"
        else -> "آخر لمسة: اتشافت ($lastTouchSignal) — لسه مفيش خطوة"
    }

    /**
     * What the notification says while a teach is recording: what is being recorded, and whether taps arrive.
     *
     * Empty when nothing is recording, so the shade falls back to the run's own lines. The two halves are one
     * sentence because the shade answers one question - what is it doing, and is it stuck - and a teach was the one
     * state where it answered neither: nothing posted on the teach path, so it carried the last run's sentence or
     * «بيلتقط الشاشة» through the whole session.
     */
    fun recordingLine(): String {
        if (recordingSince == 0L) return ""
        return header(withImages, automatic, AutoRecord.recordingName) + " · " + touchLine()
    }

    /** Two short lines, or empty while nothing has been observed yet. */
    fun lines(): String {
        val parts = ArrayList<String>(4)
        if (recordingSince > 0L) {
            parts.add(header(withImages, automatic, AutoRecord.recordingName))
            parts.add(touchLine())
            // The other half of the pictures count. A session that processed frames and saved none read as
            // «838 لقطة» beside «0 صور» with nothing saying why; the saves it dropped because the phone was
            // behind were counted and never shown. Said beside the count, and only when there is one.
            val skipped = com.fishbot.capture.CaptureService.skippedSaves
            if (skipped > 0L) {
                parts.add("● " + Counts.pictures(skipped.toInt()) + " اتخطّت — الجوال مش لاحق")
            }
        }
        // The switch is his; the page says which way it is set while a run is live, so a run that saves
        // nothing never reads as one that saved nothing by accident.
        val switchLine = runSwitchLine()
        if (switchLine.isNotEmpty()) parts.add(switchLine)
        // Before the capture line, because it is the state the other lines are being read in: a
        // paused capture reports the last frame it took, and that number is history, not news.
        if (com.fishbot.capture.CaptureService.paused) parts.add(PAUSED_BY_HAND_LINE)
        if (captureLine.isNotEmpty()) parts.add(captureLine)
        if (dayLine.isNotEmpty()) parts.add(dayLine)
        if (accountLine.isNotEmpty()) parts.add(accountLine)
        if (recordingSince > 0L && gameLine.isNotEmpty()) parts.add(gameLine)
        // What the last run was, when nothing is recording. A run that was killed used to leave nothing
        // anywhere he could read: the page said «الخدمة رجعت لوحدها» and he had no way to know it had
        // stopped at step 3 of 4 in the middle of an event.
        if (recordingSince == 0L) {
            val last = lastRunLine
            if (last.isNotEmpty()) parts.add(last)
            // Why the last run stopped, on the page. TapGate.close writes the reason and nothing read
            // it, so a capture could keep running with nothing playing and the reason only in a file.
            //
            // It belongs to the last run, which means it belongs here: `recordingSince` is set by a
            // teach and never by a run, so the old gate printed the previous run's stop reason under a
            // header saying a teach was recording - two sentences wrong at once - and never printed it
            // in the idle state it was written for. Nothing clears the reason when a teach starts, so
            // here it can only be the stop that ended the last session.
            val why = com.fishbot.safety.TapGate.stopReason
            if (why.isNotEmpty()) parts.add("وقفت: $why")
            // And a refusal with no run behind it. The two states a new session meets first - the game
            // is not in front, the account is not known - write their sentence through onRefusal and
            // return, and this was the only place that showed a refusal: inside the recording branch,
            // which a run never sets. So the press that started nothing looked like a press that did
            // nothing, on the screen he was looking at.
            if (lastRefusal.isNotEmpty()) parts.add("مش ماشي: $lastRefusal")
        }
        return parts.joinToString("\n")
    }
}
