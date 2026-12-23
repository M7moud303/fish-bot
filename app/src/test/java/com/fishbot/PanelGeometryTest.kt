package com.fishbot

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Reads back the panel window's real geometry from the service that opens it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PanelGeometryTest {

    @Test
    fun geometry() {
        val svc = Robolectric.buildService(com.fishbot.capture.BubbleService::class.java).create().get()
        // The bubble first: the panel is anchored to it, so its geometry is what the panel is
        // measured against.
        com.fishbot.capture.BubbleService::class.java
            .getDeclaredMethod("addBubble").apply { isAccessible = true }
            .invoke(svc)
        com.fishbot.capture.BubbleService::class.java
            .getDeclaredMethod("expandPanel").apply { isAccessible = true }
            .invoke(svc)
        println("PANELGEOM " + svc.lastPanelGeometry)
    }
}
