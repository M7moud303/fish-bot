package com.fishbot.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/**
 * The launcher, in its own process, so a dying app still has somewhere to say what happened.
 *
 * It runs in `:diag`, a process the main app does not share: if the app's own process dies - in Java,
 * natively, or by the platform's hand - this one is still alive to be opened and to read what was
 * left on disk. It does nothing else: it shows the last crash if there is one, or starts the app and
 * gets out of the way.
 */
class LauncherActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app log's one context, so a line written from a place that carries only words can still
        // land in the file he opens and sends.
        com.fishbot.record.AppLog.init(this)
        // Read once and then moved out of the way. It used to be read and left where it was, so the same crash was
        // reported on every launch after it, for as long as the file existed - a diagnostic that keeps saying the
        // app died is worse than none, because he stops believing the next one.
        val crash = read("last-crash.txt")
        // A caught error is written to this same file so the home screen can say it once, and it is not a
        // crash: the process did not die, and nothing is waiting for him behind a black screen. Opening
        // that screen for it is the app telling him it fell over on a launch where it did not. The file
        // is left where it is, so the home line still reports what happened.
        val caught = Crash.isCaught(crash)
        if (crash.isNotBlank() && !caught) moveAside("last-crash.txt")
        val boot = read("boot.txt")
        if (crash.isBlank() || caught) {
            // A normal launch: hand over and disappear. Nothing of the diagnostic shows.
            runCatching {
                startActivity(Intent(this, HomeActivity::class.java))
            }
            finish()
            return
        }
        val verdict = when {
            boot.isBlank() -> "اتقفل قبل ما يسجّل إنه بدأ — الموت مش من جوه كود التطبيق"
            else -> "بدأ " + boot.trim().take(40) + " وبعدين وقع"
        }
        val body = buildString {
            appendLine(verdict)
            appendLine()
            appendLine("--- last crash ---")
            append(crash)
        }
        val tv = TextView(this).apply {
            setText(body)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.BLACK)
            com.iosfeel.IosTypography.apply(this, com.iosfeel.IosTypography.Style.CAPTION)
            setPadding(32, 96, 32, 32)
            setTextIsSelectable(true)
        }
        val open = Button(this).apply {
            text = "افتح التطبيق"
            setOnClickListener {
                runCatching { startActivity(Intent(this@LauncherActivity, HomeActivity::class.java)) }
                finish()
            }
        }
        setContentView(
            ScrollView(this).apply {
                addView(
                    LinearLayout(this@LauncherActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.TOP
                        addView(tv)
                        addView(open)
                    }
                )
            }
        )
    }

    /** Reads one of the diagnostic files from either place the app writes them. */
    /**
     * Renames the file out of the way once it has been read.
     *
     * Renamed rather than deleted: the text is on screen for him and it stays in the folder for a report, under a
     * name nothing reads. One generation only, so the folder cannot grow.
     */
    private fun moveAside(name: String) {
        for (dir in listOfNotNull(filesDir, getExternalFilesDir(null))) {
            val file = File(dir, name)
            if (!file.isFile) continue
            runCatching {
                val spent = File(dir, "$name.shown")
                spent.delete()
                file.renameTo(spent)
            }
        }
    }

    private fun read(name: String): String {
        val own = File(filesDir, name)
        if (own.isFile) return runCatching { own.readText() }.getOrDefault("")
        val ext = getExternalFilesDir(null)?.let { File(it, name) }
        if (ext != null && ext.isFile) return runCatching { ext.readText() }.getOrDefault("")
        return ""
    }
}
