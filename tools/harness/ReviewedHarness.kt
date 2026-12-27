import android.content.SharedPreferences
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.EventRow
import com.fishbot.store.EventStore
import com.fishbot.store.GlobalEvents
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A stop note carries the date it was written, and a row written before that date existed says so.
 *
 * The note stays on the row until a run succeeds, so a stop from three days ago reads as the last
 * thing that happened. The run already writes reviewedAt beside the reason; the row simply never read
 * it. -1 means "no date known", not 0, so an old row prints the note undated instead of printing 1970.
 */

class ReviewedPrefs : SharedPreferences {
    val values = HashMap<String, Any?>()
    override fun getAll(): MutableMap<String, *> = HashMap(values)
    override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
    override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = values.containsKey(key)
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val pending = HashMap<String, Any?>()
        override fun putString(key: String?, value: String?) = apply { pending[key!!] = value }
        override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { pending[key!!] = values }
        override fun putInt(key: String?, value: Int) = apply { pending[key!!] = value }
        override fun putLong(key: String?, value: Long) = apply { pending[key!!] = value }
        override fun putFloat(key: String?, value: Float) = apply { pending[key!!] = value }
        override fun putBoolean(key: String?, value: Boolean) = apply { pending[key!!] = value }
        override fun remove(key: String?) = apply { values.remove(key) }
        override fun clear() = apply { values.clear() }
        override fun commit(): Boolean { values.putAll(pending); return true }
        override fun apply() { values.putAll(pending) }
    }
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
}

class ReviewedContext(private val root: File) : android.content.ContextWrapper(null) {
    val prefs = HashMap<String, ReviewedPrefs>()
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs.getOrPut(name ?: "") { ReviewedPrefs() }
}

var bad = 0
fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

fun main() {
    val root = File("/tmp/reviewed-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = ReviewedContext(root)
    val account = AccountStore.active(ctx)
    val at = 1_700_000_000_000L

    // A row that stopped three days ago, as the run leaves it.
    File(SharedStore.windowDir(ctx), "stopped.json").writeText(
        JSONObject()
            .put("id", "stopped")
            .put("name", "الحلبة")
            .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", "")))
            .put("play", JSONArray())
            .put("state", EventStore.REVIEW)
            .put("reviewReason", "الخطوة مش ظهرت في وقتها")
            .put("reviewAtStep", 4)
            .put("reviewOfSteps", 9)
            .put("reviewedAt", at)
            .toString(2)
    )
    // And one written before the date was kept: same note, no date.
    File(SharedStore.windowDir(ctx), "old.json").writeText(
        JSONObject()
            .put("id", "old")
            .put("name", "قديم")
            .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", "")))
            .put("play", JSONArray())
            .put("state", EventStore.REVIEW)
            .put("reviewReason", "الخطوة مش اتطابقت")
            .toString(2)
    )
    // A row that never stopped at all.
    File(SharedStore.windowDir(ctx), "fine.json").writeText(
        JSONObject()
            .put("id", "fine")
            .put("name", "تمام")
            .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", "")))
            .put("play", JSONArray())
            .toString(2)
    )

    val stopped = EventRows.get(ctx, "stopped", account)!!
    ck("the stop note still reads", stopped.stopNote.isNotBlank(), "note=${stopped.stopNote}")
    ck("the date the note was written reads back", stopped.reviewedAt == at, "reviewedAt=${stopped.reviewedAt}")

    val old = EventRows.get(ctx, "old", account)!!
    ck("an old row still shows its note", old.stopNote.isNotBlank(), "note=${old.stopNote}")
    ck("an old row reports no date rather than 1970", old.reviewedAt == EventRow.NOT_KNOWN, "reviewedAt=${old.reviewedAt}")
    ck("no date is a negative number, not zero", EventRow.NOT_KNOWN < 0L, "notKnown=${EventRow.NOT_KNOWN}")

    val fine = EventRows.get(ctx, "fine", account)!!
    ck("a row that never stopped has no note", fine.stopNote.isBlank(), "note=${fine.stopNote}")
    ck("a row that never stopped has no date", fine.reviewedAt == EventRow.NOT_KNOWN, "reviewedAt=${fine.reviewedAt}")

    // A row that lives only in the shared catalogue is read the same way.
    GlobalEvents.put(
        ctx,
        "بعيد",
        JSONObject()
            .put("id", "faraway")
            .put("name", "بعيد")
            .put("state", EventStore.REVIEW)
            .put("reviewReason", "الشاشة مش بتتغير بعد الدوس")
            .put("reviewedAt", at + 5),
        "main"
    )
    val far = EventRows.list(ctx).firstOrNull { it.name == "بعيد" }
    ck("a catalogue-only row is listed", far != null)
    ck("a catalogue-only row dates its note too", far?.reviewedAt == at + 5, "reviewedAt=${far?.reviewedAt}")

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
