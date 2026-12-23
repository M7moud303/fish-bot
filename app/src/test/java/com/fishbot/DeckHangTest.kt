package com.fishbot

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DeckHangTest {
    private fun mark(m: String) = File("/tmp/render/hang.txt").appendText(m + "\n")

    @Test
    fun where() {
        com.fishbot.ui.PageTransition.enabled = false
        com.fishbot.ui.CardBlur.enabled = false
        mark("before create")
        val c = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create()
        mark("created")
        c.start(); mark("started")
        c.resume(); mark("resumed")
        c.visible(); mark("visible")
        mark("done")
    }
}
