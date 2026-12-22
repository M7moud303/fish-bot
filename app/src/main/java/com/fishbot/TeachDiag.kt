package com.fishbot

import android.content.Context
import android.widget.Toast

/**
 * Why a teach run produced nothing. Every way a session can end with zero steps has one sentence,
 * and the app says it at the moment it happens and keeps saying it until something succeeds.
 *
 * A failed teach must never end in silence: he pressed, he played, and he deserves the reason.
 */
object TeachDiag {

    enum class Cause {
        NONE,
        SERVICE_OFF,
        CAPTURE_REFUSED,
        NO_FRAMES,
        NO_TOUCHES,
        NO_CHANGE,
        GAME_NOT_IN_FRONT,
        STOPPED_EARLY,
        ALREADY_RECORDING,
        SAVE_FAILED
    }

    @Volatile
    var cause: Cause = Cause.NONE
        private set

    @Volatile
    var at: Long = 0L
        private set

    /** The one line the screen shows. Empty when the last run was fine. */
    @Volatile
    var line: String = ""
        private set

    fun sentence(c: Cause): String = when (c) {
        Cause.NONE -> ""
        Cause.SERVICE_OFF ->
            "مفيش تسجيل: خدمة Accessibility مقفولة — شغّلها من إعدادات الأندرويد"
        Cause.CAPTURE_REFUSED ->
            "مفيش صور: التقاط الشاشة اترفض — هسجل لمسات بس، والصور محتاجة موافقتك"
        Cause.NO_FRAMES ->
            "مفيش صور وصلت من الشاشة في الجلسة دي — وصل 0 صورة"
        Cause.NO_TOUCHES ->
            "مفيش لمسات بتوصل من اللعبة — من غيرها مفيش خطوات"
        Cause.NO_CHANGE ->
            "اللمسات وصلت بس الشاشة ما اتغيرتش بعدها — دوس على حاجة واضحة"
        Cause.GAME_NOT_IN_FRONT ->
            "اللعبة ما كانتش قدامك — افتحها الأول وبعدين سجّل"
        Cause.STOPPED_EARLY ->
            "التسجيل وقف لوحده بعد ٦ دقايق — اقف قبله عشان تتحفظ الخطوات"
        Cause.ALREADY_RECORDING ->
            "فيه تسجيل شغال — اقف الأول"
        Cause.SAVE_FAILED ->
            "الخطوات اتسجلت بس مش قادر أكتبها على الجهاز — المساحة أو صلاحية التخزين"
    }

    /**
     * Which cause a finished run with zero steps actually had, from what the run itself counted.
     * The order matters: a service that was off explains everything else.
     */
    fun diagnose(
        serviceOn: Boolean,
        gameInFront: Boolean,
        touches: Int,
        frames: Int,
        diffs: Int
    ): Cause = when {
        !serviceOn -> Cause.SERVICE_OFF
        frames == 0 -> Cause.NO_FRAMES
        touches == 0 -> Cause.NO_TOUCHES
        !gameInFront -> Cause.GAME_NOT_IN_FRONT
        diffs == 0 -> Cause.NO_CHANGE
        else -> Cause.NO_CHANGE
    }

    /** Says it once, out loud, and keeps it for the screens. */
    fun report(context: Context, c: Cause) {
        if (c == Cause.NONE) {
            clear()
            return
        }
        cause = c
        at = System.currentTimeMillis()
        line = sentence(c)
        SafetyLog.write(context, "teach: $c — $line")
        Toast.makeText(context, line, Toast.LENGTH_LONG).show()
    }

    fun clear() {
        cause = Cause.NONE
        at = 0L
        line = ""
    }
}
