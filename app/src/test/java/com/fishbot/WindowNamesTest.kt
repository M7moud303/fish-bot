package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The names he is offered are the ones the app read off the last screen, nothing invented, and an
 * old or unrelated read is not offered as if it were the screen in front of him.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WindowNamesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        TreeSnapshot.clear()
    }

    @After
    fun tearDown() = TreeSnapshot.clear()

    private fun node(text: String) = TreeSnapshot.Node(text, "0,0 10x10", false, "TextView")

    @Test
    fun nothingReadMeansNothingOffered() {
        assertTrue(WindowNames.recent(context).isEmpty())
    }

    @Test
    fun theNamesAreTheOnesOnTheScreenInOrder() {
        TreeSnapshot.seedForTest(
            AutoRecord.gamePackage(context),
            listOf(
                node("مصفوفة الخفافيش"),
                node("الصيد بالرمح تحت الماء"),
                node("مصفوفة الخفافيش"),
                node("x"),
                node("اسم طويل جدا جدا جدا جدا جدا جدا جدا جدا جدا جدا جدا")
            )
        )
        assertEquals(
            listOf("مصفوفة الخفافيش", "الصيد بالرمح تحت الماء"),
            WindowNames.recent(context)
        )
    }

    @Test
    fun anOldReadIsNotOffered() {
        TreeSnapshot.seedForTest(
            AutoRecord.gamePackage(context),
            listOf(node("مصفوفة الخفافيش")),
            // Relative to now, not a pinned instant: this test is about a read being too old, so
            // its age is the subject. Pinning it made the read land in the future and the test
            // failed for the right reason - it is not a picture, so it does not need a fixed clock.
            at = System.currentTimeMillis() - 10 * 60_000L,
            // Both clocks: WindowNames reads the age off the monotonic one, so a seed that set only the
            // wall clock was a read that never aged and this test could not fail.
            atUp = android.os.SystemClock.elapsedRealtime() - 10 * 60_000L
        )
        assertTrue(WindowNames.recent(context).isEmpty())
    }

    @Test
    fun aReadFromAnotherAppIsNotOffered() {
        TreeSnapshot.seedForTest("com.some.other.app", listOf(node("مصفوفة الخفافيش")))
        assertTrue(WindowNames.recent(context).isEmpty())
    }
}
