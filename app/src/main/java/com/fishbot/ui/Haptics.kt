package com.fishbot.ui

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * His locked haptics: a button ticks like a key, a toggle or a menu ticks like a clock, success
 * confirms and an error rejects. Nothing buzzes on a scroll or a page move.
 */
object Haptics {

    fun tap(view: View) = buzz(view, HapticFeedbackConstants.KEYBOARD_TAP)

    fun tick(view: View) = buzz(view, HapticFeedbackConstants.CLOCK_TICK)

    fun confirm(view: View) = buzz(view, if (Build.VERSION.SDK_INT >= 30) 16 else HapticFeedbackConstants.LONG_PRESS)

    fun reject(view: View) = buzz(view, if (Build.VERSION.SDK_INT >= 30) 17 else HapticFeedbackConstants.LONG_PRESS)

    private fun buzz(view: View, constant: Int) {
        try {
            view.performHapticFeedback(constant)
        } catch (e: Throwable) {
            // A device without a haptic motor is not an error.
        }
    }
}
