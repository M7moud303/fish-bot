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

    private const val THRESHOLD = 0.88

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
            val match = TemplateMatcher.find(screen, crop, THRESHOLD)
            crop.recycle()
            if (match == null) continue
            if (id != active) AccountStore.setActive(context, id)
            AccountStore.confirm(context, id)
            return id
        }
        return null
    }
}
