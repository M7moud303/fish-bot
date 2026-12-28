import android.content.SharedPreferences
import com.fishbot.record.ScoreNotes
import com.fishbot.store.SharedStore
import org.json.JSONObject
import java.io.File

/**
 * The fragile note is written when a step weakens, and not otherwise.
 *
 * note() runs on a matched press. The row file holds every step and every stat, so rewriting it for a
 * press that scored what the step already scored is a parse and an atomic rename per press - the cost
 * this change is about. What is asserted here: the first sighting stores the score, a second identical
 * score writes nothing at all, a drop marks the step fragile once and says what it fell from, and a
 * second drop says nothing more.
 *
 * "Wrote nothing" is measured on the file's own modification time, not on a return value: the point is
 * that the bytes were not rewritten.
 */

class HarnessContext(private val root: File) : android.content.ContextWrapper(null) {
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = HarnessPrefs
}

object HarnessPrefs : SharedPreferences {
    private val values = HashMap<String, Any?>()
    override fun getAll(): MutableMap<String, *> = HashMap(values)
    override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
    override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = values.containsKey(key)
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        override fun putString(key: String?, value: String?) = apply { values[key!!] = value }
        override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { }
        override fun putInt(key: String?, value: Int) = apply { values[key!!] = value }
        override fun putLong(key: String?, value: Long) = apply { values[key!!] = value }
        override fun putFloat(key: String?, value: Float) = apply { values[key!!] = value }
        override fun putBoolean(key: String?, value: Boolean) = apply { values[key!!] = value }
        override fun remove(key: String?) = apply { values.remove(key) }
        override fun clear() = apply { values.clear() }
        override fun commit(): Boolean = true
        override fun apply() {}
    }
}

var bad = 0

fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

/** A time that no write in this run can produce, so "the file was not rewritten" is visible. */
const val OLD = 1_000_000_000_000L

fun main() {
    val root = File("/tmp/scorenotes-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = HarnessContext(root)

    val dir = SharedStore.windowDir(ctx).apply { mkdirs() }
    val row = File(dir, "arena.json")
    fun writeRow(pathSteps: String) {
        row.writeText(
            JSONObject()
                .put("id", "arena")
                .put("name", "الحلبة")
                .put("path", org.json.JSONArray(pathSteps))
                .put("play", org.json.JSONArray())
                .toString(2)
        )
    }
    fun step(id: String, ref: String = "") = JSONObject()
        .put("id", id)
        .put("image", "")
        .also { if (ref.isNotBlank()) it.put("ref", ref) }
    fun pathOf(): org.json.JSONArray =
        JSONObject(row.readText()).optJSONArray("path")!!

    // 1. The first sighting only remembers the score.
    writeRow(org.json.JSONArray().put(step("s1")).toString())
    ck("a first sighting does not mark the step fragile", !ScoreNotes.note(ctx, "rowpath:arena", "s1", 0.90))
    val first = pathOf().optJSONObject(0)!!
    ck("and the score is stored", first.optDouble("seen", -1.0) == 0.90, "seen=${first.optDouble("seen", -1.0)}")
    ck("the step is not fragile yet", !first.optBoolean("fragile", false))

    // 2. The same score again writes nothing at all.
    row.setLastModified(OLD)
    val same = ScoreNotes.note(ctx, "rowpath:arena", "s1", 0.90)
    ck("the same score says nothing", !same)
    ck("and the row file is not rewritten", row.lastModified() == OLD, "mtime=${row.lastModified()}")

    // 3. A drop marks it fragile once, and says what it fell from.
    row.setLastModified(OLD)
    val dropped = ScoreNotes.note(ctx, "rowpath:arena", "s1", 0.70)
    ck("a drop marks the step fragile", dropped)
    ck("and the file was written", row.lastModified() != OLD, "mtime=${row.lastModified()}")
    val after = pathOf().optJSONObject(0)!!
    ck("the flag is in the row", after.optBoolean("fragile", false))
    val note = after.optString("anchor")
    ck("and the note says what it fell from and to", note.contains("90%") && note.contains("70%"), "note=$note")

    // 4. A second drop says nothing more, and writes nothing.
    row.setLastModified(OLD)
    val again = ScoreNotes.note(ctx, "rowpath:arena", "s1", 0.50)
    ck("a step already marked fragile is not marked twice", !again)
    ck("and nothing is written", row.lastModified() == OLD, "mtime=${row.lastModified()}")

    // 5. A borrowed step is the library's business: the row file is left alone either way.
    writeRow(org.json.JSONArray().put(step("s2", ref = "lib-not-there")).toString())
    row.setLastModified(OLD)
    ck("a borrowed step says nothing when the library has no such entry", !ScoreNotes.note(ctx, "rowpath:arena", "s2", 0.40))
    ck("and this row's file is not rewritten", row.lastModified() == OLD, "mtime=${row.lastModified()}")

    // 6. A step that is not in the row is not a reason to write it.
    row.setLastModified(OLD)
    ck("an unknown step id changes nothing", !ScoreNotes.note(ctx, "rowpath:arena", "nope", 0.10))
    ck("and does not rewrite the row", row.lastModified() == OLD, "mtime=${row.lastModified()}")

    // 7. An event id it cannot place is not an error.
    ck("an event id it cannot place answers false", !ScoreNotes.note(ctx, "something-else", "s1", 0.10))

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
