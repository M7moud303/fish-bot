package com.fishbot.ui

import android.content.Context
import android.provider.Settings
import com.fishbot.capture.BubbleControl
import com.fishbot.capture.CaptureService
import com.fishbot.capture.FishAccessibilityService
import com.fishbot.capture.TreeSnapshot
import com.fishbot.record.AutoRecord

/**
 * Why the bot cannot read the game, in one sentence he can act on.
 *
 * «للاسف مش بيقرا من اللعبه» is five different faults and, until this, they all looked the same on
 * screen: nothing happened. The order below is the order they can be fixed in, and the first one that
 * is wrong is the sentence - a list of five states is a log, and he is on a phone at four in the
 * morning, not in front of a log.
 *
 * The service is called «خدمة Accessibility» here and nowhere else: that is the name on the row that
 * opens it (home's «متقدم» card), the name in the strings the gates say, and the name the guide uses.
 * These lines used to carry an older name for the same setting, so home showed that sentence under the
 * counts and the row that fixes it a scroll further down under another name - two names for the one
 * thing he has to find, on one screen.
 */
object Diagnosis {

    /**
     * What is wrong that no start can fix by itself, or empty.
     *
     * It leaves out "capture is not running", which is the normal state of a page at rest and would be a
     * line on the screen every time he is not running. What is left is the part he has to act on outside
     * the app: a service that is not connected, a game the app does not know, and the safety check - the
     * three faults that make a teach record nothing, or every start be refused, while everything looks
     * switched on.
     */
    fun blocked(context: Context): String {
        if (FishAccessibilityService.instance == null) {
            return if (BubbleControl.accessibilityOn(context))
                "الخدمة مفتوحة في الإعدادات بس التطبيق مش موصول بيها — اقفلها وافتحها من إعدادات إمكانية الوصول (Accessibility)"
            else "خدمة Accessibility مش مفعّلة — فعّلها من إعدادات إمكانية الوصول (Accessibility)"
        }
        if (AutoRecord.gamePackage(context).isBlank()) {
            return "اللعبة مش متسجلة — التطبيق مش عارف يقرا أنهي لعبة"
        }
        // And the check, which refuses every start until it passes. The button names it now, and the page has to
        // say the same thing or the two disagree - the sentence the press answers with is the toast's, this is the
        // one that stays on the screen.
        if (!com.fishbot.safety.SafetyCheck.ensure(context).passed) {
            return "فحص الأمان مش عدّى — التشغيل مش هيبدأ لحد ما يعدّي، والسجل فيه السبب"
        }
        return ""
    }
}
