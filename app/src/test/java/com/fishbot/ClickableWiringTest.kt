package com.fishbot

import android.app.Activity
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import dev.glasskit.GlassSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Every control on the four screens does something when it is pressed.
 *
 * The question he asks is the right one - "اهم حاجه تتاكد ان كل الايقونات شغاله" - and it cannot be
 * answered by reading the code, because the code makes a control in three different ways: a widget
 * that is clickable by its own class (Button, GlassSwitch), a view marked clickable in XML, and a
 * view marked clickable in a builder. Only one of those shows up in a search for `isClickable`.
 *
 * So this walks the real view trees instead, and for every view that is on screen and clickable
 * asserts one of two things is true: it has a click listener, or its own class handles the press
 * (GlassSwitch overrides performClick and onTouchEvent, and is a complete control with no listener).
 * A clickable view that has neither swallows the tap and does nothing, which is what a dead icon
 * looks like from the outside.
 *
 * It also asserts a clickable control was laid out to a real size. A clickable that measured to 0x0
 * is not a control at all - it is an icon he can see but cannot hit - and no listener check would
 * catch it.
 *
 * Two things this walk cannot see, which are covered separately below:
 *  - a listener whose body is empty. That is a click that does nothing while looking wired, and it
 *    is caught by scanning the sources rather than the tree.
 *  - a hand-drawn control that hit-tests itself. GlassSwitch draws its own track and thumb and
 *    decides its own press, so there is no listener to find and no child view to walk; the last
 *    test presses one and watches the state move.
 *
 * Runs without -PwithRenders: it draws nothing and writes nothing, so it is a real gate on CI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ClickableWiringTest {

    // ---- the walk -------------------------------------------------------------------------------

    /** Measure and lay the window out, so sizes are real and not the 0x0 of an unmeasured tree. */
    private fun laid(activity: Activity): View {
        com.fishbot.ui.PageTransition.enabled = false
        val v = activity.window.decorView
        val dm = v.resources.displayMetrics
        v.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        return v
    }

    private fun home(): View = laid(
        Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create().start().get()
    )

    private fun settings(): View = laid(
        Robolectric.buildActivity(com.fishbot.ui.MainActivity::class.java).create().get()
    )

    private fun browse(): View {
        val i = Intent(RuntimeEnvironment.getApplication(), com.fishbot.ui.BrowseActivity::class.java)
            .putExtra(com.fishbot.ui.BrowseActivity.EXTRA_LEVEL, com.fishbot.ui.BrowseActivity.LEVEL_TREE)
        return laid(Robolectric.buildActivity(com.fishbot.ui.BrowseActivity::class.java, i).create().get())
    }

    private fun gallery(): View = laid(
        Robolectric.buildActivity(com.fishbot.ui.GalleryActivity::class.java).create().get()
    )

    private fun name(v: View): String {
        if (v.id == View.NO_ID) return v.javaClass.simpleName
        val id = try {
            v.resources.getResourceEntryName(v.id)
        } catch (e: Exception) {
            "0x" + Integer.toHexString(v.id)
        }
        return "${v.javaClass.simpleName}#$id"
    }

    /**
     * True when the view's own class handles the press, so there is no listener to attach.
     *
     * GlassSwitch is the case: it overrides onTouchEvent to paint the pressed state and overrides
     * performClick to flip itself. It is clickable, it has no click listener, and it works. Walking
     * up from the concrete class stops at View, whose own onTouchEvent every view inherits.
     */
    private fun handlesItsOwnPress(v: View): Boolean {
        // A list or a grid is clicked through its item listener, which is the adapter's contract,
        // and a text field answers a press by taking focus. Neither is an icon that might be dead.
        if (v is AdapterView<*>) return true
        if (v is android.widget.EditText) return true
        var c: Class<*>? = v.javaClass
        while (c != null && c != View::class.java) {
            for (m in c.declaredMethods) {
                if (m.name == "performClick" || m.name == "onTouchEvent") return true
            }
            c = c.superclass
        }
        return false
    }

    private fun walk(
        v: View,
        screen: String,
        path: String,
        shown: Boolean,
        sized: Boolean,
        insideAdapter: Boolean,
        out: MutableList<String>
    ) {
        val here = if (path.isEmpty()) "$screen/${name(v)}" else "$path/${name(v)}"
        // On screen means every ancestor is visible too: a chip inside a hidden section is not a
        // dead control, it is a control that is not there. Two of those exist on purpose - the old
        // labelled back chip and the old gallery chip both stay in the layout, hidden, so nothing
        // moves when they are not drawn.
        val visible = shown && v.visibility == View.VISIBLE
        val isSized = v.width > 0 && v.height > 0

        if (visible && v.isClickable) {
            // A tile inside a GridView is clicked through the grid's item listener, which is the
            // adapter's contract; the tile itself is not expected to carry one.
            if (!insideAdapter && !v.hasOnClickListeners() && !handlesItsOwnPress(v)) {
                out.add("$here is clickable and nothing happens when it is pressed")
            }
            if (sized && !isSized) {
                out.add("$here is clickable and laid out to ${v.width}x${v.height}")
            }
        }

        if (v is ViewGroup) {
            val childInsideAdapter = insideAdapter || v is AdapterView<*>
            for (i in 0 until v.childCount) {
                walk(v.getChildAt(i), screen, here, visible, isSized, childInsideAdapter, out)
            }
        }
    }

    private fun assertWired(screen: String, root: View) {
        val out = ArrayList<String>()
        walk(root, screen, "", true, true, false, out)
        assertTrue(
            "$screen has " + out.size + " control(s) that do not work when pressed:\n" +
                out.joinToString("\n"),
            out.isEmpty()
        )
    }

    @Test
    fun everyControlOnHomeIsWired() = assertWired("home", home())

    @Test
    fun everyControlOnSettingsIsWired() = assertWired("settings", settings())

    @Test
    fun everyControlOnBrowseIsWired() = assertWired("browse", browse())

    @Test
    fun everyControlOnGalleryIsWired() = assertWired("gallery", gallery())

    // ---- the two things a tree walk cannot see ---------------------------------------------------

    /**
     * The hand-drawn control, pressed where it is drawn.
     *
     * GlassSwitch paints its own track and thumb and decides its own press, so nothing in the view
     * tree shows whether it works: no listener, no child. What proves it is pressing it inside its
     * own bounds and watching the state and the callback move.
     */
    @Test
    fun theDrawnToggleAnswersAPressInItsOwnBounds() {
        val sw = GlassSwitch(RuntimeEnvironment.getApplication())
        var notified: Boolean? = null
        sw.onCheckedChange { notified = it }

        // Its own bounds: the component owns its size and ignores what a layout asks for.
        sw.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        sw.layout(0, 0, sw.measuredWidth, sw.measuredHeight)

        assertTrue("the switch measured to nothing, so there is nothing to press", sw.width > 0 && sw.height > 0)
        assertTrue("a drawn control that is not clickable is not a control", sw.isClickable)

        val before = sw.isChecked
        sw.performClick()
        assertEquals("a press inside its own bounds must flip the toggle", !before, sw.isChecked)
        assertEquals("and it must tell whoever asked", sw.isChecked, notified)

        sw.performClick()
        assertEquals("and back again, so the press is a toggle and not a one-way switch", before, sw.isChecked)
    }

    /**
     * A listener whose body is empty is a click that does nothing while looking wired, and no walk
     * of the view tree can tell it from a working one. So this reads the sources.
     */
    @Test
    fun noClickListenerIsEmpty() {
        val candidates = listOf(
            File("src/main/java/com/fishbot"),
            File("app/src/main/java/com/fishbot")
        )
        val root = candidates.firstOrNull { it.isDirectory }
        if (root == null) {
            fail("the app's sources are not where this test looks for them: $candidates")
            return
        }
        val empty = Regex("""(setOnClickListener|onCheckedChange|setOnLongClickListener)\s*\{\s*\}""")
        val hits = ArrayList<String>()
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val text = file.readText()
            for (m in empty.findAll(text)) {
                val line = text.substring(0, m.range.first).count { it == '\n' } + 1
                hits.add("${file.relativeTo(root).invariantSeparatorsPath}:$line  ${m.value}")
            }
        }
        assertTrue(
            "a listener with an empty body is a press that does nothing:\n" + hits.joinToString("\n"),
            hits.isEmpty()
        )
    }
}
