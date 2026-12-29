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

    /** The first thing standing between the app and the game's screen, or empty when nothing is. */
    fun reading(context: Context): String {
        if (FishAccessibilityService.instance == null) {
            return if (BubbleControl.accessibilityOn(context))
                "القراءة: الخدمة مفتوحة في الإعدادات بس التطبيق مش موصول بيها — اقفلها وافتحها من إعدادات إمكانية الوصول (Accessibility)"
            else "القراءة: خدمة Accessibility مش مفعّلة — فعّلها من إعدادات إمكانية الوصول (Accessibility)"
        }
        if (!CaptureService.isCapturing) {
            return "القراءة: مفيش تصوير للشاشة — الصلاحية مقفولة أو الالتقاط وقف. شغّل التسجيل من صفحة الأحداث"
        }
        if (AutoRecord.gamePackage(context).isBlank()) {
            return "القراءة: اللعبة مش متسجلة — التطبيق مش عارف يقرا أنهي لعبة"
        }
        if (TreeSnapshot.nodes.isEmpty()) {
            return "القراءة: الشاشة دي مش بتقرا — مفيش عناصر تتقرا، البوت بيسجل بالصور بس"
        }
        return ""
    }

    /**
     * What is wrong that no start can fix by itself, or empty.
     *
     * [reading] also names "capture is not running", which is the normal state of a page at rest and
     * would be a line on the screen every time he is not running. This is the part he has to act on
     * outside the app: a service that is not connected, and a game the app does not know - the two
     * faults that make a teach record nothing while everything looks switched on.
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
        return ""
    }

    /**
     * The same question for the floating button, answered by the one reader the home cell uses.
     *
     * Two readers answered it two ways: this one read the system's overlay permission and the live
     * service instance, while the cell read the app's own switches - so with the overlay switch off
     * inside the app the cell named it and this page said nothing was wrong, and with the service
     * registered but not connected the cell asked for a permission the page knew was not the problem.
     * One source now, so the two surfaces cannot disagree about the same failure.
     */
    fun bubble(context: Context): String {
        val why = runCatching { com.fishbot.capture.BubbleControl.missing(context) }.getOrNull()
        return if (why.isNullOrBlank()) "" else "الفقاعة: $why"
        // Both gates can be open and the bubble still never appear: the system can refuse the
        // service's own foreground notification, and BubbleControl keeps that reason. Without this
        // the page answered «مفيش مشكلة» about a bubble that had already been refused - the same
        // silent failure the bubble cell stopped telling, on the page he opens to read the answer.
        val refused = com.fishbot.capture.BubbleControl.lastRefusal
        if (refused.isNotEmpty()) return "الفقاعة: " + refused
        return ""
    }

    /** Both lines, one under the other, for the place that shows a full answer. */
    fun both(context: Context): String =
        listOf(reading(context), bubble(context)).filter { it.isNotEmpty() }.joinToString("\n")
}
