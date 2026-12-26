package com.fishbot

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.fishbot.capture.CaptureService
import com.fishbot.safety.SafetyGuard
import com.fishbot.safety.TapGate
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The stop action, on a device, through the service the notification drives.
 *
 * This is the one control he uses to take the phone back, and until now nothing pressed it: the
 * Robolectric test next door proves the branch in `onStartCommand`, and this proves it on a real
 * service that the platform created and tore down. What it cannot prove without a MediaProjection
 * grant is a full run; what it does prove is that a stop arriving at a live service closes the gate,
 * leaves no run armed, and that a service which would refuse to start still answers a stop.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class CaptureServiceStopTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        SafetyGuard.exitSafeMode(context)
        // A run is live: the gate is open, so "stopped" and "still open" cannot be confused.
        TapGate.monitorOnly = false
        TapGate.runActive = true
    }

    @After
    fun tearDown() {
        TapGate.close("test")
        SafetyGuard.exitSafeMode(context)
        context.stopService(Intent(context, CaptureService::class.java))
    }

    private fun stopIntent() =
        Intent(context, CaptureService::class.java).setAction(CaptureService.ACTION_STOP)

    @Test
    fun theStopActionClosesTheGateAndLeavesNoRunArmed() {
        // minSdk 26, so the platform call is the one to use: no extra dependency for one line.
        context.startForegroundService(stopIntent())

        // The service is created and told to stop on the same main thread turn; a short settle is
        // the only wait, and it is bounded.
        val deadline = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < deadline && TapGate.runActive) {
            Thread.sleep(25)
        }

        assertFalse("a stop must leave no run armed", TapGate.runActive)
        assertTrue("a stop must leave the gate refusing every touch", TapGate.monitorOnly)
    }

    @Test
    fun aStopIsAnsweredOnAServiceThatWouldRefuseToStart() {
        SafetyGuard.enterSafeMode(context, "instrumented test")
        TapGate.monitorOnly = false
        TapGate.runActive = true

        // minSdk 26, so the platform call is the one to use: no extra dependency for one line.
        context.startForegroundService(stopIntent())

        val deadline = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < deadline && TapGate.runActive) {
            Thread.sleep(25)
        }

        assertFalse("safe mode must not swallow the stop", TapGate.runActive)
        assertTrue(TapGate.monitorOnly)
        assertTrue("safe mode stays on: only he clears it", SafetyGuard.safeMode(context))
    }
}
