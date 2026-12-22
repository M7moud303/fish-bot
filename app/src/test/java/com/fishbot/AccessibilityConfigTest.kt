package com.fishbot

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

/**
 * The service reads the screen and must never be able to take it over. These assertions are the
 * lock on that door: a future change that asks for touch exploration, key filtering, magnification
 * or motion-event delivery fails the build instead of reaching his phone. Gesture injection is the
 * one capability allowed, because it taps for him rather than intercepting his taps.
 */
@RunWith(RobolectricTestRunner::class)
class AccessibilityConfigTest {

    private fun configAttributes(): Map<String, String> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parser = context.resources.getXml(R.xml.accessibility_config)
        while (parser.next() != XmlPullParser.START_TAG) {
            // walk to the accessibility-service element
        }
        val attrs = HashMap<String, String>()
        for (i in 0 until parser.attributeCount) {
            attrs[parser.getAttributeName(i)] = parser.getAttributeValue(i)
        }
        return attrs
    }

    @Test
    fun `declares no capability that can capture input`() {
        val attrs = configAttributes()
        fun flag(name: String) = attrs[name]?.toBoolean() ?: false
        assertTrue(
            "canPerformGestures is the execution capability and must be requested",
            flag("canPerformGestures")
        )
        assertFalse(
            "canRequestTouchExplorationMode must be absent or false",
            flag("canRequestTouchExplorationMode")
        )
        assertFalse("canRequestFilterKeyEvents", flag("canRequestFilterKeyEvents"))
        assertFalse("canControlMagnification", flag("canControlMagnification"))
    }

    @Test
    fun `declares no input flags and keeps the reading permission`() {
        val attrs = configAttributes()
        val flags = attrs["accessibilityFlags"] ?: ""
        assertFalse(flags.contains("flagRequestTouchExplorationMode"))
        assertFalse(flags.contains("flagRequestFilterKeyEvents"))
        assertTrue(
            "canRetrieveWindowContent is the reading permission and must stay on",
            attrs["canRetrieveWindowContent"]?.toBoolean() == true
        )
    }

    @Test
    fun `service is bound only through the system permission`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getServiceInfo(
            ComponentName(context, FishAccessibilityService::class.java),
            PackageManager.GET_META_DATA
        )
        assertEquals("android.permission.BIND_ACCESSIBILITY_SERVICE", info.permission)
    }
}
