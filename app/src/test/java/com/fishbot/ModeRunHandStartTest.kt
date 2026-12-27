package com.fishbot

import com.fishbot.record.ModeRun
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A hand start belongs to the run he started, not to the process.
 *
 * [ModeRun.handStarted] decides two things: whether a run presses at all (his press means "run this", not
 * "watch"), and whether the capture service may refuse a party mode. It was set when he pressed play and never
 * cleared, so after one hand start every later automatic run read as his own - the «مراقبة فقط» switch was ignored,
 * the session was armed to press, and a mode the app should never take on its own would have been taken.
 */
class ModeRunHandStartTest {

    @Before
    fun setUp() {
        ModeRun.finish()
    }

    @Test
    fun aRunHeStartedIsMarkedAsHis() {
        ModeRun.request("torch")
        assertTrue(ModeRun.handStarted)
        ModeRun.take()
        // Still his while it runs: the mark is read on the first frame, after the request is taken.
        assertTrue(ModeRun.handStarted)
    }

    @Test
    fun whenThatRunEndsTheNextOneIsNotHis() {
        ModeRun.request("torch")
        ModeRun.take()
        ModeRun.finish()
        assertFalse("the next run is whatever started it", ModeRun.handStarted)
    }

    @Test
    fun aCancelledRunDoesNotLeaveTheMarkBehind() {
        ModeRun.requestRow("rowpath:spear")
        ModeRun.cancel()
        assertFalse(ModeRun.handStarted)
    }
}
