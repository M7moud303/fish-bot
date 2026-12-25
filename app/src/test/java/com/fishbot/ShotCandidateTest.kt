package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.fishbot.render.Render
import com.fishbot.record.EventRecorder
import com.fishbot.store.AccountStore
import com.fishbot.store.EventRows
import com.fishbot.store.GameProfiles
import com.fishbot.store.SharedStore
import org.json.JSONObject
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The row that offers him the picture the bot found, before and after he takes it.
 *
 * Two pictures at thumbnail size is a guess dressed as a question, so this draws the card at the
 * size it will really be and then draws it again after the press, from the same code the phone
 * runs. The two shots are the evidence for whether the pictures can be judged at that size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotCandidateTest {

    private fun picture(circle: Boolean, tint: Int): Bitmap {
        val bmp = Bitmap.createBitmap(180, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF101418.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }
        if (circle) c.drawCircle(90f, 48f, 30f, p) else c.drawRect(46f, 16f, 134f, 80f, p)
        return bmp
    }

    private fun save(file: File, bmp: Bitmap) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun findText(v: View, text: String): TextView? {
        if (v is TextView && v.text?.toString() == text) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findText(v.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun findScroll(v: View): android.widget.ScrollView? {
        if (v is android.widget.ScrollView) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) findScroll(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun clickableAncestor(v: View): View? {
        var p: View? = v
        while (p != null) {
            if (p.isClickable) return p
            p = p.parent as? View
        }
        return null
    }

    private fun shot(v: View, name: String) {
        val dm = v.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(Render.path(name))).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT " + Render.path(name))
    }

    @Test
    fun aRowWithACandidateWaitingAndTheSameRowAfterAccepting() {
        val app = RuntimeEnvironment.getApplication()
        // Load the rows on the spot: the page otherwise reads them on a worker and draws a frame
        // before they are in, which is right on a phone and empty in a harness.
        com.fishbot.ui.PageTransition.enabled = false
        if (AccountStore.count(app) == 0) AccountStore.add(app)
        GameProfiles.load(app)

        val id = "underwater-spear"
        val name = "الصيد بالرمح تحت الماء"
        EventRows.rename(app, id, name)
        val taught = picture(circle = true, tint = 0xFFE9D9A8.toInt())
        val found = picture(circle = false, tint = 0xFFE9D9A8.toInt())
        val steps = listOf("step-0", "step-1", "step-2").map {
            EventRecorder.Step(it, taught, 1)
        }
        assertTrue("the row must be taught before there is anything to fix", EventRows.saveSteps(app, id, "", EventRows.KIND_PATH, steps))

        // The candidate exactly as the runner leaves it: the crop on disk, and the pointer beside
        // the row's own steps.
        val dir = File(File(AccountStore.dir(app), "failed"), id).apply { mkdirs() }
        val candidate = File(dir, "path-1.png")
        save(candidate, found)
        val rowFile = File(SharedStore.windowDir(app), "$id.json")
        val json = JSONObject(rowFile.readText())
        json.put(
            "failedFrame",
            JSONObject()
                .put("step", "path-1")
                .put("file", candidate.absolutePath)
                .put("look", 0.61)
                .put("at", System.currentTimeMillis())
        )
        rowFile.writeText(json.toString(2))

        val activity = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).create().start().get()
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        val label = findText(root, name)
        assertNotNull("the row he taught is not on the page", label)
        val line = clickableAncestor(label!!)
        assertNotNull("the row is not clickable", line)
        line!!.performClick()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        val accept = findText(root, "اقبل")
        assertNotNull("the row did not offer the candidate it holds", accept)

        // The card sits in the list, which starts under the banner, so a shot of the whole page is
        // the banner and nothing else. The list's own column is drawn instead: same views, same
        // sizes, nothing scaled - what the row and its card really are.
        // The card is the presses row's parent; the presses row alone is not the question.
        // accept is itself clickable, so its clickable ancestor is accept: the card is two levels up.
        val card = (accept!!.parent as? View)?.parent as? View
        assertNotNull("the candidate card is not on the page", card)

        fun shotOf(v: View, name: String) {
            val w = v.width.coerceAtLeast(1)
            val h = v.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(0xFF0B0E12.toInt())
            v.draw(c)
            FileOutputStream(File(Render.path(name))).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            println("SHOT " + Render.path(name) + " " + w + "x" + h)
        }
        shotOf(card!!, "candidate-waiting.png")

        accept.performClick()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)
        // The same column again, now without the card: the row as it stands after accepting.
        val label2 = findText(root, name)
        assertNotNull("the row is gone after accepting", label2)
        val columnAfter = clickableAncestor(label2!!)?.parent as? View
        assertNotNull("the row's list column is not on the page after accepting", columnAfter)
        shotOf(columnAfter!!, "candidate-accepted.png")

        // After the press the offer is gone and the step holds the new picture: the shot is only
        // worth looking at if those two things are true.
        assertTrue(
            "the offer is still on the page after accepting",
            findText(root, "اقبل") == null
        )
        val after = EventRows.get(app, id)!!
        assertTrue(
            "the step is not on the row's own picture",
            after.path[1].image!!.endsWith("row-$id-path-1.png")
        )
    }
}
