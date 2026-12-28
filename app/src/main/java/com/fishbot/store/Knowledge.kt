package com.fishbot.store

import android.content.Context
import com.fishbot.record.ScreenFingerprint
import com.fishbot.safety.SafetyLog
import org.json.JSONObject
import java.io.File

/**
 * What the bot knows about the things in the game, kept between sessions.
 *
 * One entry per item, keyed by the normalised name, updated in place when the item is seen again -
 * never appended, so the file cannot grow with every session. A session reads this rather than
 * re-deriving anything: it looks up the star value it needs, and asks about the items it does not
 * have.
 *
 * An item seen without a value it can read is recorded as unknown rather than guessed at, and its
 * name is reported at the end of the session, so he can teach it once and never see it again.
 */
data class KnowledgeEntry(
    val key: String,
    /** The name exactly as the game shows it. */
    val name: String,
    /** Stars, or null when the screen did not say. */
    val stars: Int?,
    val lastSeenAt: Long,
    /** Where it was learned: "collection", "shop", "field". */
    val source: String,
    /** True when it was seen but its value could not be read. */
    val unknown: Boolean
)

object Knowledge {

    private const val FILE = "items.json"

    private fun file(context: Context): File =
        File(File(context.filesDir, "knowledge").apply { mkdirs() }, FILE)

    /** The file's entries, and whether the file could be read at all. */
    private class Loaded(val entries: LinkedHashMap<String, KnowledgeEntry>, val readable: Boolean)

    /**
     * Reads the file, and says whether it could be read.
     *
     * "No file" and "a file that will not parse" used to be one answer - an empty map - and the
     * writer then saved that empty map back, so a single corrupt write replaced everything he had
     * collected with the one item the run happened to learn next. The ticket guard had the same
     * defect and got the same split: never-seeded and unreadable are different facts, and only one
     * of them may be written over.
     */
    private fun load(context: Context): Loaded {
        val out = LinkedHashMap<String, KnowledgeEntry>()
        val f = file(context)
        // Nothing to lose, so nothing to protect.
        if (!f.isFile) return Loaded(out, readable = true)
        return try {
            val root = JSONObject(f.readText())
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = root.optJSONObject(k) ?: continue
                out[k] = KnowledgeEntry(
                    key = k,
                    name = o.optString("name", k),
                    stars = if (o.isNull("stars")) null else o.optInt("stars"),
                    lastSeenAt = o.optLong("lastSeenAt", 0L),
                    source = o.optString("source", ""),
                    unknown = o.optBoolean("unknown", false)
                )
            }
            Loaded(out, readable = true)
        } catch (e: Exception) {
            Loaded(out, readable = false)
        }
    }

    /**
     * Moves a file that will not parse out of the way, under a name that says what happened and
     * when, and returns where it went - or null when it could not be moved.
     *
     * Kept, never deleted: the bytes are the only copy of what he collected, and a file that will
     * not parse today may parse with a fix tomorrow.
     */
    private fun quarantine(context: Context): File? {
        val f = file(context)
        if (!f.isFile) return null
        val kept = File(f.parentFile, "$FILE.corrupt-${System.currentTimeMillis()}")
        return if (f.renameTo(kept)) kept else null
    }

    private fun save(context: Context, entries: Map<String, KnowledgeEntry>) {
        val root = JSONObject()
        for ((k, e) in entries) {
            root.put(k, JSONObject()
                .put("name", e.name)
                .put("stars", e.stars ?: JSONObject.NULL)
                .put("lastSeenAt", e.lastSeenAt)
                .put("source", e.source)
                .put("unknown", e.unknown))
        }
        runCatching { file(context).writeJsonAtomic(root.toString(2)) }
    }

    /** One entry per item: seen again, it updates; a value it could not read stays unknown. */
    fun upsert(context: Context, name: String, stars: Int?, seenAt: Long, source: String): KnowledgeEntry? {
        val key = ScreenFingerprint.normalise(name)
        if (key.isBlank()) return null
        val loaded = load(context)
        if (!loaded.readable) {
            // A file that will not parse is moved aside before anything is written. If it cannot be
            // moved, nothing is written at all: an unreadable store is a question for him, not a
            // licence to replace it with whatever this run learned.
            val kept = quarantine(context)
            SafetyLog.write(
                context,
                "knowledge: $FILE would not parse — kept as ${kept?.name ?: "nothing"}, starting again"
            )
            if (kept == null) return null
        }
        val entries = loaded.entries
        val existing = entries[key]
        val entry = KnowledgeEntry(
            key = key,
            name = name,
            // A known value is not lost because one screen did not show it.
            stars = stars ?: existing?.stars,
            lastSeenAt = seenAt,
            source = source,
            unknown = (stars ?: existing?.stars) == null
        )
        entries[key] = entry
        save(context, entries)
        return entry
    }

    fun get(context: Context, name: String): KnowledgeEntry? =
        load(context).entries[ScreenFingerprint.normalise(name)]

    fun all(context: Context): List<KnowledgeEntry> = load(context).entries.values.toList()

    /** The items seen but never given a readable value: named at the end, never guessed. */
    fun unknownNames(context: Context): List<String> =
        load(context).entries.values.filter { it.unknown }.map { it.name }
}
