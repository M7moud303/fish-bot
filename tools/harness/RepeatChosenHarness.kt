import android.content.SharedPreferences
import com.fishbot.store.AccountStore
import com.fishbot.store.StepLibrary
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A shared step keeps who decided to repeat it.
 *
 * `repeat` is what the step does; `repeatChosen` is who decided. The runner repeats only when both
 * are true, so a library entry that kept the behaviour and dropped the choice would give every row
 * that borrows the step a repeat he never asked for - or lose the one he did.
 */

class RepeatPrefs : SharedPreferences {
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

class RepeatContext(private val root: File) : android.content.ContextWrapper(null) {
    val prefs = HashMap<String, RepeatPrefs>()
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs.getOrPut(name ?: "") { RepeatPrefs() }
}

var bad = 0
fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

fun main() {
    val root = File("/tmp/repeat-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = RepeatContext(root)
    StepLibrary.file(ctx).writeText(
        JSONObject()
            .put("version", 1)
            .put(
                "steps",
                JSONArray()
                    .put(
                        JSONObject().put("id", "lib-aaa").put("image", "/pictures/lib-aaa.png")
                            .put("repeat", true).put("repeatChosen", true)
                    )
                    .put(
                        JSONObject().put("id", "lib-bbb").put("image", "/pictures/lib-bbb.png")
                            .put("repeat", true)
                    )
                    .put(
                        JSONObject().put("id", "lib-ccc").put("image", "/pictures/lib-ccc.png")
                            .put("repeat", false).put("repeatChosen", true)
                    )
            )
            .toString(2)
    )
    StepLibrary.invalidate(ctx)

    val all = StepLibrary.all(ctx)
    ck("the library reads three entries", all.size == 3, "size=${all.size}")

    val chosen = all.first { it.id == "lib-aaa" }
    ck("the entry that carries the choice keeps it", chosen.repeatChosen, "repeatChosen=${chosen.repeatChosen}")
    ck("the behaviour is kept beside it", chosen.repeat, "repeat=${chosen.repeat}")
    ck("the choice survives into the step the runner plays", chosen.toFlowStep().repeatChosen, "flow=${chosen.toFlowStep().repeatChosen}")
    ck("the behaviour survives too", chosen.toFlowStep().repeat, "flow=${chosen.toFlowStep().repeat}")

    val bare = all.first { it.id == "lib-bbb" }
    ck("an entry written before the choice existed reads as not chosen", !bare.repeatChosen, "repeatChosen=${bare.repeatChosen}")

    val onlyChoice = all.first { it.id == "lib-ccc" }
    ck("a choice with no behaviour still reads as a choice", onlyChoice.repeatChosen && !onlyChoice.repeat, "repeat=${onlyChoice.repeat} repeatChosen=${onlyChoice.repeatChosen}")

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
