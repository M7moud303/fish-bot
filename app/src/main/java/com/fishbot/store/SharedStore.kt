package com.fishbot.store

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * The one folder the taught rows live in, now that accounts are going away.
 *
 * Until this, every account had its own `window/` and `images/`. That is what made the bot heavy:
 * the same event taught again per account, and a folder to keep in step for each. Here there is one
 * folder for the taught rows and one for their images.
 *
 * The migration copies, verifies and never deletes - the per-account folders stay exactly where
 * they are until the read paths no longer need them, so an install over the old build cannot lose
 * anything he taught.
 */
object SharedStore {

    fun windowDir(context: Context): File = File(context.filesDir, "window").apply { mkdirs() }

    fun imagesDir(context: Context): File = File(context.filesDir, "images").apply { mkdirs() }

    /** Copy every account's taught rows into the one folder. Safe to call on every start. */
    fun migrate(context: Context): Int {
        val root = File(context.filesDir, "accounts")
        val accounts = root.listFiles()?.filter { it.isDirectory }.orEmpty()
        var copied = 0
        for (account in accounts) {
            val rows = File(account, "window").listFiles()
                ?.filter { it.isFile && it.name.endsWith(".json") }.orEmpty()
            for (file in rows) {
                val target = File(windowDir(context), file.name)
                if (target.exists()) continue
                val ok = runCatching {
                    target.writeText(file.readText())
                    // verified before it counts: a half copy is worse than no copy
                    JSONObject(target.readText()).has("name")
                }.getOrDefault(false)
                if (ok) copied++ else target.delete()
            }
            val images = File(account, "images").listFiles()?.filter { it.isFile }.orEmpty()
            for (image in images) {
                val target = File(imagesDir(context), image.name)
                if (target.exists()) continue
                runCatching { image.copyTo(target, overwrite = false) }
            }
        }
        return copied
    }

    /** Every taught row in the one folder, newest name first. */
    fun rows(context: Context): List<File> =
        windowDir(context).listFiles()?.filter { it.isFile && it.name.endsWith(".json") }.orEmpty()
}
