package com.fishbot

import com.fishbot.store.WindowNames
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The age line under a name, in words, including the screen that was never read.
 *
 * A tree that was never walked has no age: the reading was Long.MAX_VALUE, and divided down and narrowed to an Int
 * it printed «قبل -2047687697 ساعة». The caller happens to be guarded today, so the sentence has to be true on its
 * own - a function that depends on its caller's guard is a function that will one day be called without it.
 */
class WindowAgeWordsTest {

    @Test
    fun aScreenThatWasNeverReadSaysSo() {
        assertEquals("لسه مقريتش الشاشة", WindowNames.ageWords(-1L))
    }

    @Test
    fun theOrdinaryAgesReadAsTheyDid() {
        assertEquals("قبل ثواني", WindowNames.ageWords(30L))
        assertEquals("قبل دقيقتين", WindowNames.ageWords(120L))
        // Ninety minutes is an hour, and the Arabic count says one hour rather than «1 ساعة».
        assertEquals("قبل ساعة واحدة", WindowNames.ageWords(90L * 60L))
    }
}
