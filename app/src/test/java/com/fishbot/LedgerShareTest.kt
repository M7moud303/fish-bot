package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.LedgerShare
import com.fishbot.record.RunLedger
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The day file.
 *
 * «شارك سجل التشغيل» is how a day of his use is read afterwards without a computer, so it has to
 * carry the whole day: a header he can read, one line per event, every ledger line, the crash
 * record - and it has to stay small enough to share.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LedgerShareTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "runledger").deleteRecursively()
        File(context.filesDir, "last-crash.txt").delete()
    }

    private fun activity(): android.app.Activity {
        val a = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).create().get()
        return a
    }

    @Test
    fun theReportCarriesTheDay() {
        RunLedger.append(
            context,
            RunLedger.line(
                at = 1_798_286_400_000L, event = "حدث كامل", step = "الخطوة ١", attempt = 1,
                match = null, threshold = 0.86, waitedMs = 300, outcome = "اتلاقت"
            )
        )
        File(context.filesDir, "last-crash.txt").writeText(
            "ClassCastException: FrameLayout\$LayoutParams — HomeActivity.kt:3085\n\nstack..."
        )

        val file = LedgerShare.report(activity())

        assertTrue("a report is produced", file != null && file!!.isFile)
        val text = file!!.readText()
        assertTrue("the header names the app", text.contains("fishbot 303"))
        assertTrue("the header names the device", text.contains("device "))
        assertTrue("the header names the day", text.contains("day "))
        assertTrue("the header counts the events", text.contains("rows "))
        assertTrue("the ledger is in it", text.contains("--- ledger ---"))
        assertTrue("the attempts are in it", text.contains("حدث كامل"))
        assertTrue("the crashes are in it", text.contains("--- crashes ---"))
        assertTrue("and the crash itself", text.contains("ClassCastException"))
        assertTrue("it lives where the provider can serve it", file.parentFile!!.name == "runledger")
    }

    @Test
    fun theHeaderSaysHowLongTheBotPlayedToday() {
        // A report exists only when there is a day to describe: the same crash file the test above uses is
        // enough, and it is written first so both reports below have something to say.
        File(context.filesDir, "last-crash.txt").writeText("IllegalStateException — nowhere")

        // Nothing played yet. The line is still there: a header that drops a field at zero reads as a fault,
        // and this is the one case a fresh install always starts in.
        val empty = LedgerShare.report(activity())!!.readText()
        assertTrue(
            "a day with nothing played says so, with a zero rather than nothing",
            empty.contains("played today 0 min · 0 events")
        )

        // And the number the app actually measures: PlayBudget is the only writer of it, and this is the same
        // reader the report uses.
        com.fishbot.record.PlayBudget.addMs(context, 42L * 60_000L)
        // Seeded through the door the app uses - a finished event, under the run's account - not through the
        // active account read at the moment of counting. Production credits in FlowRunner with
        // addFinishedEvent(context, state.accountId) for exactly that reason: the resolver can switch the
        // active account mid-run, and the count then landed on the account that did not play.
        repeat(7) { com.fishbot.record.PlayBudget.addFinishedEvent(context, com.fishbot.store.AccountStore.active(context)) }
        val played = LedgerShare.report(activity())!!.readText()
        assertTrue(
            "the header carries the minutes and the events the app counted",
            played.contains("played today 42 min · 7 events")
        )
    }

    @Test
    fun aHeavyDayCannotProduceAnUnshareableFile() {
        // Two megabytes of ledger lines: more than the cap, so the report must trim rather than
        // hand the share sheet something enormous.
        val line = "x".repeat(200)
        val big = StringBuilder()
        repeat(12_000) { big.append(line).append('\n') }
        File(context.filesDir, "runledger").mkdirs()
        RunLedger.file(context).writeText(big.toString())

        val file = LedgerShare.report(activity())

        assertTrue(file != null && file!!.isFile)
        assertTrue("the report is capped", file!!.length() < 1_600_000)
        val text = file.readText()
        assertTrue("the header survives the trim", text.contains("fishbot 303"))
        assertTrue("and it says what it trimmed", text.contains("trimmed"))
    }
}
