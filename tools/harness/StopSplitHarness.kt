import android.content.SharedPreferences
import com.fishbot.store.EventRow
import com.fishbot.store.EventRows
import com.fishbot.store.EventStore
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The step the reason is about, and the step the last run stopped at, are two facts.
 *
 * Both were written to reviewAtStep. A blameless stop - a lost picture, a phone that could not keep up
 * - moved that pointer while leaving the reason from an earlier blamed stop on the row, so the card
 * said "stopped at step 5" beside a reason written at step 3. The reason's step now travels with the
 * reason, and the latest stop has its own key.
 */

class SplitContext(private val root: File) : android.content.ContextWrapper(null) {
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = SplitPrefs
}

object SplitPrefs : SharedPreferences {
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
    val root = File("/tmp/stopsplit-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = SplitContext(root)
    val id = "arena"
    val rowFile = File(SharedStore.windowDir(ctx).apply { mkdirs() }, "$id.json")
    rowFile.writeText(
        JSONObject()
            .put("id", id)
            .put("name", "الحلبة")
            .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", "/tmp/p0.png")))
            .put("play", JSONArray())
            .toString(2)
    )
    fun json(): JSONObject = JSONObject(rowFile.readText())
    fun row(): EventRow = EventRows.get(ctx, id)!!

    // 1. A blameless stop writes the latest-stop pointer and no review pointer.
    EventStore.noteFailure(ctx, id, "صورة الخطوة مش موجودة", step = 3, steps = 7, counts = false)
    ck("a blameless stop points at its step", json().optInt("lastStopStep", 0) == 3, "json=${json()}")
    ck("and writes no review pointer", !json().has("reviewAtStep"), "json=${json()}")
    ck("the store still answers which step", EventStore.stopStep(ctx, id) == 3)
    ck("and the row does not claim to be under review", !EventStore.isUnderReview(ctx, id))
    ck("so the card has no note to show", row().stopNote.isBlank(), "note=${row().stopNote}")

    // 2. A blamed stop writes both, agreeing with each other.
    EventStore.noteFailure(ctx, id, "الخطوة مش ظهرت", step = 2, steps = 7, counts = true)
    ck("a blamed stop writes the review pointer", json().optInt("reviewAtStep", 0) == 2, "json=${json()}")
    ck("and the latest-stop pointer agrees", json().optInt("lastStopStep", 0) == 2)
    ck(
        "and the note names the step the reason is about",
        row().stopNote.contains("2"),
        "note=${row().stopNote}"
    )

    // 3. The case this exists for: a later blameless stop moves the latest pointer, not the note.
    EventStore.noteFailure(ctx, id, "الشاشة مش معروفة", step = 5, steps = 7, counts = false)
    ck("the latest stop moved", EventStore.stopStep(ctx, id) == 5, "stopStep=${EventStore.stopStep(ctx, id)}")
    ck("the reason's step did not", json().optInt("reviewAtStep", 0) == 2, "json=${json()}")
    val note = row().stopNote
    ck("the note still names the reason's step", note.contains("2"), "note=$note")
    ck("and not the later stop's step", !note.contains("5"), "note=$note")

    // 4. A row written before the split - only the review keys - still answers.
    rowFile.writeText(
        JSONObject()
            .put("id", id)
            .put("name", "الحلبة")
            .put("path", JSONArray())
            .put("play", JSONArray())
            .put("reviewAtStep", 4)
            .put("reviewOfSteps", 9)
            .toString(2)
    )
    ck("an older row still says where it stopped", EventStore.stopStep(ctx, id) == 4, "got=${EventStore.stopStep(ctx, id)}")
    ck("and how many steps it had", EventStore.stopOfSteps(ctx, id) == 9)

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
