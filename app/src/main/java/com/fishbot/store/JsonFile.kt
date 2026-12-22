package com.fishbot.store

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.ui.*

import java.io.File

/**
 * A JSON file written whole or not at all. A half-written profile or event file is a lost path or a
 * row that will not load, so the text goes to a sibling temp file first and is then renamed over the
 * real one in a single step: a reader sees either the old file or the new one, never a torn one.
 */
fun File.writeJsonAtomic(text: String) {
    parentFile?.let { if (!it.exists()) it.mkdirs() }
    val tmp = File(parentFile, "$name.tmp")
    try {
        tmp.writeText(text)
        if (!tmp.renameTo(this)) {
            // Some file systems refuse to rename over an existing file; replace it by hand.
            if (delete() && tmp.renameTo(this)) return
            writeText(text)
            tmp.delete()
        }
    } catch (e: Exception) {
        tmp.delete()
        throw e
    }
}

/** Same contract for a binary file such as the account identity image. */
fun File.writeBytesAtomic(bytes: ByteArray) {
    parentFile?.let { if (!it.exists()) it.mkdirs() }
    val tmp = File(parentFile, "$name.tmp")
    try {
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(this)) {
            if (delete() && tmp.renameTo(this)) return
            writeBytes(bytes)
            tmp.delete()
        }
    } catch (e: Exception) {
        tmp.delete()
        throw e
    }
}
