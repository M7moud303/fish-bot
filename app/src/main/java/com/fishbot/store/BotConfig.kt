package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Every tunable number of the spear-fishing event, read from assets/config.json. */
data class BotConfig(
    val maxDepth: Int = 560,
    val ignoreFirstMeters: Int = 15,
    val seats: Int = 5,
    val tapDurationMs: Long = 60L,
    val swipeDurationMs: Long = 300L,
    val frameSaveEveryMs: Long = 3000L,
    val matchThreshold: Double = 0.82,
    /** Runs the profile's event flow. Off until the profile has real step images. */
    val autopilot: Boolean = false,
    /** Empty runs every event found on the screen; otherwise only this event id. */
    val runEvent: String = "",
    /** The mode he picked on the modes page, for this account, or empty. */
    val runMode: String = "",
    /**
     * The cap he may set on a day's play, in minutes. 0 means no cap, and that is the default.
     *
     * Nothing reads it yet. It exists so his number has somewhere to go the day he wants one: the app
     * measures how long it has played (PlayBudget) and never decides for him, so a key with no reader
     * is the honest shape until he asks for the cap itself.
     */
    val dailyBudgetMinutes: Int = 0,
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
        const val THEME_AUTO = "auto"
        const val THEME_NIGHT = "night"
        const val THEME_DAY = "day"
    }
}

/**
 * Reads config.json and fish.json from the APK assets.
 * A missing or malformed file never throws: it falls back to the defaults above.
 */
object BotConfigLoader {

    /**
     * Merges the values this build ships into the config on the phone, once per start.
     *
     * The file is a snapshot taken the first time he changed anything, and from then on it was read
     * instead of the asset - so a number this build corrected, and every key it added, never reached
     * a phone that had been edited once. [ConfigMerge] is the rule: his own choices stay, everything
     * he never touched follows the build, and a key the file lacks is added.
     *
     * Writes only when the merge actually changed something, so a start with nothing to do does not
     * touch the file - and every writer in this file already drops the cache, which this does too.
     */
    fun ensureCurrentConfig(context: Context): Boolean {
        return try {
            val file = File(context.filesDir, "config.json")
            val assetText = readAsset(context, "config.json")
            val fileText = if (file.isFile) file.readText() else null
            val current = fileText?.let { runCatching { JSONObject(it) }.getOrNull() }
            // A file that will not parse is not merged into: it is the only copy of what he set, and
            // read() already says so and leaves it alone.
            if (fileText != null && current == null) return false
            val before = current?.let(::toMap) ?: emptyMap()
            val asset = assetText?.let { runCatching { JSONObject(it) }.getOrNull() }
            val edited = current?.optJSONObject("_userEdited")
                ?.let { block -> block.keys().asSequence().filter { block.optBoolean(it, false) }.toSet() }
                ?: emptySet()
            val merged = LinkedHashMap<String, Any?>(
                if (asset == null) before
                else ConfigMerge.merge(asset.let(::toMap), before, edited)
            )
            // The version the file arrived with, read here because this is the one place a config is
            // brought up to the schema this build writes. It was written in two places and read nowhere,
            // so nothing could say which schema his phone held or that a merge had moved it - and a
            // version nobody reads cannot gate a migration and cannot be trusted as one.
            //
            // Null is "there is no file", and it is not version 0: a first start has nothing on the phone
            // to move, so it writes no line. With the fallback folded in, every install logged
            // «config: schema 0 → 2 (N keys)» over a file the app was about to create, and the mechanism
            // log is what he reads when a run misbehaves - a migration that never happened is the first
            // thing it sent him looking for.
            val hadVersion = current?.optInt("_schemaVersion", 0)
            merged["_schemaVersion"] = 2
            if (hadVersion != null && hadVersion < 2) {
                com.fishbot.record.AppLog.write(
                    context, com.fishbot.record.AppLog.Lens.MECHANISM,
                    "config: schema $hadVersion → 2 (${merged.size} keys)"
                )
            }
            if (current != null && merged == before) return true
            file.writeJsonAtomic(fromMap(merged).toString(2))
            invalidate()
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** The JSON as a plain map, so the merge rule can be read and tested without a JSON library. */
    private fun toMap(o: JSONObject): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (key in o.keys()) out[key] = o.opt(key)
        return out
    }

    private fun fromMap(m: Map<String, Any?>): JSONObject {
        val out = JSONObject()
        for ((key, value) in m) out.put(key, value ?: JSONObject.NULL)
        return out
    }

    /** The last config read, and what the file looked like when it was read. */
    private class Cached(val dir: String, val stamp: String, val config: BotConfig)

    /**
     * load() is called on the accessibility thread for every tap and every swipe - once for the
     * duration of the tap, and again inside swipe for the swipe's own - and it used to read and
     * parse config.json from the disk each time. Theme.kt already caches the same call for exactly
     * this reason. The stamp is the file's size and its last write, so a change made by anything at
     * all - the settings page, a hand edit, another process - is seen on the next call, and every
     * writer below drops the cache outright so a change from the UI is seen at once even when the
     * file system's clock is too coarse to show it.
     */
    @Volatile
    private var cached: Cached? = null

    /** Drops the in-memory copy: the next load comes from the file. */
    fun invalidate() {
        cached = null
    }

    private fun stampOf(file: File): String =
        if (file.isFile) "${file.length()}:${file.lastModified()}" else "asset"

    fun load(context: Context): BotConfig {
        val file = File(context.filesDir, "config.json")
        val dir = context.filesDir.absolutePath
        val stamp = stampOf(file)
        cached?.let { if (it.dir == dir && it.stamp == stamp) return it.config }
        val loaded = read(context)
        cached = Cached(dir, stamp, loaded)
        return loaded
    }

    private fun read(context: Context): BotConfig {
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
            ignoreFirstMeters = o.optInt("ignoreFirstMeters", d.ignoreFirstMeters),
            seats = o.optInt("seats", d.seats),
            tapDurationMs = o.optLong("tapDurationMs", d.tapDurationMs),
            swipeDurationMs = o.optLong("swipeDurationMs", d.swipeDurationMs),
            frameSaveEveryMs = o.optLong("frameSaveEveryMs", d.frameSaveEveryMs),
            matchThreshold = o.optDouble("matchThreshold", d.matchThreshold),
            autopilot = o.optBoolean("autopilot", d.autopilot),
            runEvent = runEventOf(context, o),
            runMode = o.optString(runModeKey(context), ""),
            // Validated on the way in, like every other number here: a hand-edited config cannot
            // produce a cap of eleven hours or a negative one.
            dailyBudgetMinutes = o.optInt("dailyBudgetMinutes", d.dailyBudgetMinutes)
                .coerceIn(0, 600),
            theme = o.optString("theme", d.theme)
                .takeIf { it in setOf(BotConfig.THEME_AUTO, BotConfig.THEME_NIGHT, BotConfig.THEME_DAY) }
                ?: d.theme
        )
    }

    /**
     * Save a supported image interval and remember that the user chose it.
     *
     * The five the «سرعة الحفظ» tile cycles through are 1, 2, 3, 4 and 5 pictures a second, which is
     * 1000, 500, 333, 250 and 200 ms. The older slower intervals stay accepted so a config written
     * before this change still loads and still saves.
     */
    fun setImageSaveInterval(context: Context, intervalMs: Long): Boolean {
        if (intervalMs !in setOf(200L, 250L, 333L, 500L, 1000L, 2000L, 3000L, 5000L)) return false
        return writeConfigValue(context, "frameSaveEveryMs", intervalMs)
    }

    /**
     * The one row he picked to run on its own, or blank for the normal flow.
     *
     * It is a row id, and it survives the app being closed: picking a row and then opening the
     * game is how he will use it. It is cleared the moment that run ends, so the next unattended
     * run is the ordinary one again.
     */
    fun setRunEvent(context: Context, rowId: String): Boolean =
        writeConfigValue(context, runEventKey(context), rowId)

    /**
     * The key the pick lives under, per account.
     *
     * The rows are per account and this key was not: he picked a row in one account, switched, pressed
     * start, and the run looked the id up in the other account's rows, found nothing, logged «الحدث
     * المختار مش موجود», cleared the pick and played everything - and going back, his pick was gone.
     * Same shape as the ticks ([RunPick]), and the same answer: the key carries the account.
     */
    private fun runEventKey(context: Context): String = "run_event_" + AccountStore.active(context)

    /** The key before the pick was per account, read once and moved to the account he was on. */
    private const val LEGACY_RUN_EVENT = "runEvent"

    /**
     * The pick for the account in front, moving a pick made before this key was per account.
     *
     * The move is a write, so it happens once: after it the account key holds the id and the shared key
     * is empty. Written as the app's own move, not as his edit - [writeConfigValue]'s marker is what
     * tells a placeholder from a decision, and this is neither.
     */
    private fun runEventOf(context: Context, o: org.json.JSONObject): String {
        val own = o.optString(runEventKey(context), "")
        if (own.isNotBlank()) return own
        val legacy = o.optString(LEGACY_RUN_EVENT, "")
        if (legacy.isBlank()) return ""
        writeConfigValue(context, runEventKey(context), legacy, byUser = false)
        writeConfigValue(context, LEGACY_RUN_EVENT, "", byUser = false)
        return legacy
    }

    /**
     * The row he picked, read and cleared in one call.
     *
     * A picked row is one run however that run ends, and every ending used to clear it separately - eight
     * doors, each added after a case where the pick outlived its run. The pick is read late in the
     * once-per-run block, so every return above that read left it armed, and the account gate - the app's
     * most common stop - is one of them: he presses play on «X», the account is not known, the run stops,
     * the pick stays, and the next start plays «X» alone and stops with «خلصت الجولة المختارة».
     *
     * Taken at the top of the session instead, so the invariant is that a pick cannot outlive the session
     * that read it. The trade is accepted: a run stopped at the account gate consumes its pick, and he
     * presses the row again.
     */
    fun takeRunEvent(context: Context): String {
        val taken = load(context).runEvent
        if (taken.isNotBlank()) writeConfigValue(context, runEventKey(context), "")
        return taken
    }

    /**
     * The mode he picked on the modes page, per account, read and cleared like the row pick.
     *
     * It used to be armed in memory alone ([ModeRun.request]) and started at once, so a mode he picked
     * and then did not start stayed armed: the next session - from the one button or any other path -
     * found the request and played the mode instead of what he asked for. Kept where the row pick is
     * kept, so it survives a restart and cannot outlive the session that read it.
     */
    fun setRunMode(context: Context, modeId: String): Boolean =
        writeConfigValue(context, runModeKey(context), modeId)

    fun takeRunMode(context: Context): String {
        val taken = load(context).runMode
        if (taken.isNotBlank()) writeConfigValue(context, runModeKey(context), "")
        return taken
    }

    private fun runModeKey(context: Context): String = "run_mode_" + AccountStore.active(context)

    /**
     * Autopilot as he left it: on or off, surviving the app being closed.
     *
     * The switch used to set only the runtime flag, which dies with the process, so autopilot came
     * back off on every launch while the config still held whatever it had been shipped with. The
     * config is the record now, and the service reads it when it starts.
     */
    fun setAutopilot(context: Context, on: Boolean): Boolean =
        writeConfigValue(context, "autopilot", on)

    /** Saves the window theme. Anything but the three states is refused, not stored. */
    fun setTheme(context: Context, theme: String): Boolean {
        if (theme !in setOf(BotConfig.THEME_AUTO, BotConfig.THEME_NIGHT, BotConfig.THEME_DAY)) return false
        return writeConfigValue(context, "theme", theme)
    }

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

    /** Why a number was refused: the two reasons the dialog has to say differently. */
    enum class NumberRefusal { OUT_OF_RANGE, NOT_WHOLE }

    /**
     * What each number is accepted between, in one place.
     *
     * The write refuses outside it and the dialog says it, so the sentence he reads and the rule that
     * refused him cannot be two different numbers. A key with no range is a key this store does not
     * take at all.
     */
    fun rangeOf(key: String): ClosedFloatingPointRange<Double>? = when (key) {
        "maxDepth" -> 1.0..10000.0
        "ignoreFirstMeters" -> 0.0..10000.0
        "seats" -> 1.0..100.0
        "tapDurationMs" -> 1.0..5000.0
        "swipeDurationMs" -> 1.0..10000.0
        "matchThreshold" -> 0.01..1.0
        else -> null
    }

    /**
     * Why this number would not be written, or null when it would.
     *
     * Two reasons, and the dialog used to be told neither: a value outside the range and a value with
     * a fraction in it were the same «القيمة دي مش مقبولة», so he retyped the same shape of number and
     * was refused the same way. The range is the store's, and the whole-number rule is its too - a
     * duration is milliseconds, and the milliseconds field takes no half of one.
     */
    fun numericRefusal(key: String, value: Double): NumberRefusal? {
        val range = rangeOf(key) ?: return NumberRefusal.OUT_OF_RANGE
        if (value !in range) return NumberRefusal.OUT_OF_RANGE
        if (key != "matchThreshold" && value != value.toLong().toDouble()) {
            return NumberRefusal.NOT_WHOLE
        }
        return null
    }

    /** Save an editable decision parameter, keeping the original value as an explicit default. */
    fun setNumericSetting(
        context: Context,
        key: String,
        value: Double,
        byUser: Boolean = true
    ): Boolean {
        if (numericRefusal(key, value) != null) return false
        val stored: Any = when (key) {
            "maxDepth", "ignoreFirstMeters", "seats" -> value.toInt()
            "tapDurationMs", "swipeDurationMs" -> value.toLong()
            "matchThreshold" -> value
            else -> return false
        }
        return writeConfigValue(context, key, stored, byUser)
    }

    /**
     * The lock the config's read-modify-write is held under.
     *
     * [writeJsonAtomic] locks the write and nothing else, so two writers each read the file, each add
     * their own key to what they read, and the second rename lands the first one's key gone. They really
     * are two threads: the capture thread clears the row pick when a run ends, and the page takes his
     * press for a mode or a tick. The value that goes missing is the one this app cannot afford to lose -
     * a pick that should have been cleared plays a row he never chose, and a pick that is lost plays the
     * whole flow instead of the row he pressed. `JsonFile.updateJsonAtomic` keeps this same rule for the
     * row files; this is the config's copy of it, and it is also what makes the stamp-and-cache above
     * safe: a write that landed on another writer's read is a value the cache would then serve as truth.
     */
    private val writeLock = Any()

    /** Writes one key into writable config and records that it is no longer a placeholder. */
    private fun writeConfigValue(
        context: Context,
        key: String,
        value: Any,
        byUser: Boolean = true
    ): Boolean = try {
        val file = File(context.filesDir, "config.json")
        synchronized(writeLock) {
            val source = if (file.isFile) file.readText() else readAsset(context, "config.json") ?: "{}"
            val json = JSONObject(source).put(key, value)
            // Only a person's own choice counts as a user edit. The bot moves its own numbers too, and a
            // value it wrote must not claim he chose it - the marker is what tells a placeholder from a
            // decision, and a tuner that sets it turns its own guess into his word.
            if (byUser) {
                val edited = json.optJSONObject("_userEdited") ?: JSONObject()
                edited.put(key, true)
                json.put("_userEdited", edited)
            }
            json.put("_schemaVersion", 2)
            file.writeJsonAtomic(json.toString(2))
        }
        invalidate()
        true
    } catch (_: Throwable) {
        false
    }

    private fun readWritableConfig(context: Context): String? = try {
        File(context.filesDir, "config.json").takeIf { it.isFile }?.readText()
    } catch (_: Throwable) { null }

    private fun readAsset(context: Context, name: String): String? = try {
        context.assets.open(name).bufferedReader().use { it.readText() }
    } catch (e: Throwable) {
        null
    }
}
