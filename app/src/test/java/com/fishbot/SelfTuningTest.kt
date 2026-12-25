package com.fishbot

import android.content.Context
import com.fishbot.learn.SelfTuning
import com.fishbot.store.BotConfigLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SelfTuningTest {

    @Test
    fun aRunMovesANumberByOneStepOnly() {
        // The run wanted 300ms of tap; one run may only take the number 40ms of the way.
        assertEquals(100.0, SelfTuning.next("tapDurationMs", 60.0, 300.0)!!, 0.0001)
        assertEquals(20.0, SelfTuning.next("tapDurationMs", 60.0, 0.0)!!, 0.0001)
    }

    @Test
    fun aNumberNeverLeavesItsBounds() {
        // Each one asserts the real return: a value at the edge pointed outward has nowhere to go,
        // so the answer is null, not the edge itself.
        assertEquals(400.0, SelfTuning.next("tapDurationMs", 380.0, 5000.0)!!, 0.0001)
        assertEquals(0.99, SelfTuning.next("matchThreshold", 0.98, 1.0)!!, 0.0001)
        assertNull("20 is the ceiling, so there is no step to take", SelfTuning.next("catchLimit", 20.0, 40.0))
        // 19 to 40 in one step is 20, not 40: the step is the bound, and the ceiling is the other.
        assertEquals(20.0, SelfTuning.next("catchLimit", 19.0, 40.0)!!, 0.0001)
        assertEquals(10.0, SelfTuning.next("catchLimit", 11.0, 0.0)!!, 0.0001)
        assertEquals(0.50, SelfTuning.next("matchThreshold", 0.51, 0.0)!!, 0.0001)
    }

    @Test
    fun whatTheBotWritesIsNotRecordedAsHisOwnChoice() {
        val app: android.app.Application = RuntimeEnvironment.getApplication()
        val ctx = app as Context
        assertTrue("starts a placeholder", BotConfigLoader.isSettingDefault(ctx, "maxDepth"))
        assertTrue(SelfTuning.apply(ctx, "maxDepth", 560.0, 610.0) != null)
        assertTrue(
            "a value the bot wrote is still not a value he chose",
            BotConfigLoader.isSettingDefault(ctx, "maxDepth")
        )
    }

    @Test
    fun aValueAlreadyAtTheTargetIsNotWritten() {
        assertNull(SelfTuning.next("seats", 5.0, 5.0))
        // At the edge, pointing outward: nothing to write, and no false success.
        assertNull(SelfTuning.next("matchThreshold", 0.99, 1.0))
    }

    @Test
    fun anUnknownKeyIsNotTunable() {
        assertNull(SelfTuning.next("theme", 0.0, 1.0))
    }

    @Test
    fun whatItWritesIsWhatTheConfigReadsBack() {
        val app: android.app.Application = RuntimeEnvironment.getApplication()
        val written = SelfTuning.apply(app as Context, "maxDepth", 560.0, 900.0)
        assertEquals(610.0, written!!, 0.0001)
        assertEquals(610, BotConfigLoader.load(app).maxDepth)
        assertTrue("the value has to survive a reload", BotConfigLoader.load(app).maxDepth == 610)
    }
}
