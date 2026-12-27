import android.content.SharedPreferences
import com.fishbot.record.AdaptiveThreshold
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.SharedStore
import com.fishbot.store.StepRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The store writes the same evidence the runner judges by.
 *
 * A visit that never scored is not a score, and a miss whose best placement was somewhere else on
 * the screen is not evidence about this step. Written as if they were, five real hits beside five
 * such visits put a step that fails half its looks on the 0.70 floor.
 */

class EvidencePrefs : SharedPreferences {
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

class EvidenceContext(private val root: File) : android.content.ContextWrapper(null) {
    val prefs = HashMap<String, EvidencePrefs>()
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs.getOrPut(name ?: "") { EvidencePrefs() }
}

var bad = 0
fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

const val CONFIGURED = 0.86

fun main() {
    val root = File("/tmp/evidence-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = EvidenceContext(root)
    val account = AccountStore.active(ctx)

    fun seed(rowId: String, record: JSONObject?) {
        val step = JSONObject().put("id", "path-0").put("image", "")
        if (record != null) step.put("record", record)
        File(SharedStore.windowDir(ctx), "$rowId.json").writeText(
            JSONObject()
                .put("id", rowId)
                .put("name", rowId)
                .put("path", JSONArray().put(step))
                .put("play", JSONArray())
                .toString(2)
        )
    }

    fun record(rowId: String): StepRecord? = EventRows.stepRecord(ctx, rowId, EventRows.KIND_PATH, "path-0", account)

    fun attempt(rowId: String, score: Double?, hit: Boolean, firstTry: Boolean = true, atTaught: Boolean = false) =
        EventRows.recordStepAttempt(ctx, rowId, EventRows.KIND_PATH, "path-0", score, hit, firstTry, atTaught, account)

    // 1. Five real hits, then a visit that never scored: five scores, and the configured threshold.
    seed("hits", null)
    repeat(5) { attempt("hits", 0.90, hit = true) }
    attempt("hits", null, hit = false)
    val hits = record("hits")!!
    ck("five hits keep five scores", hits.scores.size == 5, "scores=${hits.scores}")
    ck("the visit that never scored is still an attempt", hits.attempts == 6, "attempts=${hits.attempts}")
    ck("the visit that never scored adds no evidence", hits.scores.all { it >= 0.0 }, "scores=${hits.scores}")
    ck(
        "the bar stays at the configured threshold",
        AdaptiveThreshold.effective(CONFIGURED, hits) == CONFIGURED,
        "effective=${AdaptiveThreshold.effective(CONFIGURED, hits)}"
    )

    // 2. A miss whose best placement was somewhere else on the screen adds nothing.
    seed("far", null)
    attempt("far", 0.74, hit = false, atTaught = false)
    val far = record("far")!!
    ck("a miss away from the taught position adds no score", far.scores.isEmpty(), "scores=${far.scores}")
    ck("a miss away from the taught position is still an attempt", far.attempts == 1, "attempts=${far.attempts}")

    // 3. A near miss at the taught position adds once, and moves the bar by the margin.
    seed("near", null)
    repeat(5) { attempt("near", 0.84, hit = true) }
    attempt("near", 0.82, hit = false, atTaught = true)
    val near = record("near")!!
    ck("a near miss at the taught position adds one score", near.scores.size == 6, "scores=${near.scores}")
    val moved = AdaptiveThreshold.effective(CONFIGURED, near)
    ck("the bar moved by the margin", kotlin.math.abs(moved - 0.80) < 1e-9, "effective=$moved")
    ck("the bar did not fall to the floor", moved > AdaptiveThreshold.FLOOR, "effective=$moved")

    // 4. A legacy record holding a -1 reads back without it, and heals when it is written again.
    seed(
        "legacy",
        JSONObject()
            .put("attempts", 3)
            .put("hits", 2)
            .put("firstTry", 1)
            .put("best", 0.9)
            .put("scores", JSONArray().put(0.9).put(-1.0).put(0.9))
    )
    val legacy = record("legacy")!!
    ck("a legacy -1 is not read back as a score", legacy.scores == listOf(0.9, 0.9), "scores=${legacy.scores}")
    attempt("legacy", 0.9, hit = true)
    val healed = JSONObject(File(SharedStore.windowDir(ctx), "legacy.json").readText())
        .optJSONArray("path")!!.optJSONObject(0)!!.optJSONObject("record")!!.optJSONArray("scores")!!
    val healedValues = (0 until healed.length()).map { healed.optDouble(it) }
    ck("the sentinel is gone from the file after one write", healedValues.none { it < 0.0 }, "scores=$healedValues")

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
