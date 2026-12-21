package com.fishbot

import android.content.Context
import java.io.File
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
    val catchLimit: Int = 20,
    val seats: Int = 5,
    val seatStartDepth: Int = 15,
    val tapDurationMs: Long = 60L,
    val swipeDurationMs: Long = 300L,
    val frameSaveEveryMs: Long = 1000L,
    val matchThreshold: Double = 0.82,
    val fishTableFile: String = "fish.json"
)

/**
 * Reads config.json and fish.json from the APK assets.
 * A missing or malformed file never throws: it falls back to the defaults above.
 */
object BotConfigLoader {

    fun load(context: Context): BotConfig {
        val d = BotConfig()
        val text = readWritableConfig(context) ?: readAsset(context, "config.json") ?: return d
        val o = try {
            JSONObject(text)
        } catch (e: Throwable) {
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
            fishTableFile = o.optString("fishTableFile", d.fishTableFile).ifBlank { d.fishTableFile }
        )
    }

    /** Save the selected image rate into the app's writable config.json, preserving other values. */
    fun setImageSaveRate(context: Context, imagesPerSecond: Int): Boolean {
        val interval = when (imagesPerSecond) {
            1 -> 1000L
            2 -> 500L
            5 -> 200L
            else -> return false
        }
        return try {
            val file = File(context.filesDir, "config.json")
            val source = if (file.isFile) file.readText() else readAsset(context, "config.json") ?: "{}"
            val json = JSONObject(source).put("frameSaveEveryMs", interval)
            file.writeText(json.toString(2))
            true
        } catch (_: Throwable) {
            false
        }
    }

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
