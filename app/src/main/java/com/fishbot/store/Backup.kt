package com.fishbot.store

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Everything he taught, as one file he can save before an uninstall and load after it.
 *
 * He lost taught events twice today: once to a signing key that changed under him, once to an
 * uninstall so a build would install at all. A bot whose work lives only in the app's own storage
 * makes every reinstall a loss, and the loss is silent - the events are simply not there when it
 * opens again.
 *
 * What goes in: the taught rows, their pictures, the modes, the accounts and the settings - the whole
 * of [Context.getFilesDir] except the things that are not work, and the app's own preferences.
 *
 * What stays out, on purpose:
 *  - `frames/` - the day-by-day capture gallery, up to a gigabyte of pictures of his screen. It is
 *    a recording of what the bot saw, not something he taught, and it is what made the file
 *    unmanageable. A backup that cannot be written because the phone is full backs up nothing.
 *  - the running logs (`log.txt`, `boot.txt`, `last-crash.txt`, `runledger/`), rewritten every
 *    minute: a copy of them says nothing about what he taught, and a restore of them would put a
 *    stale crash in front of the next one.
 *
 * A restore never writes over the phone without a copy of what is there: [restore] exports the
 * current state to Downloads first and refuses to go on if that file did not land.
 */
object Backup {

    /** Bumped only when an older build could not read a newer file. A restore refuses what it cannot read. */
    const val FORMAT = 1

    /** What the manifest says wrote it. Read on restore since the check was added; written since the first. */
    const val APP = "com.fishbot"

    const val PREFIX = "fishbot-backup-"
    const val BEFORE_IMPORT_PREFIX = "fishbot-before-import-"

    private const val MANIFEST = "manifest.json"
    private const val FILES = "files/"
    private const val PREFS = "prefs/"

    /** Folders under filesDir that are captures and logs, never his work. */
    private val SKIP_ROOTS = setOf("frames", "backups", "runledger", "drained", "unknown", "tickets")

    /** Top-level files that are a running log rather than a record of anything he taught. */
    private val SKIP_FILES = setOf("log.txt", "log.txt.1", "boot.txt", "last-crash.txt")

    /** The stamp keys a backed-up file can carry, in the order they are read. */
    private val STAMP_KEYS = listOf("updatedAt", "savedAt", "taughtAt", "at")

    /** The largest file the merge will read to compare stamps. A picture is never read as text. */
    private const val STAMP_MAX = 2L * 1024L * 1024L

    /** The most a restore will take out of one file. Beyond this it is not one of ours. */
    const val MAX_BYTES = 400L * 1024L * 1024L

    /** What one backup holds, as the manifest records it and the page reads it back. */
    data class Summary(
        val format: Int,
        val rows: Int,
        val images: Int,
        val files: Int,
        val bytes: Long,
        val versionCode: Long,
        val versionName: String,
        val created: String
    ) {
        fun sizeText(): String = when {
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f", bytes / (1024.0 * 1024.0)) + " ميجا"
            bytes >= 1024L -> (bytes / 1024L).toString() + " كيلو"
            else -> bytes.toString() + " بايت"
        }
    }

    /**
     * What a restore wrote, where the copy of the state before it went, and what it left alone because the
     * phone's copy was newer.
     */
    data class Restored(val files: Int, val safety: String, val kept: Int = 0)

    // ------------------------------------------------------------------ what goes in

    /**
     * True for a path (relative to filesDir, forward slashes) that is a capture or a log.
     *
     * Pure and separate, because this is the rule that decides what he keeps: a skip that is too
     * wide loses taught work, and one that is too narrow fills the phone with a backup of the
     * gallery.
     */
    fun shouldSkip(relative: String): Boolean {
        if (relative.isEmpty()) return false
        // A restore writes each file beside its target and moves it on, so a restore that died
        // halfway leaves `<name>.restore` files. They are not his work: they are the wreck of one,
        // and carrying them into the next backup would put them back on his phone on the next restore.
        if (relative.endsWith(".restore")) return true
        val first = relative.substringBefore('/')
        if (first in SKIP_ROOTS) return true
        if (relative.contains('/')) return false
        // .log as well as .txt: SafetyLog writes safety.log and AppLog writes app.log, each with a .1
        // beside it, and none of them ended in .txt - so all four went into the zip against this
        // class's own reason and against the manifest's leftOut line. A restore then wrote the old
        // install's lines over the new log, and the first thing he read on the diagnostics page was a
        // fault from before the reinstall, with nothing saying which install wrote it.
        return relative in SKIP_FILES || relative.endsWith(".txt") ||
            relative.endsWith(".log") || relative.endsWith(".log.1")
    }

    /** Every file of his work under [root], in a stable order, so two backups of one state match. */
    fun workFiles(root: File): List<File> {
        val out = ArrayList<File>()
        val stack = java.util.ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                val rel = child.relativeTo(root).path.replace('\\', '/')
                if (shouldSkip(rel)) continue
                if (child.isDirectory) stack.add(child) else if (child.isFile) out.add(child)
            }
        }
        return out.sortedBy { it.relativeTo(root).path.replace('\\', '/') }
    }

    /** The rows and pictures a list of relative paths holds. Pure, so the counts can be checked by hand. */
    fun counts(paths: List<String>): Pair<Int, Int> {
        // By name, not by path: SharedStore.migrate copies every account's rows into filesDir/window
        // and every account's pictures into filesDir/images under the same file names, and never
        // deletes the account's own copy. So both folders hold the same work by design - the account
        // folder is the source of that copy, not a second home - and counting paths doubled every row
        // and every picture on a phone that had migrated. A name is the identity of the work here,
        // which is exactly what the migration keeps.
        val rows = HashSet<String>()
        val images = HashSet<String>()
        for (p in paths) {
            val name = p.substringAfterLast('/')
            if (name.isEmpty()) continue
            val folder = p.substringBeforeLast('/', "")
            val inWindow = folder == "window" || folder.endsWith("/window")
            val inImages = folder == "images" || folder.endsWith("/images")
            if (inWindow && name.endsWith(".json")) rows.add(name)
            if (inImages) images.add(name)
        }
        return rows.size to images.size
    }

    /** The app's own preference files: the settings, the account number, what he turned off. */
    private fun prefFiles(context: Context): List<File> =
        File(context.dataDir, "shared_prefs").listFiles()
            ?.filter { it.isFile && it.name.endsWith(".xml") }
            ?.sortedBy { it.name }
            .orEmpty()

    // ------------------------------------------------------------------ writing one

    fun stamp(date: Date = Date()): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(date)

    private fun versionCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }.getOrDefault(0L)

    private fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    /**
     * Writes one backup to [out] and says what it holds.
     *
     * The manifest is written first with the numbers already known from the file listing - nothing
     * has to be written twice, and a reader can stop at the first entry instead of inflating the
     * whole file to find out whether it is a backup at all.
     */
    fun write(context: Context, out: OutputStream, created: Date = Date()): Summary {
        val root = context.filesDir
        val files = workFiles(root)
        val prefs = prefFiles(context)
        val paths = files.map { it.relativeTo(root).path.replace('\\', '/') }
        var bytes = 0L
        for (f in files) bytes += f.length()
        for (f in prefs) bytes += f.length()
        val (rows, images) = counts(paths)
        val summary = Summary(
            format = FORMAT,
            rows = rows,
            images = images,
            files = files.size + prefs.size,
            bytes = bytes,
            versionCode = versionCode(context),
            versionName = versionName(context),
            created = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(created)
        )
        // The same bound the restore enforces, checked where the file is still being made. A backup over it
        // saved, said «اتحفظت», showed its size on the page - and was refused at the moment he needed it,
        // after earlier entries of it had already been renamed onto his files.
        if (summary.bytes > MAX_BYTES) {
            throw IllegalStateException("النسخة أكبر من الحد — مش هتترجع، فمش هحفظها")
        }
        val manifest = manifestOf(summary)
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (f in files) {
                val rel = f.relativeTo(root).path.replace('\\', '/')
                zip.putNextEntry(ZipEntry(FILES + rel))
                f.inputStream().use { it.copyTo(zip, 8192) }
                zip.closeEntry()
            }
            for (f in prefs) {
                zip.putNextEntry(ZipEntry(PREFS + f.name))
                f.inputStream().use { it.copyTo(zip, 8192) }
                zip.closeEntry()
            }
        }
        return summary
    }

    /**
     * Writes one backup into Downloads and returns where it landed, or null when nothing landed.
     *
     * Null is the whole point: the page names a place to him, and a place is only true when the bytes
     * are behind it. The pending row is cleared only after the stream closed cleanly, and a row that
     * did not clear is deleted rather than left in Downloads as a name with nothing in it. The same
     * contract [com.fishbot.ui.NavTrace] already keeps for its own export.
     */
    fun exportToDownloads(context: Context, name: String): String? {
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = runCatching {
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            }.getOrNull() ?: return null
            val written = runCatching {
                val stream = resolver.openOutputStream(uri) ?: return@runCatching false
                stream.use { write(context, it) }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null) > 0
            }.getOrDefault(false)
            if (written) return "Download/$name"
            runCatching { resolver.delete(uri, null, null) }
            return null
        }
        // Below Android 10 there is no Downloads table to write into without a permission, and the
        // app asks for none: the file goes in the app's own external folder, which a file manager
        // still shows him, and the page names that folder rather than a Downloads path that is not
        // there.
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val file = File(dir, name)
        return runCatching {
            FileOutputStream(file).use { write(context, it) }
            file.absolutePath
        }.getOrNull()
    }

    /**
     * Writes one backup into the file he picked, wherever he picked it.
     *
     * This is the path a phone below Android 10 needs: [exportToDownloads] has no Downloads table to
     * insert into there without a permission this app does not ask for, and its fallback is the
     * app-scoped external folder - which the uninstall deletes. A backup that dies with the app is
     * worse than no backup, because he believes it.
     */
    fun exportTo(context: Context, uri: Uri): Boolean {
        val ok = runCatching {
            val stream = context.contentResolver.openOutputStream(uri) ?: return@runCatching false
            stream.use { write(context, it) }
            true
        }.getOrDefault(false)
        // A write that threw halfway left the document the picker had already created, under the backup's
        // own name, with a valid manifest inside it and half the entries behind it. The page said «مقدرتش
        // أكتب الملف» and he believed there was no file - then found it later under «رجّع من نسخة», picked
        // it, and got a restore that wrote half his work and stopped. exportToDownloads already deletes its
        // row on failure; this is the door the page actually uses, and it did not.
        //
        // The document is the one this app created for this write, so it is ours to remove. A provider that
        // refuses leaves the file where it was, which is today's behaviour and no worse.
        if (!ok) {
            runCatching {
                android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri)
            }
        }
        return ok
    }

    /** Whether the file he chose is still there, for the line that says what happened to a failed save. */
    fun exists(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { it.count > 0 }
            ?: false
    }.getOrDefault(false)

    /** The name the file he picked is stored under, for the line that says where it went. */
    fun displayName(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index).orEmpty() else ""
        }.orEmpty()
    }.getOrDefault("")

    // ------------------------------------------------------------------ reading one back

    /** The manifest of the backup at [uri], or null when it is not one of ours. */
    fun readManifest(context: Context, uri: Uri): Summary? {
        val text = manifestText(context, uri) ?: return null
        return parseManifest(text)
    }

    /** What a backup's manifest says about itself, before any version gate: null only when it is not ours. */
    fun headerOf(context: Context, uri: Uri): Header? {
        val text = manifestText(context, uri) ?: return null
        return manifestHeader(text)
    }

    /**
     * The raw manifest text of the backup at [uri], or null when there is no manifest entry in it.
     *
     * One scan, shared by the two readers: the full one and the header one below must read the same first
     * entry, or a file could be "not ours" to one of them and a newer backup to the other.
     */
    fun manifestText(context: Context, uri: Uri): String? {
        val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull() ?: return null
        var found: String? = null
        runCatching {
            input.buffered().use { raw ->
                val zip = ZipInputStream(raw)
                try {
                    var entry = zip.nextEntry
                    var guard = 0
                    while (entry != null && guard < 400) {
                        if (!entry.isDirectory && entry.name == MANIFEST) {
                            found = readSmall(zip)
                            entry = null
                        } else {
                            guard++
                            entry = zip.nextEntry
                        }
                    }
                } finally {
                    runCatching { zip.close() }
                }
            }
        }
        return found
    }

    /**
     * At most [limit] bytes of one entry, which is all a manifest is.
     *
     * Hand-rolled rather than readNBytes: that one is Java 9 and is not on this app's oldest phones.
     */
    private fun readSmall(input: java.io.InputStream, limit: Int = 64 * 1024): String {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (buffer.size() < limit) {
            val n = input.read(chunk)
            if (n <= 0) break
            buffer.write(chunk, 0, n)
        }
        return buffer.toString("UTF-8")
    }

    /**
     * The moment a backed-up file says it was written, or null when it does not say.
     *
     * A row carries `updatedAt`, a library entry `taughtAt`, a mode its own stamp - and a picture carries none,
     * because a picture has no opinion about when it was taken. Null is that honest answer, and it is the reason
     * [incomingWins] keeps what is on the phone instead of guessing.
     */
    fun stampOf(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        val json = try {
            JSONObject(text)
        } catch (t: Throwable) {
            return null
        }
        for (key in STAMP_KEYS) {
            val value = json.optLong(key, 0L)
            if (value > 0L) return value
        }
        return null
    }

    /**
     * Whether the copy in the backup should go over the copy on the phone.
     *
     * A backup is as old as the day it was made, and restoring last week's file onto a phone taught since then put
     * the older rows over the newer ones - the loss this file exists to prevent, done by its own hand. The incoming
     * copy wins only when both sides say when they were written and the incoming one is later. Equal is not later,
     * and a file that does not say when it was written is never put over one that is already there.
     */
    fun incomingWins(incoming: String?, existing: String?): Boolean {
        val mine = stampOf(incoming) ?: return false
        val theirs = stampOf(existing) ?: return false
        return mine > theirs
    }

    /**
     * The manifest a backup carries, from its summary. Pure, so the write/read pair can be checked by hand.
     */
    fun manifestOf(summary: Summary): JSONObject = JSONObject().apply {
        put("format", summary.format)
        put("app", APP)
        put("versionCode", summary.versionCode)
        put("versionName", summary.versionName)
        put("created", summary.created)
        put("rows", summary.rows)
        put("images", summary.images)
        put("files", summary.files)
        put("bytes", summary.bytes)
        // Said out loud in the file, so a restore never has to guess why the gallery is not in it.
        put("leftOut", "frames/, logs, runledger/")
    }

    /**
     * The manifest text as a summary, or null when a field it needs is missing, a version we cannot read,
     * or a manifest that names another app.
     *
     * `app` was written into every manifest and read by nothing: a restore accepted any zip whose
     * manifest.json carried a format between 1 and [FORMAT], which is a number any file can claim. The key
     * exists to say what wrote the file, so it is now checked - and only when it is present, because a
     * backup written before the key existed is still one of ours and must still restore.
     */
    /**
     * A manifest's own header: what wrote it and which format it is, without the version gate.
     *
     * A backup written by a newer build is still one of his: parseManifest answers null for it, and the
     * restore page then said «الملف ده مش نسخة من التطبيق» about a file he made himself an hour earlier -
     * on the path where he updates, takes a backup, then installs an older build, which is the path the
     * comment on versionCode in app/build.gradle.kts says happens. This answers null only when the file is
     * not a backup of this app at all, so the page can tell "not ours" from "ours and newer than I can
     * read" - two sentences, because they ask him to do two different things.
     */
    fun manifestHeader(text: String): Header? = try {
        val o = JSONObject(text)
        val format = o.optInt("format", 0)
        val app = o.optString("app", "")
        if (format <= 0 || (app.isNotEmpty() && app != APP)) null
        else Header(
            format = format,
            versionCode = o.optLong("versionCode", 0L),
            versionName = o.optString("versionName", ""),
            created = o.optString("created", "")
        )
    } catch (e: Exception) {
        null
    }

    /** What a manifest says about itself. [format] may be higher than this build can read. */
    data class Header(
        val format: Int,
        val versionCode: Long,
        val versionName: String,
        val created: String
    ) {
        /** The build that wrote the file, as much of it as the manifest carries. */
        fun buildText(): String = when {
            versionName.isNotBlank() && versionCode > 0 -> versionName + " (" + versionCode + ")"
            versionCode > 0 -> versionCode.toString()
            versionName.isNotBlank() -> versionName
            else -> ""
        }
    }

    fun parseManifest(text: String): Summary? = try {
        val o = JSONObject(text)
        val format = o.optInt("format", 0)
        val app = o.optString("app", "")
        if (format <= 0 || format > FORMAT) null
        else if (app.isNotEmpty() && app != APP) null
        else Summary(
            format = format,
            rows = o.optInt("rows", 0),
            images = o.optInt("images", 0),
            files = o.optInt("files", 0),
            bytes = o.optLong("bytes", 0L),
            versionCode = o.optLong("versionCode", 0L),
            versionName = o.optString("versionName", ""),
            created = o.optString("created", "")
        )
    } catch (e: Exception) {
        null
    }

    /**
     * True for an entry of a backup that holds a log or a capture rather than anything he taught.
     *
     * [shouldSkip] is the rule that decides what a backup carries, and a restore did not apply it: a
     * copy written before that rule existed - the ones already in his Downloads, which are the ones he
     * has to restore - still carries `log.txt` and `safety.log`, and a restore wrote the old install's
     * lines over the new log. The first thing he then read on the diagnostics page was a fault from
     * before the reinstall, with nothing saying which install wrote it. The same rule now decides both
     * halves, so what a backup leaves out is what a restore leaves out.
     */
    fun isStaleEntry(entry: String): Boolean {
        val name = entry.replace('\\', '/')
        if (!name.startsWith(FILES)) return false
        val rel = name.removePrefix(FILES)
        return rel.isNotEmpty() && shouldSkip(rel)
    }

    /**
     * Where one entry of a backup belongs, or null for an entry that is not ours to write.
     *
     * An entry name is data from a file he picked, and a name with `..` in it is how a restore writes
     * outside the app: nothing is written unless it resolves inside the folder it is meant for. An
     * entry that is a log or a capture is not his work either, and is not written back: see
     * [isStaleEntry].
     */
    fun targetFor(context: Context, entry: String): File? {
        val name = entry.replace('\\', '/')
        if (name.startsWith("/") || name.contains("../") || name.endsWith("/..")) return null
        if (isStaleEntry(name)) return null
        if (name.startsWith(FILES)) {
            val rel = name.removePrefix(FILES)
            if (rel.isEmpty()) return null
            val file = File(context.filesDir, rel)
            return file.takeIf { it.path.startsWith(context.filesDir.path + "/") }
        }
        if (name.startsWith(PREFS)) {
            val leaf = name.removePrefix(PREFS)
            if (leaf.isEmpty() || leaf.contains('/')) return null
            return File(File(context.dataDir, "shared_prefs"), leaf)
        }
        return null
    }

    /**
     * The keys in the running process that the restored file does not carry.
     *
     * Compared by key, never by value: a key the backup never held and a key whose value happens to match are two
     * different facts, and only the first is a key to drop. A prefs file the backup did not contain at all is out of
     * this loop's reach - it is read from its own file, so its keys match and nothing is dropped.
     */
    fun keysToDrop(live: Set<String>, inFile: Set<String>): List<String> = live.filterNot { it in inFile }

    /**
     * Puts the restored settings into the running process.
     *
     * shared_prefs comes back as XML on disk, and the process keeps its own copy in memory. So a restore put the
     * files back and every screen kept reading the old numbers, with the next write saving them over what had just
     * been restored - the app looked like it had ignored the restore. This reads the restored files and writes them
     * into the live instances, so what the page shows and what the next write saves are the restored values.
     *
     * What it cannot reach: anything that copied a value at the moment it started - a service's own config, a flag
     * read once at launch - still holds the old one. That is what the page's restart is for, and the page says so.
     *
     * Returns how many settings it put back.
     */
    fun reapplyPrefs(context: Context): Int {
        val dir = File(context.dataDir, "shared_prefs")
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".xml") } ?: return 0
        var applied = 0
        for (file in files) {
            val name = file.name.removeSuffix(".xml")
            val root = try {
                javax.xml.parsers.DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder().parse(file).documentElement
            } catch (t: Throwable) {
                continue
            }
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val edit = prefs.edit()
            // Every key the restored file carries, so the ones it does not carry can go. Adding and replacing
            // alone left a key the backup never had in the live map, and commit writes the whole map back - so the
            // next settings write put it over the file the restore had just written. This app reads a missing key
            // as an answer (BubbleControl's defaults are ON and it reads OFF only when a «chosen» marker sits
            // beside the key), so a phone restoring a backup taken before he touched the bubble kept the choice he
            // made afterwards, while the page said the restore worked.
            val inFile = HashSet<String>()
            val children = root.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i) as? org.w3c.dom.Element ?: continue
                val key = node.getAttribute("name")
                if (key.isNullOrEmpty()) continue
                inFile.add(key)
                val text = node.textContent.orEmpty()
                when (node.tagName) {
                    "string" -> edit.putString(key, text)
                    "int" -> edit.putInt(key, text.toIntOrNull() ?: continue)
                    "long" -> edit.putLong(key, text.toLongOrNull() ?: continue)
                    "float" -> edit.putFloat(key, text.toFloatOrNull() ?: continue)
                    "boolean" -> edit.putBoolean(key, text == "true")
                    "set" -> {
                        val values = LinkedHashSet<String>()
                        val items = node.childNodes
                        for (j in 0 until items.length) {
                            val item = items.item(j) as? org.w3c.dom.Element ?: continue
                            values.add(item.textContent.orEmpty())
                        }
                        edit.putStringSet(key, values)
                    }
                    else -> continue
                }
                applied++
            }
            // The keys the file does not carry go, compared by key and never by value. A judgment worth stating:
            // a key a newer build added, which an older backup never had, drops to its default here. That is right
            // for a restore - the point of it is the state at the moment of the backup - and it is the same rule
            // that keeps the choice he made after the backup from outliving it.
            for (key in keysToDrop(prefs.all.keys, inFile)) edit.remove(key)
            // commit, not apply: the restore's own line is drawn after this returns, and a page that says the
            // settings are back before they are is the same lie in the other direction.
            edit.commit()
        }
        return applied
    }

    /**
     * Whether the copy in the zip is newer than the file already at that path.
     *
     * Only a `.json` entry is read, and only up to [STAMP_MAX]: a picture is not a document with a date in it, and
     * reading one as text to find out is both wrong and slow. Anything else answers false, which keeps the phone's
     * file.
     */
    private fun newerInBackup(part: File, target: File, entryName: String): Boolean {
        if (!entryName.endsWith(".json", ignoreCase = true)) return false
        if (part.length() > STAMP_MAX || target.length() > STAMP_MAX) return false
        val mine = runCatching { part.readText() }.getOrNull() ?: return false
        val theirs = runCatching { target.readText() }.getOrNull() ?: return false
        return incomingWins(mine, theirs)
    }

    /**
     * Puts the backup at [uri] on this phone, over what is there.
     *
     * A copy of the current state goes to Downloads first, and a restore that cannot write that copy
     * does not touch anything: the one thing worse than losing his events to an uninstall is losing
     * them to a restore.
     *
     * Throws with the sentence to show him when it cannot go on. The caller says it.
     */
    fun restore(context: Context, uri: Uri): Restored {
        val manifest = readManifest(context, uri) ?: run {
            // Null means one of two different things, and the two ask him to do different things: a file
            // that is not a backup of this app, and his own backup written by a newer build - which this
            // one cannot read and should not pretend is a stranger.
            val header = headerOf(context, uri)
            if (header != null && header.format > FORMAT) {
                val build = header.buildText()
                throw IllegalStateException(
                    "النسخة دي من إصدار أحدث من التطبيق — مش هتترجع هنا" +
                        (if (build.isBlank()) "" else " (اتعملت من إصدار " + build + ")")
                )
            }
            throw IllegalStateException("الملف ده مش نسخة من التطبيق")
        }
        if (manifest.format > FORMAT) throw IllegalStateException("النسخة دي من إصدار أحدث من التطبيق")
        // Said before the pre-restore copy is made and before a single entry is written: a manifest that
        // already says it is over the limit is refused whole, and the running check below stays as the
        // guard against a manifest that understates.
        if (manifest.bytes > MAX_BYTES) throw IllegalStateException("النسخة دي أكبر من إنها تترجع")
        val safety = exportToDownloads(context, BEFORE_IMPORT_PREFIX + stamp() + ".zip")
            ?: throw IllegalStateException("مقدرتش أحفظ نسخة من اللي على الموبايل، فمش هلمس حاجة")
        var files = 0
        var bytes = 0L
        // Entries the restore left alone because they are logs or captures. An older backup counts them
        // among its files, so they are taken off the manifest's number rather than read as missing.
        var stale = 0
        // And the bytes those entries hold. The file count was corrected for them and the byte count was
        // not, so every backup written before the logs were left out restored all his rows and pictures
        // and then said «النسخة ناقصة — ملف جواها مقصوص» about a file that was whole - app.log and its .1
        // alone reach half a megabyte - and the next move on that sentence is to put the before-import
        // copy back over a restore that actually worked.
        var staleBytes = 0L
        // Entries the merge left alone because the phone's copy was newer. Counted like the stale ones: the manifest
        // says how much the backup held, not how much a merge of it should write, and reading a kept entry as a
        // missing one would refuse a restore that worked.
        var kept = 0
        var keptBytes = 0L
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("مش قادر أفتح الملف")
        // The accounts folder is in the backup, so the identity files under it are about to be replaced
        // from the zip - not through AccountStore's own writes, which is where its cache is dropped. Read
        // before the first entry lands and again after the last, so a restore that stops halfway leaves a
        // cold cache rather than a mix of what it replaced and what it wrote.
        AccountStore.forgetIdentities()
        input.buffered().use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                // The zip itself can fail under the loop - a bad CRC, a stream that ends in the middle of
                // an entry - and that left as a raw ZipException whose message is Java, in English, on the
                // page. It is said in his words instead, with the two facts already in hand: how much was
                // written before it stopped, and where the copy of what he had went.
                try {
                while (entry != null) {
                    if (entry.isDirectory) {
                        entry = zip.nextEntry
                        continue
                    }
                    val target = targetFor(context, entry.name)
                    if (target == null && isStaleEntry(entry.name)) {
                        stale++
                        // Counted by reading the entry, not from its header. A zip written through a stream
                        // keeps its sizes in a data descriptor, so the local header carries none and
                        // `entry.size` is -1 here - the same -1 the size cap below already allows for. The
                        // header's own size left this at zero, and the byte check then called a whole older
                        // backup cut and refused a restore that had put every row and picture back.
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = zip.read(buf)
                            if (n < 0) break
                            staleBytes += n
                            if (staleBytes > MAX_BYTES) {
                                throw IllegalStateException("النسخة دي أكبر من إنها تترجع")
                            }
                        }
                    }
                    if (target != null) {
                        // The header's own size, before a byte of it reaches the disk. The cap used to
                        // be checked after the entry was written, so one oversized entry could fill the
                        // phone and only then be removed - and a phone that is full is the state the
                        // backup exists to survive. -1 means the zip did not say, and the write below
                        // still counts.
                        if (entry.size > 0 && (entry.size > MAX_BYTES || bytes + entry.size > MAX_BYTES)) {
                            throw IllegalStateException("النسخة دي أكبر من إنها تترجع")
                        }
                        target.parentFile?.mkdirs()
                        // Written beside the real file and moved onto it, the same contract
                        // [writeBytesAtomic] keeps: a phone that dies mid-restore leaves the old file.
                        val part = File(target.absolutePath + ".restore")
                        FileOutputStream(part).use { out -> zip.copyTo(out, 8192) }
                        val landed = part.length()
                        // Merge, not overwrite. The incoming copy goes over the phone's only when it says it was
                        // written later; a picture, a prefs file, or anything else that carries no stamp of its own
                        // is never put over a file that is already there, because the phone's copy is what its own
                        // row points at. Nothing is deleted either way: an import adds and replaces, it never removes.
                        if (target.isFile && !newerInBackup(part, target, entry.name)) {
                            part.delete()
                            kept++
                            keptBytes += landed
                        } else {
                            bytes += landed
                            if (bytes > MAX_BYTES) {
                                part.delete()
                                throw IllegalStateException("النسخة دي أكبر من إنها تترجع")
                            }
                            if (!part.renameTo(target)) {
                                target.delete()
                                if (!part.renameTo(target)) {
                                    part.delete()
                                    throw IllegalStateException("مقدرتش أكتب ${target.name}")
                                }
                            }
                            files++
                        }
                    }
                    entry = zip.nextEntry
                }
                } catch (t: Throwable) {
                    if (t is IllegalStateException && t.message?.startsWith("ال") == true) throw t
                    throw IllegalStateException(
                        "النسخة بايظة في النص — اترجع $files ملف قبل ما تقف. " +
                            "اللي كان على الموبايل اتحفظ في $safety"
                    )
                }
            }
        }
        // Every entry is written, so the identities read from the zip are the ones on disk now.
        AccountStore.forgetIdentities()
        if (files == 0) throw IllegalStateException("النسخة دي مفيهاش حاجة تترجع")
        // The manifest is the only record of how much the backup was meant to hold, and nothing compared
        // it with what came out. A copy cut short - the phone filling up while it was written, a file that
        // came back from a cloud service in pieces - still opens and still yields entries, and it was
        // reported as a finished restore: rows back without their pictures, which is a row that can match
        // nothing, and he would teach them again believing the backup was whole. Said as a refusal rather
        // than a success, and the sentence names the copy of what is on the phone, because that copy is
        // the way back.
        val missing = (manifest.files - files - kept - stale).coerceAtLeast(0)
        val cut = manifest.bytes > 0L && bytes + keptBytes + staleBytes < manifest.bytes
        if (missing > 0 || cut) {
            throw IllegalStateException(
                (if (missing > 0) {
                    "النسخة ناقصة — اترجع $files من ${manifest.files} ملف."
                } else {
                    "النسخة ناقصة — ملف جواها مقصوص."
                }) + " اللي كان على الموبايل اتحفظ في $safety"
            )
        }
        return Restored(files, safety, kept)
    }
}
