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

    /**
     * The answer for this window, resolved once and remembered until the next window asks.
     *
     * BotConfigLoader.load reads and parses config.json off disk with no cache of its own, and this
     * is asked from draw paths - a control that reads it per frame would read the disk per frame.
     * The value is written only by [wrap], which is the one place the theme is decided, so it cannot
     * go stale behind a theme change: a change recreates the window and the window asks again.
     */
    @Volatile
    private var cachedDay: Boolean? = null

    fun isDay(context: Context): Boolean =
        cachedDay ?: resolve(context).also { cachedDay = it }

    private fun resolve(context: Context): Boolean = when (BotConfigLoader.load(context).theme) {
        BotConfig.THEME_DAY -> true
        BotConfig.THEME_NIGHT -> false
        else -> {
            val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            mode == Configuration.UI_MODE_NIGHT_NO
        }
    }

    /** The stored choice, for the settings row that sets it. */
    fun stored(context: Context): String = BotConfigLoader.load(context).theme

    /**
     * The base context every screen is built on, with the night flag the stored key asks for.
     *
     * This is the mechanism behind the whole theme: the colours live in resources, and resources
     * follow the configuration's night flag, so one override here flips every colour in the app -
     * including the ones inside the kit, which no call-site sweep can reach. A forced choice
     * overrides the phone's; "auto" leaves the phone's own setting alone.
     *
     * The key is read straight from the config file on disk, not from anything a page sets, so the
     * first frame is already the right theme - an app that flashes night and then corrects itself
     * on a light phone is the kind of thing he notices on the first launch.
     */
    fun wrap(base: Context): Context {
        val choice = BotConfigLoader.load(base).theme
        // The switch's track is drawn by the kit, which cannot read this app's config: it is told
        // once, here, before any page is built, so the off track is the day pill in day and the
        // night frost in night.
        val light = choice == BotConfig.THEME_DAY || (choice == BotConfig.THEME_AUTO && isDay(base))
        cachedDay = light
        Surface.applyTheme(light)
        // The page's own field is a surface too: it was the one that stayed night while every card
        // on it turned, which is a light card on a black page.
        AppBackdrop.day = light
        dev.glasskit.GlassSwitch.applyDayMode(
            choice == BotConfig.THEME_DAY || (choice == BotConfig.THEME_AUTO && isDay(base))
        )
        if (choice == BotConfig.THEME_AUTO) return base
        val config = Configuration(base.resources.configuration)
        val night = choice == BotConfig.THEME_NIGHT
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            (if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        return base.createConfigurationContext(config)
    }
}
