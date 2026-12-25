package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** One fish from fish.json. */
data class FishEntry(
    val name: String = "",
    val stars: Int = 0,
    val image: String = "",
    val lit: Boolean = false
)

/** Every tunable number of the spear-fishing event, read from assets/config.json. */
data class BotConfig(
    val maxDepth: Int = 560,
    val avoidUntilDepth: Int = 300,
    val ignoreFirstMeters: Int = 15,
    val catchLimit: Int = MIN_CATCH_LIMIT,
    val seats: Int = 5,
    val seatStartDepth: Int = 15,
    val tapDurationMs: Long = 60L,
    val swipeDurationMs: Long = 300L,
    val frameSaveEveryMs: Long = 3000L,
    val matchThreshold: Double = 0.82,
    val fishTableFile: String = "fish.json",
    /** Runs the profile's event flow. Off until the profile has real step images. */
    val autopilot: Boolean = false,
    /** Logs every action without tapping. On by default: watch it before it acts. */
    val monitorMode: Boolean = true,
    /** Empty runs every event found on the screen; otherwise only this event id. */
    val runEvent: String = "",
    /**
     * Which face the windows wear: "auto" follows the phone, "night" and "day" force one.
     *
     * Auto is the default because he turns night and day on his phone for everything else, and an
     * app that ignores that is the one thing that feels broken. One key, read once, passed down as
     * the theme a page is built with - not a switch per page.
     */
    val theme: String = THEME_AUTO
) {
    companion object {
        /** The catch limit starts at 10 and reaches 20 through the event's upgrades. */
        const val MIN_CATCH_LIMIT = 10
        const val MAX_CATCH_LIMIT = 20
        const val THEME_AUTO = "auto"
        const val THEME_NIGHT = "night"
        const val THEME_DAY = "day"
    }
}

/** One row of the upgrade table: how many upgrades bought, and the catch limit that follows. */
data class CatchLimitRow(val upgrades: Int = 0, val limit: Int = 0, val edited: Boolean = false)

/**
 * Reads config.json and fish.json from the APK assets.
 * A missing or malformed file never throws: it falls back to the defaults above.
 */
object BotConfigLoader {

    /** Applies the requested slower default once, while preserving later in-app choices. */
    fun ensureCurrentConfig(context: Context): Boolean = try {
        val file = File(context.filesDir, "config.json")
        val source = if (file.isFile) file.readText() else readAsset(context, "config.json") ?: "{}"
        val json = JSONObject(source)
        val schemaVersion = json.optInt("_schemaVersion", 0)
        val userEdited = json.optJSONObject("_userEdited") ?: JSONObject()
        if (schemaVersion < 2 && !userEdited.optBoolean("frameSaveEveryMs", false)) {
            json.put("frameSaveEveryMs", 3000L)
        }
        json.put("_schemaVersion", 2)
        file.writeJsonAtomic(json.toString(2))
        true
    } catch (_: Throwable) {
        false
    }

    fun load(context: Context): BotConfig {
        val d = BotConfig()
        val text = readWritableConfig(context) ?: readAsset(context, "config.json") ?: return d
        val o = try {
            JSONObject(text)
        } catch (e: Throwable) {
            // This used to fall back to the shipped defaults in silence, so his own settings were
            // simply gone from the next run with nothing anywhere saying why. Say why. The file is
            // left as it is, not rewritten: it is the only copy of what he set, and a parse failure
            // is often one bad character that can still be read by hand.
            SafetyLog.write(
                context,
                "config: config.json did not parse (${e.javaClass.simpleName}: ${e.message}); " +
                    "this run uses the shipped defaults and the file was left untouched"
            )
            return d
        }
        return BotConfig(
            maxDepth = o.optInt("maxDepth", d.maxDepth),
            avoidUntilDepth = o.optInt("avoidUntilDepth", d.avoidUntilDepth),
            ignoreFirstMeters = o.optInt("ignoreFirstMeters", d.ignoreFirstMeters),
            catchLimit = o.optInt("catchLimit", d.catchLimit),
            seats = o.optInt("seats", d.seats),
            seatStartDepth = o.optInt("seatStartDepth", d.seatStartDepth),
            tapDurationMs = o.optLong("tapDurationMs", d.tapDurationMs),
            swipeDurationMs = o.optLong("swipeDurationMs", d.swipeDurationMs),
            frameSaveEveryMs = o.optLong("frameSaveEveryMs", d.frameSaveEveryMs),
            matchThreshold = o.optDouble("matchThreshold", d.matchThreshold),
            fishTableFile = o.optString("fishTableFile", d.fishTableFile).ifBlank { d.fishTableFile },
            autopilot = o.optBoolean("autopilot", d.autopilot),
            monitorMode = o.optBoolean("monitorMode", d.monitorMode),
            runEvent = o.optString("runEvent", d.runEvent),
            theme = o.optString("theme", d.theme)
                .takeIf { it in setOf(BotConfig.THEME_AUTO, BotConfig.THEME_NIGHT, BotConfig.THEME_DAY) }
                ?: d.theme
        )
    }

    /** Save a supported image interval and remember that the user chose it. */
    fun setImageSaveInterval(context: Context, intervalMs: Long): Boolean {
        if (intervalMs !in setOf(500L, 1000L, 2000L, 3000L, 5000L)) return false
        return writeConfigValue(context, "frameSaveEveryMs", intervalMs)
    }

    /** Save the catch limit the bot counts against. */
    fun setCatchLimit(context: Context, limit: Int): Boolean {
        val value = limit.coerceIn(BotConfig.MIN_CATCH_LIMIT, BotConfig.MAX_CATCH_LIMIT)
        return writeConfigValue(context, "catchLimit", value)
    }

    /**
     * The one row he picked to run on its own, or blank for the normal flow.
     *
     * It is a row id, and it survives the app being closed: picking a row and then opening the
     * game is how he will use it. It is cleared the moment that run ends, so the next unattended
     * run is the ordinary one again.
     */
    fun setRunEvent(context: Context, rowId: String): Boolean =
        writeConfigValue(context, "runEvent", rowId)

    /** Saves the window theme. Anything but the three states is refused, not stored. */
    fun setTheme(context: Context, theme: String): Boolean {
        if (theme !in setOf(BotConfig.THEME_AUTO, BotConfig.THEME_NIGHT, BotConfig.THEME_DAY)) return false
        return writeConfigValue(context, "theme", theme)
    }

    /**
     * Whether the element exception is armed: the key is set and the marker is set with it.
     *
     * What the marker proves is narrow, and this comment used to claim more than that. It records
     * that the value went in through the app's own writer ([writeConfigValue]) rather than being
     * typed into config.json by hand - that is all. It does not prove he decided: writeConfigValue
     * sets the key and `_userEdited.<key>` together for whatever key it is handed, so any app code
     * calling it with this key arms the exception exactly as a settings switch would. The one hole
     * it does close is the hand edit: a config that carries the key and no marker reads as off.
     *
     * Nothing arms it today. [setElementException] exists and has no caller anywhere in the app -
     * the settings page is frozen - so the exception is unreachable whatever anyone sets, and what
     * keeps it closed in practice is ElementSlots returning UNKNOWN, not this function.
     *
     * There was never an older key for this - the exception used to be a constant in the source, so
     * no shipped config carries anything to migrate. Every existing config reads as off. It is also
     * deliberately not a field on BotConfig: the one setting whose key must never be read as the
     * decision has no plain value to reach for by accident.
     */
    fun elementExceptionOn(context: Context): Boolean = try {
        val json = readWritableConfig(context)?.let(::JSONObject)
        if (json == null) {
            false
        } else {
            val set = json.optBoolean("elementException", false)
            val chosen = json.optJSONObject("_userEdited")?.optBoolean("elementException", false) ?: false
            TicketRule.armed(set, chosen)
        }
    } catch (_: Throwable) {
        false
    }

    /**
     * Turn the element exception on or off - the writer, not a control he has.
     *
     * Nothing calls this. It was written for a settings switch that does not exist yet, and the
     * comment that used to sit here said the settings page calls it, which was never true. When the
     * page unfreezes, the switch calls this and this is the only writer that should.
     */
    fun setElementException(context: Context, on: Boolean): Boolean =
        writeConfigValue(context, "elementException", on)

    /** True until the user has changed this value through the app. */
    fun isSettingDefault(context: Context, key: String): Boolean {
        return try {
            val json = readWritableConfig(context)?.let(::JSONObject)
            val edited = json?.optJSONObject("_userEdited")?.optBoolean(key, false) ?: false
            !edited
        } catch (_: Throwable) {
            true
        }
    }

    /** Save an editable decision parameter, keeping the original value as an explicit default. */
    fun setNumericSetting(context: Context, key: String, value: Double): Boolean {
        val stored: Any = when (key) {
            "maxDepth" -> value.toInt().takeIf { value == it.toDouble() && it in 1..10000 } ?: return false
            "avoidUntilDepth", "ignoreFirstMeters", "seatStartDepth" ->
                value.toInt().takeIf { value == it.toDouble() && it in 0..10000 } ?: return false
            "seats" -> value.toInt().takeIf { value == it.toDouble() && it in 1..100 } ?: return false
            "tapDurationMs" -> value.toLong().takeIf { value == it.toDouble() && it in 1L..5000L } ?: return false
            "swipeDurationMs" -> value.toLong().takeIf { value == it.toDouble() && it in 1L..10000L } ?: return false
            "matchThreshold" -> value.takeIf { it in 0.01..1.0 } ?: return false
            // The limit the runner reads when a reading does not supply one (Decision.kt). It had no
            // branch here, so the row on home wrote nothing and said nothing.
            "catchLimit" -> value.toInt().takeIf { value == it.toDouble() && it in 1..100000 } ?: return false
            else -> return false
        }
        return writeConfigValue(context, key, stored)
    }

    /** Writes one key into writable config and records that it is no longer a placeholder. */
    private fun writeConfigValue(context: Context, key: String, value: Any): Boolean = try {
        val file = File(context.filesDir, "config.json")
        val source = if (file.isFile) file.readText() else readAsset(context, "config.json") ?: "{}"
        val json = JSONObject(source).put(key, value)
        val edited = json.optJSONObject("_userEdited") ?: JSONObject()
        edited.put(key, true)
        json.put("_userEdited", edited)
        json.put("_schemaVersion", 2)
        file.writeJsonAtomic(json.toString(2))
        true
    } catch (_: Throwable) {
        false
    }

    /** Edit both values in one placeholder row, validating that reference levels remain unique. */
    fun setCatchLimitRow(context: Context, oldUpgrades: Int, upgrades: Int, limit: Int): Boolean {
        return try {
            if (oldUpgrades !in 0..100 || upgrades !in 0..100 ||
                limit !in BotConfig.MIN_CATCH_LIMIT..BotConfig.MAX_CATCH_LIMIT
            ) return false
            val file = File(context.filesDir, "catch_limits.json")
            val source = if (file.isFile) file.readText() else readAsset(context, "catch_limits.json") ?: return false
            val root = JSONObject(source)
            val rows = root.optJSONArray("rows") ?: return false
            var target: JSONObject? = null
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val existing = row.optInt("upgrades", -1)
                if (existing == oldUpgrades) target = row
                else if (existing == upgrades) return false
            }
            val row = target ?: return false
            row.put("upgrades", upgrades)
            row.put("limit", limit)
            val oldEdited = root.optJSONArray("editedUpgrades") ?: JSONArray()
            val edited = JSONArray()
            for (i in 0 until oldEdited.length()) {
                val value = oldEdited.optInt(i, -1)
                if (value != oldUpgrades && value != upgrades) edited.put(value)
            }
            edited.put(upgrades)
            root.put("editedUpgrades", edited)
            file.writeJsonAtomic(root.toString(2))
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * The upgrade table from assets/catch_limits.json: upgrade count to catch limit. It is read from
     * a file on purpose, so the real numbers can be corrected later without touching the code.
     */
    fun loadCatchLimits(context: Context): List<CatchLimitRow> {
        val text = readWritableCatchLimits(context) ?: readAsset(context, "catch_limits.json") ?: return defaultCatchLimits()
        val root = try {
            JSONObject(text)
        } catch (e: Throwable) {
            // Same silence, and worse here: every catch limit he typed would come back as the
            // placeholder table with no sign that his edits were still on disk.
            SafetyLog.write(
                context,
                "config: catch_limits.json did not parse (${e.javaClass.simpleName}: ${e.message}); " +
                    "the limits shown are the placeholders and the file was left untouched"
            )
            return defaultCatchLimits()
        }
        val arr = root.optJSONArray("rows") ?: return defaultCatchLimits()
        val edited = root.optJSONArray("editedUpgrades") ?: JSONArray()
        val out = ArrayList<CatchLimitRow>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val upgrades = row.optInt("upgrades", -1)
            val limit = row.optInt("limit", -1)
            if (upgrades < 0 || limit <= 0) continue
            val rowEdited = (0 until edited.length()).any { edited.optInt(it, -1) == upgrades }
            out.add(CatchLimitRow(upgrades, limit, rowEdited))
        }
        return out.ifEmpty { defaultCatchLimits() }.sortedBy { it.upgrades }
    }

    /** Linear values only as a clearly marked placeholder until the game's actual levels are known. */
    private fun defaultCatchLimits(): List<CatchLimitRow> =
        (0..10).map { CatchLimitRow(it, BotConfig.MIN_CATCH_LIMIT + it) }

    private fun readWritableCatchLimits(context: Context): String? = try {
        File(context.filesDir, "catch_limits.json").takeIf { it.isFile }?.readText()
    } catch (_: Throwable) { null }

    private fun readWritableConfig(context: Context): String? = try {
        File(context.filesDir, "config.json").takeIf { it.isFile }?.readText()
    } catch (_: Throwable) { null }

    /** Fish rows from [fileName]; empty list when the file is missing or malformed. */
    fun loadFish(context: Context, fileName: String): List<FishEntry> {
        val text = readAsset(context, fileName) ?: return emptyList()
        val root = try {
            JSONObject(text)
        } catch (e: Throwable) {
            return emptyList()
        }
        val arr = root.optJSONArray("fish") ?: return emptyList()
        val out = ArrayList<FishEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val name = e.optString("name", "").trim()
            if (name.isEmpty()) continue
            out.add(
                FishEntry(
                    name = name,
                    stars = e.optInt("stars", 0),
                    image = e.optString("image", ""),
                    lit = e.optBoolean("lit", false)
                )
            )
        }
        return out
    }

    private fun readAsset(context: Context, name: String): String? = try {
        context.assets.open(name).bufferedReader().use { it.readText() }
    } catch (e: Throwable) {
        null
    }
}
