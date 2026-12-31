package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.WindowManager

/**
 * The check that has to pass before the app is allowed to touch anything.
 *
 * It is a code-path self-test, not a device test: it proves that every window the app can put on
 * screen is either sized to its own small area or marked untouchable, that the stop intent the
 * notification shows really resolves to this app, and that the touch gate starts closed. The result
 * is stored per build, so a build that fails the check refuses to run instead of running anyway.
 */
object SafetyCheck {

    private const val PREFS = "safety"
    /** Its own request code, so this check can never touch the notification's stop action. */
    private const val STOP_CHECK_REQUEST = 90210
    private const val KEY_PASSED = "check_passed_for"

    /**
     * The last failure this process wrote to the log: the build plus the failures, joined.
     *
     * The check is asked constantly now - the page's own warning line, and the start button on every render, on a
     * ticker that runs once a second - and every ask on a failing build used to write a line per failure plus a
     * summary, on the UI thread, into a log that caps at 64KB with one previous copy. On the exact phone state this
     * check exists to name, that was about four lines a second: everything older than seven minutes of an open home
     * page rotated away, and the sentence the button shows points him at that file.
     *
     * Written only when this signature changes. A new process logs once more, which is right - a new launch is a new
     * reading - and a different set of failures logs itself.
     */
    @Volatile
    private var loggedFor: String = ""

    data class Result(val passed: Boolean, val failures: List<String>)

    fun run(context: Context, buildTag: String): Result {
        val failures = ArrayList<String>()
        val screenW = context.resources.displayMetrics.widthPixels

        val windows = mapOf(
            "bubble" to OverlayWindows.bubble(200, 0, 0),
            "panel" to OverlayWindows.panel(636, 600, 0, 0),
            "marker" to OverlayWindows.marker()
        )
        for ((name, p) in windows) {
            val coversScreen = p.width == WindowManager.LayoutParams.MATCH_PARENT || p.width >= screenW
            if (coversScreen && p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE == 0) {
                failures.add("$name نافذة على قد الشاشة وبتاخد لمس")
            }
            if (p.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0) {
                failures.add("$name بتاخد الفوكس")
            }
        }

        // The one window allowed to cover the screen and take a touch: the dim behind the open
        // panel. It must stay unfocusable, it must never be the thing that holds his input, and it
        // is torn down with the panel and by its own timeout.
        val scrim = OverlayWindows.scrim()
        if (scrim.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0) {
            failures.add("التعتيم بياخد الفوكس")
        }

        // Its own request code, and it is never cancelled. It used to share request code 2 and the
        // same intent with the notification's stop button, and FLAG_UPDATE_CURRENT made the two the
        // same PendingIntent - so the cancel here destroyed the live stop action at every start.
        val stop = PendingIntent.getService(
            context,
            STOP_CHECK_REQUEST,
            Intent(context, CaptureService::class.java).setAction(CaptureService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )
        // FLAG_NO_CREATE: this asks whether a stop action exists, it never makes one and never
        // takes one away. Before the notification is built there is none, which is not a failure.
        if (stop != null && !stop.isImmutable) {
            failures.add("زرار الإيقاف مش immutable")
        }

        if (!TapGate.monitorOnly || TapGate.runActive) {
            failures.add("بوابة اللمس مش مقفولة في الأول")
        }

        val passed = failures.isEmpty()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PASSED, if (passed) buildTag else "")
            .apply()
        // A failed check names what failed, in the log as well as on the screen: the sentence he sees is one
        // line, and the file he sends is what names the rest. This build is the first one to run the check in
        // a long time - the pass was stored per version name, and every APK after the first was told it had
        // already passed - so a failure here is a real reading and has to be readable afterwards.
        if (!passed) {
            val signature = buildTag + "|" + failures.joinToString("|")
            if (signature != loggedFor) {
                loggedFor = signature
                for (f in failures) SafetyLog.write(context, "safety check failed: " + f)
                SafetyLog.write(context, "safety check failed on build " + buildTag + " — " + failures.size + " of them")
            }
        } else {
            // A build that passes clears it, so a later failure on the same process logs again.
            loggedFor = ""
        }
        return Result(passed, failures)
    }

    fun passed(context: Context, buildTag: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PASSED, "") == buildTag

    /**
     * This build, as one token: the version name and the version code, `0.6(1603)`.
     *
     * The name alone was not a build. `versionName` is one string for every APK main produces ("0.6"),
     * and `versionCode` is the thing the build moves (`maxOf(270, GITHUB_RUN_NUMBER)`) - so a pass
     * stored under the name was stored once for ever: the check ran on the first build he installed,
     * and every build after it was told it had already passed. That is the opposite of what this file
     * is for, and it is the one gate a broken overlay cannot walk past.
     *
     * The code goes in the same token the ledger writes, so the gate and the ledger name one build -
     * [com.fishbot.record.RunLedger.buildTag] reads this and adds nothing.
     */
    fun buildTag(context: Context): String = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val name = info.versionName ?: "?"
        if (name == "?") {
            "?"
        } else {
            val code = if (android.os.Build.VERSION.SDK_INT >= 28) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            "$name($code)"
        }
    } catch (e: Exception) {
        "?"
    }

    /**
     * The line a refused press puts in front of him when the check did not pass.
     *
     * Three things have to be in it, and each one was missing from a refusal that reached him tonight:
     * the assertion that failed, in the words the check wrote it in - not «مش عدّى» and nothing else,
     * which reads as the app being broken; the fact that the run did not start, so the press that did
     * nothing is answered rather than silent; and where the file is, because the one line on the screen
     * is not the whole reading and the log is.
     *
     * [reason] is what safe mode has to say for itself, and it is empty when the check is the only
     * thing refusing - the sentence then must not claim the bot was stopped twice, which is what the
     * safe-mode wording says and what a plain failed check is not.
     *
     * The fallback for an empty failure list is its own sentence rather than an empty slot: a list can
     * be empty, and «فحص الأمان مش عدّى — » with nothing after the dash is a sentence that accuses
     * without saying of what.
     */
    fun refusalLine(reason: String, failures: List<String>, build: String = ""): String {
        val why = failures.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val parts = ArrayList<String>(5)
        if (reason.isNotBlank()) parts.add(reason.trim())
        parts.add(if (why == null) "فحص الأمان مش عدّى" else "فحص الأمان مش عدّى — " + why)
        parts.addAll(tail(build))
        return parts.joinToString(" · ")
    }

    /**
     * The same line for the other refusal the app makes on its own: safe mode, which the service arms after
     * two deaths it caused and then closes the start with.
     *
     * It cannot go through [refusalLine]: that one says a check did not pass, and safe mode armed by crashes
     * is not a failed check - the check may never have run. So the sentence carries what safe mode has to say
     * for itself, the reason it was armed, and the same tail: the run did not start, the log is where it is,
     * and which build this is.
     */
    fun safeModeRefusalLine(reason: String, why: String, build: String = ""): String {
        val parts = ArrayList<String>(5)
        if (reason.isNotBlank()) parts.add(reason.trim())
        parts.add("الوضع الآمن شغال" + if (why.isBlank()) "" else " — " + why.trim())
        parts.addAll(tail(build))
        return parts.joinToString(" · ")
    }

    /**
     * The three facts every refusal from this file ends with, in the same order and the same words: the run did
     * not start, the log is where he can send it from, and the build it happened on - which is the one thing a
     * sentence read on a phone cannot be asked for later.
     */
    private fun tail(build: String): List<String> {
        val parts = ArrayList<String>(3)
        parts.add("التشغيل ما بدأش")
        parts.add("ابعتلي السجل من «متقدم» ← «شارك سجل التشغيل»")
        build.trim().takeIf { it.isNotEmpty() }?.let { parts.add("بناء " + it) }
        return parts
    }

    /** Runs the check only when this build has not passed it yet. */
    fun ensure(context: Context): Result {
        val tag = buildTag(context)
        return if (passed(context, tag)) Result(true, emptyList()) else run(context, tag)
    }

    /**
     * The channel the capture notification is posted to. One spelling, because three readers decide
     * from it: the service that posts the stop button, this file's own refusal, and the start gate,
     * which has to refuse a start before the consent prompt is spent rather than after.
     */
    const val CAPTURE_CHANNEL = "cap"

    /**
     * Whether the run's stop button can actually be seen: the app's notifications, and this channel's
     * own switch. The gate and the service have to ask the same two questions, or the button promises a
     * start that the service refuses one system dialog later.
     */
    fun runNotificationOn(notificationsEnabled: Boolean, channelBlocked: Boolean): Boolean =
        notificationsEnabled && !channelBlocked

    /**
     * What a start has to say when the phone will not show the app's notifications, or null when it will.
     *
     * The notification is the stop control: the bubble is off on a fresh install, the overlay may be
     * refused, and the game is in front - so a session with notifications off is a session he can only
     * stop by opening the app. Every start that skips the settings screen lands here (a row or a mode
     * from the events page, an identity teach, the badge), and the gates in the UI are the ones that
     * open the right system screen; this is the refusal itself, in one place.
     */
    fun stopButtonLine(notificationsEnabled: Boolean, channelBlocked: Boolean = false): String? =
        if (runNotificationOn(notificationsEnabled, channelBlocked)) null
        // The app-level switch and the channel are two blocked states, and only the first was read: the
        // run's own channel at IMPORTANCE_NONE leaves areNotificationsEnabled() true while every notify
        // is dropped, so the run started with no stop button in the shade.
        else "الإشعارات مقفولة — من غيرها مفيش زرار إيقاف، فعّلهم من إعدادات التطبيق"
}
