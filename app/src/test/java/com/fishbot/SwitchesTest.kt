package com.fishbot

import android.content.Context
import com.fishbot.capture.BubbleControl
import com.fishbot.record.AutoRecord
import com.fishbot.record.FlowPrefs
import com.fishbot.store.BotConfigLoader
import com.fishbot.ui.Say
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * One test per switch: flip it, and the stored value the behaviour reads changes with it.
 *
 * These are the cheap half of the proof - that each switch is a stored source and that flipping it
 * flips the thing the rest of the app reads. The source invariants at the bottom are the other half:
 * they fail if anyone adds a second writer, which is how the switches came to be decorative.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SwitchesTest {

    private val ctx: Context = RuntimeEnvironment.getApplication()

    @Test
    fun theNotificationsSwitchStopsTheAppTalking() {
        Say.set(ctx, false)
        assertFalse("with the switch off the app must not talk", Say.enabled(ctx))
        Say.set(ctx, true)
        assertTrue("with it on it may", Say.enabled(ctx))
    }

    @Test
    fun theOverlaySwitchIsTheAppsOwnChoiceAndCanBeOffWithThePermissionGranted() {
        BubbleControl.setOverlay(ctx, false)
        assertFalse("off is stored even when the permission is there", BubbleControl.overlayOn(ctx))
        // Turning it on needs the system permission, and Robolectric has not granted it: the switch
        // refuses rather than storing an on it cannot honour.
        assertFalse("on is refused without the permission", BubbleControl.setOverlay(ctx, true))
        assertFalse("and it is not stored as on", BubbleControl.overlayOn(ctx))
    }

    @Test
    fun monitorOnlyIsOneStoredValue() {
        FlowPrefs.setMonitorOnly(ctx, false)
        assertFalse("off is stored", FlowPrefs.monitorOnly(ctx))
        FlowPrefs.setMonitorOnly(ctx, true)
        assertTrue("on is stored", FlowPrefs.monitorOnly(ctx))
    }

    @Test
    fun theAutoRecordSwitchIsStored() {
        AutoRecord.setAutoEnabled(ctx, false)
        assertFalse(AutoRecord.autoEnabled(ctx))
        AutoRecord.setAutoEnabled(ctx, true)
        assertTrue(AutoRecord.autoEnabled(ctx))
    }

    @Test
    fun theAutopilotSwitchIsStored() {
        BotConfigLoader.setAutopilot(ctx, false)
        assertFalse(BotConfigLoader.load(ctx).autopilot)
        BotConfigLoader.setAutopilot(ctx, true)
        assertTrue(BotConfigLoader.load(ctx).autopilot)
    }

    /**
     * The autopilot is written in one place: the cell. Two calls, both inside the cell's tap - the
     * runtime flag and the config. Anything else that sets it is a second writer, and a second
     * writer is what let a hand-started run arm the automatic path.
     */
    @Test
    fun theAutopilotHasOneWriter() {
        val source = File("src/main/java/com/fishbot/ui/HomeActivity.kt").readText()
        val calls = Regex("setAutopilot\\(").findAll(source).count()
        assertEquals("the cell's runtime and config writes, and nothing else", 2, calls)
        // The next cell on the row, not the one that used to follow it: the auto-teach cell is off the bar, and
        // bounding the slice with a label that is no longer there made it the rest of the file.
        val cell = source.substringAfter("\"أوتوبايليت\"").substringBefore("\"مراقبة فقط\"")
        assertEquals("both writes sit in the cell's own tap", 2, Regex("setAutopilot\\(").findAll(cell).count())
    }

    /**
     * «مراقبة فقط» has one control.
     *
     * This used to read EventsSection.kt as text and assert it did not write the switch. That file was
     * the old event page and nothing constructed it: the assertion was about a page no code path
     * reached. The file is gone, and the count below is the whole rule now - one writer, in the cell.
     */
    @Test
    fun theMonitorOnlySwitchHasOneWriter() {
        val home = File("src/main/java/com/fishbot/ui/HomeActivity.kt").readText()
        assertEquals(
            "the cell is the only writer",
            1,
            Regex("setMonitorOnly\\(").findAll(home).count()
        )
    }

    /** The overlay switch is the app's choice; the permission is read, never written as a choice. */
    @Test
    fun theOverlayChoiceHasOneWriter() {
        val home = File("src/main/java/com/fishbot/ui/HomeActivity.kt").readText()
        assertEquals(1, Regex("setOverlay\\(").findAll(home).count())
    }

    /**
     * The bubble's three gates, in order, and the press that used to be a dead end.
     *
     * With the accessibility service on and the overlay permission granted, the app's own «فوق
     * التطبيقات» switch was still a refusal: the press opened the system's overlay page for a
     * permission that was already granted, and nothing on the phone could turn the bubble back on. The
     * press now turns that switch on with the bubble, and the page says so.
     */
    @Test
    fun theBubblePressTurnsTheAppsOwnOverlaySwitchBackOnInsteadOfAskingTheSystemAgain() {
        assertEquals(BubbleControl.State.NEEDS_ACCESSIBILITY, BubbleControl.wantedFor(false, true, true))
        assertEquals(BubbleControl.State.NEEDS_OVERLAY, BubbleControl.wantedFor(true, false, true))
        assertEquals(BubbleControl.State.ON_AND_OVERLAY, BubbleControl.wantedFor(true, true, false))
        assertEquals(BubbleControl.State.ON, BubbleControl.wantedFor(true, true, true))
    }

    /**
     * The enabled-services list is read in both forms Android writes.
     *
     * flattenToString keeps the whole class, and the short form keeps the sub-package too
     * («com.fishbot/.capture.FishAccessibilityService»). The check used to build the short form out of
     * the simple name - a string no phone writes - so on a phone that stores the short form the app read
     * an enabled service as off, and the bubble and the row that opens it disagreed about the same thing.
     */
    @Test
    fun theEnabledServicesListIsReadInBothForms() {
        assertTrue(BubbleControl.names(ctx, "com.fishbot/com.fishbot.capture.FishAccessibilityService"))
        assertTrue(BubbleControl.names(ctx, "com.fishbot/.capture.FishAccessibilityService"))
        assertFalse(
            "the simple name is not the short form",
            BubbleControl.names(ctx, "com.fishbot/.FishAccessibilityService")
        )
        assertFalse(BubbleControl.names(ctx, "com.other/.capture.FishAccessibilityService"))
        assertFalse("an empty entry is not this service", BubbleControl.names(ctx, ""))
    }
}
