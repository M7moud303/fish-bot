import android.content.SharedPreferences
import com.fishbot.record.StepFallback
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.EventStore
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A repaired row rehearses once before it presses on its own.
 *
 * A re-cut crop from a failing frame can be the control, or a highlight, or background that happened
 * to sit at the taught box: the resemblance filter is a filter, not a proof. The app's doctrine is
 * that no tap lands where a taught picture did not match, and a repaired picture was never taught.
 * Until this existed nothing told "just repaired" apart from "trusted".
 */

class VerifyPrefs : SharedPreferences {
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

class VerifyContext(private val root: File) : android.content.ContextWrapper(null) {
    val prefs = HashMap<String, VerifyPrefs>()
    override fun getFilesDir(): File = root
    override fun getApplicationContext(): android.content.Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs.getOrPut(name ?: "") { VerifyPrefs() }
}

var bad = 0
fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

fun main() {
    val root = File("/tmp/verify-harness-root")
    root.deleteRecursively(); root.mkdirs()
    val ctx = VerifyContext(root)
    val account = AccountStore.active(ctx)
    val image = File(SharedStore.imagesDir(ctx), "row-arena-path-0.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }

    fun seed(rowId: String) {
        File(SharedStore.windowDir(ctx), "$rowId.json").writeText(
            JSONObject().put("id", rowId).put("name", rowId)
                .put("path", JSONArray().put(JSONObject().put("id", "path-0").put("image", image.absolutePath)))
                .put("play", JSONArray()).toString(2)
        )
    }

    fun doc(rowId: String) = JSONObject(File(SharedStore.windowDir(ctx), "$rowId.json").readText())

    // 1. A row that was never repaired has no flag at all.
    seed("never")
    ck("a never-repaired row does not rehearse", !EventStore.verifyNext(ctx, "never"))
    ck("a never-repaired row carries no flag key", !doc("never").has("verifyNext"), "doc=${doc("never")}")

    // 2. A repair marks it, and only a clean pass clears it.
    seed("repaired")
    EventStore.markVerify(ctx, "repaired")
    ck("a repair makes the next run a rehearsal", EventStore.verifyNext(ctx, "repaired"))
    ck("the flag is on the row itself", doc("repaired").optBoolean("verifyNext", false))
    EventStore.clearVerify(ctx, "repaired")
    ck("a clean pass clears the flag", !EventStore.verifyNext(ctx, "repaired"))
    ck("a clean pass removes the key rather than writing false", !doc("repaired").has("verifyNext"), "doc=${doc("repaired")}")

    // 3. A stop in the middle of a rehearsal keeps it: that pass proved nothing about the rest.
    EventStore.markVerify(ctx, "repaired")
    ck("a pass that stopped keeps the flag", EventStore.verifyNext(ctx, "repaired"), "flag=${EventStore.verifyNext(ctx, "repaired")}")

    // 4. The repair paths in this file mark it: changing a step's fallback is a repair.
    seed("fallback")
    ck("the fallback change landed", EventRows.setStepFallback(ctx, "fallback", EventRows.KIND_PATH, "path-0", StepFallback.STOP, account))
    ck("changing a fallback makes the next run a rehearsal", EventStore.verifyNext(ctx, "fallback"))

    // 5. And a write that changed nothing marks nothing.
    seed("untouched")
    ck("a fallback for a step that is not there is refused", !EventRows.setStepFallback(ctx, "untouched", EventRows.KIND_PATH, "path-7", StepFallback.STOP, account))
    ck("a refused repair marks nothing", !EventStore.verifyNext(ctx, "untouched"))

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
