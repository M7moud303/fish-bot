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
 */
object Diagnosis {

    /** The first thing standing between the app and the game's screen, or empty when nothing is. */
    fun reading(context: Context): String {
        if (FishAccessibilityService.instance == null) {
            return if (BubbleControl.accessibilityOn(context))
                "القراءة: الخدمة مفتوحة في الإعدادات بس التطبيق مش موصول بيها — اقفلها وافتحها من Accessibility"
            else "القراءة: خدمة إمكانية الوصول مش مفعّلة — فعّلها من إعدادات Accessibility"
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

    /** The same question for the floating button, which has its own two permissions. */
    fun bubble(context: Context): String {
        if (!Settings.canDrawOverlays(context)) {
            return "الفقاعة: صلاحية الظهور فوق التطبيقات مش مفتوحة — من غيرها الزر مش هيظهر"
        }
        if (FishAccessibilityService.instance == null) {
            return "الفقاعة: خدمة إمكانية الوصول مش موصولة — الفقاعة مش هتشتغل من غيرها"
        }
        return ""
    }

    /** Both lines, one under the other, for the place that shows a full answer. */
    fun both(context: Context): String =
        listOf(reading(context), bubble(context)).filter { it.isNotEmpty() }.joinToString("\n")
}
