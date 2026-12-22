package com.fishbot

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * One of the game's modes, exactly as the profile lists them. [name] is the Arabic string and is
 * empty until it has been read off the game itself; until then the English name stands alone rather
 * than a translation that might read wrong.
 */
data class GameMode(val id: String, val name: String, val sub: String) {
    val title: String get() = name.ifBlank { sub }
    val hasArabic: Boolean get() = name.isNotBlank()
}

/**
 * What the catalogue knows about one mode: the path that reaches it from the home screen, the steps
 * that play inside it, and whether playing inside is allowed.
 *
 * Nothing here is invented. A mode with no recorded path has an empty list and says so; a mode
 * whose switch is off never runs its inside steps, however many it has.
 */
/** What was said about one taught step: how still its anchor was, and whether it is fragile. */
data class StepNote(val id: String, val note: String, val fragile: Boolean, val stable: Float)

data class ModeEntry(
    val mode: GameMode,
    val path: List<FlowStep> = emptyList(),
    val play: List<FlowStep> = emptyList(),
    val autoPlay: Boolean = false,
    val pathNotes: List<StepNote> = emptyList(),
    val playNotes: List<StepNote> = emptyList(),
    /** True when this mode's path is the shared one, because it has none of its own. */
    val pathFromBase: Boolean = false,
    val playFromBase: Boolean = false,
    val hasOwnPath: Boolean = false,
    val hasOwnPlay: Boolean = false
) {
    val pathTaught: Boolean get() = path.isNotEmpty()
    val playTaught: Boolean get() = play.isNotEmpty()
    val fragileCount: Int get() = pathNotes.count { it.fragile } + playNotes.count { it.fragile }

    /** Said in words on the page, so he always knows whose route is being used. */
    val pathSource: String
        get() = when {
            hasOwnPath -> "مسار خاص بالوضع"
            pathFromBase -> "بيستخدم الأساس المشترك"
            else -> "مفيش مسار لسه"
        }

    /** The path as the runner wants it: the first step's picture is what it looks for first. */
    val pathEvent: FlowEvent?
        get() = path.firstOrNull()?.image?.let { entry ->
            FlowEvent(id = "path-${mode.id}", name = "المسار إلى ${mode.name}", entry = entry, steps = path)
        }

    /** The steps inside the mode, only when he turned playing inside on for this mode. */
    val playEvent: FlowEvent?
        get() = if (!autoPlay) null else play.firstOrNull()?.image?.let { entry ->
            FlowEvent(id = "play-${mode.id}", name = "جوه ${mode.name}", entry = entry, steps = play)
        }
}

/**
 * The list of the game's modes and what he has taught the app about each one. The list itself comes
 * from the profile's modes.json, so a new mode is one line there and nothing here changes.
 */
object ModeCatalogue {

    const val KIND_PATH = "path"
    const val KIND_PLAY = "play"

    fun modes(context: Context): List<GameMode> {
        val text = try {
            context.assets.open("games/${GameProfiles.current().id}/modes.json")
                .bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            return emptyList()
        }
        val array = try {
            JSONObject(text).optJSONArray("modes")
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val out = ArrayList<GameMode>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
            out.add(GameMode(id, o.optString("name", id), o.optString("sub", "")))
        }
        return out
    }

    /** The shared base every mode inherits from when it has nothing of its own. */
    const val BASE_ID = "_base"
    private val BASE = GameMode(BASE_ID, "", "الأساس المشترك")

    fun baseMode(): GameMode = BASE

    fun load(context: Context, accountId: String = AccountStore.active(context)): List<ModeEntry> =
        (listOf(BASE) + modes(context)).map { entry(context, it.id, accountId) ?: ModeEntry(it) }

    fun entry(
        context: Context,
        modeId: String,
        accountId: String = AccountStore.active(context)
    ): ModeEntry? {
        val mode = if (modeId == BASE_ID) BASE else modes(context).firstOrNull { it.id == modeId } ?: return null
        val own = read(context, modeId, accountId)
        val ownPath = steps(own?.optJSONArray("path"))
        val ownPlay = steps(own?.optJSONArray("play"))
        val ownNotes = notes(own?.optJSONArray("path"))
        val ownPlayNotes = notes(own?.optJSONArray("play"))
        // A mode with nothing of its own uses the shared base; the base itself has nothing above it.
        val base = if (modeId == BASE_ID) null else read(context, BASE_ID, accountId)
        val basePath = steps(base?.optJSONArray("path"))
        val basePlay = steps(base?.optJSONArray("play"))
        val fromBasePath = ownPath.isEmpty() && basePath.isNotEmpty()
        val fromBasePlay = ownPlay.isEmpty() && basePlay.isNotEmpty()
        return ModeEntry(
            mode = mode,
            path = if (fromBasePath) basePath else ownPath,
            play = if (fromBasePlay) basePlay else ownPlay,
            autoPlay = own?.optBoolean("autoPlay", false) ?: false,
            pathNotes = if (fromBasePath) notes(base?.optJSONArray("path")) else ownNotes,
            playNotes = if (fromBasePlay) notes(base?.optJSONArray("play")) else ownPlayNotes,
            pathFromBase = fromBasePath,
            playFromBase = fromBasePlay,
            hasOwnPath = ownPath.isNotEmpty(),
            hasOwnPlay = ownPlay.isNotEmpty()
        )
    }

    private fun read(context: Context, modeId: String, accountId: String): JSONObject? {
        val file = fileFor(context, modeId, accountId)
        if (!file.isFile) return null
        return try {
            JSONObject(file.readText())
        } catch (e: Exception) {
            null
        }
    }

    /** Saves a taught sequence for one mode, one picture per step, and returns true when written. */
    fun saveSteps(
        context: Context,
        modeId: String,
        kind: String,
        steps: List<EventRecorder.Step>,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val mode = if (modeId == BASE_ID) BASE else modes(context).firstOrNull { it.id == modeId } ?: return false
        if (steps.isEmpty()) return false
        val images = AccountStore.imagesDir(context, accountId).apply { mkdirs() }
        val array = JSONArray()
        var written = 0
        for ((i, step) in steps.withIndex()) {
            val crop = step.crop ?: continue
            val file = File(images, "mode-$modeId-$kind-$i.png")
            try {
                FileOutputStream(file).use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } catch (e: Exception) {
                continue
            }
            written++
            array.put(
                JSONObject()
                    .put("id", "$kind-$i")
                    .put("image", file.absolutePath)
                    .put("action", if (i == steps.size - 1) "finished" else "tap")
                    .put("repeat", step.taps > 1)
                    .put("timeoutMs", 15000)
                    .put("fallback", if (i == steps.size - 1) "stop" else "retry")
                    .put("stable", step.stable.toDouble())
                    .put("fragile", step.fragile)
                    .put("anchor", step.anchorNote)
            )
        }
        if (written == 0) return false
        val current = entry(context, modeId, accountId) ?: ModeEntry(mode)
        val json = JSONObject()
            .put("id", modeId)
            .put("name", mode.name)
            .put("path", if (kind == KIND_PATH) array else JSONArray().also { a -> current.path.forEach { a.put(stepJson(it)) } })
            .put("play", if (kind == KIND_PLAY) array else JSONArray().also { a -> current.play.forEach { a.put(stepJson(it)) } })
            .put("autoPlay", current.autoPlay)
        return write(context, modeId, accountId, json)
    }

    fun setAutoPlay(
        context: Context,
        modeId: String,
        on: Boolean,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val current = entry(context, modeId, accountId) ?: return false
        val json = JSONObject()
            .put("id", modeId)
            .put("name", current.mode.name)
            .put("path", JSONArray().also { a -> current.path.forEach { a.put(stepJson(it)) } })
            .put("play", JSONArray().also { a -> current.play.forEach { a.put(stepJson(it)) } })
            // Playing inside a mode only ever happens when he turned it on for that mode.
            .put("autoPlay", on && current.playTaught)
        return write(context, modeId, accountId, json)
    }

    fun clear(
        context: Context,
        modeId: String,
        kind: String,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        val current = entry(context, modeId, accountId) ?: return false
        val json = JSONObject()
            .put("id", modeId)
            .put("name", current.mode.name)
            .put("path", JSONArray().also { a -> if (kind != KIND_PATH) current.path.forEach { a.put(stepJson(it)) } })
            .put("play", JSONArray().also { a -> if (kind != KIND_PLAY) current.play.forEach { a.put(stepJson(it)) } })
            .put("autoPlay", if (kind == KIND_PLAY) false else current.autoPlay)
        return write(context, modeId, accountId, json)
    }

    private fun write(context: Context, modeId: String, accountId: String, json: JSONObject): Boolean = try {
        val file = fileFor(context, modeId, accountId)
        file.parentFile?.mkdirs()
        file.writeText(json.toString(2))
        true
    } catch (e: Exception) {
        false
    }

    private fun fileFor(context: Context, modeId: String, accountId: String) =
        File(modesDir(context, accountId), "$modeId.json")

    private fun modesDir(context: Context, accountId: String) =
        File(AccountStore.dir(context, accountId), "modes")

    private fun stepJson(step: FlowStep): JSONObject = JSONObject()
        .put("id", step.id)
        .put("image", step.image ?: "")
        .put("action", step.action.name.lowercase())
        .put("repeat", step.repeat)
        .put("timeoutMs", step.timeoutMs)
        .put("fallback", step.fallback.name.lowercase())
        .put("threshold", step.threshold)

    private fun notes(array: JSONArray?): List<StepNote> {
        if (array == null) return emptyList()
        val out = ArrayList<StepNote>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            out.add(
                StepNote(
                    id = o.optString("id", "step-$i"),
                    note = o.optString("anchor", ""),
                    fragile = o.optBoolean("fragile", false),
                    stable = o.optDouble("stable", 0.0).toFloat()
                )
            )
        }
        return out
    }

    private fun steps(array: JSONArray?): List<FlowStep> {
        if (array == null) return emptyList()
        val out = ArrayList<FlowStep>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val image = o.optString("image").takeIf { it.isNotBlank() } ?: continue
            out.add(
                FlowStep(
                    id = o.optString("id", "step-$i"),
                    image = image,
                    action = when (o.optString("action", "tap").lowercase()) {
                        "wait" -> StepAction.WAIT
                        "finished" -> StepAction.FINISHED
                        else -> StepAction.TAP
                    },
                    timeoutMs = o.optLong("timeoutMs", 15000L).coerceIn(1000L, 120000L),
                    fallback = when (o.optString("fallback", "retry").lowercase()) {
                        "skip" -> StepFallback.SKIP
                        "stop" -> StepFallback.STOP
                        else -> StepFallback.RETRY
                    },
                    repeat = o.optBoolean("repeat", false),
                    threshold = o.optDouble("threshold", 0.86).coerceIn(0.5, 0.99)
                )
            )
        }
        return out
    }
}
