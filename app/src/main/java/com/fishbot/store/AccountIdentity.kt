package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * Works out which account the game is on by matching the account's identity crop against the
 * screen. A match confirms the account and, if it is another account, switches to it. No match
 * means the app stays unsure, and an unsure account is never acted on.
 */
object AccountIdentity {

    /** See [AccountMatch]: the stricter of the app's two account thresholds, because this is the one that writes. */
    private const val THRESHOLD = AccountMatch.RUN_FRAME

    /** Returns the account id that the screen shows, or null when nothing matched. */
    fun resolve(context: Context, screen: Bitmap): String? {
        val active = AccountStore.active(context)
        for (number in 1..AccountStore.count(context)) {
            val id = "acc$number"
            // Only a crop taught from the screen can recognise an account. A gallery picture is
            // kept for display, and matching it would be guessing with a false label on top.
            if (!AccountStore.identityFromScreen(context, id)) continue
            val crop = try {
                BitmapFactory.decodeFile(AccountStore.identityFile(context, id).absolutePath)
            } catch (e: Exception) {
                null
            } ?: continue
            // One search, at the measurement floor, so a frame that is close but under the decision threshold still
            // reports its score; the decision below is unchanged and still made at THRESHOLD.
            val match = TemplateMatcher.find(screen, crop, AccountMatch.MEASURE_FLOOR)
            crop.recycle()
            if (match != null) {
                runCatching {
                    SafetyLog.write(
                        context,
                        "account: $id score=" + String.format(java.util.Locale.US, "%.3f", match.score) +
                            " at=$THRESHOLD floor=${AccountMatch.MEASURE_FLOOR} path=run-frame width=${screen.width}"
                    )
                }
            }
            if (match == null || match.score < THRESHOLD) continue
            if (id != active) AccountStore.setActive(context, id)
            AccountStore.confirm(context, id)
            return id
        }
        return null
    }
}
