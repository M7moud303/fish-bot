package com.fishbot

import com.fishbot.safety.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a refused start says.
 *
 * The check refuses the run, and the refusal is one line on a page: if that line does not name the
 * assertion that failed, he has a press that did nothing and a sentence that accuses the app. This holds
 * the three parts the line has to carry, and the one shape it must never take - an empty slot after a
 * dash, which accuses without saying of what.
 */
class SafetyRefusalLineTest {

    @Test
    fun theLineNamesTheAssertionThatFailed() {
        val line = SafetyCheck.refusalLine("", listOf("bubble بتاخد الفوكس", "panel بتاخد الفوكس"))
        assertTrue(line, line.contains("bubble بتاخد الفوكس"))
        // The first failure, and only the first: the rest are in the log the line points at.
        assertFalse(line, line.contains("panel بتاخد الفوكس"))
    }

    @Test
    fun theLineSaysTheRunDidNotStartAndWhereTheLogIs() {
        val line = SafetyCheck.refusalLine("", listOf("marker بتاخد الفوكس"))
        assertTrue(line, line.contains("التشغيل ما بدأش"))
        assertTrue(line, line.contains("شارك سجل التشغيل"))
    }

    @Test
    fun anEmptyFailureListAccusesNobodyInParticularAndSaysSo() {
        val line = SafetyCheck.refusalLine("", emptyList())
        assertEquals("فحص الأمان مش عدّى · التشغيل ما بدأش · ابعتلي السجل من «متقدم» ← «شارك سجل التشغيل»", line)
        // A blank first failure is the same hole as no failure at all.
        assertEquals(line, SafetyCheck.refusalLine("", listOf("   ")))
    }

    @Test
    fun aSafeModeReasonComesFirstAndAPlainRefusalDoesNotClaimOne() {
        val reason = "البوت وقف مرتين من غير ما تطلبه"
        val withReason = SafetyCheck.refusalLine(reason, listOf("marker بتاخد الفوكس"))
        assertTrue(withReason, withReason.startsWith(reason))
        // A plain failed check is not a bot that stopped twice, and the line must not say it was.
        val plain = SafetyCheck.refusalLine("", listOf("marker بتاخد الفوكس"))
        assertFalse(plain, plain.contains("وقف مرتين"))
    }

    @Test
    fun theBuildGoesOnTheEndAndOnlyWhenThereIsOne() {
        val line = SafetyCheck.refusalLine("", listOf("marker بتاخد الفوكس"), "0.6(1753)")
        assertTrue(line, line.endsWith(" · بناء 0.6(1753)"))
        // Both doors pass it - the gate he presses and the service's own refusal - so the build is in the sentence he
        // screenshots. Only a caller that has no build to name leaves it out.
        val withoutBuild = SafetyCheck.refusalLine("", listOf("marker بتاخد الفوكس"))
        assertFalse(withoutBuild, withoutBuild.contains("بناء"))
    }

    @Test
    fun aSafeModeRefusalIsNotAFailedCheck() {
        val line = SafetyCheck.safeModeRefusalLine(
            "البوت وقف مرتين من غير ما تطلبه — وده كان كراش في التطبيق نفسه",
            "الخدمة رجعت لوحدها مرتين",
            "0.6(1753)"
        )
        // What safe mode has to say, then why it was armed, then the same three facts every refusal ends with.
        assertTrue(line, line.startsWith("البوت وقف مرتين من غير ما تطلبه"))
        assertTrue(line, line.contains("الوضع الآمن شغال — الخدمة رجعت لوحدها مرتين"))
        assertTrue(line, line.contains("التشغيل ما بدأش"))
        assertTrue(line, line.contains("شارك سجل التشغيل"))
        assertTrue(line, line.endsWith("بناء 0.6(1753)"))
        // Safe mode armed by crashes is not a check that failed, and the line must not say one did.
        assertFalse(line, line.contains("فحص الأمان مش عدّى"))
    }
}
