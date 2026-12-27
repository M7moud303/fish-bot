package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.safety.SafetyLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The log has to survive a bad day, which is the only day anyone reads it.
 *
 * It used to delete itself whole the moment it passed its cap, so the lines written just before the
 * trouble went with it. The file that is there is kept as the previous one now: one rotation costs
 * the older day, never the newer one, and both are still readable together.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafetyLogRotateTest {

    private lateinit var context: Context

    private val current: File get() = File(context.filesDir, "safety.log")
    private val previous: File get() = File(context.filesDir, "safety.log.1")

    /** A line of the kind the frame path writes when the system refuses a screenshot. */
    private val refused = "frame capture refused: 4 — النافذة دي محمية من التصوير"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        current.delete()
        previous.delete()
    }

    /**
     * Writes until the log has actually rotated, and fails if it never does.
     *
     * The count is not assumed: how many lines fill 64 KB depends on the line, on the stamp and on
     * Arabic being more than one byte a character, so the fixture writes until the file it is
     * testing exists and says how many lines it took.
     */
    private fun fillUntilRotation(until: () -> Boolean = { previous.exists() }) {
        val size = refused.toByteArray().size
        var written = 0
        while (written < 5000 && !until()) {
            SafetyLog.write(context, refused)
            written++
        }
        assertTrue("the log never rotated after $written lines of $size bytes", until())
    }

    @Test
    fun oneLineIsOneLineWithItsOwnStamp() {
        SafetyLog.write(context, "gesture refused: monitor mode or no live run")

        val text = current.readText()
        assertEquals(1, text.lines().count { it.isNotBlank() })
        assertTrue(text, text.contains("gesture refused: monitor mode or no live run"))
        assertTrue("no stamp on the line: $text", text.trimEnd().length > "gesture refused: monitor mode or no live run".length)
    }

    @Test
    fun aFullLogIsKeptAsThePreviousOneInsteadOfBeingDeleted() {
        fillUntilRotation()
        assertTrue("the log that rotated is not over the cap", previous.length() > 64 * 1024L)

        SafetyLog.write(context, "the line that came after")

        assertTrue("the new line is not in the new log", current.readText().contains("the line that came after"))
        assertTrue("the rotation deleted the story", previous.readText().contains("frame capture refused"))
        assertTrue("the new log started with the old one still in it", current.length() < 64 * 1024L)
    }

    @Test
    fun theWholeStoryIsReadableAfterARotation() {
        fillUntilRotation()
        SafetyLog.write(context, "the newest reason")

        val all = SafetyLog.read(context)
        assertTrue(all.contains(refused))
        assertTrue(all.contains("the newest reason"))
        assertTrue("the newest line is not the last one", all.indexOf("the newest reason") > all.indexOf(refused))
    }

    @Test
    fun aSecondRotationDropsOnlyTheOldestDay() {
        fillUntilRotation()
        SafetyLog.write(context, "first after rotation")
        // Rotate again, so the line just written is the one that ends up in the older file.
        fillUntilRotation { previous.readText().contains("first after rotation") }
        SafetyLog.write(context, "second after rotation")

        assertTrue("the older file lost the line written before it rotated",
            previous.readText().contains("first after rotation"))
        assertTrue("the newer line is not in the current log",
            current.readText().contains("second after rotation"))
    }
}
