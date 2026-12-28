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

    /**
     * Returns the account id that the screen shows, or null when nothing matched - or when two accounts
     * matched too closely to tell apart.
     */
    fun resolve(context: Context, screen: Bitmap): String? {
        val active = AccountStore.active(context)
        // Every account that was measured, kept instead of returning on the first one over the bar: two
        // accounts can both score, and the first in the numbering used to win that silently.
        val scores = ArrayList<Pair<String, Double>>()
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
            if (match == null) continue
            scores.add(id to match.score)
        }
        return when (val pick = AccountPick.choose(scores, THRESHOLD, AccountMatch.RUN_FRAME_MARGIN)) {
            is AccountPick.Result.Chosen -> {
                if (pick.id != active) AccountStore.setActive(context, pick.id)
                AccountStore.confirm(context, pick.id)
                pick.id
            }
            is AccountPick.Result.Ambiguous -> {
                // Nothing is confirmed. The run stops with ACCOUNT_UNCONFIRMED, and this line is the only
                // place that says which two accounts it could not tell apart.
                runCatching {
                    SafetyLog.write(
                        context,
                        "account: ambiguous — " + AccountStore.label(context, pick.best) +
                            " (" + String.format(java.util.Locale.US, "%.3f", pick.bestScore) + ") vs " +
                            AccountStore.label(context, pick.other) +
                            " (" + String.format(java.util.Locale.US, "%.3f", pick.otherScore) + ")" +
                            " gap=" + String.format(
                                java.util.Locale.US, "%.3f", pick.bestScore - pick.otherScore
                            ) +
                            " margin=${AccountMatch.RUN_FRAME_MARGIN} — not confirmed"
                    )
                }
                null
            }
            AccountPick.Result.None -> null
        }
    }
}
