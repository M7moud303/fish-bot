package com.fishbot

import com.fishbot.record.LiveStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The bubble says which row it is recording, and a mode's three lines stay what they were.
 */
class LiveStatusHeaderTest {

    @Test
    fun aModeHeaderDoesNotChange() {
        assertEquals("● بسجّل دلوقتي", LiveStatus.header(true, false, ""))
        assertEquals("● بسجّل من غير صور — لمسات ووقت بس", LiveStatus.header(false, false, ""))
        assertEquals("● بسجّل لوحدي — ببدأ وأقف مع اللعبة", LiveStatus.header(true, true, ""))
    }

    @Test
    fun aRowHeaderNamesTheRow() {
        assertEquals("● بسجّل أحداث الأسبوع", LiveStatus.header(true, false, "أحداث الأسبوع"))
        assertEquals(
            "● بسجّل أحداث الأسبوع من غير صور — لمسات ووقت بس",
            LiveStatus.header(false, false, "أحداث الأسبوع")
        )
        assertEquals(
            "● بسجّل أحداث الأسبوع لوحدي — ببدأ وأقف مع اللعبة",
            LiveStatus.header(true, true, "أحداث الأسبوع")
        )
    }
}
