package com.fishbot

import com.fishbot.ui.Gates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one start button: the judgement in one place, and it names what is missing instead of leaving
 * him to read six switches as a checklist.
 *
 * Every gate the press can meet is in the verdict, in the order the gates run, so the button never
 * promises a start it cannot make. The fresh-install case is the one that matters: four gates shut and
 * four presses, each naming the next.
 */
class StartButtonTest {

    /** Everything open and one event taught: the state the button is supposed to start from. */
    private fun ready() = Gates.StartState(
        running = false,
        serviceUp = true,
        serviceListed = false,
        overlay = true,
        notifications = true,
        batteryFree = true,
        safeMode = false,
        rows = 3
    )

    @Test
    fun withNothingInTheWayItStarts() {
        val b = Gates.startButton(ready())
        assertEquals("ابدأ", b.title)
        assertEquals(Gates.Opens.START, b.opens)
    }

    @Test
    fun aSafetyCheckThatDoesNotPassIsNamedAndOpensNothing() {
        // The check runs on every press since 22f5e070, so a build whose check fails refuses the start wherever he
        // is - and the button had a branch for every other gate and none for this one: the page showed the same
        // «ابدأ», the press was refused, and the toast naming the assertion faded with the page saying nothing.
        val b = Gates.startButton(ready().copy(safetyFailed = true))
        assertEquals("ابدأ", b.title)
        // No screen: this refusal answers the press with a sentence, it does not open one.
        assertEquals(Gates.Opens.START, b.opens)
        assertTrue("the line names the check", b.subtitle.contains("فحص الأمان"))
        assertTrue("and points at the log the toast names", b.subtitle.contains("السجل"))
    }

    @Test
    fun aShutServiceIsNamedAndItsPressOpensIt() {
        val b = Gates.startButton(ready().copy(serviceUp = false))
        assertEquals("ابدأ", b.title)
        assertEquals(Gates.Opens.SERVICE, b.opens)
        assertEquals(true, b.subtitle.contains("الخدمة"))
    }

    @Test
    fun aListedServiceThatIsNotConnectedSaysSoAndOpensTheSameScreen() {
        // The system's list says on, the app has no connection: the row in «متقدم» reads «مفتوحة»,
        // so a button saying «مقفولة» would be the page contradicting itself.
        val b = Gates.startButton(ready().copy(serviceUp = false, serviceListed = true))
        assertEquals(Gates.Opens.SERVICE, b.opens)
        assertEquals(true, b.subtitle.contains("مش واصلة"))
    }

    @Test
    fun theOverlayIsNamedAndItsPressOpensIt() {
        // It costs the bubble, not the run, and the gate still refuses one press: the button has to
        // name it or the press opens a system screen the button never mentioned.
        val b = Gates.startButton(ready().copy(overlay = false))
        assertEquals("ابدأ", b.title)
        assertEquals(Gates.Opens.OVERLAY, b.opens)
        assertEquals(true, b.subtitle.contains("الظهور"))
    }

    @Test
    fun notificationsComeAfterTheOverlay() {
        // Both shut: the button names the one a press would actually open, in the gates' own order.
        val both = Gates.startButton(ready().copy(overlay = false, notifications = false))
        assertEquals(Gates.Opens.OVERLAY, both.opens)
        val onlyNotifications = Gates.startButton(ready().copy(notifications = false))
        assertEquals(Gates.Opens.NOTIFICATIONS, onlyNotifications.opens)
        assertEquals(true, onlyNotifications.subtitle.contains("الإشعارات"))
    }

    @Test
    fun theBatteryComesAfterTheNotifications() {
        val both = Gates.startButton(ready().copy(notifications = false, batteryFree = false))
        assertEquals(Gates.Opens.NOTIFICATIONS, both.opens)
        val onlyBattery = Gates.startButton(ready().copy(batteryFree = false))
        assertEquals(Gates.Opens.BATTERY, onlyBattery.opens)
        assertEquals(true, onlyBattery.subtitle.contains("توفير الطاقة"))
    }

    @Test
    fun aFreshInstallNamesEveryGateInTheOrderTheGatesRun() {
        // The press after each fix names the next gate and nothing skips ahead: this is the walk the
        // button exists to make visible.
        val order = listOf(
            Gates.Opens.SERVICE,
            Gates.Opens.OVERLAY,
            Gates.Opens.NOTIFICATIONS,
            Gates.Opens.BATTERY
        )
        val states = listOf(
            ready().copy(serviceUp = false, overlay = false, notifications = false, batteryFree = false),
            ready().copy(overlay = false, notifications = false, batteryFree = false),
            ready().copy(notifications = false, batteryFree = false),
            ready().copy(batteryFree = false)
        )
        assertEquals(order, states.map { Gates.startButton(it).opens })
    }

    @Test
    fun withNothingTaughtThePressIsTheTeach() {
        val b = Gates.startButton(ready().copy(rows = 0))
        assertEquals(Gates.Opens.TEACH, b.opens)
        assertEquals("سجّل حدث الأول", b.title)
    }

    @Test
    fun rowsThatCouldNotBeReadAreNotAnEmptyStore() {
        // A failed read is the third state: not "nothing taught" and not "ready". The press is refused with the same
        // sentence (startCaptureChecked), and it never opens the teach over rows that are on disk.
        val b = Gates.startButton(ready().copy(rows = 0, rowsUnreadable = true))
        assertEquals("ابدأ", b.title)
        assertEquals("الأحداث مش مقروءة — اقفل الصفحة وافتحها تاني", b.subtitle)
        // And it is asked before the rows gate, so an empty list cannot turn it back into the teach press.
        assertEquals(Gates.Opens.START, b.opens)
    }

    @Test
    fun rowsThatExistButCannotBeEnteredAreTheTeachPress() {
        // A row with nothing taught is a name and no path, and a benched row is one the queue drops:
        // neither will play anything, so the button must not promise that the run starts. The press
        // opens the teach instead.
        val b = Gates.startButton(ready().copy(rows = 2, taught = 0))
        assertEquals(Gates.Opens.TEACH, b.opens)
        assertEquals("علّم حدث", b.title)
        assertEquals(true, b.subtitle.contains("محتاجة مسار"))
    }

    @Test
    fun theTeachSentenceNamesTheRowThePressOpens() {
        // The sentence and the press were written apart and disagreed: the button could say «الأحداث دي
        // موقوفة — افتح الحدث واعتمده» while the press opened a row with nothing on it and no «اعتمده».
        // Both read Gates.teachTarget now, and this walks the shapes that reach the press.
        val shapes = listOf(
            listOf(Gates.TeachRow("empty", false, false, false)),
            listOf(Gates.TeachRow("play", false, true, false)),
            listOf(Gates.TeachRow("benched", true, true, true)),
            listOf(Gates.TeachRow("benched", true, true, true), Gates.TeachRow("empty", false, false, false)),
            listOf(Gates.TeachRow("benched", true, true, true), Gates.TeachRow("play", false, true, false))
        )
        for (rows in shapes) {
            val target = Gates.teachTarget(rows)
            val b = Gates.startButton(
                ready().copy(rows = rows.size, taught = 0, teachBenched = target?.benched == true)
            )
            assertEquals(Gates.Opens.TEACH, b.opens)
            assertEquals("target=$target", if (target?.benched == true) "افتح الحدث" else "علّم حدث", b.title)
        }
    }

    @Test
    fun withNothingTaughtTheBatteryWaitsItsTurn() {
        // A fresh install with power saving on and nothing taught: the press must open the recorder,
        // not the battery screen. Nothing taught stops the run from starting; the battery only
        // threatens to cut one short, so it is named after the thing that is actually missing.
        val b = Gates.startButton(ready().copy(rows = 0, batteryFree = false))
        assertEquals(Gates.Opens.TEACH, b.opens)
        assertEquals("سجّل حدث الأول", b.title)
        // And safe mode still comes first: it is the one gate a press can clear by itself.
        assertEquals(
            Gates.Opens.SAFETY,
            Gates.startButton(ready().copy(rows = 0, batteryFree = false, safeMode = true)).opens
        )
    }

    /**
     * And the button follows the gate: a spent warning no longer promises to open a screen.
     */
    @Test
    fun aSpentWarningTellsHimTheRunStartsInsteadOfPromisingAScreen() {
        val unasked = ready().copy(overlay = false, overlayAsked = false)
        assertEquals(Gates.Opens.OVERLAY, Gates.startButton(unasked).opens)
        val spent = ready().copy(overlay = false, overlayAsked = true)
        assertEquals(Gates.Opens.START, Gates.startButton(spent).opens)
        assertEquals(true, Gates.startButton(spent).subtitle.contains("الإيقاف من الإشعار"))

        val batteryUnasked = ready().copy(batteryFree = false, batteryAsked = false)
        assertEquals(Gates.Opens.BATTERY, Gates.startButton(batteryUnasked).opens)
        val batterySpent = ready().copy(batteryFree = false, batteryAsked = true)
        assertEquals(Gates.Opens.START, Gates.startButton(batterySpent).opens)

        // Permitted: neither line appears whatever the flags say.
        assertEquals(Gates.Opens.START, Gates.startButton(ready().copy(overlayAsked = true)).opens)
    }

    @Test
    fun aSpentOverlayDoesNotHideTheNotificationGate() {
        // The gates ask the overlay block and then the notification route, and both notification
        // branches refuse and open a screen. A button that named the notification as the stop control
        // while the notification was the thing that was off sent him to a screen it said would not come.
        val both = ready().copy(overlay = false, overlayAsked = true, notifications = false)
        assertEquals(Gates.Opens.NOTIFICATIONS, Gates.startButton(both).opens)
        assertEquals(true, Gates.startButton(both).subtitle.contains("الإشعارات"))
        // And the unasked overlay still comes first: that press really does open the overlay page.
        val unasked = ready().copy(overlay = false, overlayAsked = false, notifications = false)
        assertEquals(Gates.Opens.OVERLAY, Gates.startButton(unasked).opens)
    }

    @Test
    fun aPausedCaptureIsRefusedByTheStartFunnelNotByThisButton() {
        // A paused capture is a running one - CaptureService.pause refuses unless a session is live - so the button's
        // first branch is «إيقاف» and a pause gate here could never be drawn: the state a paused phone is in reads
        // STOP, and the press that follows stops the session, which is what its name says. The refusal that matters
        // is in startGates, the funnel every row and mode start passes through, and this pins both halves.
        assertEquals(Gates.Opens.STOP, Gates.startButton(ready().copy(running = true)).opens)
        assertEquals(Gates.PAUSED_START_LINE, Gates.pausedStartLine(paused = true))
        assertNull(Gates.pausedStartLine(paused = false))
        assertTrue("the line does not name the switch", Gates.PAUSED_START_LINE.contains("تسجيل الصور"))
    }

    @Test
    fun aSpentWarningDoesNotOutrankAGateThatStillRefuses() {
        // The press that declines the bubble spends its one warning, so this is the ordinary state of a
        // phone without the overlay permission - and the line under it promised a start over safe mode, an
        // empty store, an account nobody identified and a shut autopilot. The press then walked past them:
        // the verdict is read again after the gates, and a START verdict starts the session.
        val spent = ready().copy(overlay = false, overlayAsked = true)
        assertEquals(Gates.Opens.SAFETY, Gates.startButton(spent.copy(safeMode = true)).opens)
        assertEquals(Gates.Opens.TEACH, Gates.startButton(spent.copy(rows = 0, taught = 0)).opens)
        assertEquals(Gates.Opens.ACCOUNT, Gates.startButton(spent.copy(accountKnown = false)).opens)
        assertEquals(Gates.Opens.AUTOPILOT, Gates.startButton(spent.copy(autopilot = false)).opens)
        // The battery's spent line is the same shape and the same rule.
        val battery = ready().copy(batteryFree = false, batteryAsked = true)
        assertEquals(Gates.Opens.ACCOUNT, Gates.startButton(battery.copy(accountKnown = false)).opens)
        // And with nothing refusing, the line is still the one the gate prints on that press.
        assertEquals(Gates.Opens.START, Gates.startButton(spent).opens)
        assertTrue(Gates.startButton(spent).subtitle.contains("الإيقاف من الإشعار"))
    }

    @Test
    fun aLiveSessionIsStoppedByTheSameButton() {
        val b = Gates.startButton(ready().copy(running = true))
        assertEquals("إيقاف", b.title)
        assertEquals(Gates.Opens.STOP, b.opens)
    }

    @Test
    fun safeModeIsNamedAndItsPressIsTheCheck() {
        val shut = ready().copy(safeMode = true)
        val b = Gates.startButton(shut)
        assertEquals(Gates.Opens.SAFETY, b.opens)
        assertEquals(true, b.subtitle.contains("الوضع الآمن"))
        // Safe mode comes before the battery warning: a run that cannot start is not a run that may
        // be cut short.
        val both = ready().copy(safeMode = true, batteryFree = false)
        assertEquals(Gates.Opens.SAFETY, Gates.startButton(both).opens)
    }

    @Test
    fun anUnknownAccountIsNamedAndItsPressOpensTheAccountPage() {
        // The session refuses to play without it and stops before its first press, and switching account clears
        // it - so every other gate open, the card used to read «ابدأ» and the press started a run that stopped a
        // second later.
        val b = Gates.startButton(ready().copy(accountKnown = false))
        assertEquals("ابدأ", b.title)
        assertEquals(Gates.Opens.ACCOUNT, b.opens)
        assertTrue("the line names the account", b.subtitle.contains("الحساب مش معروف"))
        assertTrue("and says what the press does", b.subtitle.contains("صفحة الحساب"))
    }

    @Test
    fun aKnownAccountIsNotABlocker() {
        // The default and the ready state: nothing is said about the account when it is known.
        assertFalse(Gates.startButton(ready()).subtitle.contains("الحساب"))
    }
}
