package com.fishbot

import com.fishbot.ui.Gates
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The count in front of a refusal: nothing for one shut gate, the list for two or more.
 */
class GatesTest {

    private fun gate(name: String, shut: Boolean) = Gates.Gate(name, shut)

    private val four = listOf(
        gate("الخدمة", true),
        gate("الظهور فوق التطبيقات", true),
        gate("الإشعارات", true),
        gate("توفير الطاقة", true)
    )

    @Test
    fun oneShutGateIsNotCounted() {
        // The refusal already names it and says where to fix it; a count of one would be noise on
        // every press.
        assertEquals("", Gates.summary(four.mapIndexed { i, g -> gate(g.name, i == 0) }))
        assertEquals("", Gates.summary(four.map { gate(it.name, false) }))
    }

    @Test
    fun allFourShutSaysFourInTheOrderTheyRun() {
        assertEquals(
            "مقفول 4: الخدمة، الظهور فوق التطبيقات، الإشعارات، توفير الطاقة — واحدة واحدة. ",
            Gates.summary(four)
        )
    }

    @Test
    fun twoShutNamesTheTwoThatAreLeft() {
        assertEquals(
            "مقفول 2: الإشعارات، توفير الطاقة — واحدة واحدة. ",
            Gates.summary(four.mapIndexed { i, g -> gate(g.name, i >= 2) })
        )
    }

    @Test
    fun theCountShrinksAsEachOneIsFixed() {
        assertEquals(
            "مقفول 3: الظهور فوق التطبيقات، الإشعارات، توفير الطاقة — واحدة واحدة. ",
            Gates.summary(four.mapIndexed { i, g -> gate(g.name, i >= 1) })
        )
    }
}
