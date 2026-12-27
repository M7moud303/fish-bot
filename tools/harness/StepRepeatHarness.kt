import android.content.SharedPreferences
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * One step's repeat is his decision, and the switch is never dead.
 *
 * A taught step is unconfirmed until he touches the switch, so the runner repeats only when the step
 * repeats AND he chose it. A step the recorder saw pressed once carries repeat=false, so a setter
 * that wrote only the choice would show ON and do nothing - the worst shape a control can have.
 * Turning it on makes the step repeat; turning it off leaves what was taught alone.
 */

class RepeatStepPrefs : SharedPreferences {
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

class RepeatStepContext(private val root: File) : android.content.ContextWrapper(null) {
    val prefs = HashMap<String, RepeatStepPrefs>()
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs.getOrPut(name ?: "") { RepeatStepPrefs() }
}

var bad = 0
fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

fun main() {
    val root = File("/tmp/step-repeat-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = RepeatStepContext(root)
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
                    JSONObject().put("id", "path-0").put("image", image.absolutePath).put("fallback", "stop")
                )
            )
            .put("play", JSONArray())
            .toString(2)
    )

    fun stepJson(): JSONObject = JSONObject(file.readText()).optJSONArray("path")!!.optJSONObject(0)!!

    ck("the switch starts unchosen", !stepJson().optBoolean("repeatChosen", false), "json=${stepJson()}")

    ck("the choice was written", EventRows.setStepRepeat(ctx, "arena", EventRows.KIND_PATH, "path-0", true, account))
    ck("the decision is stored", stepJson().optBoolean("repeatChosen", false), "json=${stepJson()}")
    ck("the step now actually repeats", stepJson().optBoolean("repeat", false), "json=${stepJson()}")
    val read = EventRows.get(ctx, "arena", account)!!.path[0]
    ck("the loader reads the choice back", read.repeatChosen, "repeatChosen=${read.repeatChosen}")
    ck("the loader reads the behaviour back", read.repeat, "repeat=${read.repeat}")
    ck("the fallback was not disturbed", read.fallback.name.lowercase() == "stop", "fallback=${read.fallback}")
    ck("the picture was not disturbed", read.image == image.absolutePath, "image=${read.image}")

    ck("turning it off was written", EventRows.setStepRepeat(ctx, "arena", EventRows.KIND_PATH, "path-0", false, account))
    ck("turning it off clears the choice", !stepJson().optBoolean("repeatChosen", true), "json=${stepJson()}")
    ck("turning it off leaves what was taught alone", stepJson().optBoolean("repeat", false), "json=${stepJson()}")

    val before = file.readText()
    ck(
        "a step that is not in the row is refused",
        !EventRows.setStepRepeat(ctx, "arena", EventRows.KIND_PATH, "path-7", true, account)
    )
    ck("a refused choice changes nothing", file.readText() == before)

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
