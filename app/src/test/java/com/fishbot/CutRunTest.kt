package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.RunLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A run that began and never ended is the system having killed the process.
 *
 * The marker pair was written for exactly this - a low-memory kill, an OEM cleaner, a force-stop, a reboot,
 * accessibility taken away, none of which throw anything - and nothing read it, so the last thing the record said
 * about that run was that it began, and the page read the run before it as the last one.
 *
 * The write is queued off the capture thread, so the test waits for its own line rather than sleeping a fixed
 * time, and the same waiting is what proves the closing line landed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CutRunTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        TestGlobals.reset()
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun awaitOpen(expected: Boolean): Boolean {
        val until = System.currentTimeMillis() + 4_000L
        while (System.currentTimeMillis() < until) {
            if ((RunLedger.unfinished(context) != null) == expected) return true
            Thread.sleep(20L)
        }
        return false
    }

    @Test
    fun aRunWithNoEndIsClosedAndNamed() {
        val beganAt = System.currentTimeMillis() - 60_000L
        RunLedger.begin(context, beganAt, "rowpath:arena", loop = 0)
        assertEquals("the begin line never landed", true, awaitOpen(true))

        val cut = RunLedger.closeCutRun(context, System.currentTimeMillis())
        assertNotNull("a run that began and never ended was not closed", cut)
        assertEquals("the closed run is not the one that was open", "rowpath:arena", cut!!.event)
        assertEquals("the closed run's start is not the one that was written", beganAt, cut.at)
        assertEquals("the closing line never landed", true, awaitOpen(false))

        // And it is marked as cut, not as ended: the report counts these lines, and a close that wrote
        // an end line would say the app stopped a run the phone actually killed.
        val until = System.currentTimeMillis() + 4_000L
        var killed = false
        while (System.currentTimeMillis() < until && !killed) {
            killed = RunLedger.read(context, 200).any { it.contains("run=killed ") }
            if (!killed) Thread.sleep(20L)
        }
        assertEquals("the cut run was closed without saying it was cut", true, killed)
    }

    @Test
    fun anOldUnfinishedRunIsLeftAlone() {
        // A ledger kept for days holds runs from builds before the end marker existed. Closing one of those
        // tonight would write a lie about a night it did not happen in.
        val threeDaysAgo = System.currentTimeMillis() - 3L * 24L * 60L * 60L * 1000L
        RunLedger.begin(context, threeDaysAgo, "rowpath:old", loop = 0)
        assertEquals("the begin line never landed", true, awaitOpen(true))

        assertNull("an old unfinished run was closed as if it happened tonight", RunLedger.closeCutRun(context, System.currentTimeMillis()))
        assertEquals("and it is still open", true, awaitOpen(true))
    }

    @Test
    fun aFinishedLedgerHasNothingToClose() {
        assertNull("an empty ledger had something to close", RunLedger.closeCutRun(context, System.currentTimeMillis()))
    }
}
