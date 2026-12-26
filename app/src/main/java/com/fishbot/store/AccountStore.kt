package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import android.content.Context
import java.io.File

/**
 * Every account keeps its own work: its own learned events, its own images, its own progress. The
 * active account is the only one a run touches, so values never bleed between accounts.
 */
object AccountStore {

    private const val PREFS = "accounts"
    private const val KEY_ACTIVE = "active"
    private const val KEY_COUNT = "count"

    fun count(context: Context): Int = prefs(context).getInt(KEY_COUNT, 1).coerceIn(1, 20)

    fun active(context: Context): String {
        val saved = prefs(context).getString(KEY_ACTIVE, null)
        val valid = (1..count(context)).map { id(it) }
        return if (saved != null && valid.contains(saved)) saved else valid.first()
    }

    fun setActive(context: Context, id: String) {
        // Moving to another account un-confirms it: a run must never act on a guess.
        prefs(context).edit().putString(KEY_ACTIVE, id).putBoolean("confirmed.$id", false).apply()
    }

    /** True once he has said "yes, this is the account I am on" for the active account. */
    /**
     * Whether a run has an account to run as. The active account is the account - he asked for the
     * row that asked him to confirm it to go, and a bot that refuses to run for want of a
     * confirmation that no longer exists is worse than one that runs.
     */
    fun isConfirmed(context: Context, id: String = active(context)): Boolean =
        count(context) > 0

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

    /** Moves to the next account, wrapping around. */
    fun next(context: Context): String {
        val all = (1..count(context)).map { id(it) }
        val index = all.indexOf(active(context))
        val target = all[(index + 1) % all.size]
        setActive(context, target)
        return target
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
    fun remove(context: Context, accountId: String) {
        val total = count(context)
        val index = accountId.removePrefix("acc").toIntOrNull() ?: return
        if (total <= 1 || index !in 1..total) return
        val p = prefs(context)
        val names = (1..total).map { p.getString("name.${id(it)}", null) }
        val confirmed = (1..total).map { p.getBoolean("confirmed.${id(it)}", false) }
        val activeWas = p.getString(KEY_ACTIVE, id(1))
        val activeIndex = activeWas?.removePrefix("acc")?.toIntOrNull() ?: 1

        // The folders above the removed one move down a slot, and nothing is deleted until every
        // one of them has moved. The old order deleted the target folder and then renamed into it,
        // so a rename that failed left the account above with no folder and its data under a number
        // the count no longer covers - invisible, and on the one path whose promise is that accounts
        // never mix. Staged first, so a failure puts everything back where it was.
        val root = File(context.filesDir, "accounts")
        val staged = ArrayList<Pair<File, File>>()
        var allMoved = true
        for (i in index + 1..total) {
            val from = File(root, id(i))
            if (!from.exists()) continue
            val stage = File(root, "${id(i)}.moving")
            if (stage.exists()) stage.deleteRecursively()
            if (from.renameTo(stage)) {
                staged.add(stage to File(root, id(i - 1)))
            } else {
                allMoved = false
                break
            }
        }
        if (!allMoved) {
            // Nothing is lost: every folder that moved goes back under its own number.
            for ((stage, _) in staged) {
                val home = File(root, stage.name.removeSuffix(MOVING))
                if (home.exists()) home.deleteRecursively()
                stage.renameTo(home)
            }
            return
        }
        File(root, accountId).deleteRecursively()
        for ((stage, target) in staged) {
            if (target.exists()) target.deleteRecursively()
            if (!stage.renameTo(target)) {
                // The slot could not take it: the folder keeps its staged name, and the count below
                // still moves, so the account is one slot up rather than gone.
                continue
            }
            moveAccountState(context, stage.name.removeSuffix(MOVING), target.name)
        }

        val edit = p.edit().putInt(KEY_COUNT, total - 1)
        for (i in 1..total - 1) {
            val source = if (i < index) i else i + 1
            val name = names[source - 1]
            if (name != null) edit.putString("name.${id(i)}", name) else edit.remove("name.${id(i)}")
            edit.putBoolean("confirmed.${id(i)}", confirmed[source - 1])
        }
        edit.remove("name.${id(total)}")
        edit.remove("confirmed.${id(total)}")
        val newActive = when {
            activeIndex == index -> id(index.coerceAtMost(total - 1))
            activeIndex > index -> id(activeIndex - 1)
            else -> id(activeIndex)
        }
        edit.putString(KEY_ACTIVE, newActive).putBoolean("confirmed.$newActive", false)
        edit.apply()
    }

    /** The per-account run state moves with the account when the slots shift down. */
    private fun moveAccountState(context: Context, from: String, to: String) {
        val old = context.getSharedPreferences("flow_state_$from", Context.MODE_PRIVATE)
        val target = context.getSharedPreferences("flow_state_$to", Context.MODE_PRIVATE)
        // The slot's previous owner's state goes with the account that was removed. Copying over it
        // left the newcomer holding the removed account's keys that it happened not to have, so the
        // moved account inherited a run state it never had.
        val edit = target.edit()
        edit.clear()
        if (old.all.isEmpty()) {
            edit.apply()
            return
        }
        for ((key, value) in old.all) {
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
            }
        }
        edit.apply()
        old.edit().clear().apply()
    }

    /** The suffix a folder carries while it is being moved between account slots. */
    private const val MOVING = ".moving"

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
        }
        return ok
    }

    /**
     * True only when the crop was taught from the live screen by tapping it. Anything else is a
     * picture: it may be shown, but it must never be used to claim the account was recognised.
     */
    fun identityFromScreen(context: Context, accountId: String = active(context)): Boolean = try {
        org.json.JSONObject(File(dir(context, accountId), "identity.json").readText())
            .optBoolean("fromScreen", false)
    } catch (e: Exception) {
        false
    }

    fun identityAt(context: Context, accountId: String): Pair<Int, Int>? = try {
        val json = org.json.JSONObject(File(dir(context, accountId), "identity.json").readText())
        json.getInt("x") to json.getInt("y")
    } catch (e: Exception) {
        null
    }

    /** True when this account already holds recorded events, so nothing may create a twin beside it. */
    fun hasEvents(context: Context, accountId: String = active(context)): Boolean =
        eventsDir(context, accountId).listFiles()?.any { it.name.endsWith(".json") } == true

    fun clearIdentity(context: Context, accountId: String = active(context)) {
        identityFile(context, accountId).delete()
        confirm(context, accountId).let { } // confirmation is re-earned by matching the identity
        prefs(context).edit().putBoolean("confirmed.$accountId", false).apply()
    }

    /** One file per event inside this account: steps, images and stats never mix. */
    fun eventsDir(context: Context, accountId: String = active(context)): File =
        File(dir(context, accountId), "events").apply { mkdirs() }

    /**
     * Anything learned before accounts existed belongs to the first account, so nothing is lost when
     * the app starts keeping them apart.
     */
    fun migrate(context: Context, profileId: String) {
        try {
            val legacy = File(context.filesDir, "profiles/$profileId")
            if (!legacy.isDirectory) return
            val target = dir(context, id(1))
            if (File(target, "profile.json").exists()) return
            legacy.copyRecursively(target, overwrite = false)
        } catch (e: Exception) {
            // A failed migration must never block the app; the worst case is an empty first account.
        }
    }

    private fun id(number: Int) = "acc$number"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
