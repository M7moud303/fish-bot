package com.fishbot

import com.fishbot.record.EventNames
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The number a new teach gets.
 *
 * The defect this replaces: the number was the count plus one, so deleting a middle event made the next
 * teach reuse a live name - and the store keys an event's shared copy by its name.
 */
class EventNamesTest {

    @Test
    fun theGapInTheMiddleIsReused() {
        assertEquals(3, EventNames.nextNumber(listOf("حدث 1", "حدث 2", "حدث 4", "حدث 5")))
    }

    @Test
    fun aFullRunContinuesAfterTheLast() {
        assertEquals(3, EventNames.nextNumber(listOf("حدث 1", "حدث 2")))
    }

    @Test
    fun theFirstEventIsOne() {
        assertEquals(1, EventNames.nextNumber(emptyList()))
    }

    @Test
    fun aNameHeTypedHimselfDoesNotBlockANumber() {
        assertEquals(1, EventNames.nextNumber(listOf("اسم يدوي")))
        assertEquals(2, EventNames.nextNumber(listOf("اسم يدوي", "حدث 1")))
    }

    @Test
    fun theNumberIsReadOnlyFromTheGeneratedShape() {
        assertEquals(7, EventNames.number("حدث 7"))
        assertEquals(null, EventNames.number("حدث"))
        assertEquals(null, EventNames.number("حدثك"))
        assertEquals(null, EventNames.number("اسم يدوي"))
    }
}
