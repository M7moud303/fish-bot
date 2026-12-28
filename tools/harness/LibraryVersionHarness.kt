import android.content.SharedPreferences
import com.fishbot.store.StepLibrary
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A step library written by a newer build is left alone, not half-read.
 *
 * Every write here rebuilds steps.json from what it parsed. So a file carrying fields this build has
 * no field for would lose them on the next save - and "the next save" is any run that scores a shared
 * step. The version in the file was written since the library landed and read by nobody, so a
 * downgrade could silently eat what a newer build taught.
 *
 * The rule: version above this build's is refused, the file is left byte for byte, and a line says
 * why. Version equal or absent is the ordinary case and behaves exactly as before.
 */

class LibContext(private val root: File) : android.content.ContextWrapper(null) {
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = LibPrefs
}

object LibPrefs : SharedPreferences {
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
    val root = File("/tmp/libversion-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = LibContext(root)

    /** The library file the store keeps: StepLibrary.file is the one answer to where that is. */
    fun libFile(): File = StepLibrary.file(ctx)

    fun seed(version: Int?, extra: String = "") {
        val step = JSONObject()
            .put("id", "lib-1")
            .put("name", "السنارة")
            .put("image", "/tmp/lib-1.png")
            .put("action", "tap")
            .put("threshold", 0.8)
            .put("stable", 0.9)
            .put("seen", 0.91)
        val root = JSONObject().put("steps", JSONArray().put(step))
        if (version != null) root.put("version", version)
        libFile().writeText(root.toString(2) + extra)
        // The store keeps the library in memory between reads; a harness that seeds a file has to
        // say so, or it is testing the previous file.
        StepLibrary.invalidate(ctx)
    }

    // 1. The ordinary case: this build's own version is read.
    seed(1)
    ck("a version 1 library is read", StepLibrary.get(ctx, "lib-1") != null, "all=${StepLibrary.all(ctx).map { it.id }}")

    // 2. No version at all - a library written before the key existed - is the same ordinary case.
    seed(null)
    ck("a library with no version is read", StepLibrary.get(ctx, "lib-1") != null)

    // 3. A newer file is refused, and refusing is not the same as emptying it.
    seed(2, extra = "\n")
    val before = libFile().readText()
    ck("a newer library is not read", StepLibrary.all(ctx).isEmpty(), "all=${StepLibrary.all(ctx).map { it.id }}")
    ck("and nothing is offered by id either", StepLibrary.get(ctx, "lib-1") == null)

    // 4. And a write that would have rebuilt it leaves it byte for byte.
    StepLibrary.noteScore(ctx, "lib-1", 0.40)
    ck("a scoring pass does not rewrite a newer library", libFile().readText() == before, "file changed")
    ck("and the file is still parseable as what it was", libFile().readText().contains("\"version\": 2"))

    // 5. This build's own writes still carry the version, so the next build can tell.
    seed(1)
    StepLibrary.noteScore(ctx, "lib-1", 0.40)
    ck(
        "a write from this build stamps the version it writes",
        libFile().readText().contains("\"version\": 1"),
        "file=${libFile().readText().take(60)}"
    )

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
