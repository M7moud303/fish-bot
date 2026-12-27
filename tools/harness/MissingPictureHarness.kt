import android.content.SharedPreferences
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A mask that is gone is dropped; a picture that is gone is not.
 *
 * A file can go missing without the row being touched: a migration that copied half a file, a
 * storage cleaner, a repair that failed after the document was written. The two cases read
 * differently on purpose. A missing mask means "ignore nothing", which is honest and still a working
 * match, so it is dropped without a word. A missing picture is a press the flow was built with, and
 * the runner stops the run on it (STEP_IMAGE_GONE) - so the row must keep handing the path on. Read
 * as "no picture" it would become a draft the run steps over, which does not remove one press, it
 * moves every press after it onto a screen it was not taught for.
 */

class MissingPrefs : SharedPreferences {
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

class MissingContext(private val root: File) : android.content.ContextWrapper(null) {
    val prefs = HashMap<String, MissingPrefs>()
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs.getOrPut(name ?: "") { MissingPrefs() }
}

var bad = 0
fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

fun main() {
    val root = File("/tmp/missing-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = MissingContext(root)
    val images = SharedStore.imagesDir(ctx)
    val here = File(images, "row-arena-path-0.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    val gone = File(images, "row-arena-path-1.png")
    val maskHere = File(images, "row-arena-path-0.mask.png").apply { writeBytes(byteArrayOf(4, 5)) }
    val maskGone = File(images, "row-arena-path-1.mask.png")

    val row = JSONObject()
        .put("id", "arena")
        .put("name", "الحلبة")
        .put(
            "path",
            JSONArray()
                .put(JSONObject().put("id", "path-0").put("image", here.absolutePath).put("mask", maskHere.absolutePath))
                .put(JSONObject().put("id", "path-1").put("image", gone.absolutePath).put("mask", maskGone.absolutePath))
                .put(JSONObject().put("id", "path-2").put("image", "").put("draft", true))
        )
        .put("play", JSONArray())
    val file = File(SharedStore.windowDir(ctx), "arena.json")
    file.writeText(row.toString(2))
    val before = file.readText()

    val read = EventRows.get(ctx, "arena", AccountStore.active(ctx))
    ck("the row still reads", read != null)
    val path = read!!.path
    ck("the row keeps all three steps", path.size == 3, "size=${path.size}")
    ck("a step whose picture is there keeps it", path[0].image == here.absolutePath, "image=${path[0].image}")
    ck("its mask is kept too", path[0].mask == maskHere.absolutePath, "mask=${path[0].mask}")
    ck(
        "a step whose picture is gone still hands its path on, so the runner stops on it",
        path[1].image == gone.absolutePath,
        "image=${path[1].image}"
    )
    ck("a mask that is gone is not handed to the matcher", path[1].mask == null, "mask=${path[1].mask}")
    ck("a step that never had a picture is still a draft", path[2].image == null, "image=${path[2].image}")
    ck("reading a row does not rewrite it", file.readText() == before)

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
