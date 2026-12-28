import android.content.SharedPreferences
import com.fishbot.store.Knowledge
import java.io.File

/**
 * A store that will not parse is kept, not written over.
 *
 * Knowledge kept one answer for two facts: no file, and a file that would not parse. Both came back
 * as an empty map, and upsert then saved that empty map back - so one corrupt write replaced every
 * item he had collected with the single item the next run happened to learn. The ticket guard had
 * the same defect and got the same split.
 *
 * The rule here: a file that exists and will not parse is moved aside under a name that says so, and
 * if it cannot be moved nothing is written at all.
 */

class FakeContext(private val root: File) : android.content.ContextWrapper(null) {
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = Prefs
}

object Prefs : SharedPreferences {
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
    val root = File("/tmp/knowledge-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = FakeContext(root)
    val dir = File(root, "knowledge")
    val store = File(dir, "items.json")

    // 1. No file: nothing to protect, and a first item is recorded.
    val first = Knowledge.upsert(ctx, "سنارة", 3, seenAt = 1_000L, source = "collection")
    ck("a first item is recorded", first?.stars == 3, "entry=$first")
    ck("and the file exists", store.isFile)

    // 2. A second item, then the file is corrupted under it - the case that used to lose everything.
    Knowledge.upsert(ctx, "شبكة", 2, seenAt = 2_000L, source = "shop")
    ck("two items are in the file", Knowledge.all(ctx).size == 2, "all=${Knowledge.all(ctx)}")
    store.writeText("{ this is not json")

    val kept = Knowledge.upsert(ctx, "طُعم", 1, seenAt = 3_000L, source = "field")
    ck("the run still records what it learned", kept?.stars == 1, "entry=$kept")
    val quarantined = dir.listFiles().orEmpty().filter { it.name.startsWith("items.json.corrupt-") }
    ck("the file that would not parse is kept", quarantined.size == 1, "files=${dir.listFiles()?.map { it.name }}")
    ck(
        "and it is kept whole, not emptied",
        quarantined.firstOrNull()?.readText() == "{ this is not json",
        "content=${quarantined.firstOrNull()?.readText()}"
    )
    ck("the new file holds the item just learned", Knowledge.all(ctx).size == 1, "all=${Knowledge.all(ctx)}")
    ck("and it is the new one", Knowledge.get(ctx, "طُعم")?.stars == 1, "entry=${Knowledge.get(ctx, "طُعم")}")

    // 3. A readable file is never quarantined: the path above must not fire on an ordinary write.
    val before = dir.listFiles().orEmpty().count { it.name.startsWith("items.json.corrupt-") }
    Knowledge.upsert(ctx, "سنارة", 4, seenAt = 4_000L, source = "collection")
    val after = dir.listFiles().orEmpty().count { it.name.startsWith("items.json.corrupt-") }
    ck("an ordinary write quarantines nothing", before == after, "before=$before after=$after")
    ck("and it updates the item it saw again", Knowledge.get(ctx, "سنارة")?.stars == 4, "entry=${Knowledge.get(ctx, "سنارة")}")

    // 4. A value it cannot read is still not lost by a screen that does not show one.
    Knowledge.upsert(ctx, "سنارة", null, seenAt = 5_000L, source = "collection")
    ck(
        "a known value survives a screen that does not show it",
        Knowledge.get(ctx, "سنارة")?.stars == 4,
        "entry=${Knowledge.get(ctx, "سنارة")}"
    )
    ck("and it is not reported as unknown", Knowledge.unknownNames(ctx).isEmpty(), "unknown=${Knowledge.unknownNames(ctx)}")

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
