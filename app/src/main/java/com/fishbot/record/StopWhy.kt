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
    /**
     * The repeat ran out of things to repeat: the sweep control is gone, which is the game saying
     * there is nothing left. That is the loop finishing its job, not the event failing, so it does
     * not blame the event - a clean twenty-sweep run must not put the mode under review.
     */
    SWEPT_CLEAN("مفيش حاجة تتكرر", "خلص اللي ورا بعضه — البوت وقف لوحده", false),
    STEP_IMAGE_GONE("صورة الخطوة مش موجودة", "افتح الحدث وبدّل الخطوة دي", true),
    STEP_REPEATED("الخطوة اتكررت أكتر من اللازم", "افتح الحدث وشوف الخطوة دي", true),
    SCREEN_STILL("الشاشة مش بتتغير بعد الدوس", "افتح الحدث وشوف الخطوة دي", true),
    WRONG_SELECTION("الحدث مش اتحدد", "اختار الحدث بإيدك وشغّله", true),
    ACCOUNT_UNCONFIRMED("الحساب مش متأكد", "أكّد الحساب من صفحة الحسابات", false),
    SERVICE_OFF("الخدمة مش شغالة", "شغّل خدمة الوصول من إعدادات النظام", false),
    RUN_TOO_LONG("التشغيل قعد أطول من اللازم", "جرّب الحدث لوحده", false),
    TOO_MANY_TAPS("عدد الدوسات في الدقيقة عدّى الحد", "سيب اللعبة تهدى لحظة وجرّب تاني", false),
    POPUP_IN_THE_WAY("نافذة قافلة الشاشة", "اقفل النافذة بإيدك مرة واحدة", false),
    TICKETS("زرار ممنوع", "الزرار ده البوت مش بيدوسه — دوس بإيدك لو محتاجه", false),
    TAP_REFUSED("الدوسة اترفضت", "افتح الإعدادات وتأكد إن خدمة الوصول شغالة", false),
    ATTEMPTS_GONE("المحاولات خلصت", "استنى المحاولات ترجع أو علّم حدث تاني", false),
    SAFETY_CEILING("وصلت سقف الأمان", "زوّد السقف من صفحة الوضع لو عايز أكتر", false),
    FARM_BUDGET("وقت اللفة خلص", "شغّل تاني لو لسه فيه محاولات", false),
    PURCHASE_OFFER("اللعبة بتعرض شراء", "اشتري بإيدك لو عايز، البوت مش هيدفع", false),
    /**
     * The game is asking him something: prove it is him, or agree to something that costs money.
     *
     * The run stops instead of answering. A bot that taps through an account challenge and carries
     * on farming is the one behaviour that reads as contempt, and the words are the only thing that
     * tells the two apart - «وصلت 50 جوهرة» and «لاحظنا نشاط غير طبيعي» are the same small «تم».
     * Not the event's fault, so the row is not benched for it.
     */
    NOTICE("اللعبة طلبت حاجة", "مش هدوس، شوف الشاشة", false),
    /**
     * The step's picture is on the screen more than once, and nothing tells the two apart.
     *
     * A screen that looks like the step but is not it, and a screen holding two copies of it, are
     * different faults, and he reads the words rather than the enum: this one says there are two of
     * them, so he knows what to do about it. Nothing was pressed - a coin flip between two identical
     * controls is a tap on the wrong thing, which costs more than a stop. Not the event's fault: the
     * app could not tell them apart.
     */
    AMBIGUOUS("الصورة دي موجودة مرتين على الشاشة", "افتح الحدث وعلّم الخطوة على حاجة مش مكررة", false),
    WORLD_GONE("اللعبة مش قدامي", "افتح اللعبة وشغّل تاني", false),
    RUN_CUT_OFF("التشغيل اتقطع", "شغّله تاني لو عايز تكمّل", false),
    APP_CAUSED("وقف من التطبيق", "افتح السجل وابعت آخر سطر", false),
    NEEDS_GUILD("المود ده محتاج جيلد", "افتحه من الجيلد لو عايز — البوت مش بيدخل مود جيلد لوحده", false),
    NEEDS_PARTY("المود ده محتاج فريق", "ادخل مع فريقك لو عايز — البوت مش بيدخل مود فريق لوحده", false),
    OUT_OF_WINDOW("المود مقفول دلوقتي", "استنى معاده، أو افتحه بإيدك", false),
    MANUAL_ONLY(
        "المود ده بتشغّله بإيدك",
        "افتحه من قائمته وشغّله — البوت مش بيدخله لوحده",
        false
    ),
    PICTURE_CHANGED(
        "الصورة دي شكلها اتغيرت",
        "أحدّثها من الشاشة لو الشكل اللي لقيتُه هو الصح — مش هدوس على الشكل لوحده",
        false
    );

    /** The whole line: what happened, then what to do about it. */
    fun line(): String = "$cause — $next"

    companion object {
        /** The step number as he sees it, never the internal id and never a file name. */
        fun stepNumber(index: Int): Int = index + 1

        /**
         * What the game says when it has nothing left to give him today.
         *
         * Not a count and not a number: the wiki numbers did not match his game, so the app reads the
         * game's own words instead. Arabic is matched inside the phrase, because the same words arrive
         * with prefixes and suffixes attached; Latin is matched on word boundaries, so «out of» does
         * not fire on the middle of a longer word.
         */
        val NOTHING_LEFT = listOf(
            "لا يوجد", "استنفدت", "انتهت المحاولات", "مش متاح"
        )

        /** The Latin half of the same list. */
        private val NOTHING_LEFT_LATIN =
            Regex("(?<![a-z])(no attempts|not enough|out of)(?![a-z])")

        /** True when these words are the game saying there is nothing left to play. */
        fun saysNothingLeft(text: String): Boolean {
            val t = text.trim().lowercase().replace(Regex("\\s+"), " ")
            if (t.isEmpty()) return false
            if (NOTHING_LEFT.any { t.contains(it) }) return true
            return NOTHING_LEFT_LATIN.containsMatchIn(t)
        }
    }
}
