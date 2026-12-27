import android.content.SharedPreferences
import com.fishbot.record.StepFallback
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * One step's timeout can be set, and setting it touches nothing else.
 *
 * A step's timeout was fixed at teach time and never written again, so the one number that decides
 * whether a step waits long enough could only be changed by re-teaching the event and hesitating
 * deliberately at that step. A number outside the bounds a teach would write is refused, not clamped.
 */

class TimeoutPrefs : SharedPreferences {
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

class TimeoutContext(private val root: File) : android.content.ContextWrapper(null) {
    val prefs = HashMap<String, TimeoutPrefs>()
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs.getOrPut(name ?: "") { TimeoutPrefs() }
}

var bad = 0
fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

fun main() {
    val root = File("/tmp/timeout-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = TimeoutContext(root)
    val account = AccountStore.active(ctx)
    val image = File(SharedStore.imagesDir(ctx), "row-arena-path-0.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    val file = File(SharedStore.windowDir(ctx), "arena.json")
    file.writeText(
        JSONObject()
            .put("id", "arena")
            .put("name", "الحلبة")
            .put(
                "path",
                JSONArray().put(
                    JSONObject()
                        .put("id", "path-0")
                        .put("image", image.absolutePath)
                        .put("timeoutMs", 15000)
                        .put("fallback", "stop")
                )
            )
            .put("play", JSONArray())
            .toString(2)
    )

    val set = EventRows.setStepTimeout(ctx, "arena", EventRows.KIND_PATH, "path-0", 25_000, account)
    ck("the timeout was written", set)
    val step = EventRows.get(ctx, "arena", account)!!.path[0]
    ck("the loader reads the new timeout back", step.timeoutMs == 25_000L, "timeoutMs=${step.timeoutMs}")
    ck("the fallback survived the write", step.fallback == StepFallback.STOP, "fallback=${step.fallback}")
    ck("the picture survived the write", step.image == image.absolutePath, "image=${step.image}")

    val before = file.readText()
    ck("a timeout under the floor is refused", !EventRows.setStepTimeout(ctx, "arena", EventRows.KIND_PATH, "path-0", 1_000, account))
    ck("a timeout over the ceiling is refused", !EventRows.setStepTimeout(ctx, "arena", EventRows.KIND_PATH, "path-0", 600_000, account))
    ck("a refused timeout changes nothing", file.readText() == before)
    ck(
        "a step that is not in the row is refused",
        !EventRows.setStepTimeout(ctx, "arena", EventRows.KIND_PATH, "path-7", 20_000, account)
    )
    ck("the bounds are the ones a teach uses", EventRows.MIN_TIMEOUT_MS == 8_000L && EventRows.MAX_TIMEOUT_MS == 60_000L)

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
