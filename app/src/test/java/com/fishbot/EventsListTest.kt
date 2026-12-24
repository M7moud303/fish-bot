package com.fishbot

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import com.fishbot.render.Render

/** The events list with one row open: the accordion detail he asked for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class EventsListTest {

    @Test
    fun openList() {
        com.fishbot.ui.PageTransition.enabled = false
        // Two events, so the list is a list and the accordion has something to open.
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        // One taught event, one still empty: the row's own mark and the empty row both show.
        val crop = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        val steps = (0 until 3).map { i ->
            com.fishbot.record.EventRecorder.Step(
                id = "s$i",
                crop = crop,
                taps = 1,
                stable = 0.94f
            )
        }
        com.fishbot.store.EventRows.saveSteps(
            ctx, "row-1", "الصيد بالرمح تحت الماء", com.fishbot.store.EventRows.KIND_PATH, steps
        )
        com.fishbot.store.EventRows.rename(ctx, "row-2", "أحداث اليوم")
        com.fishbot.ui.HomeActivity.forceList = 1
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        val dm = a.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        a.window.decorView.draw(Canvas(bmp))
        FileOutputStream(Render.file("v155-events.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        com.fishbot.ui.HomeActivity.forceList = -1
    }

    /** The capsule widened by its live word, the way it reads while capture runs. */
    @Test
    fun island() {
        com.fishbot.ui.PageTransition.enabled = false
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val crop = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        val steps = (0 until 3).map { i ->
            com.fishbot.record.EventRecorder.Step(id = "s$i", crop = crop, taps = 1, stable = 0.94f)
        }
        com.fishbot.store.EventRows.saveSteps(
            ctx, "row-1", "الصيد بالرمح تحت الماء", com.fishbot.store.EventRows.KIND_PATH, steps
        )
        com.fishbot.store.EventRows.rename(ctx, "row-2", "أحداث اليوم")
        com.fishbot.capture.CaptureService.running = true
        com.fishbot.ui.HomeActivity.forceList = 1
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        // Let the capsule's own animation run to its end before the frame is taken.
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val dm = a.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, (dm.heightPixels * 0.30f).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        a.window.decorView.draw(canvas)
        FileOutputStream(Render.file("v159-island.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        com.fishbot.capture.CaptureService.running = false
        com.fishbot.ui.HomeActivity.forceList = -1
    }

    /** The same page with the list folded back to its key. */
    @Test
    fun foldedList() {
        com.fishbot.ui.PageTransition.enabled = false
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val crop = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        val steps = (0 until 3).map { i ->
            com.fishbot.record.EventRecorder.Step(id = "s$i", crop = crop, taps = 1, stable = 0.94f)
        }
        com.fishbot.store.EventRows.saveSteps(
            ctx, "row-1", "الصيد بالرمح تحت الماء", com.fishbot.store.EventRows.KIND_PATH, steps
        )
        com.fishbot.store.EventRows.rename(ctx, "row-2", "أحداث اليوم")
        com.fishbot.ui.HomeActivity.forceList = 0
        val a = Robolectric.buildActivity(com.fishbot.ui.HomeActivity::class.java).setup().get()
        val dm = a.resources.displayMetrics
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        a.window.decorView.draw(Canvas(bmp))
        FileOutputStream(Render.file("v157-home-folded.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        com.fishbot.ui.HomeActivity.forceList = -1
    }
}
