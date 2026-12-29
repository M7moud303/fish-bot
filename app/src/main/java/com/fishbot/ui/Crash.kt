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

    /** The whole text of the last crash, for the screen that shows it. */
    @Volatile
    var lastText: String = ""
        private set

    private const val FILE = "last-crash.txt"

    /** The first word of a record that was caught, not thrown out of the process. */
    private const val CAUGHT = "caught: "

    /** Whether the record on disk is a caught error rather than a crash that ended the process. */
    fun isCaught(text: String): Boolean = text.startsWith(CAUGHT)

    private fun file(context: Context): File = File(context.filesDir, FILE)

    /**
     * The first line of the last crash that home has not said yet, or null.
     *
     * The text is on disk, not in this process: the crash that matters happened in a process that
     * died, so it is read back at install and reported once. Reporting it again on every launch
     * would leave the home screen permanently complaining about a crash that is long gone.
     */
    fun unreportedLine(context: Context): String? {
        val text = lastText
        if (text.isBlank()) return null
        val prefs = context.getSharedPreferences("fishbot", Context.MODE_PRIVATE)
        if (prefs.getString(KEY_REPORTED, "") == text) return null
        prefs.edit().putString(KEY_REPORTED, text).apply()
        return text.lineSequence().firstOrNull { it.isNotBlank() }
    }

    private const val KEY_REPORTED = "crash_reported"

    /** Whether this launch has already shown the crash screen: once per process, not once per install. */
    private const val KEY_SHOWN = "crash_shown"

    /** Installs once; a second call replaces the handler harmlessly. */
    fun install(context: Context) {
        val app = context.applicationContext
        // What the previous launch died of, if anything: this process is new, so the file is the
        // only place it survives.
        runCatching {
            val f = file(app)
            if (f.isFile) lastText = f.readText()
        }
        // The crash screen is once per launch, and the flag that says so was never cleared: it stayed true from
        // the first crash the app ever had, so every crash after it fell through to the platform handler and the
        // screen this file exists for was never shown again. Cleared here, at the start of each process, which is
        // what «once per launch» means - and the flag is set again the moment the screen is started, so a second
        // crash while it is up still dies normally instead of stacking screens.
        runCatching {
            app.getSharedPreferences("fishbot", Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_SHOWN, false).apply()
        }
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
                lastText = line + "\n\n" + trace.take(4000)
                file(app).writeJsonAtomic(lastText)
                // And where a file manager or a cable can reach it: filesDir is the app's own, and
                // nothing on the phone can open it.
                runCatching {
                    app.getExternalFilesDir(null)?.let { dir ->
                        java.io.File(dir, "last-crash.txt").writeText(lastText)
                    }
                }
                SafetyLog.write(app, "crash on ${thread.name}: $line")
                // The screen he can photograph. It is started before the process is allowed to die,
                // and the previous handler is not chained, so there is time to draw it. Once per
                // launch: a second crash while the screen is up falls through and dies normally,
                // which is the only thing that stops a crash screen from looping.
                val prefs = app.getSharedPreferences("fishbot", Context.MODE_PRIVATE)
                // Only when the thread that draws it is still there. A crash on the main thread takes the
                // one thread that can create and run an activity with it, so this started a screen that
                // could never be drawn - and because the previous handler is not chained on this path, the
                // process did not die and the system's own crash dialog never came up either. What he got
                // was the app frozen on whatever was in front, with nothing to read and nothing to press.
                // The file is written above, so a main-thread crash is still reported on the next launch,
                // and falling through to the previous handler is what gives it the dialog and the restart.
                val drawerAlive = thread !== android.os.Looper.getMainLooper().thread
                if (drawerAlive && !prefs.getBoolean(KEY_SHOWN, false)) {
                    prefs.edit().putBoolean(KEY_SHOWN, true).commit()
                    val intent = android.content.Intent(app, CrashActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                            android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    app.startActivity(intent)
                    return@setDefaultUncaughtExceptionHandler
                }
            } catch (ignored: Throwable) {
                // A crash handler that crashes is worse than none: always fall through.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /**
     * Records an error that was caught rather than thrown out of the process - a start that failed
     * on his phone. Same file, same shape as a real crash, so one read covers both.
     */
    fun note(context: Context, error: Throwable) {
        try {
            val app = context.applicationContext
            val trace = error.stackTraceToString()
            val where = error.stackTrace.firstOrNull { it.className.startsWith("com.fishbot") }
            val line = buildString {
                append(error.javaClass.simpleName)
                if (error.message != null) append(": ${error.message}")
                if (where != null) append(" — ${where.fileName}:${where.lineNumber}")
            }
            lastLine = line
            // Marked, because this file has two readers and only one of them is about a process that
            // died: the launcher opens a black diagnostic screen for anything in it, and a start that
            // failed on his phone is not that. The marker is the first word so the launcher can tell
            // the two apart without reading the trace.
            file(app).writeJsonAtomic(CAUGHT + line + "\n\n" + trace.take(4000))
            SafetyLog.write(app, "caught: $line")
        } catch (ignored: Throwable) {
        }
    }

    /** The whole record, for a copy to the clipboard. Empty when nothing was recorded. */
    fun full(context: Context): String = try {
        val f = file(context)
        if (!f.isFile) lastLine else f.readText()
    } catch (e: Exception) {
        lastLine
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
