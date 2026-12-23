package com.fishbot

import com.iosfeel.GestureCommand
import com.iosfeel.GestureEngine
import com.iosfeel.GestureKind
import com.iosfeel.GesturePoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The engine refuses an impossible gesture with a reason, instead of attempting it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GestureValidationTest {

    private class Result {
        var done = false
        var success = false
        var reason = ""
        val log = ArrayList<String>()
    }

    private fun run(cmd: GestureCommand, w: Int = 1080, h: Int = 1920): Result {
        val r = Result()
        val engine = GestureEngine(
            serviceProvider = { null },
            safetyCheck = { _, _, _ -> true to "" },
            onLog = { category, msg -> r.log.add("$category: $msg") }
        )
        engine.execute(cmd, w, h) { ok, why ->
            r.done = true
            r.success = ok
            r.reason = why
        }
        return r
    }

    @Test
    fun aSwipeWithOnePointIsRefusedWithAReason() {
        val r = run(
            GestureCommand(kind = GestureKind.SWIPE, points = listOf(GesturePoint(0.5f, 0.5f)), durationMs = 200L)
        )
        assertTrue(r.done)
        assertFalse(r.success)
        assertTrue("the reason names the fault: ${r.reason}", r.reason.contains("نقطة"))
        assertTrue("the refusal is logged", r.log.any { it.startsWith("GESTURE_INVALID") })
    }

    @Test
    fun unknownScreenSizeIsRefused() {
        val r = run(
            GestureCommand(kind = GestureKind.TAP, points = listOf(GesturePoint(0.5f, 0.5f)), durationMs = 60L),
            w = 0, h = 0
        )
        assertFalse(r.success)
        assertTrue(r.reason.contains("أبعاد الشاشة"))
    }

    @Test
    fun aPointOutsideTheScreenIsRefused() {
        val r = run(
            GestureCommand(kind = GestureKind.TAP, points = listOf(GesturePoint(1.4f, 0.5f)), durationMs = 60L)
        )
        assertFalse(r.success)
        assertTrue(r.reason.contains("خارج الشاشة"))
    }

    @Test
    fun aValidTapGetsPastValidation() {
        val r = run(
            GestureCommand(kind = GestureKind.TAP, points = listOf(GesturePoint(0.5f, 0.5f)), durationMs = 60L)
        )
        // No accessibility service in this test, so it stops at the service check - which means
        // validation let it through.
        assertTrue(r.done)
        assertFalse(r.success)
        assertTrue(r.reason.contains("إمكانية الوصول"))
        assertTrue(r.log.none { it.startsWith("GESTURE_INVALID") })
    }
}
