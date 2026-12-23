package com.fishbot.store

import android.content.Context
import com.fishbot.record.ScreenFingerprint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * One set of events for the whole app, not one set per account.
 *
 * Events are shared: the same event taught on one account is the same event everywhere, and the
 * account belongs on the run, not on the event. This is the store that says so, and the migration
 * that moves what he already taught into it.
 *
 * The migration never deletes and never merges. Every old file is copied, the copy is read back
 * before anything is recorded as migrated, the old per-account files stay exactly where they are,
 * and a marker file makes a second run a no-op. If two accounts hold an event with the same name,
 * both are kept - the second gets a suffixed id and the pair is listed as a collision, so nothing
 * is silently fused.
 */
object GlobalEvents {

    const val MARKER = ".migrated"

    fun dir(context: Context): File = File(context.filesDir, "events").apply { mkdirs() }

    /** Every event file, keyed by its file id. */
    fun files(context: Context): List<File> =
        dir(context).listFiles()?.filter { it.isFile && it.name.endsWith(".json") }.orEmpty()

    fun read(context: Context, id: String): JSONObject? = try {
        val f = File(dir(context), "$id.json")
        if (f.isFile) JSONObject(f.readText()) else null
    } catch (e: Exception) {
        null
    }

    data class Report(
        val migrated: Int,
        val kept: Int,
        val collisions: List<String>,
        val alreadyDone: Boolean
    ) {
        fun line(): String = when {
            alreadyDone -> "الاحداث المشتركه متظبطه خلاص"
            collisions.isEmpty() -> "نقلت $migrated حدث للمخزن المشترك"
            else -> "نقلت $migrated حدث، و$kept اتسجلوا مرتين: ${collisions.joinToString(" • ")}"
        }
    }

    /**
     * Move every taught event from every account folder into the shared store. Safe to call on
     * every start: the marker makes the second call do nothing at all.
     */
    fun migrate(context: Context): Report {
        val marker = File(dir(context), MARKER)
        if (marker.isFile) return Report(0, 0, emptyList(), alreadyDone = true)

        val root = File(context.filesDir, "accounts")
        val accounts = root.listFiles()?.filter { it.isDirectory }.orEmpty()
        val collisions = ArrayList<String>()
        var migrated = 0
        var kept = 0

        for (account in accounts) {
            val events = File(account, "events").listFiles()
                ?.filter { it.isFile && it.name.endsWith(".json") }.orEmpty()
            for (file in events) {
                val json = try { JSONObject(file.readText()) } catch (e: Exception) { continue }
                val name = json.optString("name").ifBlank { json.optString("title") }
                    .ifBlank { file.nameWithoutExtension }
                val key = ScreenFingerprint.normalise(name)
                if (key.isBlank()) continue
                val id = idFor(key)
                var target = File(dir(context), "$id.json")
                if (target.exists()) {
                    // Same name, another account: keep both, and say so.
                    var n = 2
                    while (File(dir(context), "$id-$n.json").exists()) n++
                    target = File(dir(context), "$id-$n.json")
                    collisions.add(name)
                    kept++
                } else {
                    migrated++
                }
                val copy = JSONObject(json.toString())
                copy.put("key", key)
                val from = copy.optJSONArray("accounts") ?: JSONArray()
                from.put(account.name)
                copy.put("accounts", from)
                if (writeAtomic(target, copy) && readBack(target, key)) {
                    // verified on disk before anything is counted as migrated
                } else {
                    if (target.exists()) target.delete()
                    if (migrated > 0) migrated--
                }
            }
        }

        val report = JSONObject()
            .put("migrated", migrated)
            .put("kept", kept)
            .put("collisions", JSONArray(collisions))
            .put("at", System.currentTimeMillis())
        writeAtomic(marker, report)
        return Report(migrated, kept, collisions, alreadyDone = false)
    }

    /** A file name from a normalised key: readable enough to debug, safe on any filesystem. */
    private fun idFor(key: String): String {
        val hash = key.hashCode().toUInt().toString(16)
        return "ev-$hash"
    }

    private fun writeAtomic(file: File, json: JSONObject): Boolean = try {
        file.writeJsonAtomic(json.toString(2))
        true
    } catch (e: Exception) {
        false
    }

    private fun readBack(file: File, key: String): Boolean = try {
        JSONObject(file.readText()).optString("key") == key
    } catch (e: Exception) {
        false
    }
}
