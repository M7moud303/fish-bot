package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The few lines that explain why the bot did or did not do something. It is a plain text file in
 * the app's own folder, so a reason can be read on the phone instead of guessed at.
 */
object SafetyLog {

    private const val FILE = "safety.log"
    private const val MAX_BYTES = 64 * 1024L

    fun write(context: Context, line: String) {
        try {
            val file = File(context.filesDir, FILE)
            if (file.length() > MAX_BYTES) file.delete()
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            file.appendText("$stamp  $line\n")
        } catch (t: Throwable) {
            // A log that cannot be written must never break the thing it is describing.
        }
    }

    fun read(context: Context): String = try {
        File(context.filesDir, FILE).readText()
    } catch (t: Throwable) {
        ""
    }
}
