package com.fishbot.record

import com.fishbot.ui.NavTrace
import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * Recording that starts and stops with the game itself. The game's package coming to the front
 * starts a session, leaving it saves and stops, and no button is ever required. A manual start and
 * stop stays as a fallback for the day the package is not known yet.
 *
 * The one thing the system will not hand over in advance is screen capture: its consent is single
 * use and belongs to one session. So the app asks once, at the moment the game opens, and if the
 * answer is no it still records the taps and the timing instead of failing quietly.
 */
object AutoRecord {

    /** Set when recording was started by the game coming to the front, not by hand. */
    @Volatile
    private var startedAutomatically = false

    /** True when this app started the projection itself, so it may stop it when the game closes. */
    @Volatile
    private var startedCapture = false

    /**
     * Whether a start arms the recorder or only brings the capture up.
     *
     * On the instance, not a parameter carried down the chain: the consent path leaves [start] and comes back
     * through onConsentGranted -> waitForCapture -> [startNow], so a parameter alone would be lost across the
     * system dialog. No caller passes false today - the automatic path that would have needed it starts nothing
     * at all now (see onForegroundPackage) - and the shape stays for a capture-only session if one is ever wanted.
     */
    private var armSession = true

    /** What a session is being recorded for: a mode, or a row of the events window. */
    /**
     * What a session is being recorded for: a mode, a row of the events window, or one step of a
     * row. [stepId] is set only for a repair: that session is one press and it ends itself.
     */
    data class RecordTarget(
        val isRow: Boolean,
        val id: String,
        val side: String,
        val name: String,
        val stepId: String? = null,
        /**
         * The page this teach was started from, or null when it was started from home or the bubble.
         *
         * A teach started from a page may keep that page open (the tree does) or close it on STARTED
         * (the event's own page does). Without this, "the page that started it" was every page: any
         * page he opened mid-teach and closed stopped and saved a half-finished path, and the row was
         * left with a broken one.
         */
        val page: String? = null
    )

    @Volatile
    private var recordTarget: RecordTarget? = null

    /** The name of what this session records, so the bubble and the toasts can say which row. */
    val recordingName: String
        get() = recordTarget?.name.orEmpty()

    /** True between asking the system for capture and its answer. */
    @Volatile
    var awaitingConsent = false
        private set

    /**
     * True when the last start was refused by the recorder itself, with the service up.
     *
     * The one path that reaches it on a real phone: a start that needs frames on Android 8, 9 or 10,
     * where this service cannot take a screenshot - so the recorder refuses and nothing is recorded.
     * A caller reading only "is it active" answers that as a start that took, and the page then told him
     * it was recording while it was not.
     */
    @Volatile
    var startRefused = false

    /**
     * The start was refused because a run was live, which is the one refusal with a different remedy.
     *
     * A live run is not a phone to fix: the projection is already reading the screen, so the press starts
     * nothing, and the run pauses when the game leaves the front and stops three minutes later with «اللعبة
     * مش قدامي» - the repair press costs him the run he walked away from. It had no flag and no verdict, so
     * the page read the five facts, found them all false with the service up, and said STARTED: «روح للعبة
     * ودوس» over a session that recorded nothing.
     *
     * Cleared with [startRefused] when a start begins, so it cannot outlive the attempt that set it.
     */
    @Volatile
    var startRefusedLive = false
        private set

    /** Whether the session running now has pictures. A session started without them says so at its end. */
    @Volatile
    private var sessionWithImages = true

    @Volatile
    private var awaitingChain = false

    /** Set once the profile has been read, so a foreground change never re-reads the assets. */
    @Volatile
    private var profileLoaded = false

    /**
     * The package the app treats as the game: the profile's own package, or what a session learned
     * when the profile names none. The profile is loaded here on first use, because this is the
     * first thing that runs when the game comes to the front.
     */
    fun gamePackage(context: Context): String {
        if (!profileLoaded) {
            GameProfiles.load(context)
            profileLoaded = true
        }
        val fromProfile = GameProfiles.current().packageName
        val learned = prefs(context).getString(KEY_PACKAGE, "") ?: ""
        // What is actually in front, once he has taught or run anything, wins over the profile's
        // default. The profile names one build of the game; he plays the Arabic one, which is a
        // different package, so the profile's value as an override meant auto-record never fired on
        // his phone and nothing anywhere said why. The profile is the fallback for the very first
        // run, before anything has been learned.
        // A learned value that is a launcher is not a game: the profile decides again, without him having
        // to find the page that clears it. This is the read half of the same rule the learn applies.
        if (learned.isNotBlank() && looksLikeNotTheGame(context, learned, deep = false)) {
            if (!packageMismatchLogged) {
                packageMismatchLogged = true
                SafetyLog.write(
                    context,
                    "game package: learned $learned is a launcher or a system surface — using the profile"
                )
            }
            return fromProfile
        }
        if (learned.isBlank()) return fromProfile
        if (fromProfile.isNotBlank() && learned != fromProfile && !packageMismatchLogged) {
            packageMismatchLogged = true
            SafetyLog.write(
                context,
                "game package: learned $learned, profile says $fromProfile — using the learned one"
            )
        }
        return learned
    }

    /**
     * The first member of the game's family that this phone can actually launch.
     *
     * The profile names one build of the game; he plays another, and the family is what the session gate
     * already accepts. Launching used to ask for the single id the profile names, so on his phone every
     * teach began with «no launch intent» and he had to open the game by hand. Pure, so the choice is
     * checked without a PackageManager.
     */
    internal fun launchablePackage(family: List<String>, hasLaunch: (String) -> Boolean): String? =
        family.firstOrNull { it.isNotBlank() && hasLaunch(it) }

    /** One line per process, so a profile that disagrees with the phone is visible and not noise. */
    @Volatile
    private var packageMismatchLogged = false

    /**
     * Every package that counts as the game: what a session learned, and every id the profile lists.
     *
     * The learned value comes first because it is the one read off this phone, and the profile's list
     * is what covers a build nobody has opened yet. A learned value that is wrong is why the row on
     * «ما يراه البوت» can adopt the app in front: learning refuses to overwrite, so without that row a
     * wrong package would be permanent.
     */
    fun gamePackages(context: Context): List<String> {
        if (!profileLoaded) {
            GameProfiles.load(context)
            profileLoaded = true
        }
        val profile = GameProfiles.current()
        val out = ArrayList<String>()
        val learned = prefs(context).getString(KEY_PACKAGE, "") ?: ""
        // Same rule as [gamePackage]: a launcher learned as the game is not in the family at all.
        if (learned.isNotBlank() && !looksLikeNotTheGame(context, learned, deep = false)) out.add(learned)
        out.addAll(profile.packages)
        if (profile.packageName.isNotBlank()) out.add(profile.packageName)
        return out.distinct()
    }

    /**
     * True when this package is the game, by the family the app accepts.
     *
     * One question with one answer, so the six readers that used to compare a single id cannot drift
     * apart again: the automatic session, the run's world check, the tree's usability, the window names
     * and the interrupt log all ask this. Unknown never blocks - an empty family answers true, which is
     * what every one of those readers did before.
     */
    fun isTheGamePackage(context: Context, packageName: String?): Boolean =
        startsSessionFor(packageName, gamePackages(context))

    /**
     * The session-start decision, as a plain function of the family.
     *
     * Separated from the Context so the comparison the automatic session actually makes can be tested
     * without a phone: the family check had five tests that all called the predicate itself, and none
     * of them covered the six callers - which is how the automatic session kept comparing one id after
     * the gate learned to accept two.
     */
    fun startsSessionFor(front: String?, family: List<String>): Boolean =
        !front.isNullOrBlank() && com.fishbot.capture.isTheGame(front, family)

    /** What a session read off this phone, or empty when nothing has been learned yet. */
    fun learnedGamePackage(context: Context): String =
        prefs(context).getString(KEY_PACKAGE, "").orEmpty()

    /**
     * Forgets the learned package, so the profile's own list decides again.
     *
     * Without this a package adopted by mistake - or learned on the wrong screen - is accepted for good:
     * isTheGame answers true inside it, so a live run keeps pressing into whatever is in front instead
     * of stopping and saying the game is not there.
     */
    fun clearGamePackage(context: Context) {
        prefs(context).edit().remove(KEY_PACKAGE).apply()
        SafetyLog.write(context, "game package cleared — the profile decides again")
    }

    fun setGamePackage(context: Context, packageName: String) {
        prefs(context).edit().putString(KEY_PACKAGE, packageName).apply()
    }

    private val SYSTEM_SURFACES = listOf(
        "com.android.systemui",
        "com.samsung.android.sidegesturepad",
        "com.samsung.android.app.smartcapture",
        "com.android.launcher",
        "com.sec.android.app.launcher"
    )

    /**
     * Packages that are never the game, however they were reached.
     *
     * His phone learned Samsung's game launcher as the game - he pressed «علّم» while the launcher was in
     * front - and because learning never replaces, every press in the real game was refused as a press
     * outside the game from then on: touches counted nothing, no step was cut, and the run said the game
     * was not in front while the tree read the game's own package. A launcher has a launch intent, so
     * [isSystemSurface] does not catch it, and it is the app that sits in front of the game more often
     * than anything else on a Samsung.
     */
    private val NOT_THE_GAME = listOf(
        "com.samsung.android.game.gamehome",
        "com.samsung.android.game.gametools",
        "com.samsung.android.game.gos",
        "com.samsung.android.game.gamebooster",
        "com.samsung.android.lool",
        "com.android.launcher",
        "com.sec.android.app.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.miui.home",
        "com.huawei.android.launcher"
    )

    /**
     * True for a package that can never be the game: a launcher, the system UI, or an input method.
     *
     * Asked before learning, so a wrong value is never written, and asked at read time, so a value
     * already written on a phone stops being load-bearing without him hunting a page to correct it.
     */
    fun looksLikeNotTheGame(context: Context, packageName: String?, deep: Boolean = true): Boolean {
        if (packageName.isNullOrBlank()) return true
        val p = packageName.lowercase()
        if (NOT_THE_GAME.any { p == it || p.startsWith("$it.") }) return true
        if (p.endsWith(".launcher") || p.contains(".launcher.")) return true
        // [deep] asks the package manager as well - an input method, a package with no launcher activity.
        // False on the frame path, where [gamePackage] is read for every frame and two IPC calls there
        // would be a per-frame cost for an answer the cheap rules already give for every real game.
        return deep && isSystemSurface(context, packageName)
    }

    /**
     * Whether a package is a system surface rather than an app he opened.
     *
     * The side-gesture pad and the system UI sit in front of everything, and an input method is in front
     * whenever a keyboard is up - his phone learned Samsung's keyboard as the game, and the page that
     * says what the bot sees then said the game was not in front while the capture was reading it fine.
     * A package with no launcher activity is one of those: nothing he taps opens it.
     */
    fun isSystemSurface(context: Context, packageName: String): Boolean {
        if (SYSTEM_SURFACES.any { packageName.startsWith(it) }) return true
        val ime = runCatching {
            android.view.inputmethod.InputMethodManager::class.java
            val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as? android.view.inputmethod.InputMethodManager
            imm?.enabledInputMethodList?.any { it.packageName == packageName } ?: false
        }.getOrDefault(false)
        if (ime) return true
        // A package the app is not allowed to see is unknown, not a system surface. Package visibility
        // filtering answers "no launcher activity" for everything it hides, and reading that as a surface
        // froze the front value at the last visible package - so the run would not suspend while he was in
        // another app and would keep pressing there. Unknown goes the other way: it counts as an app.
        val visible = runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
        }.isSuccess
        if (!visible) return false
        return runCatching {
            context.packageManager.getLaunchIntentForPackage(packageName) == null
        }.getOrDefault(false)
    }

    /**
     * Learns the game from the first session he records by hand: the app in front at that moment is
     * the game, so every later session needs no button at all.
     */
    fun learnGamePackage(context: Context, packageName: String?) {
        if (packageName.isNullOrBlank()) return
        if (packageName == context.packageName) return
        // Never learn a system surface as the game: the side-gesture pad and the system UI sit in
        // front of everything and would otherwise be stored as "the game".
        if (isSystemSurface(context, packageName)) return
        // Nor a launcher. His phone learned Samsung's game launcher this way, and because a learned value
        // is never replaced, every press in the real game was refused from then on - the one mistake that
        // makes the whole app look broken. Said in the log, because a refusal he cannot see is a silence.
        if (looksLikeNotTheGame(context, packageName)) {
            SafetyLog.write(
                context,
                "game package refused: $packageName is a launcher or a system surface, not the game"
            )
            return
        }
        // Learned once, and only when nothing has been learned yet. This used to ask the effective
        // package, which is the profile's default - so a profile that named any build at all meant
        // nothing was ever learned, and the phone's own build never took over.
        // A value that reading already refuses must not block learning: his phone stored the Samsung
        // game launcher, `gamePackage()` ignores it and falls back to the profile, and this line then
        // refused to ever write another one - so a phone whose profile named no package could never
        // learn the game at all, and the bot would decide the game is never in front. Skipped only for a
        // value that is real: the first time the game itself is in front, it overwrites the launcher.
        val learned = prefs(context).getString(KEY_PACKAGE, "").orEmpty()
        if (learned.isNotBlank() && !looksLikeNotTheGame(context, learned, deep = false)) return
        setGamePackage(context, packageName)
        SafetyLog.write(context, "game package learned: $packageName")
    }

    /**
     * The automatic-session choice, stored and honoured by [onForegroundPackage] - and currently with nothing on the
     * other side of it.
     *
     * It used to start a session on the game coming to the front. That session had no target, so it could only ever
     * end in «no event was chosen — nothing saved», at the cost of a projection, a consent question and a frame every
     * 340 ms; the automatic path now starts nothing at all when nothing is aimed. The cell that flipped this value
     * came off the bar with that change, because a switch whose two positions do nothing is worse than no switch.
     *
     * Kept, with the stored value and this reader, so the choice is there when the feature has a meaning: record his
     * play to build steps from later, or drop it for good. Nothing reads it today except [onForegroundPackage]'s first
     * line, which returns before doing anything either way.
     *
     * The default is on, for the device that has never stored either value.
     */
    fun autoEnabled(context: Context): Boolean {
        val p = prefs(context)
        if (p.contains(KEY_AUTO)) return p.getBoolean(KEY_AUTO, true)
        // He has chosen before and the value is not there: his off must not read as the default on. The
        // marker is written in the same edit as the value, so this covers a value that went missing on
        // its own - a foreign write to the file, a partial restore - and the default is only for a
        // device that has never stored either.
        if (p.getBoolean(KEY_AUTO_CHOSEN, false)) return false
        return true
    }

    fun setAutoEnabled(context: Context, on: Boolean) {
        // commit, not apply: this is the switch he has turned off ten times and found on again. apply
        // writes to disk in the background, and a service this app keeps alive is exactly the kind of
        // process the system kills - a kill between the press and the write lost his off, and the next
        // launch read the default. A preference he set with his own finger is worth a blocking write.
        val stored = prefs(context).edit()
            .putBoolean(KEY_AUTO, on)
            .putBoolean(KEY_AUTO_CHOSEN, true)
            .commit()
        SafetyLog.write(
            context,
            (if (on) "automatic recording on" else "automatic recording off") +
                (if (stored) "" else " — write failed")
        )
        // Turning it off while a session it started is still running saves that session and stops.
        if (!on && startedAutomatically) {
            startedAutomatically = false
            stopAndSave(context)
            stopCaptureIfOurs(context)
        }
    }

    /** Called when the foreground app changes: the game starting and stopping drives recording. */
    fun onForegroundPackage(context: Context, packageName: String?) {
        if (!autoEnabled(context)) return
        val game = gamePackage(context)
        if (game.isBlank() || packageName == null) return
        // A keyboard, the side-gesture pad and the system UI are reported as window-state changes too,
        // and they sit in front of the game without him leaving it. The front value refuses them (see
        // [isSystemSurface]); this switch read the raw report, so an edge swipe during an automatic
        // teach ended that teach and saved it half-written. Same question, same answer.
        if (isSystemSurface(context, packageName)) return
        if (isTheGamePackage(context, packageName)) {
            if (!EventRecorder.active) {
                // Not while a run is live. An automatic session is started by the game coming to the
                // front, never by him, and during a farm the projection is already reading the screen
                // for the matcher - so a recording here puts a second capture path on the same screen,
                // the accessibility screenshots at 340 ms apart, each one a full-resolution copy
                // before it is scaled down, for a session with no target that the farm never asked
                // for. A session he started from a page carries a target and is still allowed: that is
                // his own decision, and the two are already told apart here.
                // Nothing aimed, nothing to start. This path used to begin a full session with no target: the
                // projection, the system's consent question, a «بسجّل» toast, and a recorder whose every session
                // could only end in «no event was chosen — nothing saved (N steps)». Automatic recording is on by
                // default, so all of that happened every time he opened the game. A session with no target can
                // never save anything, so none of it has a purpose here: no capture, no consent, no toast, no
                // recorder. A teach he started from a page carries a target and is not touched by this.
                if (recordTarget == null) return
                val refusal = autoStartRefusal(TapGate.runActive, recordTarget != null)
                if (refusal != null) {
                    // Recorded, because this is the one refusal he cannot see: no card, no button,
                    // nothing on the page that failed. The line is the only account of it.
                    SafetyLog.write(context, "auto teach refused: $refusal")
                    return
                }
                startedAutomatically = true
                start(context)
            }
        } else if (startedAutomatically && recordTarget == null) {
            // Only an automatic session ends when he leaves the game. A teach he started from a page
            // carries a target and is meant to run while he is out in the game - ending it here is
            // why «علّم» saved nothing.
            //
            // Whether the session is ending HERE or was already over decides whether the capture goes
            // with it. Both flags are only ever cleared on this line, so an automatic teach that ended
            // by another door - his stop in the bubble or the notification, the session's own ceiling,
            // the capture going away - left them set, and the next time he left the game this branch
            // stopped the capture. By then that capture was the one a live run was reading: the run
            // ended with «الالتقاط وقف» because a teach that finished ten minutes earlier still
            // claimed the session. A teach that is over leaves the capture to the app, which is where
            // it belongs - the same rule endIdentityTeach follows for a session started for one press.
            val ending = EventRecorder.active
            startedAutomatically = false
            stopAndSave(context)
            if (ending) stopCaptureIfOurs(context) else startedCapture = false
        }
    }

    /**
     * Why an automatic session may not start now, or null when it may.
     *
     * Pure, so the rule can be asked without a phone, a foreground report or a service: the caller
     * passes the two facts it already has. [runLive] is the safety gate's own answer - the same flag
     * every press is judged by - so this cannot drift from "the bot is running".
     *
     * [target] is whether a session he started is waiting to record. That one is allowed through: he
     * asked for it, it knows what it is recording, and refusing it would throw away a teach he pressed.
     */
    fun autoStartRefusal(runLive: Boolean, target: Boolean): String? = when {
        !runLive -> null
        target -> null
        else -> "a run is live, and the projection is already reading the screen"
    }

    /** Records a session that will be saved as one mode's path, or as its steps inside. */
    fun startModeRecord(context: Context, modeId: String, kind: String, page: String? = null) {
        // The same refusal the row path makes, and before anything is written: the press is refused by the
        // gate, but a target set here would outlive the refusal - autoStartRefusal reads a target as "his
        // own decision", and the first time the game came to the front in the same run an automatic teach
        // started on top of the capture the run was reading. That is a screenshot every 340ms with a
        // full-resolution copy, which is «الموبايل مش لاحق», and a save against the old target with zero
        // steps when he leaves the game.
        if (TapGate.runActive) {
            TeachDiag.report(context, TeachDiag.Cause.RUN_LIVE)
            return
        }
        if (EventRecorder.active) {
            TeachDiag.report(context, TeachDiag.Cause.ALREADY_RECORDING)
            return
        }
        TeachDiag.clear()
        recordTarget = RecordTarget(isRow = false, id = modeId, side = kind, name = "", page = page)
        start(context)
    }

    /** True while a recording is aimed at a row or a mode, rather than a free session. */
    fun hasTarget(): Boolean = recordTarget != null

    /**
     * The page that started this teach, or null when no page owns it.
     *
     * The difference between "a teach is running" and "this page's teach is running": a page closing
     * stops only its own, which is what its comment always said and the code never asked.
     */
    val teachPage: String?
        get() = recordTarget?.page

    /**
     * What the last one-step repair did, or null when there has not been one.
     *
     * The repair finishes in a session of its own, with the game in front, so the page that started
     * it has no call to return to: it reads this when it comes back to the front and says the line.
     * It is one slot, not a history - the page is about one row, and the last repair is the one it
     * asked for.
     */
    data class StepRepair(
        val rowId: String,
        val side: String,
        val stepId: String,
        val ok: Boolean,
        val at: Long
    )

    @Volatile
    var lastStepRepair: StepRepair? = null
        private set

    /**
     * How many teaches have saved since the app started.
     *
     * The page behind the game never redraws on its own: the tree stays open through a teach, so he comes
     * back to a row that still says «مفيش مسار لسه» and a button that still says «علّم» - and presses it
     * again, teaching over what he just did. A counter is the one fact a page can compare across a return
     * without asking the store, and it covers the modes pages as well as the tree.
     */
    @Volatile
    var teachSaves: Int = 0
        private set

    /**
     * Hands the page the result of the repair it asked for, once, and forgets it.
     *
     * Null when the last repair was for another row or there has not been one, so a page that comes
     * back to the front cannot draw another row's line, and cannot draw its own twice.
     */
    fun takeStepRepair(rowId: String): StepRepair? {
        val repair = lastStepRepair ?: return null
        if (repair.rowId != rowId) return null
        lastStepRepair = null
        return repair
    }

    /** Records a session that will be saved as one events-window row's path, or inside its steps. */
    fun startRowRecord(
        context: Context,
        rowId: String,
        rowName: String,
        side: String,
        page: String? = null
    ) {
        // The teach path is wrapped the same way the start is: nothing on it may take the app down.
        try {
            startRowRecordChecked(context, rowId, rowName, side, page)
        } catch (e: Throwable) {
            com.fishbot.ui.Crash.note(context, e)
            TeachDiag.report(context, TeachDiag.Cause.FAILED)
        }
    }

    private fun startRowRecordChecked(
        context: Context,
        rowId: String,
        rowName: String,
        side: String,
        page: String? = null
    ) {
        // The same refusal as a plain teach: a run is live and the frames are already being read.
        if (TapGate.runActive) {
            TeachDiag.report(context, TeachDiag.Cause.RUN_LIVE)
            return
        }
        if (EventRecorder.active) {
            TeachDiag.report(context, TeachDiag.Cause.ALREADY_RECORDING)
            return
        }
        TeachDiag.clear()
        recordTarget = RecordTarget(isRow = true, id = rowId, side = side, name = rowName, page = page)
        start(context)
    }

    /**
     * Records one step of a row: one press, and that step alone is replaced by it.
     *
     * This is the repair the app has been telling him to make since the runner learned to name the
     * step that failed - «أعد تعليم الخطوة دي» - with no way to make it. It is the same session as a
     * row teach except that it ends on the first landed press and its save replaces one step
     * instead of rewriting the path.
     */
    fun startStepRecord(
        context: Context,
        rowId: String,
        rowName: String,
        side: String,
        stepId: String,
        page: String? = null
    ) {
        try {
            startStepRecordChecked(context, rowId, rowName, side, stepId, page)
        } catch (e: Throwable) {
            com.fishbot.ui.Crash.note(context, e)
            TeachDiag.report(context, TeachDiag.Cause.FAILED)
        }
    }

    private fun startStepRecordChecked(
        context: Context,
        rowId: String,
        rowName: String,
        side: String,
        stepId: String,
        page: String? = null
    ) {
        // Before the target is set, for the reason written on startModeRecord: a refused press must not
        // leave a target behind, because the target is what lets an automatic session start on a live run.
        if (TapGate.runActive) {
            TeachDiag.report(context, TeachDiag.Cause.RUN_LIVE)
            return
        }
        if (EventRecorder.active) {
            TeachDiag.report(context, TeachDiag.Cause.ALREADY_RECORDING)
            return
        }
        TeachDiag.clear()
        recordTarget = RecordTarget(
            isRow = true, id = rowId, side = side, name = rowName, stepId = stepId, page = page
        )
        start(context)
    }

    fun cancelModeRecord() {
        recordTarget = null
    }

    fun start(context: Context, arm: Boolean = true) {
        armSession = arm
        // The session's counters start when he asks for the session, not when the recorder arms. The
        // recorder arms after the consent chain and after the presses that take him into the game, so a
        // reset at arm threw away the touches this count was added to see - the ones that arrive while a
        // session is aimed and nothing is recording yet.
        // Only a request that can begin a session starts its counters. A press on the teach button while
        // one is already recording is refused below with ALREADY_RECORDING, and it used to zero the
        // counters of the session that is still running - so a second press made a live session answer
        // «لمسات: 0» on the one line that exists to say whether his presses reached the app.
        if (!EventRecorder.active) RecordDiag.reset()
        try {
            startChecked(context)
        } catch (e: Throwable) {
            com.fishbot.ui.Crash.note(context, e)
            TeachDiag.report(context, TeachDiag.Cause.FAILED)
        }
    }

    private fun startChecked(context: Context) {
        // A run is live: the projection is already reading the screen, and a teach started on top of it
        // is a second capture path on the same frames - the same reason the automatic session refuses
        // this, which was refused there and nowhere here.
        if (TapGate.runActive) {
            startRefusedLive = true
            TeachDiag.report(context, TeachDiag.Cause.RUN_LIVE)
            return
        }
        if (EventRecorder.active) {
            // A session is already recording. Returning here in silence made a teach press on a page
            // look like a dead button: nothing recorded, nothing said.
            TeachDiag.report(context, TeachDiag.Cause.ALREADY_RECORDING)
            return
        }
        // The last session's failure goes with the session that failed. The three aimed doors do this
        // and this one did not, and this is the door behind the plain «سجّل» button: after a teach that
        // produced nothing, the sentence it ended with stayed up - home prints TeachDiag.line as its
        // warning - so a new session began under the previous one's fault, and he went looking for a
        // problem in a teach that was working.
        TeachDiag.clear()
        // The game package is learned from a press, not from here. What this read was the last app
        // other than ours to come to the front, which is the game only if he happened to come from it:
        // a teach begun after a message learned the messenger as the game, for good, because learning
        // never replaces a value it already has. From then on every press he made in the game was
        // refused as «دوسة بره اللعبة» and the teach saved nothing, the automatic session started when
        // the messenger came to the front, and a run refused to press at all. The press path learns it
        // instead - see FishAccessibilityService's click branch, where the app he is pressing in while
        // a teach is recording is the game by his own act.
        if (!CaptureService.running) {
            // Said out loud, because the next thing he sees is his own home page: without this line
            // the press reads as "nothing happened" and the consent question that follows looks like
            // something the app did on its own.
            com.fishbot.ui.Say.instruction(
                context,
                "محتاج إذن الالتقاط الأول — وافق على السؤال، والتسجيل يبدأ بعدها"
            )
            // The system asks for capture once per session. Nothing else in the session needs a tap.
            awaitingConsent = true
            NavTrace.begin("الإعدادات", NavTrace.Source.AUTO, 0, "0,0")
            // The home screen starts a session the same way its badge does - accessibility, safe
            // mode, then the system consent - and answers AutoRecord from that result. It used to
            // go to MainActivity, which is the app's second settings screen.
            val i = Intent(context, HomeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(HomeActivity.EXTRA_START_CAPTURE, true)
            val opened = runCatching { context.startActivity(i) }.isSuccess
            if (!opened) {
                awaitingConsent = false
                startWithoutImages(context)
            }
            return
        }
        startNow(context, withImages = true)
    }

    /** The system dialog came back yes: wait for the service to come up, then record. */
    fun onConsentGranted(context: Context) {
        awaitingConsent = false
        awaitingChain = true
        startedCapture = true
        waitForCapture(context, 0)
    }

    /**
     * The consent this request was waiting for was never asked.
     *
     * A start that needs a capture session bounces to the home screen for the system's answer, and the
     * gates are asked on the way there - so a gate that refuses returns before anything is put to the
     * system. Nothing was on its way, and the request stayed armed anyway: the page answered «وافق على
     * إذن الالتقاط» about a dialog that did not exist, and the next consent he did answer - a plain
     * start from the badge - was read as this teach's, so the recorder armed over the row he had given
     * up on an hour earlier and saved what he played into its path.
     *
     * The aim goes with it: a request that was never made is not a request in flight.
     */
    fun onConsentNeverAsked() {
        if (!awaitingConsent) return
        awaitingConsent = false
        awaitingChain = false
        recordTarget = null
    }

    /**
     * The system dialog came back no.
     *
     * It used to start a session without images, and the session then ran to its end and reported the
     * game as not in front - so a permission he refused reached him as a sentence blaming the game, over a
     * recording that could never have worked. A refused projection is a refusal: nothing starts, the aim
     * goes with it, and the sentence says what happened and what to do. The no-images path stays where it
     * belongs - a device that cannot take screenshots at all (Android 8-10), which is not a refusal and
     * cannot be fixed by pressing again.
     */
    fun onConsentDenied(context: Context) {
        awaitingConsent = false
        awaitingChain = false
        // Nothing was recorded, so nothing is a request in flight.
        recordTarget = null
        TeachDiag.report(context, TeachDiag.Cause.CAPTURE_REFUSED)
        SafetyLog.write(context, "capture consent denied: recording not started")
        // Said as the refusal it is: this press started nothing, so it is not chatter, and with the notifications
        // switch off the press used to be silent. And the cause's own sentence above no longer promises a taps-only
        // recording - it is shared with a finished session that really did record taps, so it names the cause and
        // this door, which knows the outcome, says it.
        com.fishbot.ui.Say.refuse(
            context,
            "التعليم مبدأش — التقاط الشاشة اترفض. اضغط تاني ووافق على الإذن."
        )
    }

    private fun waitForCapture(context: Context, attempt: Int) {
        // The chain belongs to the session that asked for it: a cancelled one starts nothing.
        if (!awaitingChain) return
        if (CaptureService.running) {
            startNow(context, withImages = true)
            return
        }
        if (attempt >= 16) {
            SafetyLog.write(context, "capture did not come up; recording without images")
            TeachDiag.report(context, TeachDiag.Cause.NO_FRAMES)
            startWithoutImages(context)
            return
        }
        Handler(Looper.getMainLooper()).postDelayed({ waitForCapture(context, attempt + 1) }, 250)
    }

    private fun startNow(context: Context, withImages: Boolean) {
        if (EventRecorder.active) {
            // A second press while a session is running used to return in silence, which reads as a
            // button that does nothing. The aim goes with it: this press did not start a session, so
            // the row it named is not a request in flight.
            recordTarget = null
            TeachDiag.report(context, TeachDiag.Cause.ALREADY_RECORDING)
            return
        }
        awaitingChain = false
        startRefused = false
        startRefusedLive = false
        sessionWithImages = withImages
        val service = FishAccessibilityService.instance
        if (service == null || !service.startTapCapture(requireFrames = withImages)) {
            // The caller is told, not left to infer it from "not active": with the service up this is
            // the frames refusal (Android 8-10), not a closed service.
            startRefused = true
            SafetyLog.write(context, "recording not started: the service cannot see the screen")
            // A session that never started is not a request in flight. Left armed, the target made
            // autoStartRefusal answer "he asked for it" the next time he opened the game, so the app
            // started a recording aimed at a row he had given up on an hour earlier and saved what he
            // played into its path. The consent chain keeps its aim - that request really is going.
            recordTarget = null
            TeachDiag.report(context, TeachDiag.Cause.SERVICE_OFF)
            return
        }
        if (!armSession) {
            // The capture is up and nothing arms: no recorder, no status line, no toast, nothing that says a
            // session is recording when none is. startedCapture is what releases the projection when he leaves
            // the game.
            return
        }
        EventRecorder.start()
        // Armed for the length of the session. A whole-event teach checkpoints its draft on every
        // tap that lands; a one-step repair is that one tap, so the same callback ends the session
        // instead - he presses the control once and the row's step is replaced, with no stop of his
        // own and no second press to make by mistake.
        val app = context.applicationContext
        EventRecorder.onTapLanded = if (recordTarget?.stepId != null) {
            { stopAndSave(app) }
        } else {
            { checkpointSoon(app) }
        }
        // The teach's own ceiling, said where it happens. Six minutes in, the recorder stops taking
        // presses and the session stays armed for his stop - and until this line it said nothing, so a
        // long event was taught for minutes into a recorder that had already gone deaf, and the count
        // in the toast at the end was the only clue, with no line to read it against.
        EventRecorder.onCeiling = {
            com.fishbot.safety.SafetyLog.write(app, "teach: the ceiling stopped the recorder at ${EventRecorder.MAX_MS / 60_000} min")
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                android.widget.Toast.makeText(
                    app,
                    "التعليم وقف عند " + com.fishbot.ui.Counts.minutes((EventRecorder.MAX_MS / 60_000).toInt()) +
                        " — الدوسات الجديدة مش بتتسجل. اقفله لو خلصت",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
        LiveStatus.onRecordingStarted(withImages = withImages, automatic = startedAutomatically)
        LiveStatus.onGame(gamePackage(context))
        val account = AccountStore.activeLabel(context)
        SafetyLog.write(context, "recording started on $account" + if (withImages) "" else " (no images)")
        // The toast names what he is recording. A session started from a row carries the row's name;
        // a mode carries none, so its line is the one it always was.
        val what = recordTarget?.name.orEmpty()
        Toast.makeText(
            context,
            "بسجّل" + (if (what.isBlank()) "" else " $what") +
                (if (withImages) "" else " من غير صور") + " على $account",
            Toast.LENGTH_SHORT
        ).show()
        // A teach he starts from the app leaves the phone showing fish-bot: the consent chain runs,
        // the recorder arms, and the presses that take him from the app into the game land inside the
        // recording window - so a fresh teach can begin with the launcher and the app instead of the
        // game. The app knows the game's package and is allowed to open it, so it opens it here:
        // after the toast, never before the consent, because an activity started earlier pushes the
        // app to the background and the consent dialog then has nothing to come back to.
        if (recordTarget != null) openGame(context)
    }

    /**
     * Opens the game for a session he started from the app, and says one sentence when it cannot.
     *
     * The session stays armed either way. The game's package is learned from what the accessibility
     * service sees in front, so a phone that has never run a session has no package to launch yet;
     * refusing to arm the teach in that case would leave him with no way to teach at all. What the
     * sentence buys is that the failure is not silent: without it the session records the launcher
     * and nothing says why the row came out with the wrong steps.
     */
    internal fun openGame(context: Context) {
        // The family, not the one id the profile names: his phone has the Arabic build installed
        // (com.igg.android.castleclasharb) while the profile names the base package, and the log said
        // «no launch intent for the game package 'com.igg.castleclash'» at the start of every teach while the
        // same session named both ids as one family. The first member that is actually installed wins.
        val family = gamePackages(context)
        val launchable = launchablePackage(family) { runCatching {
            context.packageManager.getLaunchIntentForPackage(it)
        }.getOrNull() != null }
        val pkg = launchable ?: ""
        val intent = if (pkg.isBlank()) null else runCatching {
            context.packageManager.getLaunchIntentForPackage(pkg)
        }.getOrNull()
        if (intent == null) {
            SafetyLog.write(
                context,
                "teach: no launch intent for the game package '$pkg' (family " +
                    family.joinToString(",") + ")"
            )
            Toast.makeText(
                context,
                "مش عارف أفتح اللعبة لوحدي — افتحها إنت والخطوات هتتسجل من جواها",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        SafetyLog.write(context, if (opened) "teach: opened $pkg" else "teach: opening $pkg threw")
    }

    /**
     * No capture this session: the taps and their timing are still the session, so they are kept
     * and the event is saved marked for review. Nothing pretends the pictures are there.
     */
    fun startWithoutImages(context: Context) {
        if (EventRecorder.active) return
        val service = FishAccessibilityService.instance
        if (service == null) {
            SafetyLog.write(context, "recording not started without images: the service is off")
            TeachDiag.report(context, TeachDiag.Cause.SERVICE_OFF)
            return
        }
        service.startTapCapture(requireFrames = false)
        startNow(context, withImages = false)
    }

    fun stopAndSave(context: Context) {
        try {
            stopAndSaveChecked(context)
        } catch (e: Throwable) {
            com.fishbot.ui.Crash.note(context, e)
            TeachDiag.report(context, TeachDiag.Cause.SAVE_FAILED)
        }
    }

    private fun stopAndSaveChecked(context: Context) {
        if (!EventRecorder.active) return
        val app = context.applicationContext
        // The capture stops here, on the caller's thread. The cropping, the per-tap anchor search
        // and the matcher - seconds of work on a long teach - go to a worker; everything that talks
        // to him comes back on the main thread.
        FishAccessibilityService.instance?.stopTapCapture()
        LiveStatus.onRecordingStopped()
        val target = recordTarget
        recordTarget = null
        // Written before the worker starts: a teach is five minutes of his time, and until now
        // nothing was on disk until the crops finished. A kill in that window lost all of it.
        // A one-step repair has no draft: its recovery is a pictureless step written over a row
        // that already has real ones, and the step it replaces is not lost while the row stands.
        if (target?.stepId == null) writeDraft(app, target, EventRecorder.tapsSnapshot())
        stopCheckpoints()
        EventRecorder.stopAsync { steps ->
            // The save writes one PNG per step and one mask per step, and a long teach is a hundred
            // of them. The crops moved to a worker and the pictures follow them here: encoding them
            // on the main thread is what froze the screen at the moment he pressed stop.
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            val aimed = target
            // The account the save is written under, read once and handed to both the write and the
            // stamps that go with it: the write defaults to the active account, and the stamps the run
            // reads have to be cleared under the same one.
            val saveAccount = AccountStore.active(app)
            Thread {
                val saved = try {
                    when {
                        aimed == null -> false
                        // A repair writes one step and leaves the rest of the path as it was: the
                        // same id, the same place, the same timeout - only the picture and what was
                        // learned about it change.
                        aimed.stepId != null -> steps.firstOrNull()
                            ?.let { one ->
                                val ok = EventRows.replaceStep(
                                    app, aimed.id, aimed.side, aimed.stepId, one, saveAccount
                                )
                                // The row is being written anyway, so this is the one moment a step's learned
                                // wait can be stored without a write of its own. The repaired step is skipped:
                                // its history went with the picture it was measured on.
                                if (ok && aimed.isRow) refreshLearnedWaits(app, aimed.id, aimed.stepId)
                                // A repaired step is a new path for that row: the run stamps of the old one
                                // would hold it back for the half hour he reads as the fix not working.
                                if (ok && aimed.isRow) forgetRunStamps(app, saveAccount, aimed.id)
                                ok
                            }
                            ?: false
                        aimed.isRow -> EventRows.saveSteps(
                            app, aimed.id, aimed.name, aimed.side, steps, saveAccount
                        ).also { ok -> if (ok) forgetRunStamps(app, saveAccount, aimed.id) }
                        else -> ModeCatalogue.saveSteps(app, aimed.id, aimed.side, steps)
                    }
                } catch (e: Throwable) {
                    com.fishbot.safety.SafetyLog.write(
                        app, "teach save threw: ${e.javaClass.simpleName}: ${e.message}"
                    )
                    false
                }
                main.post { saveSteps(app, target, steps, saved) }
            }.start()
        }
    }

    /**
     * Drops the row's run stamps when its steps are rewritten, so the next sweep offers it.
     *
     * The hold is the app's own pacing and it is right for a row whose path has not changed; a row he has
     * just re-taught or repaired has a path that has never run, and the stamps of the old one are what
     * made it wait half an hour while every other row played. Called with the account the write went to,
     * because that is the state file the run reads.
     */
    private fun forgetRunStamps(app: Context, accountId: String, rowId: String) {
        try {
            FlowState(app, accountId).forget(rowId)
        } catch (e: Throwable) {
            com.fishbot.safety.SafetyLog.write(
                app, "teach: run stamps not cleared for $rowId: ${e.javaClass.simpleName}: ${e.message}"
            )
        }
    }

    /**
     * Stores the waits the ledger has earned for the steps of a row a repair just wrote.
     *
     * Only here, and only for the steps the repair did not touch: the repaired step's history went with its
     * picture, and a step whose history says nothing keeps the wait he taught it. Nothing is written when
     * the ledger is empty or says no step has earned a different wait, and a row he never repairs never
     * learns one - that step keeps running on his own number.
     *
     * The ledger names a step by its slot id alone - `path-1`, `play-2` - and every row has those same ids,
     * so the history is read per row: this row's own events, `rowpath:<id>` and `rowplay:<id>`. Read whole,
     * one row's slow second step would raise the learned wait of every other row's second step, and a step
     * that never answers in one row would look never-found in all of them.
     */
    private fun refreshLearnedWaits(context: Context, rowId: String, repairedStepId: String) {
        runCatching {
            val row = EventRows.get(context, rowId) ?: return
            val file = RunLedger.file(context)
            if (!file.isFile) return
            val attempts = com.fishbot.learn.AttemptHistory.parseAll(file.readText())
            // The wait each step runs with, from the row's own steps: it is half the late-timeout floor, and a step
            // that never hit has no other half.
            val budgetOf: (String) -> Long = { id ->
                (row.path + row.play).firstOrNull { it.id == id }
                    ?.let { com.fishbot.learn.WaitBudget.effective(it) } ?: 0L
            }
            val health = mapOf(
                ModeCatalogue.KIND_PATH to com.fishbot.learn.AttemptHistory.healthOf(
                    attempts.filter { it.event == "rowpath:$rowId" }, budgetOf
                ),
                ModeCatalogue.KIND_PLAY to com.fishbot.learn.AttemptHistory.healthOf(
                    attempts.filter { it.event == "rowplay:$rowId" }, budgetOf
                )
            )
            for ((kind, steps) in listOf(ModeCatalogue.KIND_PATH to row.path, ModeCatalogue.KIND_PLAY to row.play)) {
                val forThisKind = health[kind].orEmpty()
                if (forThisKind.isEmpty()) continue
                for (step in steps) {
                    if (step.id == repairedStepId) continue
                    val learned = com.fishbot.learn.WaitBudget.learn(step, forThisKind[step.id]) ?: continue
                    // With the marker: learn() writes from the tap base by construction (it caps with
                    // ceilingOf(taught, waited)), so this number is not one the rebase pass has to move. Written
                    // without it, the number read as one from before the base moved and the next pass added the
                    // pause to it - and the learner only grows, so there was no way back.
                    EventRows.setStepWait(context, rowId, kind, step.id, learned, tapBase = true)
                }
            }
        }
    }

    internal fun draftFile(context: Context) = java.io.File(context.filesDir, "teach-draft.json")

    /** The id the events-section teach writes its draft under. It saves into the profile, not a row. */
    internal const val PROFILE_DRAFT_ID = "profile"

    /**
     * The draft for the events-section teach.
     *
     * That path saves into the profile rather than into a row, so it had no draft at all: a kill
     * between the press and the save lost the whole session - the exact gap the row path closed
     * with its own draft. The taps are written the moment he presses stop; the pictures are not,
     * and a recovered draft of this kind is a record of what he pressed rather than a runnable
     * event. It is dropped when the save lands.
     */
    internal fun writeProfileDraft(context: Context, taps: List<EventRecorder.Tap>) {
        try {
            val json = org.json.JSONObject().apply {
                put("isRow", false)
                put("id", PROFILE_DRAFT_ID)
                put("side", PROFILE_DRAFT_ID)
                put("name", "تسجيل من صفحة الأحداث")
                put("at", System.currentTimeMillis())
                put("taps", org.json.JSONArray().apply {
                    taps.forEach { t ->
                        put(org.json.JSONArray().apply { put(t.ts); put(t.x.toDouble()); put(t.y.toDouble()) })
                    }
                })
            }
            writeDraftFile(draftFile(context), json.toString())
        } catch (e: Throwable) {
            com.fishbot.safety.SafetyLog.write(context, "profile draft not written: ${e.message}")
        }
    }

    /** Drops the draft. Called when the real save lands, and by the test that proves it. */
    internal fun discardDraft(context: Context) {
        draftFile(context).delete()
    }

    /**
     * The checkpoint worker: one thread, at most one write every [CHECKPOINT_MS].
     *
     * A teach is five minutes of his time and nothing used to be on disk until he pressed stop. Now
     * every tap that lands asks for a checkpoint, the ask is throttled here, and the write happens on
     * this worker rather than on the thread that saw the tap - so the draft is never more than two
     * seconds behind what he has done.
     */
    private var checkpointWorker: java.util.concurrent.ExecutorService? = null
    private val checkpointLock = Any()
    @Volatile
    private var lastCheckpointAt = 0L

    internal fun checkpointSoon(context: Context) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        synchronized(checkpointLock) {
            if (now - lastCheckpointAt < CHECKPOINT_MS) return
            lastCheckpointAt = now
        }
        val target = recordTarget ?: return
        val taps = EventRecorder.tapsSnapshot()
        val worker = synchronized(checkpointLock) {
            checkpointWorker ?: java.util.concurrent.Executors.newSingleThreadExecutor { r ->
                Thread(r, "teach-checkpoint").apply { isDaemon = true }
            }.also { checkpointWorker = it }
        }
        try {
            worker.execute { writeDraft(app, target, taps) }
        } catch (e: Throwable) {
            com.fishbot.safety.SafetyLog.write(app, "teach checkpoint not queued: ${e.message}")
        }
    }

    /** Stops asking for checkpoints. The draft itself is left exactly where it is. */
    internal fun stopCheckpoints() {
        EventRecorder.onTapLanded = null
        EventRecorder.onCeiling = null
        synchronized(checkpointLock) {
            checkpointWorker?.shutdown()
            checkpointWorker = null
            lastCheckpointAt = 0L
        }
    }

    /** At most one checkpoint every two seconds: a long teach is a hundred taps. */
    private const val CHECKPOINT_MS = 2_000L

    internal fun writeDraft(context: Context, target: RecordTarget?, taps: List<EventRecorder.Tap>) {
        if (target == null) return
        try {
            val json = org.json.JSONObject().apply {
                put("isRow", target.isRow)
                put("id", target.id)
                put("side", target.side)
                put("name", target.name)
                // The account the teach was on. Without it the draft landed on whichever account was
                // active at the next launch: a teach on account 2 killed before it saved came back into
                // account 1 as a row with no pictures and press points measured on a screen account 1
                // never showed him.
                put("account", com.fishbot.store.AccountStore.active(context))
                put("at", System.currentTimeMillis())
                put("taps", org.json.JSONArray().apply {
                    taps.forEach { t ->
                        put(org.json.JSONArray().apply { put(t.ts); put(t.x.toDouble()); put(t.y.toDouble()) })
                    }
                })
            }
            writeDraftFile(draftFile(context), json.toString())
        } catch (e: Throwable) {
            com.fishbot.safety.SafetyLog.write(context, "teach draft not written: ${e.message}")
        }
    }

    /**
     * Writes a draft through a sibling file and a rename, never in place.
     *
     * A kill inside a truncate-and-write leaves half a JSON document, and recoverDraft parses the draft
     * in a try - so the mechanism built to survive a kill is what lost the teach. It is not a rare
     * window: the checkpoint writes every two seconds for the length of a teach, about a hundred and
     * fifty of them.
     *
     * The profile draft already did this and the checkpoint did not. One helper now, called by both, so
     * there is one way a draft reaches the disk. The fallback keeps the write from being lost on a file
     * system where a rename over an existing file is refused.
     */
    internal fun writeDraftFile(file: java.io.File, text: String) {
        val temp = java.io.File(file.parentFile, file.name + ".tmp")
        temp.writeText(text)
        if (!temp.renameTo(file)) {
            file.writeText(text)
            temp.delete()
        }
    }

    /**
     * A draft left by a stop that never finished - the app was killed between the press and the
     * save. Its taps come back as steps with no pictures, which is a path he can re-teach step by
     * step instead of five minutes that vanished.
     *
     * Three rules, each of them a way this could do harm instead of good:
     *  - it never deletes the draft unless the steps actually landed, so a failure leaves it waiting;
     *  - it never overwrites a side that already has steps: a row he can run is worth more than a
     *    dead session's taps, and a silent overwrite of a taught path is the worst outcome here;
     *  - a mode's draft is left alone rather than half-recovered: the mode save path drops a step
     *    with no picture, so recovering one there would lose it silently.
     */
    /** Why the last recovery did what it did. Read by the test that proves the path. */
    @JvmField
    var lastDraftNote: String = ""

    /**
     * Which account a recovered draft belongs to, or null when it has none left.
     *
     * A draft written before the account was on it carries nothing, and falls back to the account active
     * now - exactly where it landed before this field existed, so an ordinary draft recovered on the
     * same account lands where it always did. A draft that names an account still on the phone goes to
     * that account, whatever is active at launch. A draft that names one that is gone answers null: there
     * is nowhere to put it, and inventing an account would be the same defect in the other direction.
     *
     * Pure, and the reason it is separate: the file read and the store write need a Context, this does not.
     */
    internal fun draftAccount(saved: String, active: String, exists: (String) -> Boolean): String? =
        if (saved.isBlank()) active else if (exists(saved)) saved else null

    /** The largest draft worth reading back at launch: a few hundred taps, with room to spare. */
    private const val MAX_DRAFT_BYTES = 4L * 1024 * 1024

    /** The name a draft that can never be saved is kept under, out of the recovery path's way. */
    private const val REFUSED_DRAFT = "teach-draft.refused.json"

    /**
     * Closes a draft that can never be saved, once.
     *
     * Renamed rather than deleted: the taps he pressed stay on the phone for a diagnostic, and the file stops being
     * re-read and re-logged on every launch and stops being able to resurrect an old teach into a row that has since
     * emptied. The rule that a draft is never deleted unless its steps landed is about the recoverable draft - it
     * protects work that can still be saved, and nothing here can be.
     */
    private fun refuseDraft(context: Context, f: java.io.File, why: String) {
        runCatching { f.renameTo(java.io.File(f.parentFile, REFUSED_DRAFT)) }
        lastDraftNote = why
        com.fishbot.safety.SafetyLog.write(context, "teach draft not recovered: $why")
    }

    fun recoverDraft(context: Context): Int {
        lastDraftNote = "started"
        val f = draftFile(context)
        if (!f.isFile) return 0
        // A draft is a few dozen taps. A file far bigger than that is not a teach he needs back, and
        // reading it whole on the launch path is the one thing here that can run out of memory on a
        // phone that is short of it - so it is left on disk and said in one line instead.
        if (f.length() > MAX_DRAFT_BYTES) {
            refuseDraft(context, f, "too big: ${f.length()} bytes")
            return 0
        }
        return try {
            val json = org.json.JSONObject(f.readText())
            val taps = json.optJSONArray("taps") ?: org.json.JSONArray()
            val rowId = json.optString("id")
            val side = json.optString("side")
            val isRow = json.optBoolean("isRow", true)
            if (taps.length() == 0 || rowId.isBlank()) {
                refuseDraft(context, f, "empty: no taps or no row")
                return 0
            }
            if (rowId == PROFILE_DRAFT_ID) {
                // The events-section teach saves into the profile, and a draft has no pictures, so
                // there is nothing here that could be restored as a runnable event. The taps stay
                // on disk and the note says what they are, instead of the file being deleted or a
                // pictureless event being invented from them.
                refuseDraft(context, f, "profile taps=" + taps.length())
                return 0
            }

            // Which account the draft belongs to, decided before anything is written: a draft from an
            // older build carries no account and falls back to the active one, as it always did, and a
            // draft whose account has been removed writes nothing at all - the taps stay on disk, which
            // is what this draft's own rules already say for the case it cannot be sure about.
            val savedAccount = json.optString("account")
            val account = draftAccount(
                savedAccount,
                com.fishbot.store.AccountStore.active(context)
            ) { com.fishbot.store.AccountStore.exists(context, it) }
            if (account == null) {
                lastDraftNote = "account gone"
                com.fishbot.safety.SafetyLog.write(
                    context, "teach draft not recovered: account gone (" + savedAccount + ")"
                )
                return 0
            }
            val existing = if (isRow) com.fishbot.store.EventRows.get(context, rowId, account) else null
            // The same guard for a mode, which had none: a mode's steps are in its own document, and the
            // mode branch below writes the array it is given - so a draft left by a teach the phone killed
            // half way replaced the mode's taught path with pictureless steps on the next launch. A step
            // with no picture cannot be matched, so the mode it replaced could not run at all, and the
            // draft is only ever written by the checkpoint of a teach that never reached its save.
            val already = if (isRow) {
                if (side == com.fishbot.store.EventRows.KIND_PATH) {
                    existing?.path?.isNotEmpty() == true
                } else {
                    existing?.play?.isNotEmpty() == true
                }
            } else {
                com.fishbot.record.ModeCatalogue.hasSteps(context, rowId, side, account)
            }
            if (already) {
                // Decided once, here. Left in place, this line was re-logged on every launch and the file stayed for
                // ever - and if that row later emptied, the save branch below wrote this old teach into it as
                // pictureless steps that could never match. Renamed, so the diagnostics survive and the path closes.
                refuseDraft(context, f, if (isRow) "row already has steps" else "mode already has steps")
                return 0
            }
            val steps = (0 until taps.length()).map { i ->
                val t = taps.getJSONArray(i)
                EventRecorder.Step(
                    id = "draft-$i",
                    crop = null,
                    taps = 1,
                    pressX = t.getDouble(1).toFloat(),
                    pressY = t.getDouble(2).toFloat(),
                    anchorNote = "من مسودة التعليم — من غير صورة"
                )
            }
            val saved = if (isRow) {
                com.fishbot.store.EventRows.saveDraftSteps(
                    context, rowId, json.optString("name"), side, steps, account
                )
            } else {
                // A mode's path takes a step with no picture now, so a mode draft is recovered the
                // same way a row's is.
                com.fishbot.record.ModeCatalogue.saveSteps(context, rowId, side, steps, account)
            }
            if (saved) {
                teachSaves++
                discardDraft(context)
            }
            com.fishbot.safety.SafetyLog.write(context, "teach draft recovered: ${steps.size} steps, saved=$saved")
            lastDraftNote = "steps=" + steps.size + " saved=" + saved
            if (saved) steps.size else 0
        } catch (e: org.json.JSONException) {
            // The file itself cannot be read: it is not a draft and never will be, so it goes the way of the rest.
            // Only a parse failure - any other throw can come from the store write below, and that draft's taps are
            // fine and still recoverable.
            refuseDraft(context, f, "unreadable: ${e.message}")
            0
        } catch (e: Throwable) {
            com.fishbot.safety.SafetyLog.write(context, "teach draft not recovered: ${e.message}")
            lastDraftNote = "threw: " + e.javaClass.simpleName + ": " + e.message
            0
        }
    }

    /** The save and everything he is told about it, on the main thread. */
    private fun saveSteps(
        context: Context,
        target: RecordTarget?,
        steps: List<EventRecorder.Step>,
        savedOnWorker: Boolean
    ) {
        if (target == null) {
            // A session with no target saves nothing, and it used to say so only in the log. One
            // plain line, because a teach that vanishes silently is the thing he cannot diagnose.
            com.fishbot.ui.Say.refuse(
                context,
                if (steps.isEmpty()) "التسجيل خلص من غير هدف — مفيش حاجة اتحفظت"
                else "التسجيل خلص من غير هدف — ابدأ التعليم من صفحة الحدث"
            )
        }
        if (target != null) {
            // Written on a worker already: this only reports what it found.
            val saved = savedOnWorker
            // The page that asked for this is not on screen - the game is - so the result is left
            // where it will look for it when it comes back.
            if (target.stepId != null) {
                lastStepRepair = StepRepair(
                    target.id, target.side, target.stepId, saved, System.currentTimeMillis()
                )
            }
            SafetyLog.write(
                context,
                if (saved) "${if (target.isRow) "row" else "mode"} ${target.id}: ${target.side} saved (${steps.size} steps)"
                else "${if (target.isRow) "row" else "mode"} ${target.id}: ${target.side} save failed (${steps.size} steps)"
            )
            // A press that did not become a step, said out loud at the moment the path is saved: the
            // path is one press shorter than what he did, and without this line the only place that
            // shows is a step count he has to remember.
            for (line in EventRecorder.teachRefusals) SafetyLog.write(context, "teach: $line")
            // And one line per step that was kept, so «path saved (2 steps)» can be pointed at: which press,
            // where, and whether it carried a picture.
            for (line in EventRecorder.teachStepLines) SafetyLog.write(context, "teach: $line")
            if (saved) {
                teachSaves++
                // The same question that gates the write, gating the discard: a repair has no draft, and its cure is
                // the step itself. There is one slot on disk, so an ungated discard let any successful repair of any
                // step on any event erase the only copy of a full teach that had not been saved yet - the full teach
                // then had to be redone by hand, the "teach draft recovered" line never appeared, and the draft that
                // existed to save it is what lost it.
                if (target.stepId == null) discardDraft(context)
            }
            if (saved) {
                TeachDiag.clear()
                // The last step keeps its real action now, so there is no «stage did not end» state
                // to warn about: the warning that used to live here could only ever be true.
                Toast.makeText(
                    context,
                    if (target.stepId != null) "اتبدّلت الخطوة"
                    else "اتحفظ: " + (if (target.name.isBlank()) "" else target.name + " — ") +
                        com.fishbot.ui.Steps.of(steps.size),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                // A teach that saved nothing says which cause it had: the row he pressed is the
                // place he will look, so the sentence stays on the screen after the toast is gone.
                val cause = if (steps.isNotEmpty()) {
                    TeachDiag.Cause.SAVE_FAILED
                } else if (EventRecorder.autoStopped) {
                    TeachDiag.Cause.STOPPED_EARLY
                } else {
                    TeachDiag.diagnose(
                        serviceOn = FishAccessibilityService.instance != null,
                        // The family, not the singular: `gamePackage` is the learned value or the profile's
                        // default, and on his phone it said Samsung's launcher while the tree read the game.
                        // A comparison against it answered "not in the game" over a game in front, and that
                        // answer is the sentence he acted on.
                        gameInFront = com.fishbot.record.AutoRecord.isTheGamePackage(
                            context,
                            FishAccessibilityService.instance?.lastForegroundPackage
                        ),
                        // The touches the recorder was live for. Clicks were added here, and a click from
                        // any screen made «مفيش لمسة» unreachable - 2 clicks and 0 touches read as 2.
                        touches = RecordDiag.touchStarts,
                    // The phone's own count, which is the one that says whether the presses arrived.
                    seen = RecordDiag.touchesSeen,
                        frames = RecordDiag.frames,
                        diffs = RecordDiag.diffsAccepted,
                        steps = steps.size,
                        noImages = !sessionWithImages
                    )
                }
                SafetyLog.write(context, "teach ${target.id}/${target.side}: nothing saved — $cause ${RecordDiag.summary()}")
                TeachDiag.report(context, cause)
                if (cause == TeachDiag.Cause.SAVE_FAILED) {
                    // The toast goes; this stays. A teach is five minutes of his time and the draft
                    // is still on disk, so the line says both instead of leaving him with a flash.
                    // A repair has no draft: it either replaced the step or it did not.
                    com.fishbot.ui.Say.refuse(
                        context,
                        if (target.stepId != null) "الخطوة ما اتبدلتش — جرّب تاني"
                        else "التعليم ما اتحفظش — الخطوات لسه في المسودة، جرّب تقفل التسجيل تاني"
                    )
                }
            }
            return
        }
        if (steps.isEmpty()) {
            // Never silent: the run says which of the causes it actually had.
            SafetyLog.write(context, "recording stopped: nothing was captured — ${RecordDiag.summary()}")
            val cause = if (EventRecorder.autoStopped) {
                TeachDiag.Cause.STOPPED_EARLY
            } else {
                TeachDiag.diagnose(
                    serviceOn = FishAccessibilityService.instance != null,
                    gameInFront = com.fishbot.record.AutoRecord.isTheGamePackage(
                        context,
                        FishAccessibilityService.instance?.lastForegroundPackage
                    ),
                    touches = RecordDiag.touchStarts,
                    // The phone's own count, which is the one that says whether the presses arrived.
                    seen = RecordDiag.touchesSeen,
                    frames = RecordDiag.frames,
                    diffs = RecordDiag.diffsAccepted,
                    noImages = !sessionWithImages
                )
            }
            TeachDiag.report(context, cause)
            return
        }
        // A session that was never aimed at an event has nothing to be saved as. This used to fall
        // through to the generic path and invent "حدث N" out of whatever he pressed on the way into
        // the game, so a recording nobody asked for appeared in the list as a taught event. It now
        // says so, and saves nothing.
        // Said in the log, not on the screen: automatic recording is on by default, so this runs
        // every time he leaves the game, and a toast on every exit is a change he would feel.
        SafetyLog.write(
            context,
            "recording stopped: no event was chosen — nothing saved (${steps.size} steps) — ${RecordDiag.summary()}"
        )
    }

    /** Capture was started for the game, so it is let go when the game is closed. */
    private fun stopCaptureIfOurs(context: Context) {
        if (!startedCapture) return
        startedCapture = false
        if (!CaptureService.running) return
        runCatching {
            context.startService(
                Intent(context, CaptureService::class.java).setAction(CaptureService.ACTION_STOP)
            )
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences("engine", Context.MODE_PRIVATE)

    private const val KEY_PACKAGE = "game.package"
    private const val KEY_AUTO = "auto.enabled"

    /** Written beside the value, once, the first time he touches the switch. See [autoEnabled]. */
    private const val KEY_AUTO_CHOSEN = "auto.enabled.chosen"
}
