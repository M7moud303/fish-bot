package com.fishbot

import com.fishbot.ui.SharedStepLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * When the library lines are drawn.
 *
 * A step of its own says nothing about the library; a step shared with one other row says how many, and a
 * repair from a shared step has to say that it stays on this row.
 */
class SharedStepLineTest {

    @Test
    fun oneRowOrNoneSaysNothing() {
        assertNull(SharedStepLine.uses("lib-1", 1))
        assertNull(SharedStepLine.uses("lib-1", 0))
    }

    @Test
    fun fiveRowsSaysIt() {
        assertEquals("خطوة من المكتبة — مستخدمة في 5 صفوف", SharedStepLine.uses("lib-1", 5))
    }

    @Test
    fun twoRowsTakesTheDual() {
        assertEquals("خطوة من المكتبة — مستخدمة في صفين", SharedStepLine.uses("lib-1", 2))
    }

    @Test
    fun anEmptyRefSaysNothing() {
        assertNull(SharedStepLine.uses("", 5))
        assertNull(SharedStepLine.uses(null, 5))
        assertNull(SharedStepLine.repair(""))
        assertNull(SharedStepLine.repair(null))
    }

    @Test
    fun aSharedStepSaysTheRepairStaysHere() {
        assertEquals(
            "التصليح ده للصف ده بس — الصفوف التانية لسه على الصورة القديمة",
            SharedStepLine.repair("lib-1")
        )
    }
}
