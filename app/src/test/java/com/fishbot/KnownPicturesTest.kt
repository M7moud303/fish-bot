package com.fishbot

import com.fishbot.record.FlowEvent
import com.fishbot.record.FlowStep
import com.fishbot.record.StepAction
import com.fishbot.record.StepFallback
import com.fishbot.record.knownLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The census order, without a runner or a screen: eleven rows of three pictures and the cap at 30.
 *
 * This is the state his phone is in while he teaches - a session is more than ten rows - and in flow order the
 * running row's pictures were the ones the cap dropped, so a step that timed out on the row he was on was
 * answered with UNKNOWN_SCREEN and the rest of the queue was thrown away.
 */
class KnownPicturesTest {

    private fun step(id: String, image: String) = FlowStep(
        id = id,
        image = image,
        action = StepAction.TAP,
        timeoutMs = 1000L,
        fallback = StepFallback.SKIP
    )

    private fun event(n: Int) = FlowEvent(
        id = "e$n",
        name = "حدث $n",
        entry = "entry-$n.png",
        steps = (1..3).map { step("s$it", "e$n-s$it.png") }
    )

    private val rows = (1..11).map { event(it) }

    @Test
    fun `the running row's pictures survive the cap`() {
        val last = rows.last()
        val labels = knownLabels(rows, last, 30)
        assertEquals(30, labels.size)
        val paths = labels.map { it.first }
        assertTrue("entry of the running row", paths.contains(last.entry))
        assertTrue("every step of the running row", last.steps.all { paths.contains(it.image) })
    }

    @Test
    fun `the running row comes first, so the cap cannot reach it`() {
        val last = rows.last()
        val labels = knownLabels(rows, last, 4)
        assertEquals(4, labels.size)
        assertEquals(listOf(last.entry, "e11-s1.png", "e11-s2.png", "e11-s3.png"), labels.map { it.first })
    }

    @Test
    fun `a row that is not in the flow is still looked for first`() {
        val stranger = event(99)
        val labels = knownLabels(rows, stranger, 4)
        assertEquals(listOf("entry-99.png", "e99-s1.png", "e99-s2.png", "e99-s3.png"), labels.map { it.first })
    }

    @Test
    fun `the event's name labels its entry, the step id labels its picture`() {
        val labels = knownLabels(rows, rows.first(), 30)
        assertEquals("حدث 1", labels.first().second)
        assertEquals("حدث 1 / s1", labels[1].second)
    }

    @Test
    fun `with no running row the order is the flow's own`() {
        val labels = knownLabels(rows, null, 3)
        assertEquals(listOf("entry-1.png", "e1-s1.png", "e1-s2.png"), labels.map { it.first })
    }
}
