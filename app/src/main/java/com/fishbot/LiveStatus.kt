package com.fishbot

import android.content.Context
import android.os.SystemClock

/**
 * The one line the page shows about what the recorder is actually seeing. It exists so the app can
 * report its own state while he simply plays: whether touches arrive at all, whether a step came
 * out of the last one, why not when it did not, and which account it believes it is on.
 */
object LiveStatus {

    @Volatile private var lastTouchAt = 0L
    @Volatile private var lastTouchSignal = ""
    @Volatile private var lastStepAt = 0L
    @Volatile private var lastRefusal = ""
    @Volatile private var recordingSince = 0L
    @Volatile private var withImages = true
    @Volatile private var automatic = false

    @Volatile var accountLine = ""
        private set

    @Volatile private var gameLine = ""

    /** Which game the session is watching, so the line answers that too while it records. */
    fun onGame(packageName: String) {
        gameLine = if (packageName.isBlank()) "" else "اللعبة: $packageName"
    }

    fun onRecordingStarted(withImages: Boolean = true, automatic: Boolean = false) {
        recordingSince = SystemClock.elapsedRealtime()
        this.withImages = withImages
        this.automatic = automatic
        lastTouchAt = 0L
        lastStepAt = 0L
        lastRefusal = ""
    }

    fun onRecordingStopped() {
        recordingSince = 0L
    }

    fun onTouch(signal: String) {
        lastTouchAt = SystemClock.elapsedRealtime()
        lastTouchSignal = signal
    }

    fun onStepSaved() {
        lastStepAt = SystemClock.elapsedRealtime()
        lastRefusal = ""
    }

    fun onRefusal(reason: String) {
        lastRefusal = reason
    }

    /** Which account the resolver believes, and whether that is certain. */
    fun onAccount(context: Context, certain: Boolean, note: String) {
        val label = AccountStore.activeLabel(context)
        accountLine = if (certain) {
            "من الشاشة: $label — متأكد"
        } else {
            "من الشاشة: $label — مش متأكد" + if (note.isBlank()) "" else " ($note)"
        }
    }

    /** Two short lines, or empty while nothing has been observed yet. */
    fun lines(): String {
        val parts = ArrayList<String>(4)
        if (recordingSince > 0L) {
            parts.add(
                when {
                    !withImages -> "● بسجّل من غير صور — لمسات ووقت بس"
                    automatic -> "● بسجّل لوحدي — ببدأ وأقف مع اللعبة"
                    else -> "● بسجّل دلوقتي"
                }
            )
            val touch = when {
                lastTouchAt == 0L -> "آخر لمسة: مش بتوصل"
                lastStepAt >= lastTouchAt -> "آخر لمسة: اتشافت — اتسجل منها خطوة"
                lastRefusal.isNotEmpty() -> "آخر لمسة: اتشافت — مفيش خطوة: $lastRefusal"
                else -> "آخر لمسة: اتشافت ($lastTouchSignal) — لسه مفيش خطوة"
            }
            parts.add(touch)
        }
        if (accountLine.isNotEmpty()) parts.add(accountLine)
        if (recordingSince > 0L && gameLine.isNotEmpty()) parts.add(gameLine)
        return parts.joinToString("\n")
    }
}
