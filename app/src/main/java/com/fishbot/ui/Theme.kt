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
     * What is remembered, and why only this.
     *
     * The expensive half of the answer is BotConfigLoader.load: it reads and parses config.json off
     * disk with no cache of its own, and draw paths ask this. So the *stored choice* is what gets
     * remembered, refreshed in [wrap] on every window build. The other half - the phone's own night
     * setting - is a field of the context's configuration and costs nothing to read, so it is read
     * every call. Caching the answer itself would freeze "auto": the first window's answer would
     * stick for the life of the process, and a phone that changed would keep the old one.
     */
    @Volatile
    private var storedTheme: String? = null

    /**
     * True while the app is pinned to night - which it is, until he lifts it. While the pin is on
     * this answers night whatever is stored and whatever the phone is set to: the stored value is
     * what comes back when the pin is lifted, not an override of it. Restoring the stored read
     * without this made a light phone take every day branch inside a night-only app - a dark brown
     * numeral on a near-black card, and day window frames on a black page.
     */
    @Volatile
    var pinned: Boolean = true
        // The tests drive the mechanism with the pin off; nothing in the app writes it.
        internal set

    fun isDay(context: Context): Boolean {
        if (pinned) return false
        return when (val choice = choice(context)) {
            BotConfig.THEME_DAY -> true
            BotConfig.THEME_NIGHT -> false
            else -> {
                val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                mode == Configuration.UI_MODE_NIGHT_NO
            }
        }
    }

    /** The stored choice, read from disk once and refreshed by [wrap]. */
    private fun choice(context: Context): String =
        storedTheme ?: BotConfigLoader.load(context).theme.also { storedTheme = it }

    /** The stored choice, for the settings row that sets it. */
    fun stored(context: Context): String = choice(context)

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
        // Night only until the app is stable: «الغي الوضع النهاري خالص لحد ما التطبيق يستقر». The
        // stored choice is read and remembered so that lifting the pin restores his own setting
        // rather than a default - but while the pin is on, nothing can select day, including the
        // stored value and the phone's own theme.
        storedTheme = BotConfigLoader.load(base).theme
        val choice = if (pinned) BotConfig.THEME_NIGHT else (storedTheme ?: BotConfig.THEME_AUTO)
        // The switch's track is drawn by the kit, which cannot read this app's config: it is told
        // once, here, before any page is built, so the off track is the day pill in day and the
        // night frost in night.
        val light = choice == BotConfig.THEME_DAY ||
            (choice == BotConfig.THEME_AUTO && isDay(base))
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
