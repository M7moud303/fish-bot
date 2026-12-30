package com.fishbot

import com.fishbot.record.ScanLine
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * The scan's own line, which is the only thing a log from his phone can be read for on this question: was
 * the event found at its picture's size, or on a guessed one.
 *
 * The two rules that can be wrong without anything failing are held here - what counts as "its own size",
 * and the decimal mark, which the phone's own locale would otherwise turn into «٢٫٠٠».
 */
class ScanLineTest {

    @Test
    fun aPictureFoundAtItsOwnSizeCarriesNoMark() {
        assertEquals("صيد", ScanLine.of(listOf("صيد" to 1f)))
        // A scale that is the picture's own within a rounding is still its own, not a guess.
        assertEquals("صيد", ScanLine.of(listOf("صيد" to 1.004f)))
        assertEquals("صيد", ScanLine.of(listOf("صيد" to 0.997f)))
    }

    @Test
    fun aGuessedSizeIsOnTheLineWithTwoDecimals() {
        assertEquals("برج (×2.00)", ScanLine.of(listOf("برج" to 2f)))
        assertEquals("برج (×0.50)", ScanLine.of(listOf("برج" to 0.5f)))
        // Outside the tolerance, and it is a guess: 0.98 is a size the ladder tried.
        assertEquals("برج (×0.98)", ScanLine.of(listOf("برج" to 0.98f)))
    }

    @Test
    fun twoMembersAreOneLineAndTheMarksStayOnTheirOwnMember() {
        assertEquals(
            "صيد, برج (×2.00)",
            ScanLine.of(listOf("صيد" to 1f, "برج" to 2f))
        )
    }

    @Test
    fun anArabicPhoneStillGetsADotAndWesternDigits() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            assertEquals("برج (×2.00)", ScanLine.of(listOf("برج" to 2f)))
        } finally {
            Locale.setDefault(before)
        }
    }
}
