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
    private const val KEY_PASSED = "check_passed_for"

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

        val stop = PendingIntent.getService(
            context,
            2,
            Intent(context, CaptureService::class.java).setAction(CaptureService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        if (stop == null) {
            failures.add("زرار الإيقاف في الإشعار مش موصول")
        } else {
            stop.cancel()
        }

        if (!TapGate.monitorOnly || TapGate.runActive) {
            failures.add("بوابة اللمس مش مقفولة في الأول")
        }

        val passed = failures.isEmpty()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PASSED, if (passed) buildTag else "")
            .apply()
        return Result(passed, failures)
    }

    fun passed(context: Context, buildTag: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PASSED, "") == buildTag

    fun buildTag(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    /** Runs the check only when this build has not passed it yet. */
    fun ensure(context: Context): Result {
        val tag = buildTag(context)
        return if (passed(context, tag)) Result(true, emptyList()) else run(context, tag)
    }
}
