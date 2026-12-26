package com.fishbot

import com.fishbot.ui.NavTrace
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Installing the trace turns it on.
 *
 * It never did: `enabled` was introduced with the trace and nothing ever set it, so every record was
 * a no-op on the phone and the "سجل الحركة" export wrote an empty file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavTraceInstallTest {

    @After
    fun off() {
        NavTrace.enabled = false
    }

    @Test
    fun installEnablesTheTrace() {
        NavTrace.install(RuntimeEnvironment.getApplication())
        assertTrue("the log he exports is only as good as the records behind it", NavTrace.enabled)
    }
}
