package com.fishbot

import com.iosfeel.GestureCommand
import com.iosfeel.GestureKind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An unknown kind is refused, never turned into a tap. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GestureKindTest {

    @Test
    fun aKnownKeyIsRead() {
        assertEquals(GestureKind.TAP, GestureKind.fromKey("tap"))
        assertEquals(GestureKind.DOUBLE_TAP, GestureKind.fromKey("double_tap"))
        assertEquals(GestureKind.DRAG_PATH, GestureKind.fromKey("drag_path"))
    }

    @Test
    fun anUnknownKeyIsNullAndNotATap() {
        assertNull(GestureKind.fromKey("triple_tap"))
        assertNull(GestureKind.fromKey(""))
        assertNull(GestureKind.fromKey(null))
    }

    @Test
    fun aCommandWithAnUnknownKindIsDropped() {
        val json = JSONObject().apply {
            put("kind", "triple_tap")
            put("points", org.json.JSONArray().apply {
                put(JSONObject().apply { put("x", 0.5); put("y", 0.5) })
            })
        }
        assertNull("a file from an older version must not become a stray tap", GestureCommand.fromJson(json))
    }

    @Test
    fun aCommandWithAKnownKindIsRead() {
        val json = JSONObject().apply {
            put("kind", "tap")
            put("points", org.json.JSONArray().apply {
                put(JSONObject().apply { put("x", 0.4); put("y", 0.6) })
            })
        }
        val cmd = GestureCommand.fromJson(json)
        assertEquals(GestureKind.TAP, cmd?.kind)
        assertEquals(1, cmd?.points?.size)
    }
}
