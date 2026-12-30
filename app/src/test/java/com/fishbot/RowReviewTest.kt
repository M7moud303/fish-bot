package com.fishbot

import com.fishbot.record.RowReview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The row review: what the ledger's own attempts say a step should do next.
 *
 * The ledger lines here are written in RunLedger.line's own shape, because the review reads the file
 * the app writes and a test with a tidier format would prove nothing about it.
 */
class RowReviewTest {

    private fun hit(step: String, score: Double, threshold: Double, event: String = "row", account: String = "") =
        "t=1 event=$event step=$step attempt=1 score=$score second=0.40 ratio=2.3 size=1.0 at=10,20 " +
            "threshold=$threshold waited=120 outcome=found frames=8 how=exact fps=30.0 screen=540x1200 cost=18" +
            if (account.isEmpty()) "" else " acct=$account"

    private fun miss(step: String, score: Double, threshold: Double, event: String = "row", account: String = "") =
        "t=2 event=$event step=$step attempt=1 score=$score second=0.30 ratio=1.4 size=1.0 at=11,21 " +
            "threshold=$threshold waited=9000 outcome=timeout frames=20 how=exact fps=30.0 screen=540x1200 cost=18" +
            if (account.isEmpty()) "" else " acct=$account"

    private fun ledger(vararg lines: String) = lines.joinToString("\n")

    @Test
    fun aDriftingStepIsToldToRaiseItsLineWithTheNumbers() {
        // Five real hits at 92%, two misses that reached 83%, the line at 82%. The sentence is the one
        // he reads on the card, numbers included, and it is the policy's own proposal.
        val text = ledger(
            *Array(5) { hit("step-a", 0.92, 0.82) },
            miss("step-a", 0.83, 0.82),
            miss("step-a", 0.81, 0.82)
        )
        val review = RowReview.of(text, "row", listOf("step-a")) { 0.82 }
        assertEquals(1, review.lines.size)
        val line = review.lines[0]
        assertEquals(RowReview.Kind.RAISE, line.kind)
        // The last clause - «مفيش زرار بيرفعه دلوقتي، والتعليم من جديد بيرجّعه زي ما هو» - was true until
        // cb97cd25 gave the proposal a writer and a button, and that commit took it out because it had
        // stopped being true. The numbers and the proposal are unchanged.
        assertEquals(
            "الحد محتاج يرفع من 82% لـ86% — أعلى miss 83%، أقل hit 92%.",
            line.sentence
        )
        assertNotNull(line.proposal)
        assertEquals(0.86, line.proposal!!.to, 1e-9)
        assertEquals(0.82, line.proposal!!.from, 1e-9)
        assertEquals(1, review.raises().size)
    }

    @Test
    fun aStepNoNumberCanSaveIsToldItsPictureHasToChange() {
        // Misses reaching as high as the hits: the policy refuses to invent a line, and the sentence
        // says what to do instead. The numbers go beside it, not inside it.
        val text = ledger(
            *Array(5) { hit("step-b", 0.85, 0.82) },
            miss("step-b", 0.85, 0.82),
            miss("step-b", 0.84, 0.82)
        )
        val review = RowReview.of(text, "row", listOf("step-b")) { 0.82 }
        val line = review.lines[0]
        assertEquals(RowReview.Kind.RECUT, line.kind)
        assertEquals("الصورة محتاجة تتغير — مفيش رقم يفصلهم", line.sentence)
        assertEquals("أعلى miss 85%، أقل hit 85%", line.evidence)
        assertNull(line.proposal)
        assertEquals(listOf("step-b"), review.recuts())
    }

    @Test
    fun aStepWithNoAttemptsGetsThePolicysSentenceAndNotAProposal() {
        // The empty case: the row has the step, the ledger has nothing about it. That is the policy's
        // "no measurements yet", and it is not an invitation to propose a number.
        val review = RowReview.of("", "row", listOf("step-c")) { 0.82 }
        val line = review.lines[0]
        assertEquals(RowReview.Kind.NOTHING, line.kind)
        assertEquals("مفيش قياسات لسه", line.sentence)
        assertNull(line.proposal)
        assertTrue(review.nothingToDo)
    }

    @Test
    fun anotherRowsAttemptsAreNotThisRowsEvidence() {
        // The same step id in two events is two steps. A review that read both would raise this row's
        // line on the other row's misses.
        val text = ledger(
            hit("step-d", 0.92, 0.82, event = "row"),
            *Array(3) { miss("step-d", 0.10, 0.82, event = "other-row") }
        )
        val review = RowReview.of(text, "row", listOf("step-d")) { 0.82 }
        assertEquals(1, review.attempts)
        assertEquals(RowReview.Kind.NOTHING, review.lines[0].kind)
    }

    @Test
    fun aStepWhoseThresholdTheReviewDoesNotKnowIsLeftAlone() {
        // No library threshold and no threshold on any line: judging against zero would propose a line
        // of 4% built on a number nobody measured.
        val text = ledger(*Array(5) { hit("step-e", 0.92, 0.0) }, miss("step-e", 0.83, 0.0))
        val review = RowReview.of(text, "row", listOf("step-e")) { 0.0 }
        val line = review.lines[0]
        assertEquals(RowReview.Kind.NOTHING, line.kind)
        assertEquals("الحد الحالي مش معروف للخطوة دي — مفيش اقتراح", line.sentence)
        assertNull(line.proposal)
    }

    @Test
    fun theAccountFilterRunsWhenTheLedgerSaysWhichAccountItWas() {
        // No line carries an account today, so the review says so rather than pretending it filtered.
        val withoutAccount = ledger(hit("step-f", 0.92, 0.82))
        assertFalse(RowReview.of(withoutAccount, "row", listOf("step-f")) { 0.82 }.accountScoped)

        // The moment a line carries one, the filter narrows to it - the same code, no change needed.
        val withAccount = ledger(
            hit("step-f", 0.92, 0.82, account = "main"),
            *Array(5) { hit("step-f", 0.92, 0.82, account = "alt") },
            miss("step-f", 0.90, 0.82, account = "alt")
        )
        val main = RowReview.of(withAccount, "row", listOf("step-f"), account = "main") { 0.82 }
        assertTrue(main.accountScoped)
        assertEquals(1, main.attempts)
        assertEquals(RowReview.Kind.NOTHING, main.lines[0].kind)

        val alt = RowReview.of(withAccount, "row", listOf("step-f"), account = "alt") { 0.82 }
        assertEquals(6, alt.attempts)
    }
}
