import android.content.SharedPreferences
import com.fishbot.store.EventStore
import com.fishbot.store.SharedStore
import org.json.JSONObject
import java.io.File

/**
 * The stop note's date belongs to the note.
 *
 * reviewedAt means "when the stop note was written" - the row card dates the note with it. It was
 * written on every stop, including the ones that write no note at all: a lost picture file, a phone
 * that could not keep up, an unknown screen. So a blameless stop dated a note it never wrote, and
 * overwrote the date of a note an earlier blamed stop had left on the row.
 *
 * The pointer is the opposite case and stays as it was: which step the run stopped at is written on
 * every stop, because that is what he needs to repair it whether or not the event is to blame.
 */

class StopContext(private val root: File) : android.content.ContextWrapper(null) {
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = StopPrefs
}

object StopPrefs : SharedPreferences {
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

fun main() {
    val root = File("/tmp/stopdate-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = StopContext(root)
    val id = "arena"
    // The row the stats are written to: EventStore picks the shared window copy when one exists.
    val rowFile = File(SharedStore.windowDir(ctx).apply { mkdirs() }, "$id.json")
    rowFile.writeText(
        JSONObject()
            .put("id", id)
            .put("name", "الحلبة")
            .put("path", org.json.JSONArray())
            .put("play", org.json.JSONArray())
            .toString(2)
    )
    fun read(): JSONObject? = try { JSONObject(rowFile.readText()) } catch (e: Exception) { null }

    // 1. A stop the app caused writes the pointer and no note, and therefore no date.
    EventStore.noteFailure(ctx, id, "the picture file is gone", step = 3, steps = 7, counts = false)
    var json = read()
    ck("a blameless stop still says where it stopped", json?.optInt("reviewAtStep", 0) == 3, "json=$json")
    ck("and how many steps it had", json?.optInt("reviewOfSteps", 0) == 7)
    ck("it writes no reason", !json!!.has("reviewReason"))
    ck("and no date for a note it did not write", !json.has("reviewedAt"), "json=$json")
    ck("and the row is not under review", !EventStore.isUnderReview(ctx, id))

    // 2. A stop that blames the event writes the note and its date.
    EventStore.noteFailure(ctx, id, "the step never matched", step = 2, steps = 7, counts = true)
    json = read()
    ck("a blamed stop writes the note", json?.optString("reviewReason") == "the step never matched")
    val dated = json?.optLong("reviewedAt", -1L) ?: -1L
    ck("with a date", dated > 0L, "reviewedAt=$dated")
    ck("and the row is under review", EventStore.isUnderReview(ctx, id))

    // 3. A later blameless stop must not re-date that note.
    Thread.sleep(5)
    EventStore.noteFailure(ctx, id, "the phone could not keep up", step = 5, steps = 7, counts = false)
    json = read()
    ck(
        "a blameless stop does not move the date of an earlier note",
        json?.optLong("reviewedAt", -1L) == dated,
        "before=$dated after=${json?.optLong("reviewedAt", -1L)}"
    )
    ck(
        "and it does not replace the reason either",
        json?.optString("reviewReason") == "the step never matched",
        "reason=${json?.optString("reviewReason")}"
    )
    ck(
        "but the pointer follows the latest stop",
        json?.optInt("reviewAtStep", 0) == 5,
        "reviewAtStep=${json?.optInt("reviewAtStep", 0)}"
    )
    ck("and the streak did not move for it", EventStore.consecutiveFailures(ctx, id) == 1, "streak=${EventStore.consecutiveFailures(ctx, id)}")

    // 4. A success clears the note and its date with it.
    EventStore.noteSuccess(ctx, id, null)
    json = read()
    ck("a success clears the reason", !json!!.has("reviewReason"))
    ck("and the streak", EventStore.consecutiveFailures(ctx, id) == 0)

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
