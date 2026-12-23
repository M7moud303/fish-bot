package com.fishbot.store

import android.content.Context
import com.fishbot.record.ScreenFingerprint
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

    private fun load(context: Context): MutableMap<String, KnowledgeEntry> {
        val out = LinkedHashMap<String, KnowledgeEntry>()
        val f = file(context)
        if (!f.isFile) return out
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
            out
        } catch (e: Exception) {
            out
        }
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
        val entries = load(context)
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
        load(context)[ScreenFingerprint.normalise(name)]

    fun all(context: Context): List<KnowledgeEntry> = load(context).values.toList()

    /** The items seen but never given a readable value: named at the end, never guessed. */
    fun unknownNames(context: Context): List<String> =
        load(context).values.filter { it.unknown }.map { it.name }
}
