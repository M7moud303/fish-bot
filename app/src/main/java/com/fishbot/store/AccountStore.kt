package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Every account keeps its own work: its own learned events, its own images, its own progress. The
 * active account is the only one a run touches, so values never bleed between accounts.
 */
object AccountStore {

    private const val PREFS = "accounts"
    private const val KEY_ACTIVE = "active"
    private const val KEY_COUNT = "count"

    fun count(context: Context): Int {
        // A removal that was interrupted is finished before any number is read: every read of the
        // accounts goes through here, so the half-done state can never be acted on.
        finishPendingRemoval(context)
        return prefs(context).getInt(KEY_COUNT, 1).coerceIn(1, 20)
    }

    /**
     * Whether this account still exists on the phone.
     *
     * The ids are the ones [count] answers for, so a removal is finished before the question is answered
     * - the same guard every other read goes through. A draft written on an account that has since been
     * removed has nowhere to land, and asking here is what keeps it from landing on whichever account is
     * active now instead.
     */
    fun exists(context: Context, id: String): Boolean =
        id.isNotBlank() && (1..count(context)).any { this.id(it) == id }

    fun active(context: Context): String {
        val saved = prefs(context).getString(KEY_ACTIVE, null)
        val valid = (1..count(context)).map { id(it) }
        if (saved != null && valid.contains(saved)) return saved
        // A substitution is a switch he did not make, so it is un-confirmed exactly as a switch he did
        // make is: setActive clears the flag for the account it moves to, and this path used to move
        // him to account 1 and leave that account's flag standing. identityKnown then answered true
        // for an account whose identity was never read off the screen, which is the one thing
        // «مفيش دوس من غير ما يكون الحساب متأكد» forbids. Reachable when the prefs are inconsistent -
        // a restore, a partial write, a kill in the middle of a removal.
        val substitute = valid.first()
        prefs(context).edit().putBoolean("confirmed.$substitute", false).apply()
        return substitute
    }

    fun setActive(context: Context, id: String) {
        // Moving to another account un-confirms it: a run must never act on a guess.
        prefs(context).edit().putString(KEY_ACTIVE, id).putBoolean("confirmed.$id", false).apply()
    }

    /**
     * Whether this account's identity has actually been read off the screen. That is a different
     * question and it keeps its own record: the resolver will not move to another account it has
     * never identified, and the flag is written only by AccountIdentity.resolve.
     */
    fun identityKnown(context: Context, id: String = active(context)): Boolean =
        prefs(context).getBoolean("confirmed.$id", false)

    fun confirm(context: Context, id: String = active(context)) {
        prefs(context).edit().putBoolean("confirmed.$id", true).apply()
    }

    /** Adds one more account and makes it active. Names are automatic: حساب 1, حساب 2 … */
    fun add(context: Context): String {
        val next = (count(context) + 1).coerceAtMost(20)
        prefs(context).edit().putInt(KEY_COUNT, next).putString(KEY_ACTIVE, id(next)).apply()
        return id(next)
    }

    fun label(context: Context, id: String): String {
        val custom = prefs(context).getString("name.$id", null)
        if (!custom.isNullOrBlank()) return custom
        val number = id.removePrefix("acc").toIntOrNull() ?: 1
        return "حساب $number"
    }

    /** The screen key bound to an account (its name or id as read from the game), or null. */
    fun key(context: Context, accountId: String = active(context)): String? =
        prefs(context).getString("key.$accountId", null)?.takeIf { it.isNotBlank() }

    /** A display name read from the screen, kept beside the id so a name can find its account. */
    fun alias(context: Context, accountId: String = active(context)): String? =
        prefs(context).getString("alias.$accountId", null)?.takeIf { it.isNotBlank() }

    fun bindAlias(context: Context, accountId: String, alias: String) {
        prefs(context).edit().putString("alias.$accountId", alias).apply()
    }

    /** The account whose screen id or display name is this one, or null. */
    fun byKey(context: Context, key: String): String? {
        for (n in 1..count(context)) {
            val id = id(n)
            if (key(context, id) == key || alias(context, id) == key) return id
        }
        return null
    }

    fun bindKey(context: Context, accountId: String, key: String) {
        prefs(context).edit().putString("key.$accountId", key).apply()
    }

    /**
     * Adds an account that already has a name from the screen, instead of a number. It starts
     * unconfirmed, exactly like a numbered one, so a run can never act on it unattended.
     */
    fun addNamed(context: Context, name: String): String {
        val id = add(context)
        setLabel(context, id, name)
        return id
    }

    /** His own name for this account. Empty puts the automatic name back. */
    fun setLabel(context: Context, id: String, name: String) {
        val edit = prefs(context).edit()
        if (name.isBlank()) edit.remove("name.$id") else edit.putString("name.$id", name.trim())
        edit.apply()
    }

    /**
     * Removes one account and everything it owns, then closes the gap so the accounts stay a
     * numbered run (acc1..accN). Every account above the removed one moves down a slot, and its
     * own state moves with it: nothing is left behind under an old number and nothing is merged
     * into another account.
     */
    /**
     * Removes one account and everything it owns, then closes the gap so the accounts stay a
     * numbered run (acc1..accN).
     *
     * The work is written down before any of it happens, in [PENDING], and finished by
     * [finishPendingRemoval]. The order used to be: move the folders, then write the numbers, with
     * apply() at the end. A process killed between the two - the ordinary way a phone takes an app
     * away - left the folders shifted and the numbers not, so the name, the confirmation and the
     * screen key of the removed account were read as belonging to the account that had just moved
     * into its slot. The resolver uses exactly those to decide which account the screen is showing,
     * so the bot could act on one account's state while the screen was another's.
     *
     * Now every step is one that can be run twice with the same result, and the numbers come from
     * the journal as absolute values rather than as a shift of whatever is there. A kill at any
     * point leaves a journal that the next start finishes.
     */
    fun remove(context: Context, accountId: String) {
        val total = count(context)
        val index = accountId.removePrefix("acc").toIntOrNull() ?: return
        if (total <= 1 || index !in 1..total) return
        if (!planRemoval(context, index, total)) return
        finishPendingRemoval(context)
    }

    /** The journal of a removal that has been decided but not finished. */
    private fun pendingFile(context: Context): File = File(context.filesDir, PENDING)

    /**
     * Writes down what the numbering becomes, before anything is moved.
     *
     * The values are absolute - the name, the confirmation, the key and the alias for each slot
     * after the removal - so writing them twice is writing them once, which is what lets a killed
     * removal be finished rather than guessed at.
     */
    internal fun planRemoval(context: Context, index: Int, total: Int): Boolean {
        if (index !in 1..total || total <= 1) return false
        val p = prefs(context)
        val finalCount = total - 1
        val names = JSONArray()
        val confirmed = JSONArray()
        val keys = JSONArray()
        val aliases = JSONArray()
        for (slot in 1..finalCount) {
            val source = if (slot < index) slot else slot + 1
            names.put(p.getString("name.${id(source)}", null) ?: JSONObject.NULL)
            confirmed.put(p.getBoolean("confirmed.${id(source)}", false))
            keys.put(p.getString("key.${id(source)}", null) ?: JSONObject.NULL)
            aliases.put(p.getString("alias.${id(source)}", null) ?: JSONObject.NULL)
        }
        val activeWas = p.getString(KEY_ACTIVE, id(1))
        val activeIndex = activeWas?.removePrefix("acc")?.toIntOrNull() ?: 1
        val newActive = when {
            activeIndex == index -> id(index.coerceAtMost(finalCount))
            activeIndex > index -> id(activeIndex - 1)
            else -> id(activeIndex.coerceIn(1, finalCount))
        }
        val journal = JSONObject()
            .put("index", index)
            .put("total", total)
            .put("count", finalCount)
            .put("active", newActive)
            .put("names", names)
            .put("confirmed", confirmed)
            .put("keys", keys)
            .put("aliases", aliases)
            // The played-time keys move with the numbering, and a move is not an absolute value: written here as
            // data, so a removal killed after the journal's delete can still finish it on the next start.
            .put("renumber", PlayBudget.plan(context, index, total))
        return try {
            pendingFile(context).writeJsonAtomic(journal.toString(2))
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Finishes a removal that was interrupted, and does nothing when there is none.
     *
     * Every step is safe to repeat: the journal records that the removed account's folder is gone
     * before it is deleted, so a second run never deletes the account that has moved into the slot;
     * each folder above is staged under its own name before any slot is touched; a stage that is
     * already in its slot is simply not there any more; and the numbers are written from the
     * journal as absolute values. A rename that fails leaves the journal in place, so the next
     * start tries again rather than leaving the two halves disagreeing for good.
     */
    fun finishPendingRemoval(context: Context) {
        val file = pendingFile(context)
        if (!file.isFile) return
        synchronized(removalLock) {
            if (!file.isFile) return
            val journal = try {
                JSONObject(file.readText())
            } catch (e: Exception) {
                // A journal that cannot be read is not a plan: the accounts are left exactly as
                // they are, and the file is left for someone to look at.
                return
            }
            val index = journal.optInt("index", 0)
            val total = journal.optInt("total", 0)
            // Removing the last account is a real removal (total == index): the guard is for a
            // journal that makes no sense at all, not for that one.
            if (index <= 0 || total < index || total <= 1) {
                file.delete()
                return
            }
            val root = File(context.filesDir, "accounts")
            // 1. Before anything moves, the removed account's own folder goes - and the journal
            //    says so on the disk first. That flag is what makes this step safe to skip for
            //    ever after: once a folder above has taken the slot, "accN" is no longer the
            //    account being removed, and deleting it would delete the account that moved down.
            if (!journal.optBoolean("staged", false)) {
                journal.put("staged", true)
                if (!writeJournal(file, journal)) return
                runCatching { File(root, id(index)).takeIf { it.exists() }?.deleteRecursively() }
            }
            // 2. every folder above it is staged under its own name, which loses nothing.
            for (i in index + 1..total) {
                val from = File(root, id(i))
                if (!from.exists()) continue
                val stage = File(root, "${id(i)}$MOVING")
                if (stage.exists()) stage.deleteRecursively()
                if (!from.renameTo(stage)) return
            }
            // 3. and each one takes the slot below, with its own run state. The state moves first:
            //    a kill between the two leaves a stage that is still there, so the next run moves
            //    the state again - and moving an empty source does nothing - while a folder rename
            //    that lands before its state would leave the account's run state under the number
            //    it no longer has, which is the mix this whole change is about.
            for (i in index + 1..total) {
                val stage = File(root, "${id(i)}$MOVING")
                if (!stage.exists()) {
                    // The stage is gone, so this folder was renamed by a run that died before its own
                    // paths were rebased - the rename lands first and the walk over the documents is the
                    // slowest step in this move. The next pass looks for the stage, does not find it, and
                    // skips the folder for ever: every picture and mask inside still names the number it
                    // no longer has, so that account's modes come back with nothing to look for. The
                    // rebase leaves a document without the old prefix alone, so asking again costs one
                    // walk and changes nothing when the first run finished.
                    File(root, id(i - 1)).takeIf { it.isDirectory }?.let { moved ->
                        rebasePaths(moved, id(i), id(i - 1))
                    }
                    continue
                }
                moveAccountState(context, id(i), id(i - 1))
                val target = File(root, id(i - 1))
                if (target.exists()) target.deleteRecursively()
                if (!stage.renameTo(target)) return
                // The documents inside the folder name their pictures and masks by absolute path, and
                // the folder has just changed slot: without this every image and mask still says
                // accounts/<old number> and the folder is gone, so every mode's steps come back with no
                // picture - the mode will not play - and recorder-taught events lose theirs too. The
                // prefix is rewritten across the folder's own .json files, and a file that does not
                // contain it is left alone, so a second pass changes nothing.
                rebasePaths(target, id(i), id(i - 1))
            }
            // 4. the numbers, as the journal wrote them down.
            applyJournal(context, journal)
            // The played-time keys carry the slot number too, and nothing renumbered them: the survivor's minutes
            // stayed under a key nothing reads while it read the removed account's numbers. Applied from the
            // journal, before the file goes, so a kill at any point leaves the journal to finish it - and a second
            // pass finds each from-key gone and writes nothing.
            PlayBudget.applyRenumber(context, journal.optJSONObject("renumber"))
            file.delete()
            // Every folder above the removed one changed number, so every identity file is now a
            // different account's: nothing read before this may be served after it.
            forgetIdentities()
        }
    }

    /**
     * Rewrites the account prefix inside every document under a folder that just changed slot.
     *
     * Account ids are positional, so deleting one shifts every folder above it down a number - and the
     * documents inside name their pictures by absolute path. Nothing rebases a stored path on load, so
     * this is the only place that can put them right.
     */
    private fun rebasePaths(folder: File, from: String, to: String) {
        val oldPrefix = "accounts/$from/"
        val newPrefix = "accounts/$to/"
        folder.walkTopDown().filter { it.isFile && it.name.endsWith(".json") }.forEach { doc ->
            val text = runCatching { doc.readText() }.getOrNull() ?: return@forEach
            if (!text.contains(oldPrefix)) return@forEach
            runCatching { doc.writeJsonAtomic(text.replace(oldPrefix, newPrefix)) }
        }
    }

    /** Writes the journal back, so a step already taken is never taken twice. */
    private fun writeJournal(file: File, journal: JSONObject): Boolean = try {
        file.writeJsonAtomic(journal.toString(2))
        true
    } catch (e: Exception) {
        false
    }

    /** The numbering from a journal: absolute values, so running it twice changes nothing. */
    private fun applyJournal(context: Context, journal: JSONObject) {
        val finalCount = journal.optInt("count", 1).coerceIn(1, 20)
        val names = journal.optJSONArray("names")
        val confirmed = journal.optJSONArray("confirmed")
        val keys = journal.optJSONArray("keys")
        val aliases = journal.optJSONArray("aliases")
        val edit = prefs(context).edit().putInt(KEY_COUNT, finalCount)
        for (slot in 1..finalCount) {
            put(edit, "name.${id(slot)}", names, slot - 1)
            put(edit, "key.${id(slot)}", keys, slot - 1)
            put(edit, "alias.${id(slot)}", aliases, slot - 1)
            edit.putBoolean("confirmed.${id(slot)}", confirmed?.optBoolean(slot - 1, false) ?: false)
        }
        // Every slot above the new count goes, so nothing of the removed account is left behind.
        for (slot in finalCount + 1..20) {
            edit.remove("name.${id(slot)}")
            edit.remove("key.${id(slot)}")
            edit.remove("alias.${id(slot)}")
            edit.remove("confirmed.${id(slot)}")
        }
        val active = journal.optString("active", id(1))
        edit.putString(KEY_ACTIVE, active).putBoolean("confirmed.$active", false)
        edit.commit()
    }

    private fun put(edit: android.content.SharedPreferences.Editor, key: String, array: JSONArray?, at: Int) {
        val value = array?.optString(at)?.takeIf { it.isNotEmpty() && !array.isNull(at) }
        if (value != null) edit.putString(key, value) else edit.remove(key)
    }

    /** The per-account run state moves with the account when the slots shift down. */
    private fun moveAccountState(context: Context, from: String, to: String) {
        val old = context.getSharedPreferences("flow_state_$from", Context.MODE_PRIVATE)
        val target = context.getSharedPreferences("flow_state_$to", Context.MODE_PRIVATE)
        // Nothing to move is not the same as moving nothing: the source is empty on a second run
        // of the same removal, and clearing the slot for it would wipe the state that the first
        // run had already put there.
        if (old.all.isEmpty()) return
        // The slot's previous owner's state goes with the account that was removed. Copying over it
        // left the newcomer holding the removed account's keys that it happened not to have, so the
        // moved account inherited a run state it never had.
        val edit = target.edit()
        edit.clear()
        for ((key, value) in old.all) {
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
            }
        }
        edit.commit()
        old.edit().clear().commit()
    }

    /** The suffix a folder carries while it is being moved between account slots. */
    private const val MOVING = ".moving"

    /** The journal of a removal that has been decided and not yet finished. */
    private const val PENDING = "accounts.removing.json"

    /** One removal at a time: the journal is a file, and two finishers would move the same folder. */
    private val removalLock = Any()

    fun activeLabel(context: Context): String = label(context, active(context))

    /** Where this account's learned events and images live. */
    fun dir(context: Context, accountId: String = active(context)): File =
        File(context.filesDir, "accounts/$accountId").apply { mkdirs() }

    fun profileFile(context: Context, accountId: String = active(context)): File =
        File(dir(context, accountId), "profile.json")

    fun imagesDir(context: Context, accountId: String = active(context)): File =
        File(dir(context, accountId), "images").apply { mkdirs() }

    /** The crop that identifies this account on screen (its name or id), if he has taught it. */
    fun identityFile(context: Context, accountId: String = active(context)): File =
        File(dir(context, accountId), "identity.png")

    fun hasIdentity(context: Context, accountId: String = active(context)): Boolean =
        identityFile(context, accountId).let { it.isFile && it.length() > 0 }

    /**
     * A picture for the account, not a way to recognise it. A photo from the gallery is the whole
     * screen cut down to a square, which cannot match a live frame, so it is kept for display only
     * and marked as such: the account is not "taught" by it.
     */
    fun saveIdentity(context: Context, accountId: String, bytes: java.io.ByteArrayOutputStream): Boolean = try {
        identityFile(context, accountId).writeBytesAtomic(bytes.toByteArray())
        try {
            File(dir(context, accountId), "identity.json")
                .writeJsonAtomic(org.json.JSONObject().put("fromScreen", false).toString())
        } catch (e: Exception) {
            // Without the marker the picture is treated as a picture, which is the safe reading.
        }
        forgetIdentities()
        true
    } catch (e: Exception) {
        false
    }

    /** Where on screen the identity was taught, so a later match only searches that area. */
    fun saveIdentityAt(context: Context, accountId: String, bytes: java.io.ByteArrayOutputStream, x: Int, y: Int): Boolean {
        val ok = saveIdentity(context, accountId, bytes)
        if (ok) {
            try {
                File(dir(context, accountId), "identity.json")
                    .writeJsonAtomic(
                        org.json.JSONObject().put("x", x).put("y", y).put("fromScreen", true).toString()
                    )
            } catch (e: Exception) {
                // Without the position the matcher falls back to a wider search.
            }
            forgetIdentities()
        }
        return ok
    }

    /**
     * What one account's identity file said, read once and then kept.
     *
     * Both answers in it - was this crop taught from the screen, and where on the screen was it - are
     * asked on every account read, and the accessibility service makes that read every 400ms for the
     * whole of every run and every teach. Each ask was a file open plus a JSON parse, and for an account
     * with no identity file at all it was a FileNotFoundException built and caught: with five accounts
     * that is twelve failed opens a second on the thread the accessibility events arrive on, to answer a
     * question whose answer only moves when he teaches or clears an identity - which is exactly when
     * [forgetIdentities] is called.
     */
    private class Identity(val fromScreen: Boolean, val at: Pair<Int, Int>?)

    private val identities = java.util.concurrent.ConcurrentHashMap<String, Identity>()

    /**
     * Drops every cached identity file.
     *
     * Called wherever one is written, cleared or moved - [saveIdentity], [saveIdentityAt],
     * [clearIdentity], [finishPendingRemoval] - and by a backup restore, which writes the accounts
     * folder back from a zip without going through any of them. Without that last one a restore brought
     * a taught identity back to a running app whose cache already said there was none, and the account
     * read is skipped entirely when no identity is taught: the run would stop with «الحساب مش معروف»
     * over an identity that was sitting on disk, until he restarted the app.
     */
    internal fun forgetIdentities() {
        identities.clear()
    }

    private fun identityOf(context: Context, accountId: String): Identity {
        identities[accountId]?.let { return it }
        val json = try {
            org.json.JSONObject(File(dir(context, accountId), "identity.json").readText())
        } catch (e: Exception) {
            null
        }
        val value = Identity(
            json?.optBoolean("fromScreen", false) ?: false,
            // The old read used getInt, so a file with only one of the two threw and was read as no
            // position at all. Asking for both keeps that answer.
            if (json != null && json.has("x") && json.has("y")) json.optInt("x") to json.optInt("y") else null
        )
        identities[accountId] = value
        return value
    }

    /**
     * True only when the crop was taught from the live screen by tapping it. Anything else is a
     * picture: it may be shown, but it must never be used to claim the account was recognised.
     */
    fun identityFromScreen(context: Context, accountId: String = active(context)): Boolean =
        identityOf(context, accountId).fromScreen

    fun identityAt(context: Context, accountId: String): Pair<Int, Int>? =
        identityOf(context, accountId).at

    /** True when this account already holds recorded events, so nothing may create a twin beside it. */
    fun hasEvents(context: Context, accountId: String = active(context)): Boolean =
        eventsDir(context, accountId).listFiles()?.any { it.name.endsWith(".json") } == true

    /** One file per event inside this account: steps, images and stats never mix. */
    fun eventsDir(context: Context, accountId: String = active(context)): File =
        File(dir(context, accountId), "events").apply { mkdirs() }

    private fun id(number: Int) = "acc$number"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
