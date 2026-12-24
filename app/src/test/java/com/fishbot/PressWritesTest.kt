package com.fishbot

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.fishbot.capture.BubbleService
import com.fishbot.capture.FishAccessibilityService
import com.fishbot.record.EventRecorder
import com.fishbot.safety.TapGate
import com.fishbot.store.AccountStore
import com.fishbot.store.BotConfig
import com.fishbot.store.BotConfigLoader
import com.fishbot.store.EventRow
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import dev.glasskit.GlassSwitch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A press that happens and writes nothing is a dead control that looks alive.
 *
 * That is the shape the app actually produced on 24 Dec: "run this row" set the pick in memory and
 * the config it belonged in was read at the start of a run and written nowhere, so the row he chose
 * was lost the moment the app closed. Every wiring test in the tree passed it - the listener was
 * there and it ran. What was missing was the write.
 *
 * So each test here presses one real control on a real laid-out page and then reads the thing that
 * control is supposed to persist, from the store the rest of the app reads:
 *
 *   - the play mark on a home row writes the pick (BotConfig.runEvent) that the autopilot reads;
 *   - the auto-play switch on a row's page writes the switch's own state (EventRows autoPlay);
 *   - the catch-limit plus/minus writes the limit (BotConfig catchLimit) the run obeys;
 *   - the bubble row writes the overlay preference (BubbleService bubble_on) it turns on.
 *
 * Nothing here is drawn and nothing is written outside the app's own folders, so it belongs in the
 * default test gate and not behind -PwithRenders.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PressWritesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // A known starting point: no accounts, no rows, no remembered pick.
        context.getSharedPreferences("accounts", Context.MODE_PRIVATE).edit().clear().commit()
        GameProfiles.load(context)
        AccountStore.dir(context).deleteRecursively()
        BotConfigLoader.setRunEvent(context, "")
        com.fishbot.ui.PageTransition.enabled = false
    }

    /**
     * Puts the process back the way it was found.
     *
     * The service connection is a static, and the gate is a static: a live service plus a stale
     * clearance is exactly the pair this file is about, so leaving either behind would hand the
     * next test in the run a state that only exists after a press.
     */
    @After
    fun tearDown() {
        FishAccessibilityService.disconnectForTest()
        TapGate.clearGuardForTest()
        TapGate.close("test done")
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private fun steps(n: Int): List<EventRecorder.Step> = (0 until n).map { i ->
        EventRecorder.Step("s$i", Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888), 1)
    }

    /** A row with both sides taught, so it is runnable and its switch is enabled. */
    private fun taughtRow(id: String, name: String): EventRow {
        EventRows.rename(context, id, name)
        assertTrue(EventRows.saveSteps(context, id, "", EventRows.KIND_PATH, steps(3)))
        assertTrue(EventRows.saveSteps(context, id, "", EventRows.KIND_PLAY, steps(2)))
        return EventRows.get(context, id) ?: error("the row was not written")
    }

    /** Let anything the page posted run, so the tree is the one a real frame would show. */
    private fun idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun laid(activity: android.app.Activity): View {
        idle()
        val v = activity.window.decorView
        val dm = v.resources.displayMetrics
        v.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        idle()
        return v
    }

    private fun find(root: View, match: (View) -> Boolean): View? {
        if (match(root)) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) find(root.getChildAt(i), match)?.let { return it }
        }
        return null
    }

    private fun switches(root: View, out: MutableList<GlassSwitch>) {
        if (root is GlassSwitch) out.add(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) switches(root.getChildAt(i), out)
    }

    // ---- the four controls -----------------------------------------------------------------------

    /**
     * The play mark on a home row: pressing it must write the pick where the run reads it.
     *
     * The press also asks the system for the screen-capture prompt, which cannot open in a unit
     * test; the write happens before that, so the prompt's failure is caught and named rather than
     * allowed to hide the assertion. The press is refused outright when no accessibility service is
     * connected, which is the correct behaviour and not something to fake - so this test asks for
     * the connection through the service's own test seam and skips, saying why, if the environment
     * cannot make one.
     */
    @Test
    fun thePlayMarkWritesThePick() {
        val row = taughtRow("press-writes-pick", "صف بيتكتب اختياره")
        val connected = runCatching {
            Robolectric.buildService(FishAccessibilityService::class.java).create().get()
                .connectForTest()
            FishAccessibilityService.isConnected
        }.getOrDefault(false)
        assumeTrue(
            "this environment cannot connect the accessibility service, and a pick made without one " +
                "is refused and cleared by design - nothing to assert",
            connected
        )

        val root = laid(Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create().start().get())
        // The mark is the only control on the page that carries the row's name as its description.
        val mark = find(root) { it.isClickable && it.contentDescription?.toString() == row.name }
        assertNotNull("no play mark for «${row.name}» on home, so nothing to press", mark)

        var promptFailure: Throwable? = null
        try {
            mark!!.performClick()
        } catch (t: Throwable) {
            promptFailure = t
        }

        assertEquals(
            "pressing the play mark must write the pick where the run reads it" +
                (promptFailure?.let { " (the capture prompt could not open here: ${it.javaClass.simpleName})" } ?: ""),
            row.id,
            BotConfigLoader.load(context).runEvent
        )
    }

    /** The auto-play switch on a row's own page: pressing it must store the state it now shows. */
    @Test
    fun theAutoPlaySwitchWritesItsState() {
        val row = taughtRow("press-writes-autoplay", "صف بيتشغّل")
        val before = row.autoPlay

        val i = Intent(context, com.fishbot.ui.BrowseActivity::class.java)
            .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_LEVEL, com.fishbot.ui.BrowseActivity.LEVEL_ROW)
            .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_EVENT, row.id)
        val root = laid(Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java, i).create().get())

        val found = ArrayList<GlassSwitch>()
        switches(root, found)
        assertEquals("the row's page should carry exactly one switch", 1, found.size)

        found[0].performClick()

        assertEquals(
            "the switch must store what it now shows",
            !before,
            EventRows.get(context, row.id)!!.autoPlay
        )
    }

    /** The catch-limit buttons: pressing one must store the limit, not only redraw it. */
    @Test
    fun theCatchLimitButtonWritesTheLimit() {
        val root = laid(Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).create().get())
        val before = BotConfigLoader.load(context).catchLimit
        // The limit is clamped, so press towards the room that is left rather than into the wall.
        val step = if (before >= BotConfig.MAX_CATCH_LIMIT) -1 else 1
        val button = if (step > 0) R.id.btnCatchPlus else R.id.btnCatchMinus
        val view = root.findViewById<View>(button)
        assertNotNull("the catch-limit button is not on the settings page", view)

        view.performClick()

        assertEquals(
            "the catch limit must be stored, not just shown",
            before + step,
            BotConfigLoader.load(context).catchLimit
        )
    }

    /**
     * The bubble row: pressing it must write the overlay preference it turns on.
     *
     * The page's own gate writes the preference off at startup when the overlay permission is not
     * granted, which is the state a unit test is in, so this starts from off and asserts the press
     * wrote on - the write is what is under test, not the permission.
     */
    @Test
    fun theBubbleRowWritesTheOverlayPreference() {
        val root = laid(Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).create().get())
        val prefs = context.getSharedPreferences(BubbleService.PREFS, Context.MODE_PRIVATE)
        assertFalse(
            "the overlay gate should have left the bubble off before the press",
            prefs.getBoolean(BubbleService.KEY_BUBBLE_ON, false)
        )
        val row = root.findViewById<View>(R.id.rowBubble)
        assertNotNull("the bubble row is not on the settings page", row)

        row.performClick()

        assertTrue(
            "pressing the bubble row must write the state it turns on",
            prefs.getBoolean(BubbleService.KEY_BUBBLE_ON, false)
        )
    }
}
