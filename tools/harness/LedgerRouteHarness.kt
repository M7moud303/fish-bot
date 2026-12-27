import android.content.SharedPreferences
import com.fishbot.record.RunLedger
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.EventStore
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The ledger's outcome is a word, and the route it took is a separate fact.
 *
 * Welding them ("found:exact") made every reader that compares the token to "found" call a real hit
 * a miss: the step read as never found, and the proposal was to replace a picture that had matched.
 * And a row that has never run must not say it has: the card guessed "ran" from updatedAt, which a
 * teach writes.
 */

class LedgerPrefs : SharedPreferences {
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

class LedgerContext(private val root: File) : android.content.ContextWrapper(null) {
    val prefs = HashMap<String, LedgerPrefs>()
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs.getOrPut(name ?: "") { LedgerPrefs() }
}

var bad = 0
fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

fun main() {
    val root = File("/tmp/ledger-route-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = LedgerContext(root)
    val account = AccountStore.active(ctx)

    // 1. A compound outcome is written as two fields, so a reader comparing the word sees a hit.
    val compound = RunLedger.line(1L, "rowpath:arena", "path-0", 1, null, 0.86, 0L, "found:exact")
    ck("a compound outcome is written as the plain word", compound.contains("outcome=found "), "line=$compound")
    ck("the route is its own field", compound.contains("route=exact"), "line=$compound")
    ck("the welded token is gone", !compound.contains("found:exact"), "line=$compound")

    val plain = RunLedger.line(1L, "rowpath:arena", "path-0", 1, null, 0.86, 0L, "found")
    ck("a plain outcome still writes a route of -", plain.contains("outcome=found ") && plain.contains("route=- "), "line=$plain")

    val miss = RunLedger.line(1L, "rowpath:arena", "path-0", 1, null, 0.86, 0L, "timeout")
    ck("a miss keeps its own word and no route", miss.contains("outcome=timeout ") && miss.contains("route=- "), "line=$miss")

    // 2. A row that has never run says so, and one that ran says how many times.
    File(SharedStore.windowDir(ctx), "fresh.json").writeText(
        JSONObject().put("id", "fresh").put("name", "fresh")
            .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", "")))
            .put("play", JSONArray()).toString(2)
    )
    val fresh = EventRows.get(ctx, "fresh", account)!!
    ck("a row that never ran reports no runs", fresh.runs == 0, "runs=${fresh.runs}")
    ck("a row that never ran has no last run time", fresh.lastRunAt == 0L, "lastRunAt=${fresh.lastRunAt}")

    EventStore.noteSuccess(ctx, "fresh")
    val after = EventRows.get(ctx, "fresh", account)!!
    ck("a good run is counted", after.runs == 1, "runs=${after.runs}")
    val stats = JSONObject(File(SharedStore.windowDir(ctx), "fresh.json").readText()).optJSONObject("stats")!!
    ck("a good run writes its own time", stats.optLong("lastRunAt", 0L) > 0L, "stats=$stats")

    EventStore.noteFailure(ctx, "fresh", "الخطوة مش ظهرت في وقتها", 2, 5)
    ck("a stop is counted as a run too", EventRows.get(ctx, "fresh", account)!!.runs == 2, "runs=${EventRows.get(ctx, "fresh", account)!!.runs}")

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
