package com.fishbot.ui

import android.content.Context
import android.content.res.Configuration
import com.fishbot.store.BotConfig
import com.fishbot.store.BotConfigLoader

/**
 * Which face the windows wear.
 *
 * One answer for the whole app, read from the one stored key: "auto" follows the phone's own night
 * setting, "night" and "day" force one. Pages ask this when they are built and pass the answer down;
 * nothing reads the system setting on its own, so a page can never disagree with the window it sits
 * in.
 */
object Theme {

    fun isDay(context: Context): Boolean = when (BotConfigLoader.load(context).theme) {
        BotConfig.THEME_DAY -> true
        BotConfig.THEME_NIGHT -> false
        else -> {
            val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            mode == Configuration.UI_MODE_NIGHT_NO
        }
    }

    /** The stored choice, for the settings row that sets it. */
    fun stored(context: Context): String = BotConfigLoader.load(context).theme
}
