package com.fishbot

import com.fishbot.record.EventRecorder
import com.fishbot.record.TapSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * An identity teach is a session, and it starts like one.
 *
 * The door that starts it - «علّم الحساب من الشاشة» - called EventRecorder.startIdentity, which set the
 * target and the clock and nothing else. The two things it skipped are the two that decide whether a
 * press is recorded at all.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class IdentityTeachStartTest {

    @Before
    fun setUp() = TestGlobals.reset()

    @After
    fun tearDown() = EventRecorder.cancel()

    @Test
    fun aPressOnTheAccountNameIsRecordedAfterATeachThatHitTheCeiling() {
        // A long teach - which the app itself calls the normal case - ends with the ceiling's flag set.
        // The flag is cleared by start() and by nothing else, so the identity session inherited it and
        // onTap returned at its first line: the press was never a tap, finishIdentity had nothing to
        // cut, and the account was never identified.
        EventRecorder.start()
        EventRecorder.autoStopped = true
        EventRecorder.cancel()

        EventRecorder.startIdentity("acct-1")
        EventRecorder.onTap(300f, 400f, TapSource.CLICK)

        assertEquals(
            "the identity press is a tap the session kept",
            1,
            EventRecorder.tapsSnapshot().size
        )
    }
}
