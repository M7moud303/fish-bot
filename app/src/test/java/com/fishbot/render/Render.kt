package com.fishbot.render

import java.io.File

/**
 * Where a render test puts its picture, and the one place that guarantees the folder is there.
 *
 * This used to be the string "/tmp/render" written straight into 33 test classes. Four of them
 * created the folder and the other 29 assumed it existed, so whether the suite passed on a clean
 * machine depended on which class happened to run first. On the machine it was written on, it
 * always had.
 */
object Render {

    /** The folder. Made on first use, so order of execution stops mattering. */
    val dir: File by lazy {
        File(System.getProperty("fishbot.render.dir") ?: "/tmp/render").apply { mkdirs() }
    }

    /** A file inside it, with the folder created first. */
    fun file(name: String): File = File(dir, name).also { it.parentFile?.mkdirs() }

    /** The same as a path, for the tests that hand a String to their own draw helper. */
    fun path(name: String): String = file(name).absolutePath
}
