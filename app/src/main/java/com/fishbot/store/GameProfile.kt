package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import org.json.JSONObject

/**
 * Everything that belongs to one game and nothing that belongs to the engine.
 *
 * The engine (capture, screen reading, the decision loop, the bubble, the overlay, settings, the
 * gallery, permissions, the glass UI) never names a game. It asks [GameProfiles.current] for the
 * profile and reads its assets and rules. A second game is a new folder under assets/games plus
 * one line in assets/games/index.json, not a fork of the app.
 */
data class GameProfile(
    val id: String,
    val displayName: String,
    val configAsset: String,
    val catchLimitsAsset: String,
    val fishTableAsset: String,
    /** The game's package, so the app knows when the game comes to the front. */
    val packageName: String = "",
    /**
     * Every package this game is published under, [packageName] included.
     *
     * A game can be listed more than once - the same title under a regional id - and the check for
     * "is the game in front" is exact, so one id meant every press was refused on a phone that
     * installed another listing while the game was visibly in front.
     */
    val packages: List<String> = emptyList(),
    val rules: Map<String, String> = emptyMap()
) {
    companion object {
        /** Used when the assets cannot be read, so the app still starts. */
        val FALLBACK = GameProfile(
            id = "fishing",
            displayName = "Fish Bot",
            configAsset = "games/fishing/config.json",
            catchLimitsAsset = "games/fishing/catch_limits.json",
            fishTableAsset = "games/fishing/fish.json",
            rules = mapOf("decision" to "catchLimit", "reader" to "numbers", "gesture" to "swipe")
        )

        fun from(json: JSONObject): GameProfile? {
            val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
            val rules = LinkedHashMap<String, String>()
            json.optJSONObject("rules")?.let { object_ ->
                for (key in object_.keys()) rules[key] = object_.optString(key)
            }
            return GameProfile(
                id = id,
                displayName = json.optString("displayName", id),
                configAsset = json.optString("config", "games/$id/config.json"),
                catchLimitsAsset = json.optString("catchLimits", "games/$id/catch_limits.json"),
                fishTableAsset = json.optString("fishTable", "games/$id/fish.json"),
                packageName = json.optString("package", ""),
                packages = run {
                    val listed = ArrayList<String>()
                    json.optJSONArray("packages")?.let { array ->
                        for (i in 0 until array.length()) {
                            array.optString(i).takeIf { it.isNotBlank() }?.let { listed.add(it) }
                        }
                    }
                    json.optString("package", "").takeIf { it.isNotBlank() }?.let { listed.add(it) }
                    listed.distinct()
                },
                rules = rules
            )
        }
    }
}

/**
 * The one place the app asks which game it is running. The active profile is stored by id, so a
 * second game only needs its own asset folder and an entry in games/index.json.
 */
object GameProfiles {

    const val ROOT = "games"
    private const val INDEX = "$ROOT/index.json"
    private const val PREFS = "game_profile"
    private const val KEY_ACTIVE = "active_id"

    @Volatile
    private var active: GameProfile = GameProfile.FALLBACK

    fun current(): GameProfile = active

    /** Every profile listed in games/index.json, always including the fallback. */
    fun available(context: Context): List<GameProfile> {
        val found = ArrayList<GameProfile>()
        val index = readAsset(context, INDEX) ?: return listOf(GameProfile.FALLBACK)
        val json = try {
            JSONObject(index)
        } catch (e: Exception) {
            return listOf(GameProfile.FALLBACK)
        }
        val names = json.optJSONArray("profiles") ?: return listOf(GameProfile.FALLBACK)
        for (i in 0 until names.length()) {
            val id = names.optString(i)
            if (id.isBlank()) continue
            val profile = readAsset(context, "$ROOT/$id/profile.json")?.let { text ->
                try {
                    GameProfile.from(JSONObject(text))
                } catch (e: Exception) {
                    null
                }
            }
            if (profile != null) found.add(profile)
        }
        return if (found.isEmpty()) listOf(GameProfile.FALLBACK) else found
    }

    /** Loads the saved profile, or the index default. Safe to call repeatedly. */
    fun load(context: Context) {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE, null)
        val wanted = saved ?: defaultId(context)
        active = available(context).firstOrNull { it.id == wanted } ?: GameProfile.FALLBACK
    }

    /** Switches game. The engine needs no other change. */
    fun select(context: Context, id: String): Boolean {
        val profile = available(context).firstOrNull { it.id == id } ?: return false
        active = profile
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACTIVE, id).apply()
        return true
    }

    private fun defaultId(context: Context): String {
        val index = readAsset(context, INDEX) ?: return GameProfile.FALLBACK.id
        return try {
            JSONObject(index).optString("default", GameProfile.FALLBACK.id)
        } catch (e: Exception) {
            GameProfile.FALLBACK.id
        }
    }

    private fun readAsset(context: Context, path: String): String? = try {
        context.assets.open(path).bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        null
    }
}
