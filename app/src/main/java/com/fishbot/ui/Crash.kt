package com.fishbot.ui

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*

import android.content.Context
import java.io.File

/**
 * A crash that says what it was. The app has no way to send anything anywhere, so the last uncaught
 * exception is written to the app's own log file and one line is left on the home screen: the class
 * and where it happened. He reads it to whoever is helping him, and it costs him nothing.
 */
object Crash {

    @Volatile
    private var lastLine: String = ""

    private const val FILE = "last-crash.txt"

    private fun file(context: Context): File = File(context.filesDir, FILE)

    /** Installs once; a second call replaces the handler harmlessly. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = error.stackTraceToString()
                val where = error.stackTrace.firstOrNull { it.className.startsWith("com.fishbot") }
                val line = buildString {
                    append(error.javaClass.simpleName)
                    if (error.message != null) append(": ${error.message}")
                    if (where != null) append(" — ${where.fileName}:${where.lineNumber}")
                }
                lastLine = line
                file(app).writeJsonAtomic(line + "\n\n" + trace.take(4000))
                SafetyLog.write(app, "crash on ${thread.name}: $line")
            } catch (ignored: Throwable) {
                // A crash handler that crashes is worse than none: always fall through.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** What the last crash was, read from disk the first time after it happened. */
    fun last(context: Context): String {
        if (lastLine.isNotBlank()) return lastLine
        return try {
            val f = file(context)
            if (!f.isFile) "" else f.readText().lineSequence().firstOrNull().orEmpty()
        } catch (e: Exception) {
            ""
        }
    }

    fun clear(context: Context) {
        lastLine = ""
        runCatching { file(context).delete() }
    }
}
