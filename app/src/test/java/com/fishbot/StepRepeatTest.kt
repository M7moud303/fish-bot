package com.fishbot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fishbot.record.StepFallback
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONArray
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

/**
 * One step's repeat is his decision, and the switch is never dead.
 *
 * A taught step is unconfirmed until he touches the switch, so the runner repeats only when the step
 * repeats AND he chose it. A step the recorder saw pressed once carries repeat=false, so a setter
 * that wrote only the choice would show ON and do nothing. Turning it on makes the step repeat;
 * turning it off leaves what was taught alone, so turning it back on restores his teach.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StepRepeatTest {

    private lateinit var context: Context
    private lateinit var file: File
    private lateinit var picture: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
        picture = File(SharedStore.imagesDir(context), "row-arena-path-0.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        file = File(SharedStore.windowDir(context), "arena.json")
        file.writeText(
            JSONObject()
                .put("id", "arena")
                .put("name", "الحلبة")
                .put(
                    "path",
                    JSONArray().put(
                        JSONObject()
                            .put("id", "path-0")
                            .put("image", picture.absolutePath)
                            .put("fallback", "stop")
                    )
                )
                .put("play", JSONArray())
                .toString(2)
        )
    }

    private fun stepJson(): JSONObject = JSONObject(file.readText()).optJSONArray("path")!!.optJSONObject(0)!!

    @Test
    fun choosingRepeatMakesTheStepRepeatAndLeavesTheRestAlone() {
        val account = AccountStore.active(context)
        assertFalse("the switch started chosen", stepJson().optBoolean("repeatChosen", false))

        assertTrue(
            "the choice was not written",
            EventRows.setStepRepeat(context, "arena", EventRows.KIND_PATH, "path-0", true, account)
        )

        val step = EventRows.get(context, "arena", account)!!.path[0]
        assertTrue("the choice did not reach the loader", step.repeatChosen)
        assertTrue("the switch shows ON but the step does not repeat", step.repeat)
        assertEquals("the write took the step's fallback with it", StepFallback.STOP, step.fallback)
        assertEquals("the write took the step's picture with it", picture.absolutePath, step.image)
    }

    @Test
    fun turningItOffClearsTheChoiceAndLeavesTheTaughtBehaviour() {
        val account = AccountStore.active(context)
        assertTrue(EventRows.setStepRepeat(context, "arena", EventRows.KIND_PATH, "path-0", true, account))

        assertTrue(EventRows.setStepRepeat(context, "arena", EventRows.KIND_PATH, "path-0", false, account))

        assertFalse("turning it off left the choice on", stepJson().optBoolean("repeatChosen", true))
        assertTrue(
            "turning it off erased what the teach observed, so turning it back on would invent it",
            stepJson().optBoolean("repeat", false)
        )
    }

    @Test
    fun aStepThatIsNotInTheRowIsRefusedAndNothingIsWritten() {
        val before = file.readText()
        assertFalse(
            "a choice for a step that is not in the row was written",
            EventRows.setStepRepeat(context, "arena", EventRows.KIND_PATH, "path-7", true, AccountStore.active(context))
        )
        assertEquals("a refused choice changed the row", before, file.readText())
    }
}
