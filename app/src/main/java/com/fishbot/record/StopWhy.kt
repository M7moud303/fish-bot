package com.fishbot.record

/**
 * Why a run stopped, in one line, in his language.
 *
 * Every abort used to be a sentence written at the call site, and several of them carried things he
 * cannot act on: a step's internal id, a file name, an image path. So the one screen that is supposed
 * to tell him what happened told him `الخطوة step-0 مش ظهرت` and left him with nothing to do.
 *
 * A [StopWhy] carries the two halves of a useful line: what went wrong, and what he does next. Both
 * are fixed text, so nothing internal can leak into it, and the split between an app-caused stop and
 * an event-caused one is a property of the value rather than a flag each call site has to remember.
 */
enum class StopWhy(
    /** What went wrong, said plainly. */
    val cause: String,
    /** What he does about it. */
    val next: String,
    /** False when the app caused the stop: the event is not benched for it. */
    val blamesTheEvent: Boolean
) {
    STEP_TIMEOUT("الخطوة مش ظهرت في وقتها", "افتح الحدث وشوف الخطوة دي على الشاشة", true),
    STEP_NOT_MATCHED("الخطوة مش اتطابقت", "افتح الحدث وبدّل الخطوة دي", true),
    /**
     * The screen holds something that looks like the step's control but not enough to press: a
     * reskin, a tint, a panel over it. The run stops here on purpose - a tap on the wrong control
     * teaches the wrong thing, which costs more than a stop.
     */
    STEP_UNSURE("الشاشة شبه الخطوة بس مش هي", "افتح الحدث وشوف الخطوة دي — بدّلها لو الشكل اتغير", true),
    STEP_IMAGE_GONE("صورة الخطوة مش موجودة", "افتح الحدث وبدّل الخطوة دي", true),
    STEP_REPEATED("الخطوة اتكررت أكتر من اللازم", "افتح الحدث وشوف الخطوة دي", true),
    SCREEN_STILL("الشاشة مش بتتغير بعد الدوس", "افتح الحدث وشوف الخطوة دي", true),
    WRONG_SELECTION("الحدث مش اتحدد", "اختار الحدث بإيدك وشغّله", true),
    ACCOUNT_UNCONFIRMED("الحساب مش متأكد", "أكّد الحساب من صفحة الحسابات", false),
    SERVICE_OFF("الخدمة مش شغالة", "شغّل خدمة الوصول من إعدادات النظام", false),
    RUN_TOO_LONG("التشغيل قعد أطول من اللازم", "جرّب الحدث لوحده", false),
    TOO_MANY_TAPS("عدد الدوسات في الدقيقة عدّى الحد", "سيب اللعبة تهدى لحظة وجرّب تاني", false),
    POPUP_IN_THE_WAY("نافذة قافلة الشاشة", "اقفل النافذة بإيدك مرة واحدة", false),
    TICKETS("زرار التذاكر ظهر", "استنى التذاكر تخلص وجرّب تاني", false),
    TAP_REFUSED("الدوسة اترفضت", "افتح الإعدادات وتأكد إن خدمة الوصول شغالة", false),
    APP_CAUSED("وقف من التطبيق", "افتح السجل وابعت آخر سطر", false);

    /** The whole line: what happened, then what to do about it. */
    fun line(): String = "$cause — $next"

    companion object {
        /** The step number as he sees it, never the internal id and never a file name. */
        fun stepNumber(index: Int): Int = index + 1
    }
}
