package com.fishbot.store

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap

/**
 * A file written whole or not at all.
 *
 * A half-written profile or event file is a lost path or a row that will not load, so the bytes go
 * to a temp file first, are flushed to the disk, and only then replace the real file in one step: a
 * reader sees either the old file or the new one, never a torn one.
 *
 * Three things here were wrong and are fixed:
 *  - the temp file had a fixed name, so two writers of the same file wrote into the same temp file
 *    and one of them could rename the other's half-finished bytes into place. It is unique now.
 *  - nothing was synchronized, so the same two writers raced inside the same file. Writes to one
 *    path now take that path's lock.
 *  - the original was deleted before the rename was known to work, so a failed rename lost both
 *    copies. Nothing deletes the original any more: the replacement either lands or it does not.
 */
private val fileLocks = ConcurrentHashMap<String, Any>()

private fun lockFor(path: String): Any = fileLocks.getOrPut(path) { Any() }

fun File.writeJsonAtomic(text: String) = writeAtomic { out -> out.write(text.toByteArray(Charsets.UTF_8)) }

/** Same contract for a binary file such as the account identity image. */
fun File.writeBytesAtomic(bytes: ByteArray) = writeAtomic { out -> out.write(bytes) }

/**
 * Copies [source] over this file, whole or not at all.
 *
 * The startup migration that moves his taught rows and their pictures into the shared folder used
 * to copy straight onto the real path, and a process killed halfway through that copy - the phone
 * reclaiming memory during the first start after an update is the ordinary way - left a truncated
 * row or a truncated picture exactly where the app reads it. The next start skipped it for ever,
 * because the file existed.
 *
 * Here the bytes go to a temp file beside the target, are flushed to the disk, and only then
 * replace it, so a target is either the file that was there before, the whole copy, or missing.
 * False means the copy did not land and the target is untouched.
 */
fun File.copyFileAtomic(source: File): Boolean = try {
    writeAtomic { out ->
        source.inputStream().use { input -> input.copyTo(out, DEFAULT_BUFFER_SIZE) }
    }
    true
} catch (e: Exception) {
    false
}

/**
 * Replace this file with [replacement], but only while it still holds [expected].
 *
 * A pass that works from a copy of a file - the startup migration that rewrites his taught rows -
 * used to write its version back over whatever was there when it finished, and on the failure path
 * it put its own copy of the old text back. Both undid anything that landed in between, and what
 * lands in between is a teach. Here the file is read, compared and replaced under its own lock, so
 * a file that changed since the pass read it is left exactly as it is.
 *
 * [verify] is handed the file as it now reads, still under the lock. When it says no, the file is
 * put back to [expected] - safe, because nothing else can have written it while the lock is held -
 * and the call reports false.
 */
fun File.replaceIfUnchanged(
    expected: String,
    replacement: String,
    verify: (String) -> Boolean = { true }
): Boolean = synchronized(lockFor(absoluteFile.path)) {
    val current = try {
        if (!isFile) return@synchronized false
        readText()
    } catch (e: Exception) {
        return@synchronized false
    }
    if (current != expected) return@synchronized false
    try {
        writeJsonAtomic(replacement)
        val after = readText()
        if (verify(after)) return@synchronized true
        // The rewrite did not come out whole: the bytes that were there are the ones to keep.
        writeJsonAtomic(expected)
        false
    } catch (e: Exception) {
        runCatching { writeJsonAtomic(expected) }
        false
    }
}

/**
 * Read, change and write one JSON file as one step, under that file's lock.
 *
 * Two writers that each read the document, change their own part and write the whole thing back lose
 * each other's changes: the one that writes last puts back everything it read, including the part
 * the other had just changed. That is how a run aborting while a teach was landing could put the old
 * steps back over a fresh teach. Here the read and the write happen under the same lock, so the only
 * change that lands is the one made against the file as it is at that moment.
 *
 * A missing or unreadable file is left alone and reported as false.
 */
/**
 * [updateJsonAtomic], for a caller that knows whether it changed anything.
 *
 * The change lambda answers true when the document was modified, and only then is it written. The
 * plain version writes whatever the lambda did, which is right for a rename and wrong for a note
 * taken on every matched press: a step that is scored again with the same number has nothing to
 * say, and rewriting the whole row file - every step, every stat - to say it costs a parse and an
 * atomic rename per press.
 *
 * A lambda that throws, or a file that will not parse, still answers false, exactly as before.
 */
fun File.updateJsonAtomicIfChanged(change: (org.json.JSONObject) -> Boolean): Boolean = synchronized(lockFor(absoluteFile.path)) {
    val current = try {
        if (!isFile) return@synchronized false
        org.json.JSONObject(readText())
    } catch (e: Exception) {
        return@synchronized false
    }
    try {
        if (!change(current)) return@synchronized true
        writeJsonAtomic(current.toString(2))
        true
    } catch (e: Throwable) {
        false
    }
}

fun File.updateJsonAtomic(change: (org.json.JSONObject) -> Unit): Boolean = synchronized(lockFor(absoluteFile.path)) {
    val current = try {
        if (!isFile) return@synchronized false
        org.json.JSONObject(readText())
    } catch (e: Exception) {
        return@synchronized false
    }
    try {
        // The mutation used to run outside the guard, so anything it threw landed on the caller.
        change(current)
        writeJsonAtomic(current.toString(2))
        true
    } catch (e: Throwable) {
        false
    }
}

private inline fun File.writeAtomic(write: (FileOutputStream) -> Unit) {
    val target = absoluteFile
    val parent = target.parentFile
    synchronized(lockFor(target.path)) {
        parent?.let { if (!it.exists()) it.mkdirs() }
        // Unique per write: name, thread and a nanosecond stamp.
        val tmp = File(
            parent,
            "${target.name}.${Thread.currentThread().id}.${System.nanoTime()}.tmp"
        )
        try {
            FileOutputStream(tmp).use { out ->
                write(out)
                out.flush()
                // On the disk before it replaces anything: a rename that lands on a file the disk
                // never received is the same torn file, one power cut later.
                out.fd.sync()
            }
            move(tmp, target)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }
}

/** Replace the target with the temp file, never the other way round. */
private fun move(tmp: File, target: File) {
    try {
        Files.move(
            tmp.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING
        )
        return
    } catch (e: Exception) {
        // Not every file system the app can sit on supports an atomic replace; a plain move with
        // REPLACE_EXISTING still leaves the old file in place until the new one is there.
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
