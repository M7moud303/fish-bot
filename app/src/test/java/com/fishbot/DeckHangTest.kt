package com.fishbot

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import com.fishbot.render.Render

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckHangTest {
    private fun mark(m: String) = Render.file("hang.txt").appendText(m + "\n")

    @Test
    fun where() {
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.CardBlur.enabled = false
        // A watchdog: eight seconds into the first layout, every thread's stack goes to a file.
        val watchdog = Thread {
            Thread.sleep(8000)
            val sb = StringBuilder()
            Thread.getAllStackTraces().forEach { (t, st) ->
                sb.append("== ").append(t.name).append("\n")
                st.take(14).forEach { sb.append("   ").append(it.toString()).append("\n") }
            }
            Render.file("hang-stacks.txt").writeText(sb.toString())
        }
        watchdog.isDaemon = true
        watchdog.start()
        mark("before create")
        val c = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create()
        mark("created")
        c.start(); mark("started")
        c.resume(); mark("resumed")
        c.visible(); mark("visible")
    }
}
