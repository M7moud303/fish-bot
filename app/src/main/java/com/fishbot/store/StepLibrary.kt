package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The steps that are the same for every event, kept once.
 *
 * The way into the events window, the way to the profile centre, the way back: every row he teaches
 * carries its own copy of them. This is where one copy lives, and a row references it instead of
 * holding it. The row keeps its own steps - the ones that are only its own - and a shared one is
 * `{"ref": "lib-..."}` in the same list, in the same place, so the runner sees one path either way.
 *
 * Two things this deliberately does not do:
 *  - it never deletes a picture. A row that stops carrying its copy keeps the file it already had,
 *    and the row's own `image` stays in the JSON beside the ref, so a lost library entry falls back
 *    to the picture that was taught rather than breaking the event.
 *  - it never merges on a guess. The rule is in [StepMerge], it needs the same picture in the same
 *    place in the path of two different rows, and every rewrite is read back and counted before it
 *    is kept.
 */
data class LibraryStep(
    val id: String,
    val name: String,
    /** The one picture, in the library's own folder. */
    val image: String,
    val action: String,
    val repeat: Boolean,
    val timeoutMs: Long,
    val fallback: String,
    val threshold: Double,
    val stable: Double,
    val fragile: Boolean,
    val anchor: String,
    val hash: Long,
    val taughtAt: Long,
    /** The score this step got the first time it was found on a real screen, or -1 when unseen. */
    val seen: Double = -1.0,
    /** How many rows reference it, counted the last time it was written. */
    val uses: Int = 0
) {
    fun toFlowStep(): FlowStep = FlowStep(
        id = id,
        image = image,
        action = when (action.lowercase()) {
            "wait" -> StepAction.WAIT
            "finished" -> StepAction.FINISHED
            else -> StepAction.TAP
        },
        timeoutMs = timeoutMs.coerceIn(1000L, 120000L),
        fallback = when (fallback.lowercase()) {
            "skip" -> StepFallback.SKIP
            "stop" -> StepFallback.STOP
            else -> StepFallback.RETRY
        },
        repeat = repeat,
        threshold = threshold.coerceIn(0.5, 0.99),
        ref = id
    )
}

object StepLibrary {

    private const val FILE = "steps.json"
    private const val DIR = "steps"

    /** What one migration pass did, in numbers he can be shown. */
    data class Report(
        val shared: Int,
        val placed: Int,
        val rowsRewritten: Int,
        val skipped: Int
    ) {
        val didNothing: Boolean get() = shared == 0 && rowsRewritten == 0
        fun line(): String = when {
            shared == 0 -> "مفيش خطوات مشتركة جديدة"
            else -> "خطوات مشتركة: $shared خطوة، اتحطت في $placed مكان، واتعدّل $rowsRewritten ملف"
        }
    }

    private val cache = java.util.concurrent.ConcurrentHashMap<String, List<LibraryStep>>()

    /** Which install has already had its pass this process, so a redraw never walks the pictures. */
    private val passed = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun file(context: Context): File = File(context.filesDir, FILE)

    fun imagesDir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    // ---- reading ---------------------------------------------------------------------------

    fun all(context: Context): List<LibraryStep> = cache.getOrPut(key(context)) { read(context) }

    fun get(context: Context, id: String): LibraryStep? = all(context).firstOrNull { it.id == id }

    /** The step a row's `ref` points at, or null when the library no longer has it. */
    fun resolve(context: Context, ref: String): FlowStep? = get(context, ref)?.toFlowStep()

    /** Drops the in-memory copy: the next read comes from the file. */
    fun invalidate(context: Context) {
        cache.remove(key(context))
    }

    private fun key(context: Context): String = context.filesDir.absolutePath

    private fun read(context: Context): List<LibraryStep> {
        val f = file(context)
        if (!f.isFile) return emptyList()
        return try {
            val array = JSONObject(f.readText()).optJSONArray("steps") ?: return emptyList()
            val out = ArrayList<LibraryStep>(array.length())
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val image = o.optString("image")
                // An entry with no id or no picture is not a step anybody can play.
                if (id.isBlank() || image.isBlank()) continue
                out.add(
                    LibraryStep(
                        id = id,
                        name = o.optString("name", id),
                        image = image,
                        action = o.optString("action", "tap"),
                        repeat = o.optBoolean("repeat", false),
                        timeoutMs = o.optLong("timeoutMs", 15000L),
                        fallback = o.optString("fallback", "retry"),
                        threshold = o.optDouble("threshold", 0.86),
                        stable = o.optDouble("stable", 0.0),
                        fragile = o.optBoolean("fragile", false),
                        anchor = o.optString("anchor", ""),
                        hash = o.optString("hash", "").toLongOrNull(16) ?: 0L,
                        taughtAt = o.optLong("taughtAt", 0L),
                        seen = o.optDouble("seen", -1.0),
                        uses = o.optInt("uses", 0)
                    )
                )
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun write(context: Context, steps: List<LibraryStep>): Boolean = try {
        val array = JSONArray()
        for (step in steps) {
            array.put(
                JSONObject()
                    .put("id", step.id)
                    .put("name", step.name)
                    .put("image", step.image)
                    .put("action", step.action)
                    .put("repeat", step.repeat)
                    .put("timeoutMs", step.timeoutMs)
                    .put("fallback", step.fallback)
                    .put("threshold", step.threshold)
                    .put("stable", step.stable)
                    .put("fragile", step.fragile)
                    .put("anchor", step.anchor)
                    .put("hash", java.lang.Long.toHexString(step.hash))
                    .put("taughtAt", step.taughtAt)
                    .put("seen", step.seen)
                    .put("uses", step.uses)
            )
        }
        file(context).writeJsonAtomic(JSONObject().put("version", 1).put("steps", array).toString(2))
        invalidate(context)
        true
    } catch (e: Exception) {
        SafetyLog.write(context, "step library write failed: ${e.message}")
        false
    }

    // ---- the picture's fingerprint ----------------------------------------------------------

    /**
     * A 64-bit average hash of a step's picture: each of 64 cells is one bit, set when that cell is
     * brighter than the picture's own average. It survives a re-render, a small shift of the same
     * button and a change of tint, which is what makes it usable for recognising that two rows were
     * taught the same button.
     *
     * A picture with no detail at all - every cell on one side of the average - gives a hash that
     * cannot tell anything from anything, so it is reported as zero: never merged.
     */
    fun hash(bitmap: Bitmap?): Long {
        if (bitmap == null) return 0L
        val small = try {
            Bitmap.createScaledBitmap(bitmap, 8, 8, true)
        } catch (e: Exception) {
            return 0L
        }
        val pixels = IntArray(64)
        small.getPixels(pixels, 0, 8, 0, 0, 8, 8)
        val grey = IntArray(64)
        var sum = 0L
        for (i in 0 until 64) {
            val p = pixels[i]
            val v = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            grey[i] = v
            sum += v
        }
        val average = sum / 64
        var hash = 0L
        var set = 0
        for (i in 0 until 64) {
            if (grey[i] >= average) {
                hash = hash or (1L shl i)
                set++
            }
        }
        return if (set == 0 || set == 64) 0L else hash
    }

    fun hashOf(path: String?): Long {
        if (path.isNullOrBlank()) return 0L
        return try {
            hash(BitmapFactory.decodeFile(path))
        } catch (e: Exception) {
            0L
        }
    }

    // ---- one entry -------------------------------------------------------------------------

    /**
     * Puts one taught step into the library, copying its picture into the library's own folder so
     * the entry does not depend on the row that happened to teach it.
     */
    fun put(
        context: Context,
        name: String,
        picture: File?,
        action: String = "tap",
        repeat: Boolean = false,
        timeoutMs: Long = 15000L,
        fallback: String = "retry",
        threshold: Double = 0.86,
        stable: Double = 0.0,
        fragile: Boolean = false,
        anchor: String = ""
    ): LibraryStep? {
        if (picture == null || !picture.isFile) return null
        val hash = hashOf(picture.absolutePath)
        if (hash == 0L) return null
        val id = StepMerge.ref(hash)
        val existing = get(context, id)
        val target = File(imagesDir(context), "$id.png")
        if (!target.isFile) {
            try {
                picture.copyTo(target, overwrite = false)
            } catch (e: Exception) {
                SafetyLog.write(context, "step library copy failed: ${e.message}")
                return null
            }
        }
        val step = LibraryStep(
            id = id,
            name = name.ifBlank { existing?.name ?: id },
            image = target.absolutePath,
            action = action,
            repeat = repeat,
            timeoutMs = timeoutMs,
            fallback = fallback,
            threshold = threshold,
            stable = stable,
            fragile = fragile || (existing?.fragile ?: false),
            anchor = anchor.ifBlank { existing?.anchor ?: "" },
            hash = hash,
            taughtAt = existing?.taughtAt ?: System.currentTimeMillis(),
            seen = existing?.seen ?: -1.0,
            uses = existing?.uses ?: 0
        )
        val steps = all(context).toMutableList()
        val at = steps.indexOfFirst { it.id == id }
        if (at >= 0) steps[at] = step else steps.add(step)
        return if (write(context, steps)) step else null
    }

    /**
     * A shared step that scores worse on a real screen is marked fragile once, for every row that
     * uses it, so one weakening is not reported once per event. Returns true when it just turned
     * fragile, which is worth saying out loud.
     */
    fun noteScore(context: Context, id: String, score: Double, drop: Double = 0.05): Boolean {
        val step = get(context, id) ?: return false
        val steps = all(context).toMutableList()
        val at = steps.indexOfFirst { it.id == id }
        if (at < 0) return false
        if (step.seen < 0.0) {
            // The first sighting only remembers the score.
            steps[at] = step.copy(seen = score)
            write(context, steps)
            return false
        }
        if (score >= step.seen - drop || step.fragile) return false
        val note = "الدرجة نزلت من ${(step.seen * 100).toInt()}% لـ${(score * 100).toInt()}% — خطوة هشة"
        steps[at] = step.copy(fragile = true, anchor = note)
        if (!write(context, steps)) return false
        markRowsFragile(context, id, note)
        return true
    }

    /** Writes the fragile flag into every row step that references it, so the list can show it. */
    private fun markRowsFragile(context: Context, id: String, note: String) {
        for (doc in documents(context)) {
            val json = doc.json() ?: continue
            var changed = false
            for (side in doc.sides) {
                val array = json.optJSONArray(side) ?: continue
                for (i in 0 until array.length()) {
                    val step = array.optJSONObject(i) ?: continue
                    if (step.optString("ref") != id) continue
                    step.put("fragile", true)
                    step.put("anchor", note)
                    changed = true
                }
            }
            if (changed) doc.write(json)
        }
    }

    // ---- learning the shared ones from what he already taught ------------------------------

    /**
     * Finds the steps that are already the same across the rows he taught and makes them shared.
     *
     * Safe to call on every start: a step that already references the library is not a candidate,
     * so a second pass finds nothing and writes nothing. Every document is read back and its step
     * counts compared before the rewrite is kept; a document that does not match is put back as it
     * was, and the pass says so instead of leaving a path short.
     */
    fun migrate(context: Context): Report {
        val docs = documents(context).mapNotNull { doc ->
            val text = doc.text() ?: return@mapNotNull null
            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                return@mapNotNull null
            }
            Parsed(doc, json, text)
        }
        if (docs.isEmpty()) return Report(0, 0, 0, 0)

        // Every step that could be shared, measured from the picture it already has.
        val candidates = ArrayList<StepCandidate>()
        for (parsed in docs) {
            for (side in parsed.doc.sides) {
                val array = parsed.json.optJSONArray(side) ?: continue
                for (i in 0 until array.length()) {
                    val step = array.optJSONObject(i) ?: continue
                    if (step.optString("ref").isNotBlank()) continue
                    val image = step.optString("image").takeIf { it.isNotBlank() } ?: continue
                    val hash = hashOf(image)
                    if (hash == 0L) continue
                    candidates.add(
                        StepCandidate(
                            owner = parsed.doc.owner,
                            side = side,
                            index = i,
                            count = array.length(),
                            id = step.optString("id", "$side-$i"),
                            hash = hash,
                            action = step.optString("action", "tap"),
                            repeat = step.optBoolean("repeat", false)
                        )
                    )
                }
            }
        }
        val clusters = StepMerge.clusters(candidates)
        if (clusters.isEmpty()) return Report(0, 0, 0, 0)

        // The library entries first: each one keeps one picture, copied out of the row that taught it.
        var learned = 0
        for (cluster in clusters) {
            val seed = seedStepOf(docs, cluster.seed)
            val picture = seed?.optString("image")?.takeIf { it.isNotBlank() }?.let { File(it) }
            val saved = put(
                context = context,
                name = nameFor(cluster.seed.side, cluster.seed.role),
                picture = picture,
                action = seed?.optString("action", cluster.seed.action) ?: cluster.seed.action,
                repeat = seed?.optBoolean("repeat", cluster.seed.repeat) ?: cluster.seed.repeat,
                timeoutMs = seed?.optLong("timeoutMs", 15000L) ?: 15000L,
                fallback = seed?.optString("fallback", "retry") ?: "retry",
                threshold = seed?.optDouble("threshold", 0.86) ?: 0.86,
                stable = seed?.optDouble("stable", 0.0) ?: 0.0,
                fragile = seed?.optBoolean("fragile", false) ?: false,
                anchor = seed?.optString("anchor", "") ?: ""
            )
            if (saved != null) learned++
        }
        if (learned == 0) return Report(0, 0, 0, 0)

        // Then the references, one document at a time, verified before the write is kept.
        var rewritten = 0
        var placed = 0
        var skipped = 0
        for (parsed in docs) {
            val before = stepCounts(parsed.json, parsed.doc.sides)
            val mine = clusterPlaces(clusters, parsed.doc.owner)
            if (mine == 0) continue
            for (cluster in clusters) {
                for (member in cluster.members) {
                    if (member.owner != parsed.doc.owner) continue
                    val array = parsed.json.optJSONArray(member.side) ?: continue
                    val step = array.optJSONObject(member.index) ?: continue
                    if (step.optString("ref").isNotBlank()) continue
                    step.put("ref", cluster.ref)
                    placed++
                }
            }
            if (parsed.doc.write(parsed.json) && sameShape(parsed.doc.json(), before)) {
                rewritten++
            } else {
                // Put back exactly what was there: a path that lost a step is worse than a step
                // that stayed its own copy.
                parsed.doc.writeText(parsed.original)
                skipped++
                placed -= mine
            }
        }
        updateUses(context)
        return Report(learned, placed, rewritten, skipped)
    }

    /** How many steps of one document a pass would have rewritten, for the report after a rollback. */
    private fun clusterPlaces(clusters: List<SharedCluster>, owner: String): Int =
        clusters.sumOf { cluster -> cluster.members.count { it.owner == owner } }

    /**
     * The same pass, at most once per process: the events list is drawn often, and walking every
     * row's pictures is not a draw's work. A teach and the start of a run ask for a real pass.
     */
    fun migrateOnce(context: Context): Report {
        if (passed[key(context)] == true) return Report(0, 0, 0, 0)
        val report = try {
            migrate(context)
        } catch (e: Exception) {
            SafetyLog.write(context, "step library pass failed: ${e.message}")
            return Report(0, 0, 0, 0)
        }
        passed[key(context)] = true
        return report
    }

    /**
     * A row that was just taught takes the shared steps it already has, so teaching an event does
     * not store a second copy of the way in. Best effort: a failure here leaves the row exactly as
     * it was saved, and the next pass picks it up.
     */
    fun adopt(context: Context): Boolean = try {
        !migrate(context).didNothing
    } catch (e: Exception) {
        SafetyLog.write(context, "step library adopt failed: ${e.message}")
        false
    }

    private fun updateUses(context: Context) {
        val counts = HashMap<String, MutableSet<String>>()
        for (doc in documents(context)) {
            val json = doc.json() ?: continue
            for (side in doc.sides) {
                val array = json.optJSONArray(side) ?: continue
                for (i in 0 until array.length()) {
                    val ref = array.optJSONObject(i)?.optString("ref").orEmpty()
                    if (ref.isBlank()) continue
                    counts.getOrPut(ref) { HashSet() }.add(doc.owner)
                }
            }
        }
        val steps = all(context).toMutableList()
        var changed = false
        for (i in steps.indices) {
            val uses = counts[steps[i].id]?.size ?: 0
            if (uses != steps[i].uses) {
                steps[i] = steps[i].copy(uses = uses)
                changed = true
            }
        }
        if (changed) write(context, steps)
    }

    private fun nameFor(side: String, role: String): String {
        val place = when (role) {
            "first" -> "أول خطوة"
            "last" -> "آخر خطوة"
            else -> "خطوة $role"
        }
        val which = when (side) {
            "play" -> "جوه الحدث"
            "steps" -> "داخل الحدث"
            else -> "في المسار"
        }
        return "$place $which"
    }

    private fun seedStepOf(docs: List<Parsed>, seed: StepCandidate): JSONObject? {
        val parsed = docs.firstOrNull { it.doc.owner == seed.owner } ?: return null
        return parsed.json.optJSONArray(seed.side)?.optJSONObject(seed.index)
    }

    private fun stepCounts(json: JSONObject, sides: List<String>): Map<String, Int> {
        val out = HashMap<String, Int>()
        for (side in sides) out[side] = json.optJSONArray(side)?.length() ?: 0
        return out
    }

    /** The rewrite kept every step of every side: nothing was dropped on the way. */
    private fun sameShape(after: JSONObject?, before: Map<String, Int>): Boolean {
        if (after == null) return false
        for ((side, count) in before) {
            if ((after.optJSONArray(side)?.length() ?: 0) != count) return false
        }
        return true
    }

    // ---- the files that hold taught rows ----------------------------------------------------

    /**
     * One taught document: a row of the events window (its way in and its steps inside) or an
     * event recorded straight into the profile.
     *
     * The same row can sit in the shared folder and in an account folder; the shared folder is read
     * first and is the one rewritten, because that is the copy the app actually reads.
     */
    private class Doc(val file: File, val sides: List<String>, val owner: String) {
        fun text(): String? = try {
            if (file.isFile) file.readText() else null
        } catch (e: Exception) {
            null
        }

        fun json(): JSONObject? = text()?.let {
            try {
                JSONObject(it)
            } catch (e: Exception) {
                null
            }
        }

        fun write(json: JSONObject): Boolean = writeText(json.toString(2))

        fun writeText(text: String): Boolean = try {
            file.writeJsonAtomic(text)
            true
        } catch (e: Exception) {
            false
        }
    }

    private class Parsed(val doc: Doc, val json: JSONObject, val original: String)

    private fun documents(context: Context): List<Doc> {
        val out = ArrayList<Doc>()
        val seen = HashSet<String>()
        fun add(dir: File?, prefix: String, sides: List<String>) {
            dir?.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".json") }
                ?.sortedBy { it.name }
                ?.forEach { file ->
                    val id = try {
                        JSONObject(file.readText()).optString("id", file.nameWithoutExtension)
                    } catch (e: Exception) {
                        file.nameWithoutExtension
                    }
                    val owner = "$prefix:$id"
                    if (!seen.add(owner)) return@forEach
                    out.add(Doc(file, sides, owner))
                }
        }
        add(SharedStore.windowDir(context), "row", listOf("path", "play"))
        val root = File(context.filesDir, "accounts")
        root.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }?.forEach { account ->
            add(File(account, "window"), "row", listOf("path", "play"))
            add(File(account, "events"), "event", listOf("steps"))
        }
        return out
    }
}
