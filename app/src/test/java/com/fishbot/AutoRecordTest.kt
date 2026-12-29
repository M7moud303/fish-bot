package com.fishbot

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * A session where capture was refused must still be kept and still be honest: its taps are saved,
 * every step says it has no picture, and nothing may ever replay a step that was never seen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AutoRecordTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("engine", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /**
     * A draft on disk can never take the app down at launch.
     *
     * recoverDraft runs on every start, on a thread of its own, and a thread's uncaught throwable
     * ends the process - so a half-written or absurd draft is read defensively or not at all.
     */
    @Test
    fun aTruncatedDraftIsNotRecoveredAndDoesNotThrow() {
        val file = com.fishbot.record.AutoRecord.draftFile(context)
        file.parentFile?.mkdirs()
        file.writeText("{\"taps\": [[1, 2.0, 3.0], [2, 4.0")

        val n = com.fishbot.record.AutoRecord.recoverDraft(context)

        assertEquals(0, n)
        assertTrue("the draft is still on disk for him", file.isFile)
    }

    @Test
    fun anOversizedDraftIsNotReadAtAll() {
        val file = com.fishbot.record.AutoRecord.draftFile(context)
        file.parentFile?.mkdirs()
        // Five megabytes of a real draft shape: bigger than any teach, small enough to write here.
        java.io.FileOutputStream(file).use { out ->
            out.write("{\"taps\":[".toByteArray())
            val one = "[1,2.0,3.0],".toByteArray()
            repeat((5 * 1024 * 1024) / one.size) { out.write(one) }
            out.write("[]]}".toByteArray())
        }
        assertTrue("the fixture is over the cap", file.length() > 4L * 1024 * 1024)

        val n = com.fishbot.record.AutoRecord.recoverDraft(context)

        assertEquals("an oversized draft is not read back", 0, n)
        assertTrue("and it is left where it is", file.isFile)
    }

    @Test
    fun aSessionWithoutPicturesIsSavedAndMarkedForReview() {
        val steps = listOf(
            EventRecorder.Step("step-0", null, 1),
            EventRecorder.Step("step-1", null, 3)
        )
        val saved = EventRecorder.save(context, GameProfiles.current(), "event-blind", "حدث بدون صور", steps, 0)
        assertTrue(saved)

        val file = File(AccountStore.eventsDir(context), "event-blind.json")
        assertTrue(file.isFile)
        val event = JSONObject(file.readText())
        assertEquals("review", event.getString("state"))
        val written = event.getJSONArray("steps")
        assertEquals(2, written.length())
        assertEquals("", written.getJSONObject(0).getString("image"))
        assertTrue(written.getJSONObject(1).getBoolean("repeat"))
    }

    @Test
    fun aStepWithoutAPictureIsNeverRun() {
        val images = AccountStore.imagesDir(context)
        images.mkdirs()
        val real = File(images, "seen.png")
        Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).let { bmp ->
            FileOutputStream(real).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val event = JSONObject()
            .put("id", "event-mixed")
            .put("name", "حدث مختلط")
            .put("state", "review")
            .put(
                "steps",
                org.json.JSONArray()
                    .put(JSONObject().put("id", "blind").put("image", "").put("action", "tap"))
                    .put(JSONObject().put("id", "seen").put("image", real.absolutePath).put("action", "tap"))
            )
        File(AccountStore.eventsDir(context), "event-mixed.json").writeText(event.toString())

        val flow = FlowLoader.load(context, GameProfiles.current())
        val loaded = flow.events.firstOrNull { it.id == "event-mixed" }
        assertEquals(1, loaded?.steps?.size ?: -1)
        assertEquals("seen", loaded?.steps?.first()?.id)
    }

    @Test
    fun automaticRecordingIsOnUntilHeTurnsItOff() {
        GameProfiles.load(context)
        // The package alone is enough: opening the game starts a session with nothing to press.
        assertTrue(AutoRecord.autoEnabled(context))
        AutoRecord.setAutoEnabled(context, false)
        assertFalse(AutoRecord.autoEnabled(context))
        AutoRecord.onForegroundPackage(context, "com.igg.castleclash")
        assertFalse(EventRecorder.active)
        AutoRecord.setAutoEnabled(context, true)
        assertTrue(AutoRecord.autoEnabled(context))
    }

    @Test
    fun theProfileNamesTheGameUntilHeTeachesAndThenWhatHeTaughtWins() {
        GameProfiles.load(context)
        // The profile carries a game, so a fresh install already knows when to record: that is the
        // fallback for the very first run, before anything has been learned.
        assertEquals("com.igg.castleclash", AutoRecord.gamePackage(context))
        // What is actually in front when he starts a teach is the only evidence there is, and it
        // wins. He plays the Arabic build, whose package is not the one the profile names, and with
        // the profile as an override auto-record could never fire on his phone.
        AutoRecord.learnGamePackage(context, "com.other.thing")
        assertEquals("com.other.thing", AutoRecord.gamePackage(context))
        // One game package at a time: a later sighting does not move it, so a stray app coming to
        // the front mid-teach cannot take the game's place.
        AutoRecord.learnGamePackage(context, "com.igg.castleclash")
        assertEquals("com.other.thing", AutoRecord.gamePackage(context))
    }

    /**
     * A start the gates refused never asked the system anything, so the request ends there.
     *
     * The bounce to home passes the gates first, and a gate that refuses returns before the consent is
     * put to the system. The request used to stay armed: the page said «وافق على إذن الالتقاط» about a
     * dialog that does not exist, and the next consent he answered was read as this teach's, arming a
     * recording over the row he had given up on.
     */
    @Test
    fun aTeachWhoseConsentWasNeverAskedLetsGoOfItsRow() {
        AutoRecord.startRowRecord(context, "row-1", "صف قديم", EventRows.KIND_PATH)
        assertTrue("the press is waiting for the system's answer", AutoRecord.awaitingConsent)
        assertEquals("صف قديم", AutoRecord.recordingName)

        AutoRecord.onConsentNeverAsked()

        assertFalse("nothing is on its way", AutoRecord.awaitingConsent)
        assertEquals("and the row is not a request in flight", "", AutoRecord.recordingName)
    }
}
