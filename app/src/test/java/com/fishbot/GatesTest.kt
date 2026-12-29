package com.fishbot

import com.fishbot.ui.Gates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    /**
     * The notification gate's destination. The dialog is worth asking for once and no more: the
     * system stops drawing it after two denials, so the third ask is a press that opens nothing.
     */
    @Test
    fun aNotificationGateWithTheAskUnspentOpensTheDialog() {
        assertEquals(Gates.NotifyRoute.ASK, Gates.notifyRoute(34, granted = false, enabled = false, asked = false))
    }

    @Test
    fun aNotificationGatePastTheAskOpensTheAppsOwnPage() {
        // The launch ask already spent it: a dialog from here would be the silent denial.
        assertEquals(Gates.NotifyRoute.SETTINGS, Gates.notifyRoute(34, granted = false, enabled = false, asked = true))
        // Permission held and the app's own notifications off: the switch is on that page, not in a dialog.
        assertEquals(Gates.NotifyRoute.SETTINGS, Gates.notifyRoute(34, granted = true, enabled = false, asked = false))
        // Before Android 13 there is no dialog to ask for at all.
        assertEquals(Gates.NotifyRoute.SETTINGS, Gates.notifyRoute(30, granted = false, enabled = false, asked = false))
    }

    @Test
    fun anOpenNotificationGateHasNoDestination() {
        assertNull(Gates.notifyRoute(34, granted = true, enabled = true, asked = true))
    }

    /**
     * The warning gates: one press to open the screen, the next press is the run.
     *
     * Both said «البداية اتأجلت دوسة واحدة» and then refused every press, so the promised press never
     * came unless he granted something the gate itself calls optional.
     */
    @Test
    fun aWarningOpensItsScreenOnceAndThenLetsThePressThrough() {
        assertEquals(Gates.WarnRoute.OPEN, Gates.warnRoute(shut = true, asked = false))
        assertEquals(Gates.WarnRoute.RUN, Gates.warnRoute(shut = true, asked = true))
        assertNull("nothing to warn about", Gates.warnRoute(shut = false, asked = false))
        assertNull("open and already asked", Gates.warnRoute(shut = false, asked = true))
    }

    /**
     * A warning gate counts while it refuses, and stops counting once its press has been spent.
     *
     * The line in front of a refusal says how many gates are ahead and that they go one at a time. A
     * spent warning is not one of them: the next press walks past it.
     */
    @Test
    fun aSpentWarningIsNotCounted() {
        assertTrue("shut and not yet opened", Gates.warnCounts(shut = true, asked = false))
        assertFalse("the one press has been spent", Gates.warnCounts(shut = true, asked = true))
        assertFalse("open", Gates.warnCounts(shut = false, asked = false))
        assertFalse("open, and its press was spent before", Gates.warnCounts(shut = false, asked = true))
    }

    /**
     * The count names the service's own state, so it cannot call it shut in one breath and open in the
     * next: «مقفول 3: الخدمة ...» followed by «الخدمة مفتوحة بس مش واصلة» is one message arguing with
     * itself.
     */
    @Test
    fun theCountNamesTheServicesOwnState() {
        assertEquals("الخدمة", Gates.serviceName(connected = false, listed = false))
        assertEquals("الخدمة مش واصلة", Gates.serviceName(connected = false, listed = true))
        assertEquals("الخدمة", Gates.serviceName(connected = true, listed = false))
    }
}
