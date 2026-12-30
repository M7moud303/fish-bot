package com.fishbot

import com.fishbot.record.FlowState
import com.fishbot.record.HoldPolicy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A row whose steps were rewritten is a new path, and the new path has not run.
 *
 * The stamps that pace a run - when the row finished, when the app last walked into it - belong to the
 * path they were written for. Left standing across a re-teach or a one-step repair, they hold the row
 * out of every sweep for the half hour, and the line the log writes names the row as one it played
 * recently: from where he sits, the fix did not take.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ForgetOnRetouchTest {

    private lateinit var context: Context
    private val row = "row-7"
    private val account = "acct-forget-test"

    @Before
    fun setUp() {
        TestGlobals.reset(ApplicationProvider.getApplicationContext())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** A row that ran, finished cleanly, and is inside its half hour. */
    private fun playedAndFinished(state: FlowState, id: String, at: Long) {
        state.notePlayed(id, at)
        state.markFinished(id, at)
        state.mark(id, FlowState.DONE)
    }

    @Test
    fun aRetouchedRowIsOfferedOnTheNextSweep() {
        val state = FlowState(context, account)
        playedAndFinished(state, row, 1_000L)
        assertEquals(
            "a row that finished and was not touched is held for the half hour",
            HoldPolicy.AFTER_DONE_MS,
            HoldPolicy.holdFor(state.finishedAt(row), state.playedAt(row))
        )

        state.forget(row)

        assertEquals(0L, state.finishedAt(row))
        assertEquals(0L, state.playedAt(row))
        assertEquals(FlowState.PENDING, state.status(row))
        assertEquals(
            "the new path has not run, so nothing holds it back",
            0L,
            HoldPolicy.holdFor(state.finishedAt(row), state.playedAt(row))
        )
    }

    @Test
    fun aRowHeDidNotTouchKeepsItsHalfHour() {
        val state = FlowState(context, account)
        playedAndFinished(state, row, 1_000L)
        val other = "row-8"
        playedAndFinished(state, other, 2_000L)

        state.forget(row)

        assertEquals(
            "forgetting one row must not release the others",
            HoldPolicy.AFTER_DONE_MS,
            HoldPolicy.holdFor(state.finishedAt(other), state.playedAt(other))
        )
        assertEquals(FlowState.DONE, state.status(other))
    }

    @Test
    fun aRetouchedRowStartsAtItsFirstNewStep() {
        val state = FlowState(context, account)
        state.markInProgress(row, 3)
        assertEquals(3, state.inProgressStep(row))

        state.forget(row)

        assertNull("the step it stopped on belonged to the steps that were replaced", state.inProgressStep(row))
        assertEquals(FlowState.PENDING, state.status(row))
    }

    @Test
    fun nothingAboutTheRowIsLeftBehind() {
        val state = FlowState(context, account)
        state.notePlayed(row, 1_000L)
        state.markFinished(row, 1_000L)
        state.markInProgress(row, 2)

        state.forget(row)

        val left = context.getSharedPreferences("flow_state_$account", Context.MODE_PRIVATE)
            .all.keys.filter { it.contains(row) }
        assertEquals("keys still naming the row: $left", 0, left.size)
    }
}
