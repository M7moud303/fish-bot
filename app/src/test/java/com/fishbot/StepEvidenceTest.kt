package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.AdaptiveThreshold
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The store writes the same evidence the runner judges by.
 *
 * A visit that never scored is not a score, and a miss whose best placement was somewhere else on the
 * screen is not evidence about this step. Written as if they were, five real hits beside five such
 * visits gave a median of -0.05 and put a step that fails half its looks on the 0.70 floor - the
 * number the app itself calls "under that the picture is not recognised". The rule now lives in
 * AdaptiveThreshold.fold / foldMiss, and the store calls it instead of keeping a second copy.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StepEvidenceTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
    }

    private fun seed(rowId: String, record: JSONObject? = null) {
        val step = JSONObject().put("id", "path-0").put("image", "")
        if (record != null) step.put("record", record)
        File(SharedStore.windowDir(context), "$rowId.json").writeText(
            JSONObject()
                .put("id", rowId)
                .put("name", rowId)
                .put("path", JSONArray().put(step))
                .put("play", JSONArray())
                .toString(2)
        )
    }

    private fun attempt(
        rowId: String,
        score: Double?,
        hit: Boolean,
        firstTry: Boolean = true,
        atTaught: Boolean = false
    ) = EventRows.recordStepAttempt(
        context, rowId, EventRows.KIND_PATH, "path-0", score, hit, firstTry, atTaught,
        accountId = AccountStore.active(context)
    )

    private fun record(rowId: String) =
        EventRows.stepRecord(context, rowId, EventRows.KIND_PATH, "path-0", AccountStore.active(context))

    @Test
    fun aVisitThatNeverScoredCountsAsAnAttemptAndAddsNoEvidence() {
        seed("hits")
        repeat(5) { attempt("hits", 0.90, hit = true) }
        attempt("hits", null, hit = false)

        val record = record("hits")!!
        assertEquals("the visit that never scored was not counted", 6, record.attempts)
        assertEquals("the visit that never scored added evidence: ${record.scores}", 5, record.scores.size)
        assertTrue("a score below zero was written: ${record.scores}", record.scores.all { it >= 0.0 })
        assertEquals(
            "the bar left the configured threshold",
            CONFIGURED,
            AdaptiveThreshold.effective(CONFIGURED, record),
            1e-9
        )
    }

    @Test
    fun aMissAwayFromTheTaughtPositionAddsNothingAndANearOneMovesByTheMargin() {
        seed("far")
        attempt("far", 0.74, hit = false, atTaught = false)
        val far = record("far")!!
        assertEquals("a miss away from the taught position added a score: ${far.scores}", 0, far.scores.size)
        assertEquals("a miss away from the taught position was not counted", 1, far.attempts)

        seed("near")
        repeat(5) { attempt("near", 0.84, hit = true) }
        attempt("near", 0.82, hit = false, atTaught = true)
        val near = record("near")!!
        assertEquals("a near miss at the taught position did not add exactly one score: ${near.scores}", 6, near.scores.size)
        val moved = AdaptiveThreshold.effective(CONFIGURED, near)
        assertEquals("the bar did not move by the margin", CONFIGURED - AdaptiveThreshold.MARGIN, moved, 1e-9)
        assertTrue("the bar fell to the floor instead of moving by the margin: $moved", moved > AdaptiveThreshold.FLOOR)
    }

    @Test
    fun aLegacyRecordHoldingASentinelReadsBackWithoutItAndHealsOnTheNextWrite() {
        seed(
            "legacy",
            JSONObject()
                .put("attempts", 3)
                .put("hits", 2)
                .put("firstTry", 1)
                .put("best", 0.9)
                .put("scores", JSONArray().put(0.9).put(-1.0).put(0.9))
        )
        assertEquals("a legacy -1 was read back as a score", listOf(0.9, 0.9), record("legacy")!!.scores)

        attempt("legacy", 0.9, hit = true)

        val written = JSONObject(File(SharedStore.windowDir(context), "legacy.json").readText())
            .optJSONArray("path")!!.optJSONObject(0)!!.optJSONObject("record")!!.optJSONArray("scores")!!
        val values = (0 until written.length()).map { written.optDouble(it) }
        assertTrue("the sentinel is still in the file after a write: $values", values.none { it < 0.0 })
    }

    private companion object {
        /** The threshold a fresh teach is judged at, for the arithmetic in these tests. */
        const val CONFIGURED = 0.86
    }
}
