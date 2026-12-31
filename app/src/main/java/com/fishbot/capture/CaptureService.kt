package com.fishbot.capture

import com.fishbot.learn.Recut
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.view.View
import android.os.SystemClock
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Display
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

class CaptureService : Service() {

    companion object {
        /** How often the «teach wins» skip is written while a teach is live. */
        const val TEACH_WINS_SAY_MS = 60_000L

        /** Past this the log is trimmed rather than deleted: about a session of ordinary lines. */
        internal const val MAX_LOG_BYTES = 200_000

        /** How much of the log survives a trim. Under the cap, so the next line still fits. */
        internal const val LOG_TAIL_BYTES = 150_000

        /**
         * Whether a trim level is the system saying this process is the one short of room.
         *
         * RUNNING_LOW and RUNNING_CRITICAL are about the app in front, which is this one while a run is
         * going. The background levels are about other apps, and a capture is not running in them.
         * Pure, so the two levels can be asserted without a service.
         */
        internal fun trimMeansPressure(level: Int): Boolean =
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL

        /**
         * Whether a shortage of memory came while the caches were still empty.
         *
         * It used to be a two-second timer, and the timer caught the cache rebuild its own release had
         * caused: releaseCaches empties the template bitmaps, the next look decodes them again from file,
         * and that decode is a large allocation on the same thread - which the window then read as "the
         * phone cannot carry the capture". What matters is the state, not the clock: the caches are still
         * empty, so there is nothing left to free. Pure for the same reason as the rest.
         */
        internal fun nothingLeftToFree(cachesStillEmpty: Boolean): Boolean = cachesStillEmpty

        /**
         * How often the dead-man looks, and how long a live run may go without a frame before it is
         * stopped.
         *
         * Five seconds is longer than any gap a healthy capture makes - two frames a second while a
         * run is live, one a second when nothing is - and shorter than the shortest step timeout, so
         * a run that lost its frames is stopped by the truth instead of by a step that timed out for
         * a reason nobody can see on the page.
         */
        internal const val DEAD_MAN_CHECK_MS = 2_000L
        internal const val DEAD_MAN_SILENCE_MS = 5_000L

        /** Said on the page and written in the log when the frames stopped arriving. */
        internal const val DEAD_MAN_LINE = "مفيش صور من 5 ثواني"

        /**
         * The same silence with the cause it actually has: he paused the capture and started a run on it.
         *
         * pause() refuses while a run is live, so this is the only way into the state - the run is started
         * after the pause - and no frame can arrive until he resumes. The dead-man read that as a capture that
         * had died and said «مفيش صور من 5 ثواني», naming the symptom and hiding the app's own pause: the same
         * correction [displayPaused] made for the system's pause, for the one pause that does not lift by itself.
         */
        internal const val PAUSED_RUN_LINE =
            "الالتقاط موقوف مؤقتًا — رجّعه من مفتاح «تسجيل الصور»، وبعدها ابدأ"

        /** Which line a live run that saw no frame gets: the pause he set, or a capture that went silent. */
        internal fun silenceLine(pausedByHand: Boolean): String =
            if (pausedByHand) PAUSED_RUN_LINE else DEAD_MAN_LINE

        /**
         * Said on the page when the capture is mirroring one app instead of the display.
         *
         * The consent intent asks for the display explicitly on API 34+, so this fires only on a phone that ignored
         * that request - a vendor build or a replaced dialog. That is why the sentence does not tell him to pick
         * differently: he was not given the choice, the phone took one app anyway, and the run stops until it is
         * sorted out.
         *
         * App capture excludes the status bar and the navigation bar. Every taught crop and every press this app makes is measured against
         * display pixels, so a frame without those bars is a different origin and a different height: the crops would
         * sit in the wrong place and the presses would land where nobody taught them. Naming it and stopping is the
         * difference between a silent wrong-place tap and a sentence he can act on.
         */
        // Two things were wrong with the old sentence and only one of them was the missing action. It claimed the
        // app had asked for the whole screen: it did not, the system did, and the phone granted one app instead.
        // And it ended «لحد ما يتظبط», which is not something he can do - it is the app waiting for a phone that
        // will not change. What he can do is in the line now, and a phone that never offers the choice still gets
        // named, because then the sentence is the whole of what he knows.
        internal const val APP_SCOPE_LINE =
            "الموبايل خد تطبيق واحد مش الشاشة كلها — لو ظهرت شاشة الاختيار اختار «الشاشة كلها» وابدأ تاني"

        /**
         * Whether the platform's report of the captured content is the whole display.
         *
         * The report is the only thing here that comes from the system rather than from us: the virtual display is
         * created at half the display size, so the frame's own dimensions say nothing about what is being mirrored.
         * A rotation swaps width and height, so both orders count as the display. Silence - a size of zero - is not a
         * verdict, because a check that cannot see must never stop a session that is working.
         */
        internal fun contentIsTheDisplay(
            contentWidth: Int,
            contentHeight: Int,
            displayWidth: Int,
            displayHeight: Int,
            tolerancePx: Int = 8
        ): Boolean {
            if (contentWidth <= 0 || contentHeight <= 0 || displayWidth <= 0 || displayHeight <= 0) return true
            fun near(a: Int, b: Int) = kotlin.math.abs(a - b) <= tolerancePx
            return (near(contentWidth, displayWidth) && near(contentHeight, displayHeight)) ||
                (near(contentWidth, displayHeight) && near(contentHeight, displayWidth))
        }

        /**
         * Said when the screen locked and the platform took the projection with it.
         *
         * A lock is not a failure and it is not the event's fault: the media projection guide says screen projection
         * stops when the device screen is locked, and Android 15's status bar chip suspends it the same way. Without
         * this name the run stops with the frames going quiet, which reads on the page as a dead capture or as a step
         * that timed out for a reason nobody can see.
         */
        internal const val LOCK_LINE = "الشاشة اتقفلت — الالتقاط وقف"

        /**
         * The same lock on Android 15 QPR1 and up, where it is not a pause.
         *
         * There the lock ends the projection itself: the session is gone and coming back needs a fresh capture
         * consent, so unlocking does not resume the run. [LOCK_LINE] is still exactly true on 14 and below, where the
         * session survived the lock screen and the run only paused - and on those phones this sentence would send him
         * to grant a permission that was never taken.
         */
        internal const val LOCK_ENDED_LINE = "الشاشة اتقفلت — الالتقاط خلص، افتح التطبيق ووافق تاني"

        /** Said when the projection ended for a reason that is not the lock: he stopped it, or the system took it. */
        internal const val PROJECTION_GONE_LINE = "الصلاحية اتقفلت — شغّل التسجيل تاني"

        /**
         * Said when the capture was ended on purpose: by him from the bubble or the app, or by the service's own
         * teardown.
         *
         * It is its own word because the projection's callback cannot tell our stop from the system's - it fires for
         * both. It used to write [PROJECTION_GONE_LINE] over this one on the way out, so a run he stopped himself was
         * recorded in the ledger, and shown on the page, as «الصلاحية اتقفلت — شغّل التسجيل تاني»: a permission that
         * was never taken, and an instruction to start a recording he had just ended.
         */
        internal const val STOP_LINE = "الالتقاط وقف"

        /**
         * Said when the accessibility service went away while a run was live.
         *
         * Not the step's fault and not his: nothing can be pressed or read without that service, so the step the run
         * was on times out and takes the blame for a service that was switched off. The run ends here instead, and
         * this is the name its record carries.
         */
        internal const val A11Y_GONE_LINE = "خدمة Accessibility اتقفلت — التشغيل وقف"

        /**
         * Said while the system holds the mirror paused.
         *
         * Not a failure and nothing to do: the pause lifts by itself and the frames come back with it. It is
         * said so a quiet screen has a name instead of looking like a capture that stopped working.
         */
        internal const val PAUSED_LINE = "الشاشة متوقفة مؤقتًا من النظام — بستنى ترجع"

        /** The same pause, past the cap: the run ends and the sentence says which wait ended it. */
        internal const val PAUSED_TOO_LONG_LINE = "الشاشة وقفت من النظام أكتر من دقيقة — وقفت التشغيل"

        /**
         * How long a system pause may last before the run is closed.
         *
         * A pause with no cap is a run that idles in nothing: the screen in always-on or locked all night,
         * the notification up, no guard able to fire and no line saying the time passed. A minute is long
         * enough for the share bar, a call and a screen waking up, and short enough that an abandoned run
         * ends with a sentence instead of hanging.
         */
        internal const val PAUSE_CAP_MS = 60_000L

        /**
         * Whether a system pause has gone on past the cap.
         *
         * Pure, so the one rule that closes an abandoned run is checked without a phone: the dead-man's
         * other check cannot answer it, because it returns false for every paused tick by design.
         */
        internal fun pauseExpired(paused: Boolean, pausedSinceAt: Long, now: Long, capMs: Long = PAUSE_CAP_MS): Boolean =
            paused && pausedSinceAt > 0L && now - pausedSinceAt >= capMs

        /**
         * Which of the two a projection stop is.
         *
         * The public callback carries no reason code, so the keyguard is the only honest witness: a stop that arrives
         * while the phone is locked is the lock ending the capture. Anything else - he stopped it, another app took
         * it, the status bar chip on Android 15 - is the projection being gone, and that one he has to act on.
         */
        internal fun projectionStopLine(
            keyguardLocked: Boolean,
            sdk: Int = Build.VERSION.SDK_INT
        ): String = when {
            // Not the lock: the projection was taken away, and that is his to act on whatever the version.
            !keyguardLocked -> PROJECTION_GONE_LINE
            // The lock, on a phone where the lock also ended the session. Said as the ending it is, with the one
            // thing he can do about it, instead of a pause that unlocking cannot undo.
            sdk >= 35 -> LOCK_ENDED_LINE
            // The lock on a phone where the session survived it: the run stopped, and that is all that happened.
            else -> LOCK_LINE
        }

        /**
         * Said on the page, once, when a frame cannot be written.
         *
         * A full disk is the one capture failure he can fix himself, so it says what to do instead of naming the
         * call that failed. The technical detail goes to the log beside it.
         */
        internal const val FRAME_SPACE_LINE = "المساحة قليلة — امسح صور من المعرض"

        /**
         * The line for a write that failed and is not the disk: a folder that would not be made, a write that threw.
         *
         * It used to be [FRAME_SPACE_LINE] for all three, so a transient error sent him to delete pictures that were
         * not the problem - and deleting them freed nothing that helped, because space was never the reason.
         */
        internal const val FRAME_WRITE_LINE = "مش قادر أكتب الصور — بجرّب تاني"

        /**
         * The line for a write that failed while a teach is recording.
         *
         * [FRAME_WRITE_LINE] is true for the run, because the latch reopens after thirty seconds - but the teach
         * never reaches those thirty seconds: the failure cancels it a line later, so «بجرّب تاني» was a promise
         * the teach could not keep, and five minutes of his work ended without him being told.
         */
        internal const val FRAME_TEACH_LINE = "التعليم وقف — مش قادر أكتب صوره"

        /**
         * True when a live run has gone [DEAD_MAN_SILENCE_MS] without a frame.
         *
         * The decision on its own, so it can be tested without a service, a projection or a phone:
         * nothing is judged when no run is live, and a capture that has not delivered its first
         * frame yet is judged from the moment the run went live ([liveSinceAt]) instead of never.
         * A run that went live a second ago is still starting; one that has been live and frameless
         * for longer than the window is the capture that opened and stayed silent, and it is the
         * one case no frame-based rule could ever reach.
         */
        internal fun framesAreStale(
            live: Boolean,
            lastFrameAt: Long,
            now: Long,
            silenceMs: Long = DEAD_MAN_SILENCE_MS,
            liveSinceAt: Long = 0L,
            paused: Boolean = false
        ): Boolean {
            if (!live) return false
            // A mirror the system holds paused delivers no frames at all, and it resumes by itself. Silence there
            // is the expected state, not a capture that died - judging it here ended a run five seconds into a
            // pause that was going to lift on its own, with «مفيش صور من 5 ثواني» as the reason.
            if (paused) return false
            // Whichever is later is the last moment the capture is known to have been alive: its last frame, or the
            // moment the run went live when it has never been handed one. Reading only the frame made a capture that
            // never delivers a frame - a projection that opened and stayed silent - a session "still starting" for
            // as long as the run lasted, which is the one hang this check exists to end.
            val aliveAt = maxOf(lastFrameAt, liveSinceAt)
            return aliveAt > 0L && now - aliveAt > silenceMs
        }

        /**
         * The newest lines of a log that has outgrown its cap, measured in UTF-8 bytes.
         *
         * The file used to be deleted whole the moment it passed the cap, which threw away the
         * lines written just before a crash - the only ones worth having. A line that would not fit
         * whole is dropped rather than cut, so the kept text always starts at a line boundary.
         */
        internal fun keptLogTail(text: String, capBytes: Int = LOG_TAIL_BYTES): String {
            if (text.toByteArray().size <= capBytes) return text
            var bytes = 0
            val kept = ArrayDeque<String>()
            for (line in text.split('\n').asReversed()) {
                val size = line.toByteArray().size + 1
                if (bytes + size > capBytes && kept.isNotEmpty()) break
                kept.addFirst(line)
                bytes += size
            }
            return kept.joinToString("\n")
        }

        /** Which event and step the profile flow is on, empty when no flow is running. */
        @Volatile var flowStatus: String = ""
        /** Set by the events list's run button; the flow starts on the next processed frame. */
        @Volatile private var autopilotEnabled = false
        @Volatile private var autopilotGeneration = 0

        @JvmStatic
        fun setAutopilot(on: Boolean) {
            autopilotEnabled = on
            if (on) TapGate.stopReason = ""
            if (on) autopilotGeneration++
        }

        @JvmStatic
        fun isAutopilotOn(): Boolean = autopilotEnabled

        const val ACTION_STOP = "com.fishbot.STOP"

        /** His hand on the screen, or a hardware stop: end the run now and do not resume. */
        fun abortFromUserTouch(reason: String) {
            val service = activeService
            if (service != null) {
                service.abortRun(reason)
            } else {
                TapGate.close(reason)
                autopilotEnabled = false
            }
        }

        /**
         * The service that presses for the app is gone.
         *
         * Every press and every read of the screen goes through FishAccessibilityService: without it a live run
         * presses nothing, the step it is on times out, and the record blames the step for a service that was
         * switched off. A live run ends here with the sentence that says what happened. A capture with no run is
         * left alone - he may switch the service back on and carry on without asking for the projection again.
         */
        @JvmStatic
        fun onAccessibilityLost() {
            val service = activeService
            // A teach can be live with no capture service behind it at all: the session that fell back
            // to no images records from the accessibility service's own screenshots, so nothing ever
            // started a capture and there is no activeService to ask. This function returned at this
            // line before the teach was ever looked at, and nothing else ends that session - its own
            // six-minute ceiling is checked in EventRecorder.onFrame, and the frames came from the
            // service that just died. So it sat saying «بيسجّل» with nothing recording, every later
            // teach was refused as ALREADY_RECORDING, and the automatic session could not start. No
            // projection is at stake here, because there is none: the teach goes, and a capture - if
            // one ever exists - is left alone.
            if (service == null) {
                if (AccessibilityLost.decideWithoutCapture(EventRecorder.active) ==
                    AccessibilityLost.Action.CANCEL_TEACH
                ) {
                    // The service is still the instance here - FishAccessibilityService.onDestroy
                    // calls this before it lets go of it - so the line has somewhere to go.
                    FishAccessibilityService.instance?.let {
                        SafetyLog.write(it, "accessibility: the service went away - the teach cannot record")
                    }
                    cancelTeach()
                }
                return
            }
            // What has to end is a decision of its own, in AccessibilityLost, so it can be tested
            // without a service: this function only does it.
            val action = AccessibilityLost.decide(
                captureRunning = running,
                teachLive = EventRecorder.active,
                runLive = service.flowRunner != null || service.modeRunner != null
            )
            if (action == AccessibilityLost.Action.NOTHING) return
            // A teach is a session too, and it loses its hands the same way: the taps it was waiting
            // for never arrive, so it sits there saying "recording" while nothing is recorded. It ends
            // here with its frames dropped, and the aim it was given goes with it - the row is not a
            // request in flight any more.
            if (action == AccessibilityLost.Action.CANCEL_TEACH ||
                action == AccessibilityLost.Action.CANCEL_TEACH_AND_END_RUN
            ) {
                service.log("accessibility: the service went away - the teach cannot record")
                cancelTeach()
            }
            // A teach with no run behind it keeps its capture: nothing was being pressed, and the
            // projection consent is not worth spending on a service he switched back on.
            if (action == AccessibilityLost.Action.CANCEL_TEACH) return
            service.log("accessibility: the service went away - the run cannot press")
            service.abortRun(A11Y_GONE_LINE)
        }

        /**
         * Drops a teach session: its frames, its aim and the status that says it is recording.
         *
         * One place, because a teach now ends here on two doors - the one with a capture behind it and
         * the one without - and two copies of a three-call teardown is how one of them ends up missing
         * a call.
         */
        private fun cancelTeach() {
            runCatching { EventRecorder.cancel() }
            runCatching { AutoRecord.cancelModeRecord() }
            runCatching { LiveStatus.onRecordingStopped() }
            // And the shade drops the teach's line with it. Without this the notification keeps «● بسجّل …» after
            // the session is over - the same staleness as before, only the other way round - because nothing else
            // posts until a run starts or the service ends. Forced: the throttle is for a run rewriting its line
            // per frame, and this is the last word on a session.
            runCatching { activeService?.postStatus(force = true) }
        }

        /**
         * A capture that was started only to teach an account ends with the teach.
         *
         * The identity teach starts a session for one press: he presses the account's name on the game's
         * screen, and the crop around that press is the whole product of it. Nothing ended that session
         * afterwards. The only door that closes a capture started for one job is the end of a mode run,
         * and this path makes no ModeRun request - the note at the arming site says so - so the
         * projection kept reading the screen, the bubble stayed over the game, the notification kept
         * saying «بيلتقط الشاشة», and the session's minutes kept counting, for a teach that was over on
         * one press.
         *
         * Only a session started for the teach is stopped. A capture he started himself is not touched,
         * and neither is one where the consent had already been answered by something else: that start
         * never set the flag.
         */
        @JvmStatic
        fun endIdentityTeach() {
            val service = activeService ?: return
            if (!service.forIdentity) return
            service.forIdentity = false
            service.log("identity teach ended — the capture it started ends with it")
            service.stopSelf()
        }

        @Volatile var running: Boolean = false

        /** Recording mode: while true every captured frame (once per second) is also saved to the gallery. */
        @Volatile var recording: Boolean = false

        /**
         * What is being recorded, for the bubble's panel to name.
         *
         * A recording is a teach, and a teach has a row: the name he typed or picked is known before the
         * first frame. The bubble sat outside the app saying «بيصور» and nothing else, so the one thing he
         * could not tell from it was which event he was recording. Empty when nothing is being taught, and
         * the panel says nothing rather than inventing a name.
         */
        @Volatile var recordingLabel: String = ""

        /**
         * True while capture is paused. The MediaProjection, the VirtualDisplay and the
         * ImageReader all stay alive, so resuming needs no consent dialog and no trip to the app.
         */
        @Volatile var paused: Boolean = false

        /** True while a projection is held: capture can be paused and resumed without the app. */
        @JvmStatic
        val isCapturing: Boolean get() = running

        /** True while capture is paused. */
        @JvmStatic
        val isPaused: Boolean get() = paused

        /**
         * The last fault of this session, as the page shows it.
         *
         * It used to be written and never read: three exits in the start chain wrote a sentence here
         * and stopped, and the screen said nothing at all - the silence he reads as «الزرار مش
         * بتشتغل». Every write now goes through [noteError], which puts the same sentence on the page
         * through LiveStatus, and a save that works takes it back.
         */
        @Volatile var lastError: String = ""

        /** Newest saved frame, so the app can confirm that saving actually works. */
        @Volatile var lastFrameName: String = ""

        /**
         * When a frame arrived at all, on the uptime clock, saved or not.
         *
         * It is the one fact about the capture that does not depend on the run's own loop: a
         * projection the system took back, a virtual display that stopped, an ImageReader that went
         * silent after a rotation and a capture thread that died all look exactly like a step that
         * never matched. So the run's readiness gate reads this, and the dead-man in [deadMan] is
         * what notices when it stops moving. It used to hold the time of the last *saved* frame,
         * which only moves while recording is on - a gate on it would have called a healthy capture
         * dead all through a run that records nothing.
         */
        @Volatile var lastFrameAt: Long = 0L

        /** Set by snapshot(): the next frame is written immediately, even while paused. */
        @Volatile private var snapshotRequest = false

        /** Application context, kept so pause/resume can write the session statistics. */
        @Volatile private var appContext: Context? = null

        /** How many frames recording mode has written since it was turned on. */
        @Volatile var savedFrames: Int = 0

        /**
         * Frames a second the app actually processed, and the mirror's callback rate beside it.
         *
         * They used to be one number, and it was the callback rate: the display feeds callbacks at its own rate
         * whether or not anything is processed, so the page said «30-60» for a bot running at three. The rate he
         * reads is now the one the bot works at; the callback rate is kept as [cbFps], where it proves the mirror
         * is alive without claiming the app can keep up with it.
         */
        @Volatile var fps: Double = 0.0
            private set
        @Volatile var cbFps: Double = 0.0
            private set
        @Volatile var savedFps: Double = 0.0
            private set
        private val captureTimes = ArrayDeque<Long>()
        private val saveTimes = ArrayDeque<Long>()
        @Volatile var frameSaveEveryMs: Long = 3000L
            private set

        /** How long the last recording save took. */
        @Volatile private var lastSaveCostMs = 0L

        /**
         * Pictures recording dropped because the phone was not keeping up.
         *
         * The other half of [savedFrames], and the number that explains the gap he circled: «838 لقطة» beside
         * «0 صور» is a session that processed frames and saved none, and this says how many it decided not to
         * save. It was counted at both skip sites and read nowhere, so the page could show what it kept and
         * never what it dropped. Public because the status line reads it, beside the saved count.
         */
        @Volatile var skippedSaves: Long = 0L
            private set
        @Volatile private var activeService: CaptureService? = null

        /**
         * Whether a runner is alive on the live session - the one fact [pause] refuses on.
         *
         * Public because the bubble's panel draws its pause row from it. The panel's own rule is that the
         * control which does not apply is not drawn, and it drew «إيقاف مؤقت» through every run while the
         * press answered «فيه رن شغال — اقفله الأول» about a row that could not work. One reader, so the row
         * and the refusal cannot disagree about whether a run is live.
         */
        @JvmStatic
        val runLive: Boolean
            get() = activeService?.let { it.flowRunner != null || it.modeRunner != null } == true

        /** Counts one ImageReader delivery: the mirror is alive. Never the app's frame rate. */
        @JvmStatic
        fun recordCaptureCallback(now: Long = SystemClock.elapsedRealtime()) {
            // The rate comes from the property noteCallback just wrote, not from callbackRate(now): the
            // function takes the meter's lock and trims the window again to produce the same number, and
            // this runs sixty times a second on the thread that feeds the bot its frames.
            FrameMeter.noteCallback(now)
            cbFps = FrameMeter.callbackRate
        }

        /** Counts one frame that reached the runner: this is the rate the app works at. */
        @JvmStatic
        fun recordProcessedFrame(now: Long = SystemClock.elapsedRealtime()) {
            FrameMeter.noteProcessed(now)
            fps = FrameMeter.processedRate
        }

        /** Processed frames a second, in the rolling one-second window. */
        @JvmStatic
        fun measuredCaptureRate(now: Long = SystemClock.elapsedRealtime()): Double {
            fps = FrameMeter.processedRate(now)
            return fps
        }

        /**
         * How far behind the phone has to be, and how often it is asked.
         *
         * The callback rate is what the mirror delivers; the processed rate is what the app keeps up with. When the
         * first is more than this multiple of the second, the app is dropping frames - the ring is two frames and the
         * read takes the latest, so what it does process is old, the age gate refuses the press, and the run ends
         * with SLOW_DEVICE two minutes in. A heuristic gate, not a claim about his phone: named so it can be changed
         * without hunting.
         */
        @JvmStatic
        val BEHIND_RATIO = 1.5

        /** How often the two rates are compared. */
        const val BEHIND_CHECK_MS = 5_000L

        /**
         * How many clear checks in a row it takes to let saving back in.
         *
         * One is not enough: the reading that clears is taken on a window of frames that wrote nothing, so
         * it is the cheapest window the session will ever produce, and a phone sitting on the line clears it
         * on a good moment and fails it on the next. Three checks is fifteen seconds of evidence before the
         * line on the page goes out - and the line blinking is its own defect, separate from the pictures.
         */
        const val BEHIND_CLEAR_CHECKS = 3

        /** True while the app is dropping frames: pictures stop being saved, the run keeps going. */
        @Volatile private var behind = false
        private var lastBehindCheckAt = 0L
        /** Clear checks in a row since the last one that read behind, capped at [BEHIND_CLEAR_CHECKS]. */
        private var clearChecks = 0

        /**
         * Compares the two rates, and says so once when the app falls behind.
         *
         * Called from the frame path with the clock it already uses. Nothing is saved while this is true - saving is
         * the only work that can be dropped without the bot stopping doing its job - and the run keeps going.
         *
         * [now] is a duration against the last check, so it must be the monotonic clock
         * (SystemClock.elapsedRealtime), never the wall clock: a clock correction made the interval negative or
         * enormous and froze the answer at whatever it was, which is a phone told it was behind for ten minutes
         * after it had caught up, or one that never heard it at all.
         */
        @JvmStatic
        fun noteRates(
            now: Long,
            processedFps: Double,
            askedFps: Double,
            /**
             * The recent frame costs, oldest first.
             *
             * A parameter, not a global read inside the decision: the rule was decided on one frame's
             * cost, which is why a single expensive frame - a save, a decode - closed the save path for
             * five seconds on a phone that was fine, and why nothing could be tested without a service.
             */
            costs: List<Long>,
            /**
             * What the last save this session wrote cost, or 0 if none has.
             *
             * Read only while the app is behind - see [behindOnCost] - because that is the one state in which
             * the window holds frames that wrote nothing.
             */
            saveCostMs: Long = 0L,
            onBehind: (Boolean) -> Unit
        ) {
            if (now - lastBehindCheckAt < BEHIND_CHECK_MS) return
            lastBehindCheckAt = now
            // The app against its own budget, and nothing else. The mirror's callback rate is not the
            // question: the app throttles its own work - five frames a second in a run, one idle - while
            // the screen delivers thirty to sixty, so a callback rate compared against that budget read
            // as «behind» on every check from the fifth second of every session, and no picture was
            // saved for the whole run while the phone was told it could not keep up. That is the card
            // that said «0 صور» beside «838 لقطة». What is asked is whether the app is processing what
            // it asked itself for: under two thirds of it is behind.
            //
            // Neither a rate is the question, in the end. A rate says how many frames arrived, not
            // whether the app could afford the one it took: a still screen - a dialog, a loading screen,
            // a result - holds one frame and reads 1.0 a second, so comparing it with the budget latched
            // «behind» on a phone that was fine and stopped saving for five seconds. And one frame's own
            // cost is not the question either: one expensive frame - a save, a decode, a collection - read
            // as a phone that could not keep up while the same phone read fine on the next frame. The
            // window is what is asked: most of the last few frames over one and a half of the budget.
            // [behindOnCost] is that rule, pure, and it refuses to answer on fewer than three samples.
            //
            // [processedFps] stays in the signature for the page and for the next reader who wants the
            // rate; nothing here decides on it.
            //
            // And the answer has a memory, because the question is about a frame that saves: while it is
            // behind, every frame in the window wrote nothing, so [saveCostMs] is added back to each sample
            // and the comparison is against the frame saving would produce. One clear reading still does not
            // open the save path - [BEHIND_CLEAR_CHECKS] clear readings in a row do.
            val falling = behindOnCost(costs, askedFps, BEHIND_RATIO, if (behind) saveCostMs else 0L)
            clearChecks = if (falling) 0 else minOf(clearChecks + 1, BEHIND_CLEAR_CHECKS)
            val next = falling || (behind && clearChecks < BEHIND_CLEAR_CHECKS)
            if (next == behind) return
            behind = next
            if (!next) clearChecks = 0
            onBehind(next)
        }

        /**
         * Forgets the last session's verdict.
         *
         * The three fields outlive the session, and [FrameMeter.reset] runs at both ends of one - so a
         * session that ended while behind handed the next one its judgement: saving stopped before any
         * frame of the new session was measured, and the page carried «الموبايل مش لاحق» from a
         * measurement it never took.
         */
        @JvmStatic
        fun resetBehind() {
            behind = false
            lastBehindCheckAt = 0L
            clearChecks = 0
        }

        /** Whether the app is behind: the save path reads this and skips. */
        @JvmStatic
        fun isBehind(): Boolean = behind

        /** ImageReader callbacks a second, in the rolling one-second window. */
        @JvmStatic
        fun measuredCallbackRate(now: Long = SystemClock.elapsedRealtime()): Double {
            cbFps = FrameMeter.callbackRate(now)
            return cbFps
        }

        /** Rolling measured rate of successful saved frames; goes to zero after five quiet seconds. */
        @JvmStatic
        fun measuredSaveRate(now: Long = SystemClock.elapsedRealtime()): Double = synchronized(saveTimes) {
            while (saveTimes.isNotEmpty() && now - saveTimes.peekFirst() > 5000L) saveTimes.removeFirst()
            savedFps = if (saveTimes.size >= 2) {
                val span = (saveTimes.peekLast() - saveTimes.peekFirst()).coerceAtLeast(1L)
                (saveTimes.size - 1) * 1000.0 / span
            } else 0.0
            savedFps
        }

        private fun recordSavedFrame(now: Long) {
            synchronized(saveTimes) {
                saveTimes.addLast(now)
                while (saveTimes.isNotEmpty() && now - saveTimes.peekFirst() > 5000L) saveTimes.removeFirst()
                savedFps = if (saveTimes.size >= 2) {
                    val span = (saveTimes.peekLast() - saveTimes.peekFirst()).coerceAtLeast(1L)
                    (saveTimes.size - 1) * 1000.0 / span
                } else 0.0
            }
        }

        /** Store the selected interval and apply it to an active service immediately. */
        @JvmStatic
        fun setImageSaveInterval(context: Context, intervalMs: Long): Boolean {
            if (!BotConfigLoader.setImageSaveInterval(context, intervalMs)) return false
            frameSaveEveryMs = intervalMs
            activeService?.let { service ->
                service.config = service.config.copy(frameSaveEveryMs = intervalMs)
                service.lastRecordSave = 0L
            }
            return true
        }
        /** Synchronizes a migrated default with an already-running capture service. */
        @JvmStatic
        fun applySaveIntervalFromConfig(context: Context) {
            val interval = BotConfigLoader.load(context).frameSaveEveryMs
                .takeIf { it in setOf(500L, 1000L, 2000L, 3000L, 5000L) } ?: 3000L
            frameSaveEveryMs = interval
            activeService?.let { service ->
                service.config = service.config.copy(frameSaveEveryMs = interval)
                service.lastRecordSave = 0L
            }
        }

        @Volatile var frameWidth: Int = 0
        @Volatile var frameHeight: Int = 0
        @Volatile var costMs: Long = 0L

        /**
         * The recording switch as he left it.
         *
         * It was memory only, cleared when the service stopped, so every launch started with it off and
         * the only way on was the button - and nothing said so. A run with it off counted frames and
         * saved none, which is the «٨٣٨ لقطة / ٠ صور» card. His rule for every switch is that it stays
         * where he put it, so the value is written beside a chosen marker: commit, not apply, because
         * the state that decides whether frames reach the disk is worth the write. A device that has
         * never stored one starts off, which is the safe direction for disk.
         */
        private const val RECORD_PREFS = "capture_record"
        private const val KEY_RECORD_ON = "record_on"
        private const val KEY_RECORD_CHOSEN = "record_chosen"

        private fun recordPrefs(context: Context) =
            context.getSharedPreferences(RECORD_PREFS, Context.MODE_PRIVATE)

        /** True when he has set this switch himself; a device that has not starts off. */
        fun recordingChosen(context: Context): Boolean =
            recordPrefs(context).getBoolean(KEY_RECORD_CHOSEN, false)

        /**
         * Whether the switch is off because he turned it off, rather than because nobody has touched it.
         *
         * The card has to tell those two apart - "off because nobody asked" and "off because he said so"
         * are different facts, and the app already says so for a mode's play switch. The function above
         * answers it from the store, and nothing read it: the card said «الصور مش بتتسجل» either way, so
         * on a phone that had never chosen it read as though he had turned recording off.
         */
        @Volatile var recordingChosenByUser: Boolean = false

        /** The stored switch, for the start that has no memory of the last one. */
        fun storedRecording(context: Context): Boolean =
            recordPrefs(context).getBoolean(KEY_RECORD_ON, false)

        /** Turns recording mode on and resets the saved-frame counter. */
        @JvmStatic
        fun startRecording(context: Context) {
            savedFrames = 0
            skippedSaves = 0L
            synchronized(saveTimes) { saveTimes.clear(); savedFps = 0.0 }
            recording = true
            recordingChosenByUser = true
            recordPrefs(context).edit()
                .putBoolean(KEY_RECORD_ON, true)
                .putBoolean(KEY_RECORD_CHOSEN, true)
                .commit()
        }

        /** Turns recording mode off. Frames already saved stay in the gallery. */
        @JvmStatic
        fun stopRecording(context: Context) {
            recording = false
            recordingChosenByUser = true
            recordPrefs(context).edit()
                .putBoolean(KEY_RECORD_ON, false)
                .putBoolean(KEY_RECORD_CHOSEN, true)
                .commit()
        }

        /** Flips recording mode and returns the new state. */
        @JvmStatic
        fun toggleRecording(context: Context): Boolean {
            if (recording) stopRecording(context) else startRecording(context)
            return recording
        }

        /**
         * Pauses capture: frames stop being processed, the projection stays alive.
         *
         * Refused while a run is live. A pause stops the frames the run is reading while the run
         * keeps its own clock, so resume handed the runner a step that had been "waiting" for the
         * whole call: the next frame timed that step out, spent its retries, and a working event was
         * marked محل نظر and eventually benched. Suspending a run properly is a phase the runner
         * owns; until it is there, the pause says no and says why, which costs him a press instead
         * of costing him an event.
         */
        @JvmStatic
        fun pause(): Boolean {
            if (!running) return false
            val service = activeService
            // The same reader the bubble's panel draws its row from: a row that is not drawn cannot be
            // pressed, and this is the answer the two of them share.
            if (runLive && service != null) {
                service.log("pause refused: a run is live")
                com.fishbot.ui.Say.show(service, "فيه رن شغال — اقفله الأول وبعدين أوقف الالتقاط")
                return false
            }
            paused = true
            fps = 0.0
            // Said in the shade, and at once. The notification is the only surface he has while the
            // game is in front and the bubble is off, and nothing posted on a pause: it went on saying
            // «بيلتقط الشاشة» or the last run's line for as long as the pause lasted, so the app's own
            // control said it was capturing while it processed no frame at all. Forced, because the
            // text throttle would drop a pause pressed within a second of a run's own line.
            service?.postStatus(force = true)
            return true
        }

        /** Resumes a paused capture without asking the system for a new projection. */
        @JvmStatic
        fun resume(): Boolean {
            if (!running) return false
            paused = false
            // The same line, back to what it was: the run's own sentence, or «بيلتقط الشاشة».
            activeService?.postStatus(force = true)
            return true
        }

        /** Pauses a running capture, or resumes a paused one; returns true when paused after the call. */
        @JvmStatic
        fun togglePause(): Boolean {
            if (!running) return false
            if (paused) resume() else pause()
            return paused
        }

        /** Asks for one frame to be written to the gallery right away, paused or not. */
        @JvmStatic
        fun snapshot(): Boolean {
            if (!running) return false
            snapshotRequest = true
            return true
        }
    }

    /** The one thing that decides whether a frame is still worth writing, for this session. */
    private val frameWrites = FrameWriteLatch()

    /**
     * Which part of the frame is being worked on, for the one catch that covers all of it.
     *
     * The catch used to report every Throwable as «حفظ الفريم فشل», so a bug in the matcher, the runner
     * or a step file reached him as a disk problem and he went looking at his storage instead of the row.
     */
    private var framePhase = ""

    /** Frames in a row that threw. A run whose every frame throws is a bug, not a slow phone. */
    private var frameFailures = 0

    /**
     * How many frames in a row may throw before the run is stopped as a bug in the app.
     *
     * Five: one throw can be a frame that arrived while something was being rebuilt, and a run whose every
     * frame throws cannot make progress at all. Nothing is benched for it - the row did nothing wrong.
     */
    private val FRAME_FAILURES_TO_STOP = 5

    private var projection: MediaProjection? = null

    /**
     * The projection's own callback, kept in a field so teardown can drop it before it stops the projection.
     *
     * The callback is the only thing that can tell him the system took the permission back, and it is also the
     * thing that fires when this service stops the projection itself. Without the handle there is no way to
     * take it off before our own stop, and our own stop was being read as a refusal.
     */
    private var projectionCallback: MediaProjection.Callback? = null

    /**
     * True from the first line of [onDestroy] until the process ends: the projection is being stopped by us.
     *
     * [projectionCallback]'s `onStop` cannot tell the two apart, so this is the one fact that separates the
     * teardown he asked for from the system taking the capture away.
     */
    @Volatile
    private var tearingDown = false

    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var scratchFull: Bitmap? = null
    private var scratchCropped: Bitmap? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var displayManager: DisplayManager? = null
    private var displayListener: DisplayManager.DisplayListener? = null

    private var captureWidth = 0
    private var captureHeight = 0
    private var densityDpi = 160

    private var lastSave = 0L
    private var lastRecordSave = 0L

    private var config: BotConfig = BotConfig()
    private var flowRunner: FlowRunner? = null
    private var flowTried = false
    private var modeRunner: FlowRunner? = null

    /** The id of the run being recorded, or "" when no run has started since the last one ended. */
    private var runRecordId: String = ""
    private var modeId: String? = null

    /**
     * The repeat loop, when the mode he started has a runs rule. Null for a single pass.
     *
     * A mode run was one pass: enter, play, stop. The game gives a fixed number of entries a day, so
     * a farm is the same taught sequence played again and again until the game stops offering it - and
     * the only honest way to know that is to ask the screen between runs, never to count. Nothing in
     * here reads a number off the game.
     */
    private var farm: Farm? = null

    /**
     * True from the moment the caches are let go until a frame gets through again.
     *
     * The state, not a clock: what says "there is nothing left to free" is that the pictures are still
     * released, not that the last release was recent.
     */
    @Volatile
    private var cachesReleased = false

    /**
     * One mode being farmed: what to replay, the rule that bounds it, and where the settle is.
     *
     * [entryPicture] is the picture of the control the run starts on, which is what "the game is
     * offering this again" looks like; [usedUpPicture] is the state he confirmed as «خلصت», and is
     * null until he confirms one. Both are loaded once, when the loop starts, and recycled with it.
     */
    private class Farm(
        val title: String,
        val play: FlowEvent,
        val rule: RunsRule,
        val entryPicture: Bitmap?,
        val usedUpPicture: Bitmap?,
        /**
         * The walk from the home screen to this mode, when the mode has one: the way back when the game
         * ends a run somewhere else. Null for a row he picked by hand, which has no path of its own.
         */
        val path: FlowEvent?,
        /** The book this farm's own count is kept under: the mode's farm slot, or the play event for a plain farm. */
        val bookSlot: String = play.id,
        /** The farms of the mode this one belongs to, in his order. Empty for a row he picked by hand. */
        val farms: List<ModeFarm> = emptyList(),
        val modeId: String = "",
        /** The mode's ceiling across all its farms, and where this one sits in it. */
        val modeCeiling: Int = 0,
        val farmIndex: Int = 0,
        val farmCount: Int = 0,
        /** The row this farm plays, when it is one of a mode's farms. */
        val farmRowId: String = ""
    ) {
        var runsDone = 0
        var startedAt = 0L
        /** Between a run and the next one: the game has to come back to its entry screen first. */
        var settling = false
        var settleUntil = 0L
        /**
         * Frames looked at since this settle began, so the size ladder is not run on all of them.
         *
         * The settle check is a yes/no question about a picture taught on this phone, and the ladder
         * under it is a guess for another phone's capture: six more full walks of the frame, per
         * picture, per frame. See [runFarm].
         */
        var settleFrames = 0
        /**
         * Whether the one walk back has been spent. The first "not back at the mode's screen" walks the
         * path again; the second ends the farm, so a game that keeps landing somewhere unreadable costs
         * one extra walk and not an endless one.
         */
        var reentered = false
    }
    /** True when this capture was started only to take him into a mode, so it ends with the run. */
    private var forMode = false

    /**
     * True when this capture was started only to teach one account from the screen.
     *
     * A second flag and not a reuse of [forMode]: that one is spent at the end of a mode run, and the
     * identity teach makes no ModeRun request at all - so a session marked only with it is a session
     * nothing ever ends. See [endIdentityTeach].
     */
    private var forIdentity = false
    private var flowTapRefused = false
    private var flowScreenWidth = 0
    private var flowScreenHeight = 0
    private var autopilotSeenGeneration = -1

    /**
     * Starts the play clock, once per run.
     *
     * Called where a run actually begins - the two places a runner is built - and never on the frames
     * that keep it going: the tap gate flag these sit beside is set on every frame, and a stamp reset
     * every frame would count no minutes at all. PlayBudget owns the stamp and zeroes it on the count,
     * which is what stops a session that ends through two doors counting twice.
     */
    private fun armRunClock() {
        PlayBudget.armRun(SystemClock.elapsedRealtime())
        // The floor is what "nothing happened" looks like on the screen the tap is judged on, and it
        // only ever raises the threshold - so a floor measured on another screen, or on the menu he
        // was in before the game, carries into this run and can make a real tap read as a dead one.
        // Every run measures its own screen: it starts from the fixed value and fills in a second.
        NoiseFloor.reset()
        markRunBegin()
    }

    /**
     * Whether a run has written its first line and not its last.
     *
     * The ledger's run markers answer one question the attempt lines cannot: a begin with no end after it is a run
     * that was cut off - a low-memory kill, an OEM cleaner, a force-stop, a reboot, accessibility taken away - none
     * of which throw anything, so without these the page shows the last run's «تمام» for a run that died at step 2.
     * One flag guards every door: the first end wins, and a second one writes nothing.
     */
    @Volatile
    private var runMarked = false

    /** The first line of a run. Called from the one place a run's clock is armed. */
    private fun markRunBegin() {
        if (runMarked) return
        runMarked = true
        // The press count starts with the run, not with the process: the ledger writes it on the run's
        // end line, and a number that carries every run since the app started answers nothing about
        // this one.
        TapGate.resetDispatched()
        // The guard's count starts with the run too, for the same reason and from the same place: its
        // reset existed and was called from nowhere, so the number on the seam would have been every
        // refusal since the app started rather than this run's.
        TapGate.resetTicketCount()
        // One run, one account. The end line is written at a door the resolver may have switched the
        // active account before, and it asked the active one again - so a run that crossed a switch had
        // a begin naming the account that played and an end naming the one that did not, and the report
        // groups by acct=. Taken once here, and both lines name it.
        runAccountId = AccountStore.active(this)
        // What the disk had when the run started, so the first report he sends answers whether the
        // free-space check ever matters on his phone. Its own line rather than a field on the begin
        // line: the begin line's shape is read by the report's pairing, and this is a number about the
        // phone, not about the run.
        runCatching {
            val freeMb = filesDir.usableSpace / (1024L * 1024L)
            log("disk: مساحة حرة ${freeMb}MB وقت بداية التشغيل")
        }
        RunLedger.begin(
            this,
            System.currentTimeMillis(),
            // The event is not known yet: a flow discovers it and a mode walks its path to it. The account is, and
            // it is what the report groups by.
            "",
            0,
            AccountStore.activeLabel(this)
        )
    }

    /**
     * The last line of a run, from whichever door ended it. The first one wins.
     *
     * No verdict is written on the line. RunLedger.end can carry one, but none of these three doors can say which
     * it is: the flow-end door is the queue running out and the run stopping itself, both, and a stop is not a
     * finish. A field that is filled with the plausible answer is worse than a field that is not there.
     */
    private fun markRunEnd(why: String) {
        if (!runMarked) return
        runMarked = false
        RunLedger.end(
            this, System.currentTimeMillis(), why,
            // The account this run began on, not the one active at the door that ended it.
            if (runAccountId.isBlank()) AccountStore.activeLabel(this)
            else AccountStore.label(this, runAccountId)
        )
    }

    /**
     * The account this session is playing for, held from its start.
     *
     * The day's counters are keyed by account, and the resolver can switch the active one mid-run, so the
     * doors that close a session must name the account the session began on rather than asking again.
     */
    private var runAccountId: String = ""

    /** Adds this run's time to today. Safe to call from every door a session can end through. */
    private fun countRunMinutes() {
        // Played time, not wall time: the same subtraction the run's card and both budget checks make.
        // The away time is read here, before the door that ends the run lets the runner go, so the
        // report adds the minutes the card showed instead of the clock's.
        // Both pauses, each by its own name: the teach is subtracted from play exactly as the world
        // going away is, and neither is charged to the run.
        // The runner that is driving the frame, which is the mode's when both are alive: a mode request
        // takes the frame path ahead of the flow, so a mode picked while a flow run was live leaves the
        // flow runner alive and frozen behind it - and reading the flow's pauses here charged the mode's
        // minutes with another run's time.
        val runner = modeRunner ?: flowRunner
        val away = (runner?.awaySoFar() ?: 0L) + (runner?.teachSoFar() ?: 0L)
        // The run's own account, kept from the moment the session started: the active one can have been
        // switched by the resolver while this run played.
        PlayBudget.countRun(this, SystemClock.elapsedRealtime(), away, runAccountId)
    }

    private val stamp = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val timeFormat = SimpleDateFormat("HH-mm-ss-SSS", Locale.US)

    override fun onBind(intent: Intent?): IBinder? = null

    /** Appends one timestamped line to filesDir/log.txt. Never throws. */
    @Synchronized
    /**
     * The system saying memory is getting tight.
     *
     * A run is the thing allocating here - a full-size frame, a diff sample, a decode per step - so this
     * is where the caches that belong to it are let go. Both levels that mean "this process is the one
     * under pressure" are taken; the lower background levels are about other apps and this service is not
     * running a capture in them.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (trimMeansPressure(level)) {
            releaseCaches("الذاكرة تحت ضغط ($level) — سيبت الكاشات")
        }
    }

    /**
     * Lets go of everything a run keeps that can be built again.
     *
     * The step pictures and the four slot pictures are the big ones - decoded bitmaps that live for the
     * whole run - and the drawn surfaces behind them are cheap to rebuild. Nothing here is recycled on a
     * cache another thread may be reading; see the notes on each release.
     */
    private fun releaseCaches(line: String) {
        cachesReleased = true
        flowRunner?.releaseTemplates()
        modeRunner?.releaseTemplates()
        SoftGlass.releaseNoiseTile()
        DrawCost.clear()
        log(line)
    }

    /**
     * One frame is lost to a shortage of memory: let the caches go, say so, and take the next frame.
     *
     * It used to be `System.gc()` and `stopSelf()`, so the first hiccup ended a run that was otherwise
     * fine - and a run that ends for memory looks, in the record, exactly like a run that was stopped by
     * something else. The frame is skipped instead, the reason is written where a later failure will be
     * read against it, and only a second shortage right after the caches were let go stops the service,
     * because then there is nothing left to free and the phone cannot hold the capture at all.
     *
     * @return true when the service should stop rather than take the next frame
     */
    private fun frameLostToMemory(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val justReleased = nothingLeftToFree(cachesReleased)
        if (justReleased) {
            log("الذاكرة لسه ضايقة بعد ما سيبت الكاشات — بوقف")
            return true
        }
        releaseCaches("الذاكرة ضاقت — سبت الفريم وسيبت الكاشات")
        // The line is stamped with the wall clock, not with `now`: `now` is the monotonic reading the
        // bookkeeping above needs, and written as the line's time it read as a moment in 1970 - the one
        // line that explains a run that lost frames landed in the report's "before today" block and
        // dragged that block's whole date range back with it.
        RunLedger.memoryShort(this, System.currentTimeMillis(), "frame")
        return false
    }

    private fun log(msg: String) {
        try {
            val f = File(filesDir, "log.txt")
            if (f.length() > MAX_LOG_BYTES) {
                // The newest lines are the ones written just before a crash, and they used to be
                // exactly what the file was deleted for. Keep the tail instead, so a crash still has
                // its own lines around it.
                val kept = runCatching { keptLogTail(f.readText()) }.getOrNull()
                if (kept != null) f.writeText(kept) else f.delete()
            }
            val line = "${stamp.format(Date())} $msg\n"
            FileOutputStream(f, true).use { it.write(line.toByteArray()) }
            // The same line in the one file he can open and send: the mechanism lens.
            com.fishbot.record.AppLog.write(this, com.fishbot.record.AppLog.Lens.MECHANISM, msg)
        } catch (e: Throwable) {
            // logging must never break the service
        }
    }

    /** Whether the ledger has already been asked whether the last run was cut off. Once per service. */
    @Volatile
    private var cutRunChecked = false

    /** The run [noteACutRun] found open in the ledger, for the one line that closes it. */
    private var cutRun: RunLedger.RunStart? = null

    /**
     * Says that the last run never ended, once, at the first start after it.
     *
     * A begin with no end is a process the system killed: a low-memory kill, an OEM cleaner, a force-stop, a
     * reboot, accessibility taken away. Nothing throws in any of those, so without this the last thing the record
     * says about that run is that it began - and the page reads the run before it as the last one.
     */
    /**
     * The run the last process did not outlive, found before anything else runs - and not written yet.
     *
     * It used to write the marker here, and the boundary 34 lines below wrote a second one for the
     * same run: the report counted a single kill as two, and `unaccounted` could go negative. The
     * line is written once, after the record is reconciled, where both halves of it are in hand.
     */
    private fun noteACutRun() {
        if (cutRunChecked) return
        cutRunChecked = true
        val cut = try {
            RunLedger.closeCutRun(this, System.currentTimeMillis(), write = false)
        } catch (e: Throwable) {
            null
        } ?: return
        cutRun = cut
        log("التشغيل اللي قبله اتقطع من غير سطر نهاية (${cut.event})")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        noteACutRun()
        // The stop action is answered before anything else, and it is answered unconditionally.
        // It used to sit below the safety check and below SafetyGuard.onServiceStart, so a stop
        // arriving on a service that was already running counted as an abnormal restart and could
        // push the app into safe mode instead of stopping it - the button made things worse.
        if (intent?.action == ACTION_STOP) {
            log("stop from notification")
            // This action is the teach's stop control too: with the bubble switched off - the ordinary state,
            // and the one the app's own sentence is written for - the words he reads are ««إيقاف التشغيل» من
            // إشعار 303». It ended the capture and left the teach recording: the taps kept arriving with no
            // frame to make a picture from, so every step written after it was a step that could never match,
            // and the accessibility tap capture stayed on with nothing on screen saying a teach was live.
            // The teach is saved first, through the same door its own stop uses, and the session ends after it.
            if (com.fishbot.record.EventRecorder.active && com.fishbot.record.AutoRecord.hasTarget()) {
                runCatching { com.fishbot.record.AutoRecord.stopAndSave(this) }
            }
            abortRun("إيقاف من الإشعار")
            return START_NOT_STICKY
        }
        // The recording switch as he left it. It was memory only and cleared on stop, so every session
        // began with it off, the only way on was the button, and a run that counted frames and saved
        // none looked like a run that saved none by accident.
        recording = storedRecording(this)
        recordingChosenByUser = recordingChosen(this)
        // Nothing runs until the safety check passes for this build, and a service that keeps
        // coming back after an abnormal stop is not allowed to come back at all.
        val check = SafetyCheck.ensure(this)
        if (!check.passed) {
            log("safety check failed: ${check.failures.joinToString("; ")}")
            // The starts that come straight here never ask the page's gates - a row or a mode started from the
            // events page, and a service the system restarted - so this refusal has to leave its sentence where
            // the page reads it, exactly as the notification gate below does with its own. Without it a failing
            // check is a row that never starts with the reason in a file he has no prompt to open.
            val why = SafetyCheck.refusalLine("", check.failures, SafetyCheck.buildTag(this))
            LiveStatus.onRefusal(why)
            TapGate.close(why)
            stopSelf()
            return START_NOT_STICKY
        }
        // Read once here, not per frame: the game does not change while a session runs, and the frame path
        // asks this question several times a second.
        gamePackage = runCatching { AutoRecord.gamePackage(this) }.getOrDefault("")
        val abnormal = SafetyGuard.onServiceStart(this)
        // A record that is still open here is a run the process did not outlive: nothing else could have
        // closed it. It is closed first, before anything else runs, so a second kill cannot lose it - and
        // it is written into the ledger and into the safe-mode sentence, so what he reads names the run
        // rather than the service.
        val killed = LastRun.reconcile(this, System.currentTimeMillis())
        if (killed != null) {
            // The minutes of a run the process did not outlive, added first, before anything else runs:
            // the stamp countRun reads lives in memory and died with the process, so a run force-stopped
            // at 23:40 and relaunched at 09:12 counted zero - and the runs it dropped are the long ones,
            // so a day with three killed runs read as a quiet day in the file he sends. The record holds
            // both ends. `endedAt == detectedAt` is the case where reconcile found no ledger line to
            // name the last activity and fell back to this launch, so there is no span to count and the
            // fallback must not invent one.
            if (killed.endedAt > killed.startedAt && killed.endedAt < killed.detectedAt) {
                runCatching {
                    PlayBudget.addKilledRun(
                        this, killed.startedAt, killed.endedAt, killed.away, killed.teach,
                        // The account that played, not the one active at this launch: the record has
                        // carried its id since this patch, and an older record answers empty.
                        account = killed.accountId
                    )
                }
            }
            // Two moments, and the line carries both now. `at=` is this launch - the death was
            // noticed here - and `last=` is the newest thing the run wrote before it died. Both used
            // to be killed.endedAt, so the line named the last activity twice and the launch was not
            // in it at all. `began=` is there for the same reason: how long a cut-off run lasted is
            // the one thing the ledger could not say about it, and the report now reads it.
            RunLedger.boundary(
                this, killed.detectedAt, killed.id, RunLedger.BOUNDARY_KILLED,
                killed.eventName, killed.stepId, killed.where(),
                began = killed.startedAt, last = killed.endedAt,
                // The build the run was played on, from the record: this seam is written at the next
                // launch, and the build in hand is whatever was installed since. Empty on a record
                // written before the field existed, and then the seam names no build at all - the run's
                // begin seam does, and the report keeps a seam with no build with the run it closes.
                // Filling it with the build in hand would file the death under the build installed
                // since, and the run killed by the install itself is the first one after every update.
                build = killed.build,
                // The account the record carried, the same expression markRunEnd uses: a begin, an end
                // and a killed seam of one run all name one account.
                acct = if (killed.accountId.isBlank()) "" else AccountStore.label(this, killed.accountId)
            )
            // On the event's own slot, and not as a failure: a run the process did not outlive is not the
            // event failing, and counting it would put a good row under review after three phone calls.
            runCatching {
                // + 1, because the record's step is an index and this field is read as a step number:
                // RowVerdict's card and the report both print it, and both guard on > 0 - so a run cut
                // off while waiting for the first step stored 0 and said nothing at all, which is the
                // one case the record exists for.
                EventStore.noteInterrupted(
                    this, killed.eventId, killed.stepId, killed.step + 1, killed.endedAt, LastRun.KILLED
                )
            }
            LiveStatus.onLastRun(LastRun.line(killed))
            log("تشغيل سابق مات: ${LastRun.line(killed)}")
        } else {
            // No record to reconcile, but the ledger still held a begin: this is the only line that
            // will ever say the run was cut, so it is written here, once.
            cutRun?.let { cut ->
                // With the account its begin line named: the begin is under that account, and a seam
                // without one lands in the unnamed block, where the run reads as a begin with nothing
                // after it.
                RunLedger.killed(this, System.currentTimeMillis(), cut.at, cut.event, cut.acct)
            }
        }
        if (SafetyGuard.safeMode(this) || abnormal >= 2) {
            val why = if (abnormal >= 2) {
                // The app's one counting rule, not a hand-built plural: Counts owns it for every noun
                // the app counts, and a second copy is the state a copy is in right before it drifts.
                "الخدمة رجعت لوحدها " + com.fishbot.ui.Counts.times(abnormal) +
                    (killed?.let { " — " + LastRun.line(it) } ?: "")
            } else {
                SafetyGuard.safeReason(this)
            }
            // The switch is his. The app arms it alone once; after that a switch he closed stays
            // closed, and the start goes on - the alternative was turning the bot off again over
            // crashes he had already answered by hand, and telling him the reason was the crashes.
            if (SafetyGuard.armOnItsOwn(this, why)) {
                // And the same sentence for this refusal, which is the other one the app makes with no page
                // behind it: the start it closes was a restart it caused, so nothing on the page was ever
                // asked, and safe mode alone on a row he pressed reads as a button that does nothing.
                val line = SafetyCheck.safeModeRefusalLine(
                    SafetyGuard.safeSentence(this), why, SafetyCheck.buildTag(this)
                )
                LiveStatus.onRefusal(line)
                TapGate.close(line)
                autopilotEnabled = false
                runCatching { stopService(Intent(this, BubbleService::class.java)) }
                log("safe mode: refusing to start ($line)")
                stopSelf()
                return START_NOT_STICKY
            }
            log("safe mode: شغّلت بعد فحص عدّى — مش هقفلها عنه ($why)")
        }
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        // The channel is created before the gate is asked, because the gate has two questions and the
        // second one is about this channel: it can be switched off on its own while the app's
        // notifications stay on, and then every notify below is dropped and the stop button the guide
        // promises is not in the shade.
        val chId = NOTIFY_CHANNEL
        nm.createNotificationChannel(
            // The name his phone's settings list shows, in Arabic like the bubble's channel: this one
            // was the literal "Capture" and sat in that list beside «الفقاعة العائمة». A channel can be
            // renamed on an installed app - only its importance cannot be raised - so the phones that
            // already carry it get the new name too.
            NotificationChannel(
                chId,
                getString(com.fishbot.R.string.notice_channel),
                NotificationManager.IMPORTANCE_LOW
            )
        )
        val channelBlocked = runCatching {
            nm.getNotificationChannel(chId)?.importance == NotificationManager.IMPORTANCE_NONE
        }.getOrDefault(false)
        // No notification, no stop control: the shade is the button he stops the run with once the game
        // is in front, and the bubble is a second control he may not have. The starts that come straight
        // here from the events page never ask the settings gates, so the refusal lives in the service,
        // once - the same reasoning as the ticket guard, which is also not a per-call-site check.
        SafetyCheck.stopButtonLine(nm.areNotificationsEnabled(), channelBlocked)?.let { why ->
            log(why)
            LiveStatus.onRefusal(why)
            TapGate.close(why)
            stopSelf()
            return START_NOT_STICKY
        }
        val stopIntent = android.app.PendingIntent.getService(
            this,
            2,
            Intent(this, CaptureService::class.java).setAction(ACTION_STOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
        // The notification is built once and posted once, so with the bubble off or the phone in his
        // pocket the shade answered "is it capturing" instead of the question he has: what is it doing,
        // and is it stuck. The text follows the run's own status now (see postStatus), and after a stop
        // it says why the run stopped instead of claiming it is still capturing.
        val n = notificationBuilder(chId, stopIntent, "بيلتقط الشاشة").build()

        // Android 12+ can refuse a foreground start outright; a refusal must leave a sentence in
        // the log and a stopped service, never an exception out of onStartCommand.
        val foreground = try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(1, n)
            }
            true
        } catch (e: Throwable) {
            log("start: foreground refused: ${e.message}")
            noteError("التقاط الشاشة اترفض من النظام: ${e.message ?: "من غير سبب"}")
            false
        }
        if (!foreground) {
            stopSelf()
            return START_NOT_STICKY
        }

        log("start: foreground ok")

        // A start that arrives while this service is already capturing is not a second capture.
        // Without this, the row-run path (which does not check `running` the way the badge does)
        // built a second MediaProjection and a second ImageReader on top of the first, and two
        // capture threads wrote the same scratch bitmap at the same time.
        //
        // It sits here, below startForeground, and not at the top: a start that arrives through
        // startForegroundService owes the system a startForeground within five seconds, and a
        // refusal that returns before it would trade a second capture for a "did not then call
        // Service.startForeground" crash. The notification above is the live one, so the contract
        // is satisfied and the second start is refused without touching the capture that is running.
        if (running || projection != null) {
            log("start: already capturing — the second start is ignored")
            return START_NOT_STICKY
        }

        forMode = intent?.getBooleanExtra("forMode", false) ?: false
        forIdentity = intent?.getBooleanExtra("forIdentity", false) ?: false
        val code = intent?.getIntExtra("code", 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) {
            log("start: no projection data, stopping")
            LiveStatus.onCaptureConsent(false)
            noteError("التقاط الشاشة ما وصلش — دوس شغّل تاني وقبل الموافقة")
            TeachDiag.report(this, TeachDiag.Cause.CAPTURE_REFUSED)
            stopSelf()
            return START_NOT_STICKY
        }

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        // جزء 2 من 3
        val p = try {
            mpm.getMediaProjection(code, data)
        } catch (e: Exception) {
            log("start: getMediaProjection failed: ${e.message}")
            null
        }
        if (p == null) {
            log("start: projection is null, stopping")
            LiveStatus.onCaptureConsent(false)
            noteError("النظام رفض التقاط الشاشة — قبل الموافقة عشان الصور تتسجل")
            TeachDiag.report(this, TeachDiag.Cause.CAPTURE_REFUSED)
            stopSelf()
            return START_NOT_STICKY
        }
        projection = p
        val callback = object : MediaProjection.Callback() {
            /**
             * API 34 and up: the platform says how big the thing it is mirroring is.
             *
             * That is the one fact this app cannot work out for itself - the virtual display is created at half the
             * display size, so every frame is that size whatever is behind it. A content size that is not the display
             * is a single app being mirrored, with the system bars cut off, and every coordinate taught from a display
             * frame is wrong by the bars.
             */
            override fun onCapturedContentResize(width: Int, height: Int) {
                if (width <= 0 || height <= 0) return
                val size = screenSize()
                if (contentIsTheDisplay(width, height, size.first, size.second)) return
                log("capture scope: content ${width}x$height is not the display ${size.first}x${size.second}")
                noteError(APP_SCOPE_LINE)
                LiveStatus.onRefusal(APP_SCOPE_LINE)
                if (flowRunner != null || modeRunner != null) abortRun(APP_SCOPE_LINE) else stopSelf()
            }

            override fun onStop() {
                // Our own stop: the run's ending is already written by onDestroy, with the sentence that matches
                // it. Anything said here would overwrite it with a refusal that never happened - the keyguard is
                // asked below only because the system's stop has no reason code of its own.
                if (tearingDown) {
                    log("projection stopped by us (teardown)")
                    return
                }
                // The system took the capture permission back. Two different things end a projection and they read
                // the same from here, so the keyguard decides which sentence he gets: a lock is the phone doing what
                // it does, and the projection being gone is something he has to act on.
                val locked = (getSystemService(KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true
                val line = projectionStopLine(locked)
                log("projection stopped by system (locked=$locked)")
                noteError(line)
                LiveStatus.onRefusal(line)
                if (flowRunner != null || modeRunner != null) {
                    abortRun(line)
                } else {
                    stopSelf()
                }
            }
        }
        projectionCallback = callback
        p.registerCallback(callback, null)
        log("projection obtained")
        watchLock()
        LiveStatus.onCaptureConsent(true)
        paused = false
        flowRunner = null
        flowTried = false
        modeRunner = null
        modeId = null
        flowTapRefused = false
        appContext = applicationContext

        val t = HandlerThread("cap")
        t.start()
        thread = t
        val h = Handler(t.looper)
        handler = h
        // The dead-man starts with the capture thread it watches. It is one runnable every two
        // seconds for the life of the session, and it is the only check that still runs when the
        // run's own loop has stopped.
        h.postDelayed(deadMan, DEAD_MAN_CHECK_MS)

        densityDpi = (resources.displayMetrics.densityDpi / 2).coerceAtLeast(1)
        lastSave = 0L
        lastRecordSave = 0L
        fps = 0.0
        savedFps = 0.0
        synchronized(captureTimes) { captureTimes.clear() }
        synchronized(saveTimes) { saveTimes.clear() }
        FrameMeter.reset()
        resetBehind()
        cbFps = 0.0
        frameWidth = 0
        frameHeight = 0
        costMs = 0L

        config = BotConfigLoader.load(this)
        // Autopilot as he left it: the switch writes the config now, and this is where the record
        // is read back, so the choice survives the process dying.
        autopilotEnabled = config.autopilot
        // onCreate is the only place that can arm it without a race: anything a caller sets before
        // the service exists is overwritten by the line above. A row's play mark used to start a
        // session that matched the screen, passed the ticket guard and pressed nothing, because
        // every tap is refused while the autopilot is off - and the row then read as broken and
        // could be benched for failing.
        frameSaveEveryMs = config.frameSaveEveryMs
        activeService = this
        log("config: maxDepth=${config.maxDepth} seats=${config.seats} frameSaveEveryMs=${config.frameSaveEveryMs}")

        try {
            buildDisplay(true)
        } catch (e: Exception) {
            log("display create failed: ${e.message}")
        }

        val dmgr = getSystemService(DISPLAY_SERVICE) as DisplayManager
        displayManager = dmgr
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}

            override fun onDisplayRemoved(displayId: Int) {}

            override fun onDisplayChanged(displayId: Int) {
                if (displayId != Display.DEFAULT_DISPLAY) return
                try {
                    buildDisplay(false)
                } catch (e: Exception) {
                    log("rotation rebuild failed: ${e.message}")
                }
            }
        }
        displayListener = listener
        dmgr.registerDisplayListener(listener, h)

        running = true
        // The bubble is his control over a session once he is in the game, and it is a service of its
        // own: nothing started it when a session started. Only the switch on the home page did, so
        // the first session after he flipped it had a bubble and every later one - including the one
        // that matters, after the last capture stopped and took the bubble with it - ran with no
        // control on the screen at all. Started after running=true, because the bubble's own
        // visibility rule is "capture is running": a start before that stops it again.
        BubbleControl.startForSession(this)
        AutoRecord.start(this)
        // STICKY on the one path where the service is really running. When the system or an OEM cleaner kills the
        // process in the background, Android restarts the service with a null intent - which is the path at
        // :860-869 that already logs the cut run, tells him «التقاط الشاشة ما وصلش» and stops itself. Without this
        // the service never comes back, nothing is scheduled to wake it, and the message waits for him to open the
        // app by hand: he paid for a full run and what he sees is «البوت باظ».
        //
        // Known limit: many OEM ROMs (Xiaomi, Huawei, Oppo) refuse to restart a service even when sticky. If it turns
        // out to be blocked on his phone, the answer is a scheduled alarm, which is more expensive. One line first,
        // then measure whether sticky survives on his device.
        return START_STICKY
    }

    /**
     * Stops a live run and leaves the screen to him. Called by the notification action, the bubble,
     * a hardware key and by his own finger. It never restarts: a new run has to be started by hand.
     */
    fun abortRun(reason: String) {
        // A picked row is one run, and every ending clears the pick - not only the clean finish. The pick
        // was cleared by onDirectFinished alone, so a row he picked to test that failed at a step stayed
        // picked, and the next run he expected to be the whole flow played that one broken row alone and
        // stopped, adding another failure to its streak until three benched it.
        BotConfigLoader.setRunEvent(this, "")
        TapGate.close(reason)
        // The record ends with the reason the run ended for, before anything tears the service down: the
        // store keeps the first ending, so onDestroy's own sentence cannot overwrite this one.
        // A run he stopped is one of the two ways a selection run usually ends, and it used to say
        // nothing about the events it never reached - the same summary the clean finish gives goes here.
        val summary = flowRunner?.sessionSummary().orEmpty()
        val line = if (summary.isEmpty()) reason else reason + " · " + summary
        // The plain end marker before the seam, the order every other door uses. Without it this door -
        // the notification's stop, accessibility going away, the screen stopping, the phone locking, the
        // projection dying - left a begin and a seam and no end, and the report printed «end markers 0 ·
        // seam ends 1», which is the alarm the double-end fix set out to silence.
        markRunEnd(line)
        closeRunRecord(line)
        // The same as the clean finish: a run he stopped is usually a single event too, and the post sat behind
        // the same summary - so the shade he was looking at when he pressed stop never said why it stopped.
        ModeRun.report("وقفت: " + line)
        postStatus()
        // Same as the clean finish: a run he stopped says its line over the game too, because the
        // notification goes with the service.
        sayOverTheGame(
            if (summary.isEmpty()) reason else reason + " · " + (flowRunner?.sessionSummary(short = true) ?: "")
        )
        countRunMinutes()
        autopilotEnabled = false
        autopilotGeneration++
        flowRunner = null
        flowTried = true
        log("abort: $reason")
        stopSelf()
    }

    /**
     * One line said over whatever is on the screen, after a run has ended.
     *
     * On the main thread, because a Toast from the frame thread is a looper that is not this one, and
     * the service's handler is already the main one.
     */
    private fun sayOverTheGame(line: String) {
        runCatching {
            handler?.post {
                android.widget.Toast.makeText(this, line, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Builds the VirtualDisplay at half the real screen size, or rebuilds it after a rotation. */
    private fun buildDisplay(force: Boolean) {
        val p = projection ?: return
        val h = handler ?: return

        val size = refreshScreenSize()
        // Aligned down to 16 pixels. An unaligned width makes the ImageReader's rowStride wider than cw * 4, and a
        // frame whose rowStride does not match its width cannot be read as one contiguous block of pixels - so every
        // frame paid a scratch bitmap and a full copy, on the frame thread, before the matcher ever saw it.
        // Sixteen is the alignment every Android graphics buffer uses for this.
        val cw = ((size.first / 2) / 16) * 16
        val chh = size.second / 2
        if (cw <= 0 || chh <= 0) {
            log("buildDisplay: bad size ${size.first}x${size.second}")
            return
        }
        if (!force && display != null && cw == captureWidth && chh == captureHeight) return

        val old = display
        // The old reader stays open until the display has been pointed at the new one: closing it
        // first leaves the VirtualDisplay rendering into a dead surface for the length of the
        // rebuild, which is the source of the frame errors right after a rotation.
        val oldReader = reader
        reader = null

        captureWidth = cw
        captureHeight = chh

        val r = try {
            ImageReader.newInstance(cw, chh, PixelFormat.RGBA_8888, 2)
        } catch (e: Throwable) {
            log("reader failed: ${e.javaClass.simpleName}: ${e.message}")
            noteError("مش قادر أجهز التقاط الشاشة: ${e.message ?: e.javaClass.simpleName}")
            stopSelf()
            return
        }
        r.setOnImageAvailableListener({ rd ->
            recordCaptureCallback()
            // acquireLatestImage throws once the reader is closed, so it sits inside the guard too.
            var img: android.media.Image? = null
            try {
                img = rd.acquireLatestImage() ?: return@setOnImageAvailableListener
                handleFrame(img, cw, chh)
                // A frame that got through is the proof that the rebuild after a release worked, so
                // the caches are no longer empty and a later shortage gets its own release again.
                cachesReleased = false
            } catch (e: Throwable) {
                // Every frame allocates a full-size bitmap plus a diff sample plus a teach copy, so
                // an OutOfMemoryError is a real outcome here. Caught as Throwable, it is turned into a
                // sentence instead of walking out of the listener on the cap thread - and a shortage of
                // memory loses one frame rather than the whole run, unless the caches were just freed.
                if (e is OutOfMemoryError) {
                    if (frameLostToMemory()) {
                        // The other shortage path tells him; this one used to vanish into a log line,
                        // so a run could end with no sentence anywhere but the log.
                        noteError("الذاكرة ضاقت أكتر من مرة — وقفت")
                        runCatching { stopSelf() }
                    }
                } else {
                    log("frame error: ${e.message}")
                }
            } finally {
                runCatching { img?.close() }
            }
        }, h)
        reader = r

        if (old == null) {
            // Android 14+ throws here when the session is not clean. A throw that leaves this method
            // uncaught takes the whole process down, so it is turned into a sentence and a stop.
            display = try {
                p.createVirtualDisplay(
                    "fishbot", cw, chh, densityDpi,
// جزء 3 من 3
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    r.surface, displayCallback(), h
                )
            } catch (e: Throwable) {
                log("virtual display failed: ${e.javaClass.simpleName}: ${e.message}")
                noteError("التقاط الشاشة اترفض من النظام: ${e.message ?: e.javaClass.simpleName}")
                stopSelf()
                return
            }
            log("virtual display created: ${cw}x$chh dpi=$densityDpi")
        } else {
            // Same projection, new size: swap the surface and resize instead of creating a
            // second VirtualDisplay (Android 14 allows only one per MediaProjection session).
            old.setSurface(r.surface)
            old.resize(cw, chh, densityDpi)
            display = old
            log("virtual display recreated after rotation: ${cw}x$chh dpi=$densityDpi")
        }
        // Only now, with the display on the new surface, is the old reader released.
        oldReader?.setOnImageAvailableListener(null, null)
        runCatching { oldReader?.close() }
    }

    /**
     * True while the system holds the mirror paused, which is not the same state as stopped.
     *
     * A paused VirtualDisplay delivers no frames and comes back by itself - the status bar's own sharing chip,
     * the screen in its always-on state, a call on top - so the dead-man has to know the difference: it reads
     * silence, and this is silence the app is waiting out.
     */
    @Volatile
    private var displayPaused = false

    /** When the system's pause began, on the uptime clock; 0 when the mirror is not paused. */
    @Volatile
    private var pausedSinceAt = 0L



    /**
     * What the virtual display says when the system stops it or holds it paused.
     *
     * The stopped callback was null once, so a display the system took away was never reported anywhere: the
     * ImageReader simply stopped delivering frames, and the run sat on its last frame until every
     * step timeout had spent its retries - and a working event was marked محل نظر and, after three
     * of those, benched. The projection's own onStop was handled and this was not, and they are
     * different failures: the projection can be alive with a display the system stopped (a rotation
     * rebuild that lost its surface, Android 14's session checks), and the run is dead either way.
     *
     * Paused is the third state and it is not a failure: see [displayPaused].
     */
    private fun displayCallback(): VirtualDisplay.Callback = object : VirtualDisplay.Callback() {
        /**
         * The system paused the mirror. Nothing is wrong with the capture: no frames arrive while it is paused,
         * and it resumes on its own.
         *
         * This callback had no handler at all, so a pause was indistinguishable from a capture that died - the
         * dead-man fired five seconds in and the run ended with «مفيش صور من 5 ثواني», which names the symptom
         * and hides the cause. The run now waits the pause out and carries on when the frames come back.
         *
         * Not called on a phone older than Android 10, where the callback does not exist and nothing pauses a
         * mirror this way; overriding it is safe there because nothing calls it.
         */
        override fun onPaused() {
            displayPaused = true
            pausedSinceAt = SystemClock.elapsedRealtime()
            log("virtual display paused by the system")
            LiveStatus.onRefusal(PAUSED_LINE)
        }

        /**
         * The pause lifted: the mirror is alive again as of now.
         *
         * [lastFrameAt] is stamped here because it is the only clock the dead-man reads, and it is written
         * nowhere but on a real frame. Left alone, the first tick after a resume compared now against the
         * last frame from before the pause and called the capture dead at once - so a pause that lifted onto
         * a still screen killed the run with the same «مفيش صور من 5 ثواني» the pause was made to survive.
         * The paused line goes too: it is a state, and the state is over.
         */
        override fun onResumed() {
            displayPaused = false
            pausedSinceAt = 0L
            lastFrameAt = SystemClock.elapsedRealtime()
            log("virtual display resumed")
            LiveStatus.clearRefusal(PAUSED_LINE)
        }

        override fun onStopped() {
            displayPaused = false
            log("virtual display stopped by the system")
            noteError("الشاشة وقفت — شغّل التسجيل تاني")
            val live = flowRunner != null || modeRunner != null
            if (live) {
                abortRun("الشاشة وقفت — شغّل التسجيل تاني")
            } else {
                stopSelf()
            }
        }
    }

    /** The display size, read when capture starts and when the display changes, not every frame. */
    private var cachedScreenSize: Pair<Int, Int>? = null

    private fun refreshScreenSize(): Pair<Int, Int> = screenSize().also { cachedScreenSize = it }

    private fun screenSizeCached(): Pair<Int, Int> = cachedScreenSize ?: refreshScreenSize()

    /** Real current display size, so a landscape game is captured in landscape. */
    @Suppress("DEPRECATION")
    private fun screenSize(): Pair<Int, Int> {
        val dmgr = getSystemService(DISPLAY_SERVICE) as DisplayManager
        val d = dmgr.getDisplay(Display.DEFAULT_DISPLAY)
        if (d != null) {
            val m = DisplayMetrics()
            d.getRealMetrics(m)
            if (m.widthPixels > 0 && m.heightPixels > 0) return m.widthPixels to m.heightPixels
        }
        val m = resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    /** The last frame seen while nothing was being tapped, sampled, for the noise floor. */
    private var lastIdleFrame: IntArray? = null

    /** When that frame was taken, so the sample knows the spacing it was read across. */
    private var lastIdleFrameAt = 0L

    /** Long enough after a touch that the screen is settled and a change would be the game's own. */
    private val IDLE_GAP_MS = 1500L

    /** How often a frame is processed while a run is live, and when nothing is running. */
    private val RUN_FRAME_GAP_MS = 200L
    private val IDLE_FRAME_GAP_MS = 1000L

    /** The lock watcher, once per session: null until it registers, and unregistered when the capture stops. */
    private var lockWatch: BroadcastReceiver? = null

    /**
     * Watches for the lock before the platform ends the projection.
     *
     * The platform's own callback arrives a moment later, and on some phones it does not arrive at all: the capture
     * just goes quiet. Watching the screen going off and asking the keyguard is the app's own answer, and it lands on
     * the same named reason the callback would have produced.
     */
    private fun watchLock() {
        if (lockWatch != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != Intent.ACTION_SCREEN_OFF) return
                val km = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager ?: return
                // Screen off is not always locked: a phone with a delayed lock keeps the capture, and the run with it.
                if (!km.isKeyguardLocked) return
                stopForLock()
            }
        }
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, filter)
            }
        }.isSuccess
        if (!ok) log("lock watch: the receiver did not register")
        lockWatch = receiver
    }

    /** Stops a live run because the phone locked, and says so, once. */
    private fun stopForLock() {
        log("projection: the screen locked")
        // The same sentence the projection's own callback uses, from the same function: a lock is one fact, and on 15
        // it ends the session whether the screen-off broadcast or the callback gets here first.
        val line = projectionStopLine(keyguardLocked = true)
        noteError(line)
        LiveStatus.onRefusal(line)
        if (flowRunner != null || modeRunner != null) abortRun(line) else stopSelf()
    }

    /**
     * The dead-man: the only check that survives the run's own loop dying.
     *
     * Every other guard a run has lives inside the loop - a step's timeout is measured on frames,
     * the dead-tap check compares two of them, and the run's ceiling is read at the top of onFrame.
     * When the frames stop, none of those can fire: the run is not slow, it is not looking at
     * anything, and it stays that way until the screen comes back. A phone call, a locked screen, a
     * rotation that leaves the ImageReader silent and a display the system stopped all ended with the
     * bot frozen mid-run and the page still saying it was working. This runs on the capture thread's
     * own handler and asks the one question that needs no frame: when did the last one arrive.
     */
    private val deadMan = object : Runnable {
        override fun run() {
            val h = handler ?: return
            val current = flowRunner ?: modeRunner
            val live = current != null
            val now = SystemClock.elapsedRealtime()
            // When this run went live. A run is built from a frame on the flow path, so it has a lastFrameAt already;
            // a mode is started from the page and may have been handed none at all, and without this stamp that run
            // is judged on a frame that never comes.
            if (!live) {
                liveSinceAt = 0L
                liveRunner = null
            } else if (current !== liveRunner) {
                liveRunner = current
                liveSinceAt = now
            }
            // A pause is waited out, but not for ever: past the cap it is an abandoned run, and the sentence
            // names the pause rather than the symptom. Only a run: an idle capture or a teach in progress has
            // nothing to abandon, and stopping the session there would cut a teach and say it stopped a run
            // that never existed. The sibling guard above makes the same distinction.
            if (live && pauseExpired(displayPaused, pausedSinceAt, now)) {
                log("dead-man: the system paused the mirror for ${(now - pausedSinceAt) / 1000}s")
                LiveStatus.onRefusal(PAUSED_TOO_LONG_LINE)
                abortRun(PAUSED_TOO_LONG_LINE)
                return
            }
            if (framesAreStale(live, lastFrameAt, now, liveSinceAt = liveSinceAt, paused = displayPaused)) {
                // A pause the system set is waited out because it lifts by itself; a pause he set is not, and a
                // run started on it can never see a frame. The line says which of the two this was.
                log(
                    "dead-man: no frame for ${(now - maxOf(lastFrameAt, liveSinceAt)) / 1000}s" +
                        (if (paused) " — capture paused by hand" else "")
                )
                abortRun(silenceLine(paused))
                return
            }
            h.postDelayed(this, DEAD_MAN_CHECK_MS)
        }
    }

    /** When the run that is live now went live, for a run the capture has not handed a frame yet. 0 when none is. */
    @Volatile
    private var liveSinceAt = 0L

    /** The runner the stamp above belongs to, so a new run is not judged on the old run's silence. */
    @Volatile
    private var liveRunner: FlowRunner? = null

    /** The game's package, read once when the session starts: it does not change while a run does. */
    private var gamePackage: String = ""
    private var gamePackages: List<String> = emptyList()

    /** True once he has been told the game is not in front, so it is said once per absence. */
    private var awaySaid = false

    /** When the «teach wins» line was last written, so a long teach says it once a minute, not per frame. */
    private var teachWinsSaidAt = 0L

    /** «مراقبة فقط» as it was when this mode path started, and whether he started it by hand. */
    private var monitorPrefAtPathStart = false
    private var handStartAtPath = false

    /** The learned package the cached family was built from, so a learn is noticed. */
    private var gamePackagesFrom = ""

    /**
     * True when the app in front is the game, or when it cannot tell - which must never block a run.
     *
     * The family was read once and kept for ever, and that was true only while the game could not be
     * learned during a session. It can be now: the first press of a teach writes it, and «اعتمدها كلعبة»
     * writes it from the page. On the phone a learn exists for - the profile does not name his build - the
     * cached family stayed the one from before the press, so the frame gate answered «not the game» over a
     * game in front and no frame reached the runner at all. The teach is exempt from the gate, so nothing
     * about the teach showed it; it appeared on the next run, parked on the ceiling with advice about a
     * slow phone.
     *
     * The learned value is compared, not the profile: one prefs read per frame, no profile parse, and an
     * adopt made mid-run is followed the same way as a learn.
     */
    private fun gameInFront(): Boolean {
        if (gamePackage.isEmpty()) {
            gamePackage = runCatching { AutoRecord.gamePackage(this) }.getOrDefault("")
        }
        val learned = runCatching { AutoRecord.learnedGamePackage(this) }.getOrDefault("")
        if (gamePackages.isEmpty() || learned != gamePackagesFrom) {
            gamePackagesFrom = learned
            gamePackages = runCatching { AutoRecord.gamePackages(this) }.getOrDefault(emptyList())
            // The name the app runs as follows the same value: a cached one naming the old build would
            // keep answering for a game that is no longer the one in front.
            gamePackage = runCatching { AutoRecord.gamePackage(this) }.getOrDefault("")
        }
        return isTheGame(ForegroundApp.current, gamePackages)
    }

    private fun noteAwayOnce() {
        if (awaySaid) return
        awaySaid = true
        // Our own page is not "another app took the screen". He opened it himself, the run pauses and
        // resumes, and a log that called both a browser is a log that makes him ask what happened.
        val ours = isOurs(ForegroundApp.current)
        // The text goes straight to the refusal line: it used to be written to a field and read back on
        // the next line, which is a relay, not state anything else asked for.
        // The package in front goes with the sentence, and the family it was judged against. A refusal that
        // names neither is a sentence he cannot act on and I cannot read: his log said «اللعبة مش قدام» in
        // the same second the tree walk named the game's own package, and nothing in either line said what
        // the gate had compared.
        val front = ForegroundApp.current
        val family = gamePackages.joinToString(",")
        val said = if (ours) "وقفت على صفحتنا" else "اللعبة مش قدام ($front)"
        LiveStatus.onRefusal(said)
        log(
            if (ours) "البرنامج نفسه في المقدمة — وقفت مؤقتًا"
            else "اللعبة مش قدام — وقفت مؤقتًا · قدام=$front · العائلة=$family"
        )
    }

    /**
     * Whether the app in front is this app.
     *
     * Kept apart from [isTheGame] because the two answer different questions: the game being away is the
     * world, and this app being in front is him looking at his own settings or his own list. Both pause the
     * run; only one of them is a fact about the game.
     */
    private fun isOurs(front: String): Boolean =
        front.isNotEmpty() && (front == packageName || front.startsWith("$packageName:"))

    /** When the last frame arrived, for the gap the liveness gate reads. 0 before the first one. */
    @Volatile
    private var lastArrivalAt = 0L

    /** The gap between the last two arrivals, stamped once per frame in handleFrame and read by the run it feeds. */
    @Volatile
    private var arrivalGapMs = 0L

    /**
     * The gap between the frames this app actually LOOKED at, not the ones the mirror delivered.
     *
     * [arrivalGapMs] is stamped before the throttle on purpose - a fast capture whose processing is
     * slow must still report a small gap, because that gap is the capture's - and it is what the
     * liveness gate needs. The runner was handed the same number, and every decision it makes about a
     * slow phone is read from it: slowGapMs, pressBudgetMs, the slow-device blame and the two windows
     * around a press. During a run the app processes one frame per RUN_FRAME_GAP_MS while the mirror
     * delivers thirty to sixty a second, so that number sat at 16-33ms however slowly the app was
     * working - the app could not see itself fall behind, and every stop took the row's name instead.
     *
     * This is why the app has never once said «الموبايل مش لاحق» on a phone that is plainly struggling:
     * the number the sentence is decided from described the mirror, never the work.
     */
    private var processedGapMs = 0L
    private var lastProcessedAt = 0L

    private fun handleFrame(img: Image, cw: Int, chh: Int) {
        // The moment the frame arrived. Everything below - decoding, diffing, the search - happens after
        // it, and the runner needs the difference: a press on a frame that is a third of a second old lands
        // where the control used to be.
        val frameAt = SystemClock.elapsedRealtime()
        // When this frame arrived, stamped before any work and before the throttle can drop it: a fast capture whose
        // processing is slow must report a small gap, because the gap is the capture's and not the search's.
        arrivalGapMs = if (lastArrivalAt == 0L) 0L else frameAt - lastArrivalAt
        lastArrivalAt = frameAt
        LiveStatus.onFrameSeen()
        // Both capture paths feed the recorder, so both must count. Counting only the accessibility
        // screenshots made "no frames arrived" possible on a session that had frames all along.
        RecordDiag.frames++
        // A frame is here, whatever happens to it next: this is the stamp the dead-man and the
        // runner's readiness gate read, so it is set before anything can return early.
        lastFrameAt = SystemClock.elapsedRealtime()
        // A snapshot request is served even while paused, so "صورة الآن" always works.
        val shot = snapshotRequest
        if (paused && !shot) return

        val now = System.currentTimeMillis()
        // The clock the gates are measured on: monotonic, and never the wall clock.
        //
        // Every one of these decisions is a difference between two of our own readings - how long since
        // the last frame was worked on, how long since the last picture was written, what a write cost.
        // The wall clock is not a duration: when it is set back, now - lastSave is negative, nothing is
        // processed and nothing is saved, and the dead-man does not fire because it is monotonic - the
        // bot goes quiet with no reason said. When it jumps forward in the middle of a write, the cost
        // read is enormous and recording stops for the rest of the session. The wall clock is still the
        // right clock for what a file is called and what a line is stamped with.
        val nowUp = SystemClock.elapsedRealtime()
        val recordingDue = recording && nowUp - lastRecordSave >= config.frameSaveEveryMs
        // A run needs to see the screen more than once a second. At a flat 1 Hz a 15s step timeout
        // was fifteen looks, the dead-tap check compared a frame against one up to a second old, and
        // a repeat step could not press faster than the gate itself. Idle, one frame a second is
        // plenty - the gate is also what keeps the preview cheap when nothing is running.
        val runLive = flowRunner != null || modeRunner != null
        val gapMs = if (runLive) RUN_FRAME_GAP_MS else IDLE_FRAME_GAP_MS
        // The one decision about whether this frame is worked on, taken here and nowhere else: the early return
        // and the processed count below are the same answer, so a dropped frame can never be counted as a frame the
        // app could not keep up with.
        if (!FrameGate.willProcess(shot, nowUp, lastSave, gapMs, recordingDue)) return

        // Whose screen is this, asked before the frame is copied rather than after it. A live run that is
        // waiting out a phone call, a browser or his own page used to pay for the whole frame first - the
        // plane copied into a bitmap, the screen sampled for the noise floor, a frame handed to the recorder -
        // and only then reach the runner's own "the game is not in front", five times a second, for the length
        // of the call. At a 528x1200 capture that is 2.5MB of copy and a full-screen sample per frame, for a
        // screen the app had already decided not to look at.
        //
        // The runner is told exactly what it was told before, on the clock this frame already carries, and the
        // branch is limited to the case it replaces: a run is live, no teach is recording (the teach reads the
        // frames itself, and a teach over another app is not this question), and no snapshot was asked for - he
        // asked for that picture by name, so it is taken wherever it lands.
        if (!shot && runLive && !EventRecorder.active && !gameInFront()) {
            noteAwayOnce()
            // The monotonic clock, the one the frames and the runner's own stamps are on: the wall clock
            // here made every pause count as zero.
            (modeRunner ?: flowRunner)?.noteWorldAway(nowUp)
            return
        }

        // The whole frame body is timed, not the copy: the search is the overwhelming majority of a frame, and a
        // cost that stopped before it said «8 ms» on a phone taking 300. Counted here, because reaching this line
        // means this frame is going to be processed rather than dropped by the gap.
        recordProcessedFrame()
        // The monotonic clock, for the reason every gate above uses it: this reading becomes a duration in the
        // finally, and the wall clock is not a duration. Set forward mid-frame, that frame's cost read as ten
        // minutes and went into the page and the ledger as the cost of a frame; set back, it read as negative and
        // the frame looked free. It is the number the «behind» decision is made of.
        val t0 = SystemClock.elapsedRealtime()
        // Read in the finally: a frame that came through without throwing clears the streak, whichever
        // of the early returns it took.
        var failedThisFrame = false
        // Named from the first line of the body. The three later markers are set deeper in, so a throw in
        // this first section - the planes, the bitmap, the sample - was reported with the previous frame's
        // phase, and the fallback could only ever fire on the very first frame of the process: a decode
        // failure read as a runner failure, which is exactly the sentence this exists to prevent.
        framePhase = "قراءة الفريم"
        // A streak belongs to one run. A frame that arrives with no run live cannot be part of one, so a
        // run that threw four times and was stopped by something else does not hand its four to the next
        // run's first throw.
        if (!TapGate.runActive) frameFailures = 0
        try {
            val plane = img.planes[0]
            val rowWidth = plane.rowStride / plane.pixelStride
            val bmp = frameBitmap(plane.buffer, rowWidth, chh, cw)
            // While no touch is in flight, this frame and the one before it are what "nothing
            // happened" looks like on this screen. It is only ever used to raise the change
            // threshold, so a wrong reading here cannot let a tap through.
            // One sample of this frame, built once. The noise floor is learned from it while no touch is
            // in flight, and the runner's flat-screen check reads the same reading instead of building a
            // second ten-thousand-int array for the same picture - which it used to do on every frame.
            val sample = runCatching { ScreenDiff.sampleFrame(bmp) }.getOrNull()
            // Stamped here, before the noise floor reads it: the floor compares the spacing of the frames
            // this app PROCESSED with the run's gap, and the run's gap is this one. Handing it
            // arrivalGapMs compared two different kinds of number - arrivals at 16-33ms against a spacing
            // floored at RUN_FRAME_GAP_MS - so every sample fell outside the window, `recent` stayed
            // empty and the floor sat on FIXED for ever, which is a floor too low to tell a dead tap from
            // a moving background.
            processedGapMs = if (lastProcessedAt == 0L) 0L else nowUp - lastProcessedAt
            lastProcessedAt = nowUp
            if (!shot && sample != null &&
                SystemClock.elapsedRealtime() - TapGate.lastDispatchAt > IDLE_GAP_MS
            ) {
                lastIdleFrame?.let { before ->
                    // Only a pair that is idle on both sides teaches the floor. The baseline is not
                    // refreshed while a tap is in flight, so the first idle frame after one used to be
                    // compared with the frame from before the press - the tap's own change recorded as
                    // "what nothing happening looks like". A fast phone dropped that pair on its
                    // spacing; a slow one kept it, and the floor climbed with every press until a live
                    // press read as «الضغطة مغيرتش حاجة» and the retry spent an attempt. The baseline
                    // still refreshes here, so the next pair is a true idle pair.
                    if (lastIdleFrameAt > TapGate.lastDispatchAt) {
                        // The sample's own spacing and the run's, so the floor only learns from pairs
                        // read as far apart as the pair a tap is judged on.
                        val spacing = if (lastIdleFrameAt > 0L) nowUp - lastIdleFrameAt else 0L
                        // The same kind of number as the spacing: both are gaps between frames the app
                        // looked at. See where processedGapMs is stamped, above.
                        NoiseFloor.observe(ScreenDiff.maxCellDiff(before, sample), spacing, processedGapMs)
                    }
                }
                lastIdleFrame = sample
                lastIdleFrameAt = nowUp
            }
            lastSave = nowUp

            // The two rates, compared every five seconds on the clock this frame already carries. A phone that is
            // dropping frames says so once, and saving stops while it is behind: the run keeps going instead of
            // stopping with SLOW_DEVICE two minutes in.
            // The rate the app asked for: one frame per gap, whichever gap this session is on.
            //
            // nowUp, not now: the interval between two checks is a duration, and this call took the wall clock.
            // Set back ten minutes mid-run, `now - lastBehindCheckAt` was negative and the check returned early
            // for the next ten minutes - so a run that was already «behind» stayed behind for those ten minutes,
            // saving nothing, with no sentence on the page saying why and no reading that could lift it. Set
            // forward, the check ran once and then not again for ten minutes, which is the same latch in the
            // other direction: a slow phone kept saving.
            // lastSaveCostMs is the last save this session actually wrote: what a saved frame costs here,
            // and the number the decision needs while saving is the thing it turned off.
            noteRates(nowUp, fps, 1000.0 / gapMs.toDouble(), FrameMeter.recentCosts(), lastSaveCostMs) { falling ->
                if (falling) {
                    log("الموبايل مش لاحق، وقفت حفظ الصور، الجولة شغالة")
                    LiveStatus.onRefusal("الموبايل مش لاحق، وقفت حفظ الصور، الجولة شغالة")
                } else {
                    // The other edge, which the caller already reports and this one ignored: the line
                    // stayed on the page after the phone caught up, so it went on saying saving had
                    // stopped while saving had resumed.
                    LiveStatus.clearRefusal("الموبايل مش لاحق، وقفت حفظ الصور، الجولة شغالة")
                }
            }
            if (shot) {
                snapshotRequest = false
                // He asked for this picture, so it is worth one more try even after a failed write.
                frameWrites.retry()
                if (saveFrame(bmp, now)) {
                    savedFrames++
                    recordSavedFrame(SystemClock.elapsedRealtime())
                }
            } else if (recording && isBehind()) {
                // The phone is not keeping up. Saving is the only work that can be dropped without the bot stopping
                // doing its job, so it is the work that goes - the run keeps going and only the pictures stop.
                skippedSaves++
            } else if (recording && nowUp - lastRecordSave >= config.frameSaveEveryMs) {
                // Recording has its own timer so a slow preview can never starve it.
                // One save at a time, on this thread: nothing queues, so a rate the phone cannot
                // hold shows up as a skipped picture, never as a backlog or a stalled capture. A
                // save that took longer than the interval is the phone telling us it cannot hold
                // this speed, so the next due one is skipped and counted instead of piling on.
                if (lastSaveCostMs > config.frameSaveEveryMs) {
                    // That frame only. The timer is advanced and the cost cleared, so the next due
                    // save tries again: leaving both untouched made every later frame take this
                    // branch, which is recording stopping for the rest of the session.
                    skippedSaves++
                    lastRecordSave = nowUp
                    lastSaveCostMs = 0L
                } else {
                    lastRecordSave = nowUp
                    framePhase = "حفظ الفريم"
                    val saveStart = SystemClock.elapsedRealtime()
                    if (frameWrites.allow() && saveFrame(bmp, now)) {
                        savedFrames++
                        recordSavedFrame(SystemClock.elapsedRealtime())
                    }
                    lastSaveCostMs = SystemClock.elapsedRealtime() - saveStart
                }
            }

            if (!paused) {
                frameWidth = cw
                frameHeight = chh
                // The previous frame's whole-body cost: this frame's is not known until it is finished, and a
                // partial number is the defect this replaces.
                costMs = FrameMeter.lastCostMs
                // The four-line «شغال ✅ فريم/ثانية … الحجم … وقت المعالجة» sentence used to be formatted
                // here, once per processed frame. Nothing reads CaptureService.status: the page shows the
                // run's own line and LiveStatus, the bubble its own two rates, the notification the run's
                // step. So it was a String.format per frame for a string nobody would ever see. The three
                // numbers it repeated are written above and go to the run ledger (fps=, cost=, cap=), which
                // is where a slow phone is read afterwards.
            }

            framePhase = "التعليم"
            EventRecorder.onFrame(
                bmp, now,
                if (bmp.width > 0) screenSizeCached().first.toFloat() / bmp.width else 1f,
                if (bmp.height > 0) screenSizeCached().second.toFloat() / bmp.height else 0f
            )
            // And the shade is told. Nothing on the teach path posted before this: the notification was written by
            // four callers, none of them a teach, so through a whole session it carried the last run's sentence - or
            // «بيلتقط الشاشة» if the service started on one - while the page held the true line. The one-second and
            // same-text guards in postStatus keep a per-frame call to one post per change.
            postStatus()
            // Nothing the runner does can be right on a screen that is not the game. Every step search over
            // another app's screen is a full sweep that cannot match, and that is the app's own measured
            // cost for a frame - one core busy while the status still says it is running. So the search is
            // skipped entirely, and the runner is told the world is away so its clocks stay where they were
            // instead of timing a step out on a screen the game was never on.
            if (!gameInFront()) {
                noteAwayOnce()
                // The monotonic clock, the one the frames and the runner's own stamps are on: the
                // wall clock here made every pause count as zero.
                (modeRunner ?: flowRunner)?.noteWorldAway(nowUp)
                return
            }
            if (awaySaid) awaySaid = false
            // Teach wins. A teach capture can be live while a run is armed - he teaches one step from the
            // row page and the autopilot is already walking the same path - and a run acting on those
            // frames would press while he is teaching the step he is teaching. The skip is logged, so a
            // run that walks without pressing says why instead of looking stuck.
            if (EventRecorder.active) {
                if (teachWinsSaidAt == 0L || nowUp - teachWinsSaidAt > TEACH_WINS_SAY_MS) {
                    teachWinsSaidAt = nowUp
                    log("التعليم شغال — الأوتوبايلوت مش بيدوس لحد ما يخلص")
                }
                // The same pause the branch above makes when the game is not in front, and for the same
                // reason: the run is not playing while a teach has the screen. Without it the teach is
                // counted as the run sitting there - the ceiling can stop the run with «قعد أطول من
                // اللازم», and stepStartedAt is never reset, so the step he was teaching by hand can
                // expire with «الخطوة مش ظهرت في وقتها».
                //
                // noteTeachAway, not noteWorldAway: the latter is the same pause with the world-is-gone
                // limit on it, and a teach is six minutes against that limit's three - so the run would
                // stop with «اللعبة مش قدامي» while the game was in front and he was teaching it.
                (modeRunner ?: flowRunner)?.noteTeachAway(nowUp)
                return
            }
            framePhase = "التشغيل"
            if (ModeRun.pending() != null || ModeRun.running != null) {
                runMode(bmp, now, frameAt, sample)
            } else {
                runFlow(bmp, now, frameAt, sample)
            }
        } catch (e: Throwable) {
            // Throwable, not Exception: an OutOfMemoryError from a full-resolution copy used to
            // escape this handler and take the whole service down into a permanent safe mode,
            // where a caught error leaves a sentence and the next frame a chance. A shortage of memory
            // is not a failed save and must not be recorded as one: the frame is skipped, the caches go,
            // and the line says which of the two happened.
            if (e is OutOfMemoryError) {
                if (frameLostToMemory()) {
                    noteError("الذاكرة ضاقت أكتر من مرة — وقفت")
                    runCatching { stopSelf() }
                }
            } else {
                // The phase, not the frame write. The catch covers the match, the press, the runner's own
                // frame and the ledger writes, and naming all of it a failed save sent him to look at his
                // storage for a bug in the app. The class and the first stack frame go with it, because
                // the message alone has never said what threw.
                failedThisFrame = true
                frameFailures++
                val where = framePhase.ifBlank { "الفريم" }
                val top = e.stackTrace.firstOrNull()?.let {
                    "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"
                }.orEmpty()
                SafetyLog.write(
                    this,
                    "frame failed in $where: ${e.javaClass.simpleName}: ${e.message} @ $top"
                )
                noteError("$where وقع: ${e.javaClass.simpleName}" + if (top.isNotBlank()) " ($top)" else "")
                // And it is not retried for ever. Every frame runs the same code and throws the same
                // thing, so the run made no progress, pressed nothing, and ended ten minutes later on the
                // ceiling with «التشغيل قعد أطول من اللازم» - advice for a mistake he did not make. The
                // run is stopped, once, with a reason that blames the app and benches nothing.
                if (frameFailures >= FRAME_FAILURES_TO_STOP) {
                    frameFailures = 0
                    val reason = "التطبيق وقع $FRAME_FAILURES_TO_STOP مرات ورا بعض في $where"
                    log("$reason — بوقف التشغيل، ده عيب في التطبيق مش في الحدث")
                    noteError("$reason — وقفت")
                    (modeRunner ?: flowRunner)?.appBroke(reason)
                }
            }
        } finally {
            framePhase = ""
            if (!failedThisFrame) frameFailures = 0
            // Everything the frame needed has happened by now, including the search and the press.
            FrameMeter.noteCost(SystemClock.elapsedRealtime() - t0)
        }
    }

    /**
     * Copies the frame into one reused bitmap instead of allocating two multi-megabyte bitmaps
     * per frame, which is what made the preview stutter: the allocation churn alone was feeding
     * the collector every second.
     */
    private fun frameBitmap(
        buffer: java.nio.ByteBuffer,
        rowWidth: Int,
        height: Int,
        width: Int
    ): Bitmap {
        var full = scratchFull
        if (full == null || full.width != rowWidth || full.height != height) {
            full?.recycle()
            full = Bitmap.createBitmap(rowWidth, height, Bitmap.Config.ARGB_8888)
            scratchFull = full
        }
        buffer.rewind()
        full.copyPixelsFromBuffer(buffer)
        if (width == rowWidth) return full

        var cropped = scratchCropped
        if (cropped == null || cropped.width != width || cropped.height != height) {
            cropped?.recycle()
            cropped = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            scratchCropped = cropped
        }
        android.graphics.Canvas(cropped).drawBitmap(full, 0f, 0f, null)
        return cropped
    }

    /**
     * Walks the active profile's event flow on each processed frame. Everything game-specific lives
     * in the profile; this only supplies the frame, the real screen scale and the tap bridge.
     */
    private fun runFlow(bmp: Bitmap, now: Long, frameAt: Long, sample: IntArray?) {
        if (!config.autopilot && !autopilotEnabled) {
            TapGate.close("الأوتوبايليت مقفول")
            return
        }
        if (autopilotSeenGeneration != autopilotGeneration) {
            autopilotSeenGeneration = autopilotGeneration
            flowRunner = null
            flowTried = false
        }
        var runner = flowRunner
        if (runner == null) {
            if (flowTried) return
            flowTried = true
            // Taken here, at the top of the session, and not read later: every return between this line and
            // the old read left the pick armed, and the account gate below is the app's most common stop.
            // A picked row is one run however that run ends, and a pick that cannot outlive the session
            // that read it cannot be played by the next one.
            val pickedNow = runCatching { BotConfigLoader.takeRunEvent(this) }.getOrDefault("")
            // A row wins over a stored mode, so the mode it wins over is not left standing, and the next
            // session would otherwise find it and play a mode he picked before the row - the same
            // double-play aa80f192 removed from the running-session branch, one session later. The row pick
            // on the browse page clears it too (HomeActivity.pickRow, 58dc13e3), so this is the net under
            // the two doors rather than the only place it happens.
            if (pickedNow.isNotBlank()) {
                runCatching { BotConfigLoader.setRunMode(this, "") }
            }
            // The mode he picked on the modes page, taken at the same point and cleared the same way. It
            // used to be armed in memory alone, so a pick he never started stayed armed and the next
            // session played it instead of what he asked for - and a pick he did start was lost with the
            // process. A row pick wins when both are set: the row is what the button's line names.
            if (pickedNow.isBlank() && ModeRun.pending() == null && ModeRun.running == null) {
                val pickedMode = runCatching { BotConfigLoader.takeRunMode(this) }.getOrDefault("")
                if (pickedMode.isNotBlank()) {
                    ModeRun.request(pickedMode)
                    // The mode owns this session. Carrying on built a flow runner as well, and nothing
                    // cleared it when the mode ended: the first frame after endMode fed it, and the run he
                    // asked to be one mode played the whole flow - every event - with nobody having asked.
                    // flowTried is already true above, so a session with nothing left to play does nothing
                    // instead of something he did not ask for.
                    return
                }
            }
            // Try to settle the account from the screen before anything else. Unsure means stop.
            // This asks whether the account has ever been identified on screen, not whether one
            // exists: removing the manual confirm row must not remove the check that the account
            // the screen shows is the account it runs as.
            if (!AccountStore.identityKnown(this)) {
                val identified = AccountIdentity.resolve(this, bmp)
                if (identified == null) {
                    // On the screen, not only in files/log.txt: the capture keeps running, the card
                    // stays live and nothing plays, so a reason he cannot read is a silent stop.
                    // The same page the stop card names, by the same words: the card can carry the
                    // three-step path and this line cannot, so both say the page and the card adds the way.
                    val why = "الحساب مش معروف من الشاشة — واقف. علّم الحساب من «اللي البوت شايفه على الشاشة»."
                    log(why)
                    LiveStatus.onRefusal(why)
                    return
                }
                log("الحساب اتأكد من الشاشة: ${AccountStore.activeLabel(this)}")
            }
            val profile = GameProfiles.current()
            val monitor = FlowPrefs.monitorOnly(this)
            TapGate.monitorOnly = monitor
            monitorAtStart = TapGate.monitorOnly
            TapGate.runActive = true
            // A run reads the screen from its first frame, and a stamp left from an idle session would
            // skip that frame.
            FishAccessibilityService.instance?.resetReadClocks()
            armRunClock()
            // He asked for this by name: after a teach the bot goes into the game and plays on its
            // own. A run armed while the game is not in front used to wait for a screen that was
            // never coming - every frame read as "the world is away" - and nothing said why. The
            // launch is the same one a teach makes, and a phone with no known package gets its
            // sentence from there rather than silence here.
            if (!gameInFront()) runCatching { AutoRecord.openGame(this) }
            // What day it is, read once at the start of the run: some of what the game does depends
            // on the date, and the whole run should agree on which day it is playing.
            log("flow: ${TodaySource.refresh(this).today.line}")
            // The steps every event shares are learned from what he already taught, on a worker:
            // never on this thread, which is the one taking frames. A row whose refs are not written
            // yet plays its own pictures, so a run that starts first loses nothing.
            runCatching { StepLibrary.ensureMigrated(this) }
            // What he taught lives in window/ and in the account folders; FlowLoader reads the
            // profile's assets and events/ only. Without this the autopilot played the shipped
            // flow and none of his own rows - it looked like it worked and never played a thing he
            // taught.
            // His rows, read once and guarded. A read that fails is not an empty list: empty means
            // he has taught nothing, and the shipped flow is then the flow. A read that threw means
            // the app cannot see what he taught, and carrying on would play the shipped flow
            // instead of his rows - the bot doing something he did not ask for, with one line in
            // log.txt to explain it. So the run stops here and says why, once: flowTried is already
            // set above, so this is not retried every frame.
            // The account this run is for, read once beside its rows. The resolver may switch the
            // active account on the next screen it sees, so anything written during the run - a
            // cover, the prune that keeps them - carries this id rather than asking again later.
            val runAccount = com.fishbot.store.AccountStore.active(this)
            val rows = try {
                EventRows.list(this, runAccount)
            } catch (e: Throwable) {
                val why = "المسارات المتعلمة مش مقروءة — وقفت"
                log("$why: ${e.javaClass.simpleName}: ${e.message}")
                SafetyLog.write(
                    this,
                    "run stopped: the taught rows could not be read: ${e.javaClass.simpleName}: ${e.message}"
                )
                LiveStatus.onRefusal(why)
                TapGate.close(why)
                return
            }
            // Covers belong to the rows that exist: a deleted event does not leave its picture
            // behind. The list is in hand already, so this is a folder scan and nothing more.
            EventCover.prune(this, runAccount, rows.mapTo(HashSet()) { it.id })
            // A benched row has failed EventStore.FAILS_TO_BENCH runs in a row and waits for a fresh teach; the rest of
            // the app already treats it that way, so the autopilot must not put it back in front of
            // the game on its own.
            val taught = rows
                .filter { !it.benched }
                .flatMap { row -> listOfNotNull(row.autoPathEvent, row.autoPlayEvent) }
            // One row he picked by hand, or the whole flow. A picked row is a single run: it plays
            // its way in and its steps, and then the run stops instead of scanning for the next
            // thing on the screen. The choice is cleared as soon as that run ends, so an unattended
            // run after it is the ordinary one again.
            val picked = pickedNow.trim()
            // The same list, not a second read: a second read that threw here would escape into
            // the frame handler and be reported as a frame that failed to save.
            val pickedRow = if (picked.isBlank()) null else rows.firstOrNull { it.id == picked }
            if (picked.isNotBlank() && pickedRow == null) {
                log("الحدث المختار مش موجود — رجعت للمسارات كلها")
                BotConfigLoader.setRunEvent(this, "")
            } else if (pickedRow != null && pickedRow.pathDraftOnly) {
                // The teach was cut off before its pictures were cut, so the steps are taps with
                // nothing to look for: the row says so instead of running and pressing nothing.
                abortRun("الحدث ده اتعلم ناقص — صور الخطوات مش موجودة، علّمه تاني")
            } else if (pickedRow != null && !pickedRow.pathTaught) {
                log("«${pickedRow.name}» لسه ماتعلمش مسار — مفيش حاجة تتشغل")
                BotConfigLoader.setRunEvent(this, "")
                return
            } else if (pickedRow != null && pickedRow.benched) {
                log("«${pickedRow.name}» موقوف لحد ما تعتمده")
                BotConfigLoader.setRunEvent(this, "")
                return
            }
            val oneRow = pickedRow?.let { row -> listOfNotNull(row.forcedPathEvent, row.forcedPlayEvent) }
            val loaded = FlowLoader.load(this, profile)
            val flow = if (oneRow != null) {
                Flow(oneRow)
            } else {
                FlowPrefs.apply(this, profile, Flow(loaded.events + taught))
            }
            if (flow.isEmpty) {
                log("الأوتوبايليت مفعّل بس مفيش خطوات جاهزة في البروفايل")
                return
            }
            runAccountId = runAccount
            runner = FlowRunner(
                context = this,
                flow = flow,
                state = FlowState(this, runAccount),
                monitorOnly = monitor,
                accountConfirmed = AccountStore.identityKnown(this),
                onlyEventId = null,
                stopWhenQueueEmpty = oneRow != null,
                // The other half of the same fact, said rather than inferred: a run of one picked row
                // was named, and its entry picture is the only thing that says the event is on the
                // screen; the autopilot's events were found by the sweep, which already matched each
                // entry at MatchThreshold.STEP before queueing it.
                recognisedBySweep = oneRow == null,
                onDirectFinished = {
                    // The picked row has had its run; the next unattended one is the normal flow.
                    BotConfigLoader.setRunEvent(this, "")
                    log("خلصت الجولة المختارة — رجعت للمسارات كلها")
                },
                // The ledger was wired only on the mode runner, so the loop that actually runs -
                // the autopilot - wrote nothing. It is the one place the numbers are worth having.
                onAttempt = { eventId, stepId, attempt, match, threshold, waitedMs, outcome, frames, how, colour ->
                    RunLedger.append(
                        this,
                        RunLedger.line(
                            System.currentTimeMillis(), eventId, stepId, attempt,
                            match, threshold, waitedMs, outcome, frames, how,
                            // Read per attempt, not once per run: these are the condition this
                            // attempt ran under. A stopped capture writing 0 is a fact, not an
                            // unknown, and it is what tells a missing step from a starved one.
                            fps = fps,
                            capW = frameWidth,
                            capH = frameHeight,
                            costMs = costMs,
                            // Which account this attempt was made on, and how well the placement agreed
                            // in colour. Both are read here because this is the only place the line is
                            // written; nothing downstream needs a new call.
                            acct = AccountStore.label(this, runAccount),
                            colour = colour,
                            // The frame's age when the runner reported this attempt, and the colour separation the look
                            // was accepted on. Two readings the runner hands over; this is their only reader.
                            age = RunLedger.lastAttemptAgeMs,
                            sep = RunLedger.lastAttemptSeparation,
                            // The mirror's rate, beside the rate the app actually works at.
                            cb = cbFps
                        )
                    )
                },
                onFailedStep = { eventId, stepId, screen, near, threshold, pressX, pressY ->
                    // The crop of the frame the step failed on, kept as a proposal. It is judged
                    // first by Recut - recognisable but under the line, and his press point still on
                    // the box - and nothing in the run reads it back: the picture he taught stays the
                    // picture that runs until he accepts a new one.
                    FailedFrame.note(
                        this, eventId, stepId, screen,
                        Recut.Box(near.x, near.y, near.width, near.height),
                        pressX, pressY, threshold, near.score
                    )
                },
                onEventStart = { eventId, screen ->
                    // The row's picture, one per event, replaced by each run. A write that fails
                    // leaves no file and the row simply has no picture - never a placeholder.
                    EventCover.save(this, runAccount, eventId, screen)
                },
                // Where the run is, for the record that has to outlive a kill.
                onPosition = { eventId, name, index, steps, stepId ->
                    noteRunPosition(eventId, name, index, steps, stepId)
                },
                loadTemplate = ::loadStepTemplate,
                log = { line -> log("flow: $line") }
            )
            flowRunner = runner
            // A run reads the popup gate on its first press, and the gate answers from the tree. The
            // slow cadence only walks while the game's page is in front, so a run that starts from our
            // own page has no walk behind it at all: it asks for one of its own.
            FishAccessibilityService.instance?.walkTreeNow()
            log("flow: ${flow.events.size} حدث، مراقبة=$monitor")
        }
        // A toggle flipped while the run is live applies on the next frame, not the next run.
        TapGate.monitorOnly = FlowPrefs.monitorOnly(this)
        monitorAtStart = TapGate.monitorOnly
        val live = flowRunner
        if (live != null && live.isAborted) {
            TapGate.close(live.status)
            return
        }
        TapGate.runActive = true
        // The shade says what the run is doing, not only that the screen is being read. Guarded by the
        // text and a second, so a stuck run posts once rather than every frame.
        postStatus()
        // Refreshed, not read once: after a rotation buildDisplay rebuilds at the new size and a
        // stale width makes every tap and the ticket guard use the wrong scale.
        flowScreenWidth = screenSizeCached().first
        flowScreenHeight = screenSizeCached().second
        runner.screenScale = if (bmp.width > 0) flowScreenWidth.toFloat() / bmp.width else 1f
        // The two axes are not shrunk by the same amount: the frame's width is rounded down to a
        // multiple of 16 and its height is not. One factor for both pressed lower than the control the
        // lower down the screen it was.
        runner.screenScaleY = if (bmp.height > 0) flowScreenHeight.toFloat() / bmp.height else 0f
        // The runner gets the monotonic clock: every duration it measures is an elapsed time, and
        // the gate it feeds stamps its last dispatch from the same clock. It used to get wall
        // clock here while the service stamped uptime millis, so the rate limit never fired.
        // The gap between the frames this app looked at, which is the one every slow-phone decision is
        // read from. arrivalGapMs stays on the liveness gate, which is asking about the capture.
        runner.captureGapMs = processedGapMs
        runner.onFrame(bmp, SystemClock.elapsedRealtime(), { x, y ->
            val service = FishAccessibilityService.instance
            // The gold-ticket guard sits in front of the touch itself, not in the flow: a run is
            // never the thing that decides whether a ticket may be spent.
            // With the frame's age, like the mode path: a picture from a second ago is not the screen
            // under his finger, and judged without it the guard read an old screen as the live one - it
            // refused a press that was fine when the button had moved, and waved through a purchase
            // button that was no longer there, which is the one thing it exists to stop.
            val age = if (frameAt > 0L) SystemClock.elapsedRealtime() - frameAt else 0L
            val verdict = TicketGuard.check(
                this, bmp, x, y, runner.screenScale, runner.screenScaleY,
                frameAgeMs = if (age > 0L) age else 0L
            )
            if (verdict.refused) {
                log("حماية التذاكر: ${verdict.reason}")
                LiveStatus.onRefusal(verdict.reason)
                // The kind he marked the picture with, so the runner's sentence names the right
                // thing: a ticket button and a purchase confirm are refused the same way and must not
                // be explained the same way. Empty when no picture was under the press.
                // Not substituted: an empty kind is the signal that there was no picture under the
                // press, and the runner has a sentence for exactly that. Filling in TICKET here made
                // the app blame a button it never saw.
                TapGate.lastTapRefusal = TicketGuard.lastRefusedKind(this)
                false
            } else if (service == null) {
                if (!flowTapRefused) {
                    flowTapRefused = true
                    log("صلاحية Accessibility مش مفعّلة — الأوتوبايليت مش هيدوس")
                }
                // The run cannot press anything without the service, and a silent false made it keep
                // matching until the step timed out and blamed its picture. Ends the run with the
                // sentence that names the missing service.
                runner.serviceGone()
            } else {
                // With the callback, like the mode path: a gesture the phone cancels (his finger during
                // it, the screen locking, another gesture starting) is only knowable from that callback,
                // and without it the press read as a dead tap - two of them stopped the run with «الشاشة
                // مش بتتغير بعد الدوس» and benched a row for a press that never left.
                service.tap(x, y, null) { ok -> runner.onGestureOutcome(ok) }
            }
        }, {
            // The flow ended: the queue is empty or the run stopped itself. Either way this is the run's last line,
            // and no verdict goes with it - this door cannot tell the two apart, and a stop that did not finish its
            // events is not a success.
            //
            // And the pick is cleared here too: a row he picked is one run however that run ended, and the
            // comment above the read promised exactly that. Writing "" twice is writing it once.
            BotConfigLoader.setRunEvent(this, "")
            // The same line the runner's own stop funnel writes, for the other ending: a run that walked
            // its queue to the end instead of stopping. The runner answers it once, so a run that stopped
            // and then reached this door does not say it twice.
            runner.pressLine().takeIf { it.isNotEmpty() }?.let { log(it) }
            markRunEnd(runner.status.ifBlank { "خلص" })
            // And the record is closed here, with the sentence the runner had in hand. This was the one
            // door that ended a run without closing it: abortRun, endMode and onDestroy all close, and
            // this one left it open for onDestroy to close with «الالتقاط وقف» - so a run that stopped
            // itself reached him as «آخر تشغيل: وقف — الالتقاط وقف», which says what the service did and
            // not why the run ended. The prefix comes off because the runner builds «وقفت: <reason>» and
            // the line already says «وقف — ». Closing twice is safe: LastRun.end answers with the record
            // it already closed when it is no longer open.
            // What the run did with every event it touched, read once and used three times. A run over a
            // selection plays several events and each can end differently; the page only ever said the
            // last one's sentence, so two of three could fail and it read like a clean finish. Empty for
            // a run of one event - its own sentence is already there.
            val summary = runner.sessionSummary()
            // Into the record, so the card's last-run line carries it after the service is gone. It goes
            // in as the reason of the one close this door makes: a second close would be answered with
            // the record it already closed, and the summary would be dropped on the floor.
            // The reason first, the summary after it: the two answer different questions - why it
            // stopped, and what happened to the events - and the summary alone took the sentence that
            // tells him what to do off the notification, the record and home's own line.
            val why = runner.status.removePrefix("وقفت: ").ifBlank { "خلص" }
            val line = if (summary.isEmpty()) why else why + " · " + summary
            closeRunRecord(line)
            // Reported and posted whether the run was a selection or one event. It sat inside `if (summary
            // .isNotEmpty())`, and summary is empty for a run of one event - so the one line a single-event run
            // ends with never reached the notification, and stopSelf followed at once, so no later frame posted
            // it either. The prefix is the mode doors' own: the shade reads «وقفت: …», which is what tells him
            // the run ended rather than stuck.
            ModeRun.report("وقفت: " + line)
            postStatus()
            // Said over the game for every run, not only a selection. The notification does not outlive
            // the service - a foreground notification is removed when the service is destroyed and
            // nothing here calls stopForeground to keep it - so the card's last-run line was the only
            // copy, and he had to open the app to read it. For one event the line is the reason alone,
            // which is what his first run needs; for a selection it is the reason and the counts.
            sayOverTheGame(if (summary.isEmpty()) why else why + " · " + runner.sessionSummary(short = true))
            stopSelf()
        }, frameAt, sample)
        flowStatus = runner.status
    }

    /**
     * Takes him into one mode, and only then, and only if he turned that mode's switch on, plays the
     * steps inside it. Every tap goes through the same gate and the same watchdogs as the autopilot,
     * and an unconfirmed account still stops everything before the first step.
     */
    private fun runMode(bmp: Bitmap, now: Long, frameAt: Long, sample: IntArray?) {
        // The switch, re-read on every frame of a mode run: a change he makes after the start always
        // wins, and with no change the start's decision stands - so a hand start still presses and an
        // automatic run still obeys «مراقبة فقط». Above the farm branch, so a farm inherits it.
        val monitorNow = FlowPrefs.monitorOnly(this)
        TapGate.monitorOnly =
            if (monitorNow != monitorPrefAtPathStart) monitorNow
            else (!handStartAtPath && monitorNow)
        monitorAtStart = TapGate.monitorOnly
        // A pick made while a mode or a farm is running is the same rule as the rest of the app: the
        // last pick wins, at pick time. Without this the request sat in memory, the running mode ended
        // by itself, ModeRun.finish cleared the request with it - and what he saw was «رايح <الوضع
        // التاني>» over a mode that ran to its end and then everything stopped. The guard on the two
        // runners is load-bearing: without it the first frame of a brand-new mode would close itself,
        // because pending is set then and the runner is still null.
        val next = ModeRun.pending()
        if (next != null && (modeRunner != null || farm != null)) {
            val nextIsRow = ModeRun.isRow()
            endMode("وقفت — اخترت حاجة تانية")
            if (nextIsRow) ModeRun.requestRow(next) else ModeRun.request(next)
            return
        }
        // A farm owns the loop from its first run to its stop: the mode's path is walked once, and
        // every round after that is the taught play sequence again, not a second trip through the
        // path. Handing the frame over here is what keeps runMode's single-pass body untouched.
        farm?.let { loop ->
            runFarm(loop, bmp, frameAt, sample)
            return
        }
        var runner = modeRunner
        if (runner == null) {
            val id = modeId ?: ModeRun.take() ?: return
            modeId = id
            val isRow = ModeRun.isRow()
            val entry = if (isRow) null else ModeCatalogue.entry(this, id)
            val row = if (isRow) EventRows.get(this, id) else null
            val title = row?.name ?: entry?.mode?.title ?: id
            // He started this run himself, so the row's auto switch does not get a say.
            val pathEvent = row?.forcedPathEvent ?: entry?.pathEvent
            if (pathEvent == null) {
                log("mode: مفيش مسار متعلم لـ$title — مش هبدأ")
                ModeRun.report("مفيش مسار لـ$title")
                endMode()
                return
            }
            if (!AccountStore.identityKnown(this)) {
                log("mode: الحساب مش معروف من الشاشة — مش هبدأ المسار")
                ModeRun.report("الحساب مش معروف من الشاشة — وقفت. علّم الحساب من «اللي البوت شايفه على الشاشة»")
                endMode()
                return
            }
            // Two of ModeGate's three halves, and not the third. Seven modes are not solo - Torch Battle, Guild
            // Wars, Fortress Feud, Team Dungeons, Team HBM, Arid Ruins, Challenge a Boss - and a replay there costs
            // other people, so the autopilot never takes one on its own. His own press is his choice and is not
            // refused: only a run the app started for itself is.
            //
            // The cadence half is the mode's own word from the profile, and it was the one half with nowhere to
            // come from: the gate has had AUTO and MANUAL, a stop sentence and a test since it was written, and the
            // catalogue carried no field to say which, so a mode with no counter - always on screen, and therefore
            // the mode this loop ran hardest - could never be marked his to start. It is read now, and blank still
            // means automatic, so no mode changes behaviour until the profile says the word.
            //
            // The window half is deliberately not wired. It needs minutes since midnight in the server's time and
            // the app only has device time, so wiring it would refuse a Torch Battle that is actually open whenever
            // the server day differs from his. windowOpen is passed as true for that reason: nothing here can
            // refuse on a window it cannot read.
            if (!ModeRun.handStarted) {
                val why = ModeGate.refuses(
                    party = entry?.mode?.party.orEmpty(),
                    windowOpen = true,
                    cadence = entry?.mode?.cadence.orEmpty()
                )
                if (why != null) {
                    log("mode: $title — ${why.line()}")
                    ModeRun.report(why.line())
                    endMode()
                    return
                }
            }
            // A run he started by hand is not a monitor run: pressing play means "run this", and a
            // monitor run presses nothing. His «مراقبة فقط» switch still governs the automatic path.
            TapGate.monitorOnly =
                if (ModeRun.handStarted) false
                else FlowPrefs.monitorOnly(this)
            monitorAtStart = TapGate.monitorOnly
            // Kept so the per-frame read below can tell a change he made from the decision this start
            // made: the switch was read once here and never again, so flipping it on during a mode or a
            // farm changed nothing and the bot kept pressing, and a hand start - which deliberately
            // forces it off - left the switch reading on while the app pressed.
            monitorPrefAtPathStart = FlowPrefs.monitorOnly(this)
            handStartAtPath = ModeRun.handStarted
            // A hand start presses, so the session has to be armed to press. autopilotEnabled is
            // config.autopilot (off by default), and FishAccessibilityService.tap refuses without
            // it: he pressed play, saw «رايح <name>», the bot walked the path and pressed nothing,
            // and every step died as a dead tap. Armed here rather than by an extra from the three
            // forMode starts: the identity teach also starts forMode and makes no ModeRun request,
            // so an armed session there would run the whole autopilot flow during a teach.
            if (ModeRun.handStarted) autopilotEnabled = true
            TapGate.runActive = true
            armRunClock()
            runner = buildModeRunner(pathEvent) { afterPath(id) }
            modeRunner = runner
            ModeRun.report("رايح $title")
            log("mode: بدأت المسار لـ$title")
        }
        val live = modeRunner ?: return
        if (live.isAborted) {
            TapGate.close(live.status)
            ModeRun.report(live.status)
            endMode()
            return
        }
        feed(live, bmp, frameAt, sample)
    }

    /** One frame to a live runner, and its own words back to the page. */
    private fun feed(runner: FlowRunner, bmp: Bitmap, frameAt: Long, sample: IntArray?) {
        TapGate.runActive = true
        // Refreshed, not read once: after a rotation buildDisplay rebuilds at the new size and a
        // stale width makes every tap and the ticket guard use the wrong scale.
        flowScreenWidth = screenSizeCached().first
        flowScreenHeight = screenSizeCached().second
        runner.screenScale = if (bmp.width > 0) flowScreenWidth.toFloat() / bmp.width else 1f
        // The two axes are not shrunk by the same amount: the frame's width is rounded down to a
        // multiple of 16 and its height is not. One factor for both pressed lower than the control the
        // lower down the screen it was.
        runner.screenScaleY = if (bmp.height > 0) flowScreenHeight.toFloat() / bmp.height else 0f
        runner.captureGapMs = processedGapMs
        runner.onFrame(bmp, SystemClock.elapsedRealtime(), tapFor(runner, bmp, frameAt), {}, frameAt, sample)
        flowStatus = runner.status
        ModeRun.report(runner.status)
    }

    /** The tap a mode run makes: through the ticket guard, and never without a live service. */
    // internal, not private, so a test can drive the guard-to-tap path end to end through the same
    // lambda a runner is built with. This is the one wire in the app where a break means the bot
    // presses nothing while the suite stays green; nothing outside the module gains access.
    internal fun tapFor(
        runner: FlowRunner,
        bmp: Bitmap,
        /** When this frame arrived. Zero when the caller does not know, which is "age unknown". */
        frameAt: Long = 0L
    ): (Float, Float) -> Boolean = { x, y ->
        val service = FishAccessibilityService.instance
        // He started this run by hand, and that changes nothing: a ticket is still not spent. The
        // frame's age goes with it: a picture from a second ago is not the screen under his finger.
        val age = if (frameAt > 0L) SystemClock.elapsedRealtime() - frameAt else 0L
        val verdict = TicketGuard.check(
            this, bmp, x, y, runner.screenScale, runner.screenScaleY,
            frameAgeMs = if (age > 0L) age else 0L
        )
        if (verdict.refused) {
            log("حماية التذاكر: ${verdict.reason}")
            LiveStatus.onRefusal(verdict.reason)
            TapGate.lastTapRefusal = TicketGuard.lastRefusedKind(this)
            false
        } else {
            // The callback carries the phone's answer back to the runner: the Boolean above says the gate cleared
            // the press and the gesture was dispatched, and whether it completed is a later fact that only this
            // callback knows.
            if (service == null) runner.serviceGone()
            else service.tap(x, y, null) { ok -> runner.onGestureOutcome(ok) }
        }
    }

    /** The path arrived. Only his own switch for this mode can let anything run inside it. */
    private fun afterPath(id: String) {
        val isRow = ModeRun.isRow()
        val entry = if (isRow) null else ModeCatalogue.entry(this, id)
        val row = if (isRow) EventRows.get(this, id) else null
        val title = row?.name ?: entry?.mode?.title ?: id
        // A mode he starts by hand still has an inside. playEvent answers null when autoPlay is off, and autoPlay is
        // about the app walking in on its own, not about whether the mode has steps - so a hand-started mode used to
        // walk him to the door and stop there. The switch is there now and it is still not the judge here: pressing
        // شغّل plays what is inside whether it is on or off, and the words on the page and in the toast say that.
        // A mode that holds farms plays them in turn, and its own play block is not what plays: the farm list is
        // the mode's content then. Asked before the play check below, because a mode made only of farms has no
        // play block of its own and would otherwise end here with «المسار بيوصلك وبس».
        val modeFarms = if (isRow) emptyList() else (entry?.farms ?: emptyList())
        if (entry != null && modeFarms.isNotEmpty()) {
            log("mode: $title — ${modeFarms.size} مزرعة، بمشي عليهم بالترتيب")
            startFarms(entry)
            return
        }
        val play = row?.forcedPlayEvent ?: entry?.playEvent
            ?: if (ModeRun.handStarted) entry?.playEventWhenHandStarted else null
        if (play == null) {
            log("mode: وصلت $title — المسار بيوصلك وبس")
            ModeRun.report("وصلت $title")
            endMode()
            return
        }
        log("mode: $title — التشغيل جوه اتفعّل، ببدأ الخطوات")
        ModeRun.report("جوه $title")
        // A mode with a runs rule repeats. A row he picked by hand does not: it is one run he asked
        // for, and the rule lives on the mode, not on the row.
        // The row's own block first: it is the one he set for that row, and it is the only way a row can farm at
        // all. A row that has none still runs once, and a mode keeps the rule the catalogue gives it.
        val runs = farmRuleFor(isRow, row?.runs ?: entry?.runs)
        if (runs != null) {
            startFarm(title, play, runs, entry, row)
            return
        }
        modeRunner = buildModeRunner(play) {
            ModeRun.report("خلص $title")
            endMode()
        }
    }

    /**
     * Starts the repeat loop: the taught play sequence, over and over, until the game says otherwise.
     *
     * The whole sequence is replayed every round because the runner is built from the same taught
     * event each time - the way in, the fight, the collecting, the way out - and the settle only
     * waits for the game to be back at the entry screen before the next one. Nothing here skips to
     * the entry screen, and nothing stops at the end of the fight: a round is the run he taught.
     */
    private fun startFarm(
        title: String,
        play: FlowEvent,
        rule: RunsRule,
        entry: ModeEntry?,
        row: EventRow? = null,
        bookSlot: String = "",
        farms: List<ModeFarm> = emptyList(),
        modeId: String = "",
        modeCeiling: Int = 0,
        farmIndex: Int = 0,
        farmCount: Int = 0,
        farmRowId: String = ""
    ) {
        val slot = bookSlot.ifBlank { play.id }
        val entryPicture = play.entry?.let { FlowLoader.openImage(this, it) }
        if (entryPicture == null) {
            // Every decision in the loop is read from this picture: "the game is offering it again" and
            // "it is not back at the screen". A loop without it would decide on a question it cannot ask,
            // and the first frame would read as "not offered" - which is the app stating something about
            // his game that it has not seen.
            log("farm: $title — مفيش صورة دخول، مش هبدأ")
            ModeRun.report("مش هعمل لفة من غير صورة الدخول — علّم الوضع تاني")
            endMode()
            return
        }
        val usedUp = usedUpPathOf(row, entry)?.let { FlowLoader.openImage(this, it) }
        val loop = Farm(
            title, play, rule, entryPicture, usedUp, entry?.pathEvent,
            bookSlot = slot, farms = farms, modeId = modeId, modeCeiling = modeCeiling,
            farmIndex = farmIndex, farmCount = farmCount, farmRowId = farmRowId
        )
        // The ceiling and the hour survive a restart: they are what bounds a loop that spends his
        // attempts, and a number that resets whenever the OS kills the app bounds nothing.
        // Wall clock, not elapsedRealtime: the book is kept per calendar day and its hour is compared
        // against a number that has to survive a reboot. elapsedRealtime is time since boot, so the
        // day key rolled over every 24 hours of uptime and a reboot made a live hour read as spent -
        // which is how a mode stopped running for the rest of the day with «لفة النهارده خلصت».
        // Everything in-memory in this loop (settleUntil, the deadline) stays on elapsedRealtime.
        val now = System.currentTimeMillis()
        // One value for the ceiling, the one the loop and the writer use: read as rule.ceiling, a stored
        // 0 refused with «0/0» because 0 >= 0, and a stored 5000 never refused while the loop stopped at
        // 100 and every line printed /5000.
        val ceiling = rule.ceilingUsed()
        // The run's own account, the same one countRunMinutes holds: the ceiling is one account's day.
        // The day the app is on, not the calendar date of this instant: the ceiling, the marks and the report have to
        // name one day, and with the hour set the two are not the same.
        //
        // And the day the WRITER used, which is the day the window started: a window begun at 23:50 files its rounds
        // under yesterday, so reading only today's key found nothing after the boundary passed, handed back a fresh
        // book, and spent the ceiling twice in one night - the one thing this book exists to prevent. The old book is
        // adopted only while it is still inside its own budget, because resume keeps the run count after the window
        // is over and adopting it then would swallow today's ceiling instead.
        val hour = com.fishbot.record.FlowPrefs.dayStartHour(this)
        val todayKey = com.fishbot.record.TodaySource.dayKey(this)
        val yesterdayKey = com.fishbot.record.PlayBudget.dayKeyAt(now - 24L * 60L * 60L * 1000L, hour)
        val live = FarmBook.adopt(
            FarmBook.read(this, slot, runAccountId, todayKey),
            FarmBook.read(this, slot, runAccountId, yesterdayKey),
            now, rule.budgetMs
        )
        val book = FarmBook.resume(live, now, ceiling, rule.budgetMs)
        if (book.runs >= ceiling) {
            // The app's own ceiling and its own count, and nothing about the game's day. «لفة النهارده
            // خلصت» claimed the game had nothing left today, which the app never read, and the number
            // in the brackets was his safety ceiling presented as the game's cap - the one thing
            // RepeatRule's own KDoc says this field must never be. StopWhy made the same correction for
            // «المحاولات خلصت» and it never reached this line. The same words in the log and the report,
            // so the two cannot disagree.
            // The ceiling is the day's own (FarmBook.key carries the calendar date), so the one thing that
            // is true after it is reached is that it comes back tomorrow: pressing start again today meets
            // the same check, and no screen in the app can write a ceiling - EventRows.setRuns has no
            // caller. The old advice named a control that does not exist, which is the defect StopWhy's
            // own hint was corrected for.
            val ceilingLine =
                "خلصت السقف بتاع التطبيق: ${book.runs}/$ceiling لفة — السقف بتاع النهارده، وبيرجع من الأول بكرة"
            log("farm: $title — $ceilingLine")
            ModeRun.report(ceilingLine)
            // The reason reaches the record through endMode, in the words the in-memory ceiling already
            // uses (RepeatRule.next returns StopWhy.SAFETY_CEILING for it), with both numbers and the
            // base: his ceiling, not the game's attempts.
            val ceilingWhy = StopWhy.SAFETY_CEILING.line() + " (${book.runs}/$ceiling)"
            val recorded = endMode(ceilingWhy)
            if (!recorded) {
                // Nothing to close - the restart path, where the run that died was reconciled at start
                // and no runner has been built yet. The stop is written as its own kind of line rather
                // than as an end, which would close the previous round's begin.
                // The run's own account, not whichever one is active at the door: the ceiling this line
                // reports was read with runAccountId, and naming another account here says the ceiling
                // closed on a run that never reached it.
                RunLedger.day(
                    this, System.currentTimeMillis(), ceilingWhy,
                    if (runAccountId.isBlank()) AccountStore.activeLabel(this)
                    else AccountStore.label(this, runAccountId)
                )
            }
            return
        }
        loop.runsDone = book.runs
        loop.startedAt = book.startedAt
        farm = loop
        ModeRun.report("لفة ${book.runs + 1}/$ceiling")
        modeRunner = buildModeRunner(play) { afterFarmRun() }
        log(
            "farm: $title — حتى $ceiling لفة أو ${rule.budgetMs / 60_000} دقيقة، " +
                "صورة الدخول=${if (entryPicture != null) "موجودة" else "مش موجودة"}، " +
                "صورة الخلاص=${if (usedUp != null) "موجودة" else "مش موجودة"}"
        )
    }

    /**
     * Starts the next farm of a mode that holds several, or says why there is none.
     *
     * The turn is arithmetic and lives in FarmTurn; this is the part that reads the books and loads the row. A farm
     * whose row is not on the phone is skipped, not played and not a failure at that point - the modes page names it,
     * so the skip is visible where he can act on it. A mode whose farms have all had their rounds today ends with the
     * day's ceiling, and one whose farms are all missing says so in its own words, because those are two different
     * facts about his phone and one sentence for both would be a sentence he cannot use.
     */
    private fun startFarms(entry: ModeEntry) {
        val farms = entry.farms
        if (farms.isEmpty()) return
        val title = entry.mode.title
        val modeId = entry.mode.id
        val now = System.currentTimeMillis()
        val hour = com.fishbot.record.FlowPrefs.dayStartHour(this)
        val todayKey = com.fishbot.record.TodaySource.dayKey(this)
        val yesterdayKey = com.fishbot.record.PlayBudget.dayKeyAt(now - 24L * 60L * 60L * 1000L, hour)
        // Each farm's own count for the day, through the one reader both askers use.
        fun done(rowId: String): Int {
            val farm = farms.firstOrNull { it.rowId == rowId } ?: return 0
            return farmRoundsToday(modeId, farm, entry, now, todayKey, yesterdayKey)
        }
        val modeCeiling = entry.runs?.ceilingUsed() ?: ModeFarm.DEFAULT_FARM_CEILING
        val total = FarmTurn.total(farms, ::done)
        if (FarmTurn.modeClosed(total, modeCeiling)) {
            val line = "خلص سقف الوضع: $total/$modeCeiling لفة على كل المزارع — بيرجع من الأول بكرة"
            log("farm: $title — $line")
            ModeRun.report(line)
            endMode(StopWhy.SAFETY_CEILING.line() + " ($total/$modeCeiling)")
            return
        }
        val skip = HashSet<String>()
        var farm: ModeFarm? = null
        var row: EventRow? = null
        while (true) {
            val candidate = FarmTurn.inTurn(farms, ::done) { it in skip } ?: break
            val loaded = EventRows.get(this, candidate.rowId)
            if (loaded != null && loaded.forcedPlayEvent != null) {
                farm = candidate
                row = loaded
                break
            }
            skip.add(candidate.rowId)
        }
        val chosen = farm
        val chosenRow = row
        if (chosen == null || chosenRow == null) {
            val line = if (FarmTurn.allDone(farms, ::done)) {
                "كل مزارع $title خلصت النهارده — بيرجعوا من الأول بكرة"
            } else {
                "مفيش مزرعة تشتغل — اللي في الوضع مش موجود على الموبايل"
            }
            log("farm: $title — $line")
            ModeRun.report(line)
            endMode(StopWhy.SAFETY_CEILING.line())
            return
        }
        val index = farms.indexOfFirst { it.rowId == chosen.rowId }
        ModeRun.report("مزرعة ${index + 1}/${farms.size} — ${chosenRow.name}")
        log(
            "farm: $title — مزرعة ${index + 1}/${farms.size} (${chosenRow.name})، حتى ${chosen.ceiling} لفة، " +
                "و${total}/${modeCeiling} للوضع"
        )
        startFarm(
            chosenRow.name, chosenRow.forcedPlayEvent!!, ModeCatalogue.farmRule(entry, chosen), entry, chosenRow,
            bookSlot = FarmBook.farmSlot(modeId, chosen.rowId),
            farms = farms, modeId = modeId, modeCeiling = modeCeiling,
            farmIndex = index, farmCount = farms.size, farmRowId = chosen.rowId
        )
    }

    /**
     * One round is over. The next one waits for the game to come back to its entry screen.
     *
     * endMode is deliberately not called here: it closes the tap gate and puts the autopilot back to
     * the config switch, and a loop that called it between rounds would run every round after the
     * first with the gate shut.
     */
    private fun afterFarmRun() {
        val loop = farm ?: run { endMode(); return }
        loop.runsDone++
        // Written before the settle, so a kill during the settle cannot reopen the ceiling.
        // And keyed by the day the window STARTED, not the day of this write. A farm that began at
        // 23:50 and finished a round at 00:05 wrote that round under the new day, so the next morning's
        // first start found its ceiling already spent and the line that says «بيرجع من الأول بكرة» was
        // false. loop.startedAt is never zero - resume returns now when it is, and startFarm takes it
        // from the book - so the key stays valid.
        FarmBook.write(
            this, loop.bookSlot, runAccountId,
            FarmBook.Stored(loop.runsDone, loop.startedAt),
            // The day the window STARTED, on the app's own boundary - not today's key, which would reopen the bug this
            // key order exists to close: a farm begun at 23:50 writing its 00:05 round under the new day.
            com.fishbot.record.PlayBudget.dayKeyAt(
                loop.startedAt, com.fishbot.record.FlowPrefs.dayStartHour(this)
            )
        )
        // A new run gets its own walk back, and this is where a run ends - the one door every ending passes
        // through, clean or not. It was cleared in the `Again` branch instead, which is taken only when the entry
        // screen is already there: a farm whose runs each end on a reward or results screen - the case the walk
        // exists for - never reached it, so its second run met END_UNKNOWN with the flag still set and the farm
        // stopped at 2 of 30 with «اللعبة مش عند شاشة الوضع». A walk that does not bring the screen back does not
        // come through here, so clearing it here cannot loop: one walk per run, and a walk that fails still ends
        // the farm on the next attempt.
        loop.reentered = false
        // The loop owns the next runner; leaving this one in place would feed a finished runner for
        // ever and no round would ever start.
        modeRunner = null
        loop.settling = true
        loop.settleFrames = 0
        loop.settleUntil = SystemClock.elapsedRealtime() + loop.rule.settleMs
        ModeRun.report("خلصت لفة ${loop.runsDone} — بستنى اللعبة ترجع لشاشة الحدث")
        log("farm: run ${loop.runsDone} done, settling for ${loop.rule.settleMs}ms")
    }

    /**
     * One farm's rounds today, read the way both askers must read it.
     *
     * Today's book, yesterday's adopted while it is still inside its own budget, and resume keeping the count when
     * the hour has run out. FarmBook.adopt exists for exactly this: the write keys the book by the day the window
     * started, so a farm begun at 23:50 files its 00:05 round under yesterday. Reading only today's key after the
     * boundary passed found nothing - so a farm whose book sat under yesterday read as zero to one asker and as its
     * carried count to the other, looked like the fewest-rounds farm, took the turn, and was ended and restarted on
     * the same round with its settle and its session count thrown away.
     *
     * One function, so the two askers cannot disagree again.
     */
    private fun farmRoundsToday(
        modeId: String,
        farm: ModeFarm,
        entry: ModeEntry,
        now: Long,
        todayKey: String,
        yesterdayKey: String
    ): Int {
        val slot = FarmBook.farmSlot(modeId, farm.rowId)
        val rule = ModeCatalogue.farmRule(entry, farm)
        val live = FarmBook.adopt(
            FarmBook.read(this, slot, runAccountId, todayKey),
            FarmBook.read(this, slot, runAccountId, yesterdayKey),
            now, rule.budgetMs
        )
        return FarmBook.resume(live, now, rule.ceilingUsed(), rule.budgetMs).runs
    }

    /**
     * Whether the next round belongs to a different farm.
     *
     * The current farm's count is this session's, already written; every other farm's is read from its own book for
     * the day, the same way the turn read it when the mode started. FarmTurn answers with the fewest rounds, so this
     * is the same question the mode asked at its start - asked again after every round, which is what makes the turn
     * a turn rather than the first farm's turn for ever.
     */
    private fun nextFarmIsAnother(loop: Farm): Boolean {
        if (loop.farms.isEmpty() || loop.farmRowId.isBlank() || loop.modeId.isBlank()) return false
        val now = System.currentTimeMillis()
        val hour = com.fishbot.record.FlowPrefs.dayStartHour(this)
        val todayKey = com.fishbot.record.TodaySource.dayKey(this)
        val yesterdayKey = com.fishbot.record.PlayBudget.dayKeyAt(now - 24L * 60L * 60L * 1000L, hour)
        // The mode as it is on disk now, so the farm rule and its ceiling are the same numbers startFarms used.
        val entry = ModeCatalogue.entry(this, loop.modeId) ?: return false
        fun done(rowId: String): Int {
            // The current farm's count is this session's, already written; every other farm is read the way
            // startFarms reads it - adopt and resume, never today's key alone.
            if (rowId == loop.farmRowId) return loop.runsDone
            val farm = loop.farms.firstOrNull { it.rowId == rowId } ?: return 0
            return farmRoundsToday(loop.modeId, farm, entry, now, todayKey, yesterdayKey)
        }
        // The same filter startFarms applies, not a narrower one. A farm whose row is on the phone but holds no
        // steps inside it is skipped by startFarms and looked playable here - so the turn claimed a farm the mode
        // would skip, the round ended, startFarms picked it again, and every round printed «الدور على مزرعة تانية»
        // while nothing changed: a false sentence and a full rebuild per round.
        fun missing(rowId: String): Boolean {
            val row = EventRows.get(this, rowId) ?: return true
            return row.forcedPlayEvent == null
        }
        val next = FarmTurn.inTurn(loop.farms, ::done, ::missing) ?: return false
        return next.rowId != loop.farmRowId
    }

    /**
     * The one Screen the farm's settle check reads a frame through. See [runFarm].
     *
     * Nothing may hold it past the frame it was bound to: the capture reuses one scratch bitmap, so the
     * pixels underneath change without the object changing.
     */
    private var settleLook: TemplateMatcher.Screen? = null

    /**
     * One frame of the settle: is the game offering this mode again?
     *
     * Three signals, all booleans, and the rule decides - never a count read off the screen. The
     * question is only asked when the screen says something (the entry picture is back, the used-up
     * state is there, or a purchase is being offered) or when the settle has run out of time; asking
     * it on every frame of a results screen would answer "not offered" the instant a run ended.
     */
    private fun runFarm(loop: Farm, bmp: Bitmap, frameAt: Long, sample: IntArray?) {
        val live = modeRunner
        if (live != null) {
            if (live.isAborted) {
                TapGate.close(live.status)
                ModeRun.report(live.status)
                endFarm()
                endMode()
                return
            }
            feed(live, bmp, frameAt, sample)
            return
        }
        if (!loop.settling) return
        // The frame is read through one Screen, rebound rather than rebuilt. The settle check runs on
        // every frame of a farm between rounds - the entry picture, the used-up picture, and nothing else
        // - and a new Screen per frame allocates the frame's brightness array and walks every pixel of it
        // twice, on a farm that runs for hours. rebind keeps the arrays and replaces only what they hold;
        // it clears the read flag, the lattice and the edges, so nothing from the last frame survives.
        val screen = settleLook?.also { it.rebind(bmp) } ?: TemplateMatcher.Screen(bmp).also { settleLook = it }
        // The ladder is off on most of these frames, and that is most of the cost of the settle.
        //
        // `findTolerant` with its default tries the picture's own size and then six guessed ones, and
        // each of those is a full walk of the frame: a 44-pixel picture on the 180x400 grid is eleven
        // thousand placements of a 22x22 patch at the largest guess, five million cell reads, and the
        // smaller guesses are not much cheaper. The settle asked for that twice, entry picture and
        // used-up picture, on every frame it got. It gets one frame a second (nothing is live while it
        // settles, so the capture is on the idle cadence), which is still fourteen full searches a
        // second - a hundred and ten of them for one eight-second settle - to answer "is the game back
        // at its screen".
        //
        // The guesses exist for a picture taught on another phone's capture. A farm's pictures were
        // taught on the phone running it, so the size in hand is the size to look for; the ladder runs
        // on the first two frames of a settle and then every third one - three seconds at the settle's
        // own cadence - so a picture that really is at another size is still seen well inside the
        // settle's deadline, and the ordinary case is answered on the frame the picture appears.
        val deep = loop.settleFrames < 2 || loop.settleFrames % 3 == 0
        loop.settleFrames++
        val stillOffered = loop.entryPicture?.let {
            TemplateMatcher.findTolerant(screen, it, MatchThreshold.STEP, fullSearch = deep) != null
        } ?: false
        val usedUpSeen = loop.usedUpPicture?.let {
            TemplateMatcher.findTolerant(screen, it, MatchThreshold.STEP, fullSearch = deep) != null
        } ?: false
        val purchaseSeen = purchaseOnScreen()
        val deadlinePassed = SystemClock.elapsedRealtime() >= loop.settleUntil
        if (!stillOffered && !usedUpSeen && !purchaseSeen && !deadlinePassed) {
            ModeRun.report("بستنى اللعبة ترجع لشاشة الحدث")
            return
        }
        val verdict = RepeatRule.next(
            runsDone = loop.runsDone,
            rule = loop.rule,
            stillOffered = stillOffered,
            usedUpSeen = usedUpSeen,
            purchaseSeen = purchaseSeen,
            // The hour's own clock: startedAt is wall clock now, so the difference has to be too.
            elapsedMs = System.currentTimeMillis() - loop.startedAt
        )
        when (verdict) {
            is Repeat.Again -> {
                loop.settling = false
                // The turn is asked before every round, not only when a farm ends. A farm runs to its own ceiling
                // before it hands over, and both ceilings default to thirty - so asking only at the end gave the
                // first farm the whole mode's ceiling and left the rest on zero. Asked here, the farm with the
                // fewest rounds takes the next one and the day is shared.
                if (nextFarmIsAnother(loop)) {
                    log("farm: ${loop.title} — الدور على مزرعة تانية")
                    ModeRun.report("الدور على المزرعة اللي بعدها")
                    val mode = ModeCatalogue.entry(this, loop.modeId)
                    if (mode != null) {
                        endFarm()
                        startFarms(mode)
                        return
                    }
                }
                ModeRun.report("لفة ${verdict.run}/${loop.rule.ceilingUsed()}")
                modeRunner = buildModeRunner(loop.play) { afterFarmRun() }
            }
            is Repeat.Stop -> {
                // The game ended the run somewhere other than the mode's screen - a reward, a level-up, a
                // results page. That is not the farm being over, so the first one walks the path back to
                // the mode instead of stopping. The walk presses taught steps on a screen the bot did not
                // expect, which is bounded by the step's own threshold, the dead-tap ladder and the ticket
                // guard; one extra walk is cheap next to the rest of his attempts.
                if (verdict.why == StopWhy.END_UNKNOWN && !loop.reentered) {
                    val back = loop.path
                    if (back != null) {
                        loop.reentered = true
                        loop.settling = false
                        log("farm: مش عند شاشة الوضع — بمشي المسار تاني")
                        ModeRun.report("اللعبة مش عند شاشة الوضع — بمشي المسار")
                        modeRunner = buildModeRunner(back) {
                            // A walk back is not a run: nothing is counted, and the loop goes back to
                            // waiting for the entry screen exactly as it does between two runs.
                            modeRunner = null
                            loop.settling = true
                            loop.settleFrames = 0
                            loop.settleUntil = SystemClock.elapsedRealtime() + loop.rule.settleMs
                            ModeRun.report("رجعت للمسار — بستنى الشاشة")
                        }
                        return
                    }
                }
                // The frame it gave up on is kept, with the row or the mode, so the app can ask him
                // «دي شاشة الخلاص؟» instead of ending every farm with «اللعبة مش رجعت لشاشة الوضع».
                // Nothing is written to the row or the mode until he says yes: this is the question,
                // not the answer, and a no leaves the farm's ending exactly as it is.
                if (verdict.why == StopWhy.END_UNKNOWN) {
                    val running = ModeRun.running
                    val wasRow = ModeRun.isRow()
                    val rowId = if (wasRow) running else null
                    val modeId = if (wasRow) null else (running ?: modeId)
                    com.fishbot.record.DrainedFrame.note(
                        this, bmp, rowId, modeId, System.currentTimeMillis()
                    )
                }
                // A farm inside a mode that holds several: when this one has spent its own ceiling, or the game is
                // out of attempts for it, the mode moves to the next farm rather than ending - that is what makes a
                // mode a turn of event sets. Every other ending ends the mode, because they are about the phone or
                // about the game, not about this farm having had its rounds.
                if (loop.farms.isNotEmpty() && loop.modeId.isNotBlank() &&
                    (verdict.why == StopWhy.SAFETY_CEILING || verdict.why == StopWhy.ATTEMPTS_GONE)
                ) {
                    val mode = ModeCatalogue.entry(this, loop.modeId)
                    if (mode != null) {
                        log("farm: ${loop.title} خلص — بمشي على المزرعة اللي بعدها")
                        ModeRun.report("خلصت ${loop.title} — بمشي على المزرعة اللي بعدها")
                        endFarm()
                        startFarms(mode)
                        return
                    }
                }
                // A clean stop: said, then ended. It never goes through abort(), which is what writes
                // the event's failure streak - the game running out of entries is not a broken row.
                log("farm: stop — ${verdict.why.line()}")
                ModeRun.report(verdict.why.line())
                endFarm()
                endMode()
            }
        }
    }

    /** Lets the loop's two pictures go. Nothing reads them once the loop is over. */
    private fun endFarm() {
        val loop = farm ?: return
        farm = null
        loop.entryPicture?.recycle()
        loop.usedUpPicture?.recycle()
    }

    /**
     * Is a purchase being offered on the screen in front of us?
     *
     * One line on purpose: the words live in PopupGate, which is the engine track's file, so a
     * signature that moves is a one-line fix here rather than a change to the loop. A stale tree, or
     * one that belongs to another app, answers false - a word on a chat notification is not a
     * purchase on the game's screen.
     */
    private fun purchaseOnScreen(): Boolean {
        // One read of the tree for both halves: the freshness and package check and the words below are two
        // facts about one screen, and two accessors are two moments. A walk landing between them judged a
        // purchase sheet by another screen's nodes - the direction that costs him is the sheet's words read
        // off a tree that no longer holds them, and the run carries on to the button the guard is second to.
        val tree = TreeSnapshot.taken()
        return treeIsTheGames(tree) && PopupGate.purchaseOffered(tree.nodes)
    }

    /**
     * The mode's used-up picture, or null when he has not confirmed one yet.
     *
     * [ModeEntry.drainedFrame] belongs to the teaching track; this is the one place it is spelled,
     * so a rename is one line here.
     */
    private fun usedUpPathOf(row: EventRow?, entry: ModeEntry?): String? = usedUpPath(row, entry)

    /**
     * The tree in hand is fresh and is the game's - the same condition the runner refuses to act
     * without, repeated here because that one is private to it.
     */
    private fun treeIsTheGames(tree: TreeSnapshot.Snap, maxAgeMs: Long = 2_000L): Boolean {
        if (tree.nodes.isEmpty() || tree.atUp <= 0L) return false
        // The monotonic clock, like the tree's own label check and the runner's: a duration, not a date.
        if (android.os.SystemClock.elapsedRealtime() - tree.atUp > maxAgeMs) return false
        // Asked the way the runner asks it: the game is a family, not the one id the profile names
        // first, and a package nothing can identify is allowed rather than refused - a wrong refusal
        // costs the purchase sheet, and "cannot tell" must never block.
        val pkg = tree.pkg
        if (pkg.isEmpty()) return true
        return runCatching { AutoRecord.isTheGamePackage(this, pkg) }.getOrDefault(true)
    }

    private fun buildModeRunner(event: FlowEvent?, done: () -> Unit): FlowRunner? {
        // The account this mode is for, read once beside the rest of what the runner is given: the
        // resolver may switch the active account mid-run, and everything this run writes - day state,
        // ledger lines, covers - has to name the account it started on.
        val runAccount = com.fishbot.store.AccountStore.active(this)
        if (event == null) {
            endMode()
            return null
        }
        // Same as the flow run: a mode run and a farm round both start here, and both read the tree on
        // their first press.
        FishAccessibilityService.instance?.walkTreeNow()
        runAccountId = runAccount
        return FlowRunner(
            context = this,
            flow = Flow(emptyList()),
            state = FlowState(this, runAccount),
            monitorOnly = TapGate.monitorOnly,
            accountConfirmed = AccountStore.identityKnown(this),
            onlyEventId = null,
            directEvent = event,
            onDirectFinished = done,
            onStepScore = { eventId, stepId, score ->
                if (ScoreNotes.note(this, eventId, stepId, score)) {
                    log("mode: $stepId بقت خطوة هشة (درجة $score)")
                    ModeRun.report("خطوة هشة: $stepId")
                }
            },
            // The ledger is written, never read: it is what makes a threshold arguable later.
            onAttempt = { eventId, stepId, attempt, match, threshold, waitedMs, outcome, frames, how, colour ->
                RunLedger.append(
                    this,
                    RunLedger.line(
                        System.currentTimeMillis(), eventId, stepId, attempt,
                        match, threshold, waitedMs, outcome, frames, how,
                        fps = fps,
                        capW = frameWidth,
                        capH = frameHeight,
                        costMs = costMs,
                        acct = AccountStore.label(this, runAccount),
                        colour = colour,
                        // The frame's age when the runner reported this attempt, and the colour separation the look was
                        // accepted on. Two readings the runner hands over; this is their only reader.
                        age = RunLedger.lastAttemptAgeMs,
                        sep = RunLedger.lastAttemptSeparation,
                        cb = cbFps
                    )
                )
            },
            onFailedStep = { eventId, stepId, screen, near, threshold, pressX, pressY ->
                FailedFrame.note(
                    this, eventId, stepId, screen,
                    Recut.Box(near.x, near.y, near.width, near.height),
                    pressX, pressY, threshold, near.score
                )
            },
            onPosition = { eventId, name, index, steps, stepId ->
                noteRunPosition(eventId, name, index, steps, stepId)
            },
            loadTemplate = ::loadStepTemplate,
            log = { line -> log("mode: $line") }
        )
    }

    /**
     * The run's position, written where a kill cannot take it.
     *
     * The first position of a run begins the record; every one after it moves the record's step. Both are
     * cheap: begin commits once, and the moves are posted to the store's own worker, so a slow frame never
     * becomes a disk write on the capture thread.
     */
    /**
     * What kind of run this was, frozen where the run's own state is decided.
     *
     * The seam cannot ask TapGate.monitorOnly at its own end: TapGate.close sets monitorOnly = true
     * (Safety.kt:370-374) because that flag means "the gate is shut", not "this was a monitor run" - and
     * the gate is always shut before the record closes, so every ordinary run's end seam carried
     * pass=monitor, the two seams of one run disagreed, and the header printed «runs begun 1 · ended 0 ·
     * unaccounted 1 · passes 1» on a clean run: the alarm that block was rewritten to silence, inverted.
     */
    @Volatile
    private var monitorAtStart = false

    /**
     * The word a run seam carries when the run is a dry pass rather than a run: "monitor", "rehearsal", "".
     *
     * The event line has carried this since eventPresses and the run seam did not, so a row review wrote
     * the same begin and end as a real run: «runs begun 3 · ended 3» for a day with one run and two
     * reviews, and his real presses divided across three runs, two of which cannot press. Read from the
     * same two facts the runner reads - the gate's monitor flag, and the row's own rehearsal flag, which
     * the runner holds because it read it when the run started.
     *
     * The killed seam does not get it: an interrupted review is not a completed review.
     */
    private fun runPassWord(): String = when {
        monitorAtStart -> "monitor"
        (modeRunner ?: flowRunner)?.isRehearsal == true -> "rehearsal"
        else -> ""
    }

    private fun noteRunPosition(
        eventId: String,
        name: String,
        index: Int,
        steps: Int,
        stepId: String
    ) {
        val now = System.currentTimeMillis()
        if (runRecordId.isEmpty()) {
            runRecordId = "run-$now"
            val account = runCatching { AccountStore.activeLabel(this) }.getOrDefault("")
            // The id as well as the label: the label is what the sentence reads, and the id is the key
            // the minutes are written under - see LastRun.Record.accountId.
            val accountId = runCatching { AccountStore.active(this) }.getOrDefault("")
            LastRun.begin(this, runRecordId, now, account, accountId, eventId, name, steps, stepId)
            // The account the run is playing for, on the seam as well: the attempts of a run name it and
            // its two seams did not, so every run was split across two blocks of the same report - its
            // presses and events under his account, its begin and end under «بدون حساب» - and the run
            // count could not be divided by account at all.
            RunLedger.boundary(
                this, now, runRecordId, RunLedger.BOUNDARY_START, name, stepId, "",
                acct = if (runAccountId.isBlank()) account else AccountStore.label(this, runAccountId),
                pass = runPassWord()
            )
            log("سجل التشغيل بدأ: $name خطوة ${index + 1} من $steps")
            return
        }
        LastRun.atStep(this, index, steps, stepId)
    }

    /**
     * Closes the run's record, with the reason it ended for.
     *
     * Called from every path that ends a run, and safe to call twice: the store keeps the first ending,
     * because the teardown that follows a clean stop must not overwrite the reason the run actually
     * stopped for.
     */
    /**
     * Closes the run's record with the reason it stopped for, and says whether there was one to close.
     *
     * False is not a failure: a mode that never armed a run has nothing to close, and so does the
     * ceiling gate on a restart, where the run that died was already reconciled at start.
     */
    private fun closeRunRecord(reason: String): Boolean {
        // The field is the flag: a run that has been closed once is not closed again. It used to be
        // cleared only after the seam was written, so a second caller - onDestroy after abortRun -
        // found the record already closed, got it back from LastRun.end rather than null, and wrote a
        // second end seam with the same run id. The report counted two endings for one run, and the
        // disagreement line that exists to flag a real fault fired on every ordinary stop.
        if (runRecordId.isEmpty()) return false
        val now = System.currentTimeMillis()
        // Both pauses travel with the close: the record is the only thing a killed run leaves, and the
        // runner that holds the two numbers is let go right after this. The mode's runner first, for the
        // reason countRunMinutes gives: the mode is the run this close is about when both are alive.
        val runner = modeRunner ?: flowRunner
        val closed = LastRun.end(
            this, now, reason,
            awayMs = runner?.awaySoFar() ?: 0L,
            teachMs = runner?.teachSoFar() ?: 0L
        ) ?: return false
        // Read before the reset below clears it: the seam further down needs the word, and the reset
        // exists so the next session cannot inherit this one's.
        val passWord = runPassWord()
        runRecordId = ""
        // The word goes with the record it described, so a second session cannot inherit the first one's.
        monitorAtStart = false
        // And the mark goes with it, so onDestroy's own markRunEnd returns at its first line instead of
        // overwriting the reason he stopped for with «وقف التسجيل».
        runMarked = false
        RunLedger.boundary(
            this, now, closed.id, RunLedger.BOUNDARY_END, closed.eventName, closed.stepId, reason,
            // The phone's temperature as the run closes, not as it began: the begin seam already carries
            // one, and a run that heats up twenty minutes in showed only its coolest reading.
            temp = RunLedger.batteryTemp(this),
            // The account the run played for, the same expression the killed seam uses: the record carries
            // it, and a seam without it puts the end of a run in a different block from its own attempts.
            acct = if (closed.accountId.isBlank()) "" else AccountStore.label(this, closed.accountId),
            // What the run cost him, on the line that closes it: the presses that left the app while it
            // was running, which is the number he asks for and the one nothing wrote down.
            presses = TapGate.dispatched,
            // The same word the begin carried, from the same two facts: a review's two seams must agree,
            // or the run reads as half a review and half a run.
            // monitorAtStart, not TapGate.monitorOnly: by this line the gate has been closed and its
            // monitor flag means "shut", not "monitor run". The rehearsal half is a runner field and does
            // not move when the gate closes.
            pass = passWord,
            // Every refusal is a near-miss on a ticket, and until this line he could see the last one but
            // not whether it happened once tonight or fifty times - the same question presses answers,
            // answered in the same place.
            refusals = TapGate.ticketRefusals,
            // The runner's own three numbers, on the line that outlives it: without these the report could
            // say how many gestures left and not whether the bot asked for them, which is the question he
            // opens it to answer. Null when there is no runner in hand - a seam that has no count.
            asked = runner?.askedSoFar(),
            cancelled = runner?.cancelledSoFar()
        )
        LiveStatus.onLastRun(LastRun.line(closed))
        return true
    }

    /**
     * A mode or farm run ends here, whichever way it ended, with the reason it ended for.
     *
     * The reason used to be the constant «خلص المود» at every door, so a loop that stopped because it
     * reached its own ceiling closed as a clean finish: the card showed «تمام» over a loop that was
     * simply not running, and the one thing he needed - why it stopped - was the thing the record did
     * not carry. A teach that never armed a run writes nothing: the flag is the guard.
     */
    private fun endMode(why: String = ""): Boolean {
        // The reason the door already said, not the default it was thrown away for. Every door in the
        // mode path reports its own sentence through ModeRun.report and then calls endMode() with no
        // argument, and the argument is what the record and the ledger keep: a farm that stopped
        // because the round's time ran out said «وقت اللفة خلص» on the page and «خلص المود» in the
        // record, and a mode that fell over on a step said which step on the page and the default in
        // the record. The record and the ledger also disagreed inside one run, because one read
        // ModeRun.status and the other read the default.
        val said = ModeRun.status.removePrefix("وقفت: ").trim()
        val reason = why.ifBlank { said.ifBlank { "خلص المود" } }
        stopLine = reason
        postStatus()
        markRunEnd(reason)
        val recorded = closeRunRecord(reason)
        countRunMinutes()
        // The loop's pictures go with the loop, whatever ended it.
        endFarm()
        modeRunner = null
        modeId = null
        // The gate is closed with the reason, not only disarmed. The page reads TapGate.stopReason for
        // «وقفت: …» - why the last run stopped - and this door wrote nothing there: it set runActive
        // alone, so after a mode or a farm that finished its own path the page kept the PREVIOUS run's
        // reason under that word, a fault he had already dealt with, while the record, the ledger and
        // the notification all carried the real one. Nothing clears the field at the start of a hand
        // started mode either - the one clear is the autopilot switch being turned on - so the stale
        // sentence outlived the run it was about.
        //
        // close() also restores monitor-only, which is the rule it states for every stop path ("after
        // any stop the app must refuse touches until a run explicitly arms it again") and which this
        // door had been the exception to. Nothing after it presses: the runner is gone, and the paths
        // that do arm a run - the flow's per-frame read and the mode's own start - set the flag
        // themselves. The farm is not affected: it does not come through here between rounds, on
        // purpose, and says so at afterFarmRun.
        TapGate.close(reason)
        // The hand start armed the session; the switch he set is the one that governs from here.
        autopilotEnabled = config.autopilot
        ModeRun.finish()
        // A capture that existed only for this run does not outlive it.
        if (forMode) {
            forMode = false
            stopSelf()
        }
        return recorded
    }

    private fun loadStepTemplate(path: String): Bitmap? = FlowLoader.openImage(this, path)

    /**
     * Writes one frame into the app's own folder.
     *
     * One path on every Android version: the frames used to go into his phone gallery through
     * MediaStore on 29+, which needed a system confirmation sheet to clear them and put a run's
     * screenshots among his own photos. They are the app's working material, so they are written
     * where the app owns them, and the cap runs after each save so a long recording cannot fill
     * the phone.
     */
    private fun saveFrame(bmp: Bitmap, whenMs: Long): Boolean {
        val d = Date(whenMs)
        val day = dayFormat.format(d)
        val name = timeFormat.format(d) + ".jpg"

        val dir = FrameStore.dayDir(this, day)
        if (!dir.exists() && !dir.mkdirs()) {
            noteFrameWriteStopped("مش قادر أعمل فولدر الصور: ${dir.absolutePath}")
            return false
        }
        // The app never asked the disk anything. Its own cap (CAP_BYTES) can sit above the space that
        // is really free - on a phone with 600MB left the cap said there was room, today's folder was
        // untouchable, the write threw, and the recording stopped for the rest of the session while
        // frames from two hours ago sat there it could have deleted.
        if (!makeRoomForFrame()) return false
        return try {
            FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            noteSaved(name)
            FrameStore.enforceCap(this)
            true
        } catch (e: Exception) {
            noteFrameWriteStopped("كتابة الصورة فشلت: ${e.message}")
            false
        }
    }

    /**
     * Whether there is room to write one more frame, freeing what can be freed first.
     *
     * The order matters and it is the platform's own advice: ask the system to release its caches first
     * (allocateBytes may delete cached files itself), and only then start deleting his frames - oldest
     * of today's, because the cap refuses to touch today and something has to.
     */
    /**
     * The free space below which the app stops trusting its own cap.
     *
     * 200MB is about three hundred frames at the size his captures write, so it is a full session's
     * worth of room rather than a threshold that fires on a phone that is merely full-ish. It is a floor
     * for writing, not a policy about his storage: below it the app frees what it can and says so, and
     * above it nothing about the disk changes the run.
     */
    private val MIN_FREE_BYTES = 200L * 1024L * 1024L

    private fun makeRoomForFrame(): Boolean {
        return try {
            if (filesDir.usableSpace >= MIN_FREE_BYTES) return true
            runCatching {
                val sm = getSystemService(android.os.storage.StorageManager::class.java)
                sm?.allocateBytes(android.os.storage.StorageManager.UUID_DEFAULT, MIN_FREE_BYTES)
            }
            if (filesDir.usableSpace >= MIN_FREE_BYTES) {
                log("disk: مساحة قليلة — النظام فضّى كاشه، كملت")
                return true
            }
            // The bounded free, not the unbounded one. freeOldestToday loops until the bytes are satisfied with no
            // floor at all, so on a phone holding a lot of today's frames it could delete every one of them - the
            // pictures a report is read from. freeToday stops at FrameStore.TODAY_FLOOR and returns bytes, not a
            // count, so the line carries both numbers.
            val freed = FrameStore.freeToday(this, MIN_FREE_BYTES - filesDir.usableSpace)
            if (freed.count > 0) {
                log("disk: مساحة قليلة — شلت ${freed.count} صورة · ${freed.bytes / (1024 * 1024)}MB")
                // And in the ledger, because log.txt is trimmed: without this a day whose frames were eaten reads
                // as a clean day.
                runCatching { RunLedger.space(this, System.currentTimeMillis(), freed.count.toLong(), freed.bytes) }
            }
            if (filesDir.usableSpace >= MIN_FREE_BYTES) {
                return true
            }
            noteFrameWriteStopped("المساحة خلصت — مفيش مكان لصور أكتر", space = true)
            false
        } catch (e: Throwable) {
            // A disk question that cannot be asked is not a reason to stop recording.
            true
        }
    }

    /** The run's notification, with the one action named for what it does. */
    private fun notificationBuilder(
        chId: String,
        stopIntent: android.app.PendingIntent,
        text: String
    ): Notification.Builder = Notification.Builder(this, chId)
        .setContentTitle("303")
        .setContentText(text)
        .setSmallIcon(android.R.drawable.ic_menu_camera)
        // Tapping the notification opens the app, the way the bubble's own notification already does. It opened
        // nothing before: the stop is the action beside it, and the page that explains the status this text
        // prints was two steps away through the launcher - while the app is behind the game for the whole run.
        .setContentIntent(
            android.app.PendingIntent.getActivity(
                this,
                3,
                Intent(this, com.fishbot.ui.HomeActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
        )
        // The action aborts the run, not the capture: the service keeps reading the screen for the
        // pages until it is stopped from the app.
        .addAction(
            Notification.Action.Builder(
                null, getString(com.fishbot.R.string.notice_stop_action), stopIntent
            ).build()
        )

    /** The channel the run's notification lives on. */
    // The channel's name lives in SafetyCheck, because the start gate reads it too: two spellings of
    // one channel is how a gate ends up asking about a channel the service never posts to.
    private val NOTIFY_CHANNEL = SafetyCheck.CAPTURE_CHANNEL

    /** The line a run stopped with, kept so the notification says it after the run is over. */
    private var stopLine: String = ""

    /** The last text posted, so a frame that changes nothing does not post again. */
    private var postedStatus: String = ""

    /** When the text was last posted: a stuck run must not post a notification every second. */
    private var postedStatusAt: Long = 0L

    /**
     * Puts the run's own status in the notification, at most once a second and only when it changed.
     *
     * Throttled by the text rather than by the clock alone: a run that sits on the same step for ten
     * minutes posts once. A failure to post is logged and swallowed - a notification update must never
     * be able to end a run.
     */
    private fun postStatus(force: Boolean = false) {
        val text = try {
            // The live line as well as the mode's own: the autopilot path writes flowStatus every frame and never
            // writes ModeRun.status, so during an autopilot run the shade said «بيلتقط الشاشة» whatever the bot was
            // doing. The stop line is last: it is kept for a door that closed a run without a sentence, and during
            // a run it can still hold the previous run's.
            NotificationLine.of(
                ModeRun.status, flowStatus, stopLine,
                paused = paused,
                recording = com.fishbot.record.LiveStatus.recordingLine()
            )
        } catch (e: Throwable) {
            return
        }
        if (text.isBlank() || text == postedStatus) return
        val now = SystemClock.elapsedRealtime()
        // The throttle is for a run that rewrites its own line per frame. A state he pressed is not
        // that: it is one line, posted once, and a second of silence after it reads as the press
        // having done nothing.
        if (!force && now - postedStatusAt < 1_000L) return
        postedStatusAt = now
        postedStatus = text
        try {
            val nm = getSystemService(android.app.NotificationManager::class.java) ?: return
            val stopIntent = android.app.PendingIntent.getService(
                this,
                2,
                Intent(this, CaptureService::class.java).setAction(ACTION_STOP),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )
            nm.notify(1, notificationBuilder(NOTIFY_CHANNEL, stopIntent, text).build())
        } catch (e: Throwable) {
            log("notification update failed: ${e.message}")
        }
    }

    /**
     * Stops the frame writes for a while, and says the one line a person can act on.
     *
     * The detail - which call threw and with what - is a log line, written once. What he reads is the plain sentence,
     * because a full disk is his to fix and a message naming a Java exception is not.
     *
     * [space] says which sentence that is: only the storage path may tell him to delete pictures. A folder that
     * would not be made and a write that threw get [FRAME_WRITE_LINE], because sending him to clear space for a
     * transient error is advice that costs him his pictures and fixes nothing.
     */
    private fun noteFrameWriteStopped(detail: String, space: Boolean = false) {
        log(detail)
        if (!frameWrites.noteFailure()) return
        val line = when {
            space -> FRAME_SPACE_LINE
            // Read before the cancel below, which is where the teach stops: the sentence has to name the thing
            // that is about to happen, not the retry that only the run gets.
            EventRecorder.active -> FRAME_TEACH_LINE
            else -> FRAME_WRITE_LINE
        }
        lastError = line
        log(line)
        LiveStatus.onRefusal(line)
        // The same failure means two different things to the two things he can be doing. A teach is its pictures:
        // they are the entire product of it, so a teach that cannot save them is worthless and it stops rather than
        // pretending to record. An autopilot run keeps its taps - those are what he asked for and they still work -
        // and the line on the page is the only thing that changes for it.
        if (EventRecorder.active) {
            EventRecorder.cancel()
            abortRun(line)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** Records a fault so the app can show it instead of looking dead - in the log and on the page. */
    private fun noteError(msg: String) {
        lastError = msg
        log(msg)
        // The page, not only the file. The start chain's exits wrote their sentence to a field with no
        // reader and stopped, so a press that started nothing looked like a press that did nothing.
        LiveStatus.onRefusal(msg)
    }

    private fun noteSaved(name: String) {
        lastFrameName = name
        // A save that worked takes the last fault back off the page - and only if it is still the one
        // showing, so a different sentence that arrived in between stays.
        LiveStatus.clearRefusal(lastError)
        lastError = ""
    }

    override fun onDestroy() {
        log("stop")
        // From here the projection is stopped by us. Set before anything else runs, because the stop below
        // reaches the callback and the callback cannot tell this stop from the system's.
        tearingDown = true
        // The capture stopped with a run still open. It is written before anything is torn down, so a run that
        // ended because he stopped the service is not read later as one that was killed - and it is closed here,
        // by the teardown itself, instead of being left to the projection's callback: that callback used to close
        // it with PROJECTION_GONE_LINE, so the record of a run he stopped said the permission was taken away, and
        // the page offered him «شغّل التسجيل تاني» as why his own stop happened.
        markRunEnd(STOP_LINE)
        // Only a session that held the projection closes a run here. A start that never got one - a
        // refused consent, a safety check that failed - must leave an open record to the next launch,
        // which is the only thing that can call that run what it was.
        if (projection != null) {
            // The third door a flow run can end at. Same summary as the other two, for the same reason:
            // what the run played and what it never reached is the answer he is owed either way.
            val summary = flowRunner?.sessionSummary().orEmpty()
            val line = if (summary.isEmpty()) STOP_LINE else STOP_LINE + " · " + summary
            closeRunRecord(line)
            if (summary.isNotEmpty()) ModeRun.report(line)
        }
        // And the picked row goes with it. Every other door clears it; this one wrote the run as ended and
        // left the pick standing, so a picked row whose run ended because the system stopped the service -
        // the cleaner, a foreground-service stop, the permission revoked, swiped out of recents - handed
        // the next start that one row again, and a row that fails at the same step grew its streak until
        // three benched it.
        BotConfigLoader.setRunEvent(this, "")
        SafetyGuard.onCleanStop(this)
        // No capture, no bubble: it is the control over a running session, nothing else.
        runCatching { lockWatch?.let { unregisterReceiver(it) } }
        lockWatch = null
        runCatching { stopService(Intent(this, BubbleService::class.java)) }
        countRunMinutes()
        paused = false
        snapshotRequest = false
        recording = false
        running = false
        AutoRecord.stopAndSave(this)
        fps = 0.0
        savedFps = 0.0
        synchronized(captureTimes) { captureTimes.clear() }
        synchronized(saveTimes) { saveTimes.clear() }
        FrameMeter.reset()
        resetBehind()
        cbFps = 0.0
        modeRunner = null
        modeId = null
        ModeRun.finish()
        endFarm()
        TapGate.close("الخدمة وقفت")
        activeService = null
        frameWidth = 0
        frameHeight = 0
        costMs = 0L
        displayListener?.let { displayManager?.unregisterDisplayListener(it) }
        displayListener = null
        displayManager = null
        reader?.setOnImageAvailableListener(null, null)
        display?.release()
        display = null
        reader?.close()
        reader = null
        // Dropped before the stop that would fire it, so the teardown cannot be read as the system taking the
        // permission back. tearingDown is the second half of the same rule, for a callback already in flight.
        projectionCallback?.let { cb -> runCatching { projection?.unregisterCallback(cb) } }
        projectionCallback = null
        projection?.stop()
        projection = null
        // The capture thread is stopped and then waited for: a frame still in flight would touch a
        // reader that is already closed.
        handler?.removeCallbacks(deadMan)
        val t = thread
        t?.quitSafely()
        runCatching { t?.join(500L) }
        thread = null
        handler = null
        // The two scratch bitmaps go after the thread that draws into them, not before. They are the frame
        // path's own buffers - frameBitmap copies the Image into scratchFull and crops into scratchCropped -
        // and a frame already dispatched to that thread when the service is destroyed was drawing into a
        // bitmap this teardown had just recycled: a dropped frame at best, a native write into freed memory
        // at worst. The accessibility service's own teardown joins its frame thread before it recycles the
        // bitmap that thread reads, for the same reason.
        scratchFull?.recycle()
        scratchFull = null
        scratchCropped?.recycle()
        scratchCropped = null
        super.onDestroy()
    }
}

/**
 * The runs rule a mode run is under: the mode's own, and never one a hand-picked row inherited.
 *
 * A row he picked by hand is one run he asked for. The rule lives on the mode, and a row that happens
 * to be listed under a farming mode must not start farming because of where it is listed.
 */
/**
 * The rule a run repeats under, or null when it runs once.
 *
 * It used to refuse every row outright - `if (isRow) null` - which was right while the only rule lived on a
 * catalogue mode: a row listed under a farming mode must not start farming because of where it is listed. Now the
 * rule comes from the row's own stored block, so the guard is not "never for a row" but "only from what he set on
 * that row". [isRow] stays in the signature so every call site still says which side it is on, and so this stays
 * one decision that a test can pin; the rule itself is what answers.
 */
internal fun farmRuleFor(isRow: Boolean, rule: RunsRule?): RunsRule? = rule

/**
 * The picture that says the game is out of attempts: the row's own, or the catalogue mode's.
 *
 * A row could never end a farm with the used-up ending, because the used-up picture only ever lived on a catalogue
 * mode - so every row farm ended with «اللعبة مش رجعت», which is the app admitting it does not know why the game
 * stopped. A row now carries its own, and the row's wins: it was taught for that row, on that row's screen.
 */
internal fun usedUpPath(row: EventRow?, entry: ModeEntry?): String? =
    row?.drainedFrame?.takeIf { it.isNotBlank() } ?: entry?.drainedFrame

/**
 * Whether a frame may still be written, and whether [CaptureService.FRAME_SPACE_LINE] has been said.
 *
 * A write that fails on a full disk used to fail once per frame: the file was attempted, it threw, and an error line
 * was written sixty times a minute while the page went on saying the session was recording. One failure now stops the
 * writes for half a minute and says one line; a snapshot he asks for is a fresh try at once.
 *
 * Half a minute, not for ever. `stopped` was permanent, and the only thing that lifted it was a snapshot he asked
 * for by hand - so one failed write, for any reason at all, ended the pictures for the rest of the session. A phone
 * whose storage hiccuped for a moment went on capturing frames and saving none of them: «838 لقطة» beside «0 صور»,
 * with the page telling him to delete pictures.
 *
 * Top level rather than inside the service so the rule can be asserted without a service, a projection or a phone.
 */
internal class FrameWriteLatch(
    /**
     * The clock the wait is measured on: the uptime clock in the app, a plain counter in a test.
     *
     * The no-argument calls below defaulted to `SystemClock.elapsedRealtime()` themselves, so the two rules that
     * read them could only run on a phone or under Robolectric - and the pure-test run is neither. The wait is the
     * rule being asserted; the clock is not.
     */
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
) {

    /** How long a failed write waits before the next try. */
    private val retryAfterMs = 30_000L

    /** When the next attempt may be made, on the uptime clock; 0 when there is nothing to wait for. */
    private var retryAtMs = 0L

    /** Whether the line for this stopped stint has been said. */
    private var said = false

    /** Whether another frame may be attempted. */
    @Synchronized fun allow(now: Long = clock()): Boolean {
        if (retryAtMs == 0L) return true
        if (now < retryAtMs) return false
        // The wait is over, and this is a new attempt: a failure now is a new stint and says its line
        // again, once.
        retryAtMs = 0L
        said = false
        return true
    }

    /** After a failed write: true the first time in this stint, so the line is said exactly once. */
    @Synchronized fun noteFailure(now: Long = clock()): Boolean {
        retryAtMs = now + retryAfterMs
        if (said) return false
        said = true
        return true
    }

    /** He asked for a picture: that is a fresh try now, and it may fail and say the line again. */
    @Synchronized fun retry() {
        retryAtMs = 0L
        said = false
    }
}
