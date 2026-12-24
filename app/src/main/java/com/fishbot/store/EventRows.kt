package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * The rows of the game's events window, taught as he finds them. Each row has a name he read off
 * the screen, one path that opens it, and the steps that play inside it.
 *
 * Rows come and go with the season. A row that is gone is not an error: it is simply not on the
 * screen today, and it says so. Nothing here invents a row, and nothing is renamed by guesswork.
 */
data class EventRow(
    val id: String,
    val name: String,
    val path: List<FlowStep> = emptyList(),
    val play: List<FlowStep> = emptyList(),
    val autoPlay: Boolean = false,
    val pathNotes: List<StepNote> = emptyList(),
    val playNotes: List<StepNote> = emptyList(),
    val updatedAt: Long = 0L,
    /** Failed the last three runs in a row: it needs a fresh teach before it runs again. */
    val benched: Boolean = false,
    /** What the last run stopped on, in his words, or empty when the last run was fine. */
    val stopNote: String = ""
) {
    val pathTaught: Boolean get() = path.isNotEmpty()
    val playTaught: Boolean get() = play.isNotEmpty()
    val fragileCount: Int get() = pathNotes.count { it.fragile } + playNotes.count { it.fragile }
    val pathEvent: FlowEvent?
        get() = path.firstOrNull()?.image?.let { entry ->
            FlowEvent(
                id = "rowpath:$id",
                name = "المسار إلى $name",
                entry = entry,
                steps = path,
                // The step before the last one is the row itself: it must have gone dark red
                // before متابعة is pressed.
                confirmGoneAfter = if (path.size >= 3) path.size - 2 else null
            )
        }
    val playEvent: FlowEvent?
        get() = if (!autoPlay) null else play.firstOrNull()?.image?.let { entry ->
            FlowEvent(id = "rowplay:$id", name = "جوه $name", entry = entry, steps = play)
        }
}

object EventRows {

    const val KIND_PATH = "path"
    const val KIND_PLAY = "play"

    /** What a step remembers about how it has behaved on a real screen, carried across rewrites. */
    private val NOTE_KEYS = listOf("stable", "fragile", "anchor", "seen")

    fun list(context: Context, accountId: String = AccountStore.active(context)): List<EventRow> {
        // The steps every row shares are learned from what he already taught, on a worker: this is
        // file and picture work and it must never be in the way of a draw or of a run.
        runCatching { StepLibrary.ensureMigrated(context) }
        val dir = dir(context, accountId)
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") } ?: return emptyList()
        // The bench flag comes with the row, read here on the caller's background thread, so the
        // screen never opens a second file per row to find out.
        // The one shared folder first: it is where a newly taught row lands, and where every row
        // ends up once the account folders stop being read. The account folder is still read for
        // anything not yet migrated, so nothing he taught disappears in the move.
        val shared = SharedStore.rows(context)
        val own = (shared + files.filter { f -> shared.none { it.name == f.name } })
            .distinctBy { it.name }
            .sortedBy { it.name }.mapNotNull { file ->
            read(context, file, file.nameWithoutExtension)?.let { row ->
                row.copy(benched = EventStore.isBenched(context, row.id))
            }
        }
        // The shared catalogue is a superset: an event taught on another account is still an event
        // here. Anything the account already shows is not repeated, so this is a union and never a
        // duplicate list.
        val seen = own.map { com.fishbot.record.ScreenFingerprint.normalise(it.name) }.toSet()
        val fromCatalogue = GlobalEvents.files(context).mapNotNull { file ->
            val json = GlobalEvents.read(context, file.nameWithoutExtension) ?: return@mapNotNull null
            val name = json.optString("name")
            val key = com.fishbot.record.ScreenFingerprint.normalise(name)
            if (name.isBlank() || key in seen) null
            else EventRow(id = file.nameWithoutExtension, name = name)
        }
        return own + fromCatalogue
    }

    fun get(context: Context, id: String, accountId: String = AccountStore.active(context)): EventRow? =
        read(context, rowFile(context, id, accountId), id)

    /**
     * The file a row is actually in. A row taught now lands in the shared folder and the app reads
     * that one first, so a row that only lives there is still a row: reading only the account
     * folder made it look like it did not exist, and a rename then wrote an empty stub over it.
     */
    private fun rowFile(context: Context, rowId: String, accountId: String): File {
        val shared = File(SharedStore.windowDir(context), "$rowId.json")
        return if (shared.isFile) shared else File(dir(context, accountId), "$rowId.json")
    }

    /** Saves one taught sequence for a row. A row with no name yet takes the name it is given. */
    fun saveSteps(
        context: Context,
        rowId: String,
        name: String,
        kind: String,
        steps: List<EventRecorder.Step>,
        accountId: String = AccountStore.active(context)
    ): Boolean {
        if (steps.isEmpty()) return false
        val images = SharedStore.imagesDir(context).apply { mkdirs() }
        val array = JSONArray()
        var written = 0
        for ((i, step) in steps.withIndex()) {
            val crop = step.crop ?: continue
            val file = File(images, "row-$rowId-$kind-$i.png")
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
                    // Where he pressed, and how well the crop found itself on its own frame: the
                    // position is what a later run can check a tap against, and the proof is what
                    // separates a bad teach from a screen that changed.
                    .put("x", step.pressX.toDouble())
                    .put("y", step.pressY.toDouble())
                    .put("proof", step.proofScore)
            )
        }
        if (written == 0) return false
        val current = get(context, rowId, accountId)
        // The side that was not taught now is written back from what is already stored, so
        // teaching one never wipes the other.
        val json = JSONObject()
            .put("id", rowId)
            .put("name", name.ifBlank { current?.name ?: rowId })
            .put("updatedAt", System.currentTimeMillis())
            .put("autoPlay", current?.autoPlay ?: false)
            .put("path", if (kind == KIND_PATH) array else stepsJson(current?.path ?: emptyList()))
            .put("play", if (kind == KIND_PLAY) array else stepsJson(current?.play ?: emptyList()))
        val saved = write(context, rowId, json, accountId)
        // A fresh teach is the fix for a benched row, so it clears the streak and puts it back in play.
        if (saved) EventStore.clearBench(context, rowId)
        // And the steps it shares with the rows he taught before become references instead of
        // second copies. Best effort: a row that stays as taught is still a correct row.
        if (saved) runCatching { StepLibrary.adopt(context) }
        return saved
    }

    fun setAutoPlay(context: Context, rowId: String, on: Boolean, accountId: String = AccountStore.active(context)): Boolean {
        val current = get(context, rowId, accountId) ?: return false
        val json = JSONObject()
            .put("id", rowId)
            .put("name", current.name)
            .put("updatedAt", System.currentTimeMillis())
            .put("autoPlay", on && current.playTaught)
            .put("path", stepsJson(current.path, storedSide(context, rowId, KIND_PATH, accountId)))
            .put("play", stepsJson(current.play, storedSide(context, rowId, KIND_PLAY, accountId)))
        return write(context, rowId, json, accountId)
    }

    /** Renames a row, and creates it when it does not exist yet: a new row starts with its name. */
    fun rename(context: Context, rowId: String, name: String, accountId: String = AccountStore.active(context)): Boolean {
        val current = get(context, rowId, accountId)
        if (current == null) {
            val json = JSONObject()
                .put("id", rowId)
                .put("name", name)
                .put("updatedAt", System.currentTimeMillis())
                .put("autoPlay", false)
                .put("path", JSONArray())
                .put("play", JSONArray())
            return write(context, rowId, json, accountId)
        }
        val json = JSONObject()
            .put("id", rowId)
            .put("name", name)
            .put("updatedAt", System.currentTimeMillis())
            .put("autoPlay", current.autoPlay)
            .put("path", stepsJson(current.path, storedSide(context, rowId, KIND_PATH, accountId)))
            .put("play", stepsJson(current.play, storedSide(context, rowId, KIND_PLAY, accountId)))
        return write(context, rowId, json, accountId)
    }

    /** Removes one taught side of a row, leaving the other as it was. */
    fun clear(context: Context, rowId: String, side: String, accountId: String = AccountStore.active(context)): Boolean {
        val current = get(context, rowId, accountId) ?: return false
        val json = JSONObject()
            .put("id", rowId)
            .put("name", current.name)
            .put("updatedAt", System.currentTimeMillis())
            .put("autoPlay", if (side == KIND_PLAY) false else current.autoPlay)
            .put(
                "path",
                if (side == KIND_PATH) JSONArray()
                else stepsJson(current.path, storedSide(context, rowId, KIND_PATH, accountId))
            )
            .put(
                "play",
                if (side == KIND_PLAY) JSONArray()
                else stepsJson(current.play, storedSide(context, rowId, KIND_PLAY, accountId))
            )
        return write(context, rowId, json, accountId)
    }

    /**
     * Deletes the row everywhere it lives. Removing only the account copy left the shared one in
     * place, and since the list reads the shared folder first the row came straight back.
     */
    fun remove(context: Context, rowId: String, accountId: String = AccountStore.active(context)): Boolean {
        val own = File(dir(context, accountId), "$rowId.json")
        val shared = File(SharedStore.windowDir(context), "$rowId.json")
        val ownGone = !own.isFile || own.delete()
        val sharedGone = !shared.isFile || shared.delete()
        return ownGone && sharedGone
    }

    /** A row that is not on the screen today is simply not there; the app says so and moves on. */
    fun available(context: Context, rowId: String, accountId: String = AccountStore.active(context)): Boolean {
        val row = get(context, rowId, accountId) ?: return false
        val entry = row.path.firstOrNull()?.image ?: return false
        return FlowLoader.exists(context, entry)
    }

    private fun read(context: Context, file: File, id: String): EventRow? {
        if (!file.isFile) return null
        val json = try {
            JSONObject(file.readText())
        } catch (e: Exception) {
            return null
        }
        return EventRow(
            id = json.optString("id", id),
            name = json.optString("name", id),
            path = steps(context, json.optJSONArray("path")),
            play = steps(context, json.optJSONArray("play")),
            autoPlay = json.optBoolean("autoPlay", false),
            pathNotes = notes(json.optJSONArray("path")),
            playNotes = notes(json.optJSONArray("play")),
            updatedAt = json.optLong("updatedAt", 0L),
            stopNote = stopNote(json)
        )
    }

    /** The last stop, as one line: which step it stopped at, and why. */
    private fun stopNote(json: JSONObject): String {
        if (json.optString("state") != EventStore.REVIEW) return ""
        val reason = json.optString("reviewReason")
        if (reason.isBlank()) return ""
        val step = json.optInt("reviewAtStep", 0)
        val steps = json.optInt("reviewOfSteps", 0)
        return if (step > 0 && steps > 0) "وقفت عند الخطوة $step من $steps — $reason" else reason
    }

    /**
     * Writes the row, keeping everything the file already said that this call is not changing.
     *
     * A row carries more than its steps: how it has run, whether it is under review, why it last
     * stopped. Those are written by EventStore, not here, and rebuilding the object from a fixed
     * set of fields quietly deleted them every time a name, a switch or one side was saved.
     */
    private fun write(context: Context, rowId: String, json: JSONObject, accountId: String): Boolean = try {
        val file = rowFile(context, rowId, accountId)
        file.parentFile?.mkdirs()
        file.writeJsonAtomic(merge(file, json).toString(2))
        // And the one shared folder, so a row taught now is already where every account reads it.
        runCatching {
            val shared = File(SharedStore.windowDir(context), "$rowId.json")
            shared.writeJsonAtomic(merge(shared, json).toString(2))
        }
        true
    } catch (e: Exception) {
        false
    }

    /** [fresh] wins on every key it names; every other key already in [file] is kept as it was. */
    private fun merge(file: File, fresh: JSONObject): JSONObject {
        val kept = try {
            if (file.isFile) JSONObject(file.readText()) else null
        } catch (e: Exception) {
            null
        } ?: return JSONObject(fresh.toString())
        val out = JSONObject(kept.toString())
        for (key in fresh.keys()) out.put(key, fresh.get(key))
        return out
    }

    /** The step array a row already has on disk, so a rewrite can carry each step's own notes. */
    private fun storedSide(context: Context, rowId: String, side: String, accountId: String): JSONArray? = try {
        val file = rowFile(context, rowId, accountId)
        if (file.isFile) JSONObject(file.readText()).optJSONArray(side) else null
    } catch (e: Exception) {
        null
    }

    private fun dir(context: Context, accountId: String) = File(AccountStore.dir(context, accountId), "window")

    private fun stepsJson(steps: List<FlowStep>, previous: JSONArray? = null): JSONArray = JSONArray().also { array ->
        for ((i, step) in steps.withIndex()) {
            val json = JSONObject()
                .put("id", step.id)
                .put("image", step.image ?: "")
                .put("action", step.action.name.lowercase())
                .put("repeat", step.repeat)
                .put("timeoutMs", step.timeoutMs)
                .put("fallback", step.fallback.name.lowercase())
                .put("threshold", step.threshold)
            // A shared step keeps its ref when the other side of the row is taught again, so
            // re-teaching the steps inside an event never turns the way in back into a copy.
            step.ref?.let { json.put("ref", it) }
            // Stable, fragile, anchor and seen are notes on a step, not on the FlowStep: they were
            // dropped every time a row was rewritten for a rename or a switch, so teaching one side
            // wiped the other side's fragility marks. They are carried from what is already stored.
            val old = previous?.let { oldStep(it, step.id, i) }
            if (old != null) {
                for (key in NOTE_KEYS) if (old.has(key)) json.put(key, old.get(key))
            }
            array.put(json)
        }
    }

    /** The stored step this one is, by id first and by position second. */
    private fun oldStep(array: JSONArray, id: String, index: Int): JSONObject? {
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            if (o.optString("id") == id) return o
        }
        return array.optJSONObject(index)
    }

    private fun steps(context: Context, array: JSONArray?): List<FlowStep> {
        if (array == null) return emptyList()
        val out = ArrayList<FlowStep>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val ref = o.optString("ref").takeIf { it.isNotBlank() }
            // A shared step plays what the library holds, not the copy this row was taught with:
            // that is what makes fixing one entry fix it for every event. The row's own picture is
            // still there to fall back on if the entry is gone.
            val shared = ref?.let { StepLibrary.resolve(context, it) }
            if (shared != null) {
                out.add(shared.copy(id = o.optString("id", shared.id)))
                continue
            }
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
                    threshold = o.optDouble("threshold", 0.86).coerceIn(0.5, 0.99),
                    ref = ref
                )
            )
        }
        return out
    }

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
}
